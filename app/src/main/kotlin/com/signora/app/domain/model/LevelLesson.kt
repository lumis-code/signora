package com.signora.app.domain.model

/**
 * Урок уровня алфавита: ОДИН урок на три буквы, пять этапов.
 *
 * 1. [LessonStage.LEARN] — знакомство со всеми буквами уровня (одна карточка на букву).
 * 2. [LessonStage.RECOGNIZE] — «Что означает этот жест?» по каждой букве и «Найди жест» × 2, вперемешку.
 * 3. [LessonStage.PRACTICE] — камера: каждая буква по очереди (проверка ИИ; не менялась).
 * 4. [LessonStage.REVIEW] — игры из главы 2 вперемешку: «Соедини пары», «Верно или нет» × 2,
 *    со 2-го уровня «Быстрый раунд» по буквам прошлых уровней.
 * 5. Итог со статистикой — экран результата (не задание).
 *
 * В вопросы и игры входят буквы, которые можно учить ([LetterInfo.available]: есть урок Акботы
 * или жест знает модель). Видео — только настоящее, иначе заглушка с подсказкой ответа.
 *
 * Учебный материал НЕ выдумывается. Он берётся только из настоящих уроков
 * (content/lessons, зона Акботы): буква «с материалом», если её жест встречается
 * в каком-нибудь настоящем уроке. Для остальных букв урок честно показывает «материал готовится».
 * Новый файл урока от Акботы автоматически добавляет материал — код менять не нужно.
 */
enum class LessonStage(
    val number: Int,
    /** Сколько этапов в этом виде урока (последний — экран итога). */
    val total: Int,
    /** Порядок заданий этапа перемешивается на каждой попытке. */
    val shuffled: Boolean = false,
) {
    // Уровень алфавита.
    LEARN(1, 5), RECOGNIZE(2, 5, true), PRACTICE(3, 5), REVIEW(4, 5, true),
    // Глава из слов: знакомство → различаем → соединяем → камера → повторение прошлого.
    // Без номеров этапов на экране ([total] = 0).
    WORDS_LEARN(0, 0), WORDS_RECOGNIZE(0, 0, true), WORDS_MATCH(0, 0, true), WORDS_PRACTICE(0, 0), WORDS_REVIEW(0, 0, true),
}

/**
 * Буква уровня. Ресурсы буквы проверяются НЕЗАВИСИМО:
 * - [hasMaterial] — есть настоящий урок с этим жестом (вопрос, подсказка, описание);
 * - [hasVideo] — есть обучающее видео (не заглушка);
 * - [recognizable] — жест проверяет распознаватель (ИИ).
 * Букву можно пройти ([available]), если есть урок или распознавание; видео не обязательно.
 */
data class LetterInfo(
    val char: String,
    val signId: String,
    val hasMaterial: Boolean,
    val recognizable: Boolean = false,
    val hasVideo: Boolean = false,
) {
    val available: Boolean get() = hasMaterial || recognizable
}

/** Уровень из букв внутри урока: номер (с 1) и буквы. */
data class LevelInfo(val number: Int, val letters: List<LetterInfo>) {
    /** Буквы с уроком (по ним есть вопросы «что означает жест»). */
    val withMaterial: List<LetterInfo> get() = letters.filter { it.hasMaterial }
    val withoutMaterial: List<LetterInfo> get() = letters.filterNot { it.hasMaterial }
    val available: List<LetterInfo> get() = letters.filter { it.available }
}

/**
 * Учебный материал одного жеста из настоящих уроков.
 * [question] — вопрос «что означает жест», если автор урока его составил (варианты — его).
 */
data class LetterMaterial(
    val signId: String,
    val video: String,
    val explanation: String?,
    val hint: String?,
    val question: Exercise.Recognize?,
)

object LetterMaterials {
    /** Собрать материал по жестам из настоящих уроков. Демо-уроки сюда не передаются. */
    fun index(realLessons: List<Lesson>): Map<String, LetterMaterial> {
        val out = linkedMapOf<String, LetterMaterial>()
        for (lesson in realLessons.filterNot { it.mock }) {
            for (ex in lesson.exercises) {
                val signId = ex.signIds.singleOrNull() ?: continue
                val prev = out[signId] ?: LetterMaterial(signId, PLACEHOLDER, null, null, null)
                out[signId] = when (ex) {
                    is Exercise.WatchLearn -> prev.copy(video = better(prev.video, ex.video), explanation = prev.explanation ?: ex.explanation)
                    is Exercise.Recognize -> prev.copy(
                        video = better(prev.video, ex.video),
                        explanation = prev.explanation ?: ex.explanation,
                        question = prev.question ?: ex,
                    )
                    is Exercise.Practice -> prev.copy(video = better(prev.video, ex.video), hint = prev.hint ?: ex.hint)
                    is Exercise.Recall -> prev.copy(video = better(prev.video, ex.video))
                    else -> prev
                }
            }
        }
        return out
    }

    /** Настоящее видео важнее заглушки. */
    private fun better(current: String, candidate: String) = if (current == PLACEHOLDER) candidate else current

    const val PLACEHOLDER = "placeholder"
}

object LevelLessonBuilder {
    /**
     * Собрать урок уровня. null — ни одну букву уровня нельзя учить (нет ни урока, ни распознавания):
     * такой уровень показывается как «материал готовится».
     * [number] — номер уровня с 1; [recognizable] — жесты, которые реально проверяет распознаватель.
     * Видео не обязательно: без него показывается «Обучающее видео скоро появится».
     */
    fun build(
        level: LessonRef,
        number: Int,
        language: String,
        materials: Map<String, LetterMaterial>,
        recognizable: Set<String> = emptySet(),
        /** Буквы прошлых уровней главы: варианты ответа и «Быстрый раунд». */
        previous: List<LetterRef> = emptyList(),
    ): Lesson? {
        if (level.letters.isEmpty()) return null
        val infos = level.letters.map {
            val m = materials[it.signId]
            LetterInfo(it.char, it.signId, m != null, it.signId in recognizable, m != null && m.video != LetterMaterials.PLACEHOLDER)
        }
        if (infos.none { it.available }) return null

        val exercises = mutableListOf<Exercise>()
        val stages = mutableListOf<LessonStage>()
        fun add(e: Exercise, s: LessonStage) { exercises += e; stages += s }

        // 1. Знакомство: все буквы уровня по порядку. Видео и описание — только настоящие;
        // нет видео — заглушка «скоро появится»; букву нельзя учить вовсе — «материал готовится».
        add(
            Exercise.LetterIntro(
                level.letters.zip(infos).map { (l, info) ->
                    val m = materials[l.signId]
                    IntroCard(l.char, l.signId, info.available, m?.video?.takeIf { info.hasVideo }, m?.explanation)
                },
            ),
            LessonStage.LEARN,
        )
        // Буквы, которые ученик уже знает: этого уровня и прошлых (только те, что можно учить).
        val known = infos.filter { it.available }
        val before = previous.filter { it.signId in materials || it.signId in recognizable }
            .map { LetterInfo(it.char, it.signId, it.signId in materials, it.signId in recognizable) }
            .filter { k -> known.none { it.char == k.char } }
            .distinctBy { it.char }
        val pool = known + rotate(before, number)
        val games = pool.size >= 2

        // 2. Различаем: «Что означает этот жест?» на каждую букву + «Найди жест» × 2.
        val questions = if (games) known.map { recognize(it, pool, materials) }
        else infos.filter { it.hasMaterial }.mapNotNull { question(it, infos, materials) }
        questions.forEach { add(it, LessonStage.RECOGNIZE) }
        if (games) rotate(known, number).take(2).forEach { add(chooseSign(it, pool, materials), LessonStage.RECOGNIZE) }
        // 3. Камера: каждая буква по очереди (проверка ИИ, если распознаватель знает жест).
        // Букву нельзя учить вовсе — не просим показать неизвестный жест.
        level.letters.zip(infos).forEach { (l, info) ->
            val m = materials[l.signId]
            add(
                if (info.available) Exercise.Practice(l.signId, m?.video ?: LetterMaterials.PLACEHOLDER, m?.hint, explanation = null, target = l.char)
                else Exercise.MaterialPending(l.char, l.signId),
                LessonStage.PRACTICE,
            )
        }
        // 4. Повторение: игры вперемешку (порядок и варианты перемешает AttemptOrder).
        if (games) {
            if (known.size >= 2) add(Exercise.MatchPairs(known.map { MatchPair(it.signId, it.signId, it.char, video(it, materials)) }, known.map { it.char }), LessonStage.REVIEW)
            rotate(known, number + 1).take(2).forEachIndexed { i, it -> add(trueFalse(it, pool, matching = i == 0, offset = number + i, materials), LessonStage.REVIEW) }
            if (before.isNotEmpty()) add(quickRound(rotate(before, number).take(QUICK_ROUND_SIZE), pool, materials), LessonStage.REVIEW)
        } else {
            questions.forEach { add(it, LessonStage.REVIEW) }
        }

        return Lesson(
            id = level.id,
            title = level.title,
            language = language,
            exercises = exercises,
            mock = false,
            stages = stages,
            level = LevelInfo(number, infos),
        )
    }

    /**
     * Вопрос «Какая это буква?» для буквы с материалом:
     * - есть материал хотя бы для двух букв уровня → варианты = эти буквы (отличаем их друг от друга);
     * - иначе берём вопрос, который составил автор урока (его варианты), если он есть;
     * - иначе вопроса нет: с одним вариантом ответ очевиден.
     */
    fun question(letter: LetterInfo, infos: List<LetterInfo>, materials: Map<String, LetterMaterial>): Exercise.Recognize? {
        val m = materials[letter.signId] ?: return null
        val withMaterial = infos.filter { it.hasMaterial }.map { it.char }.distinct()
        val options = when {
            withMaterial.size >= 2 -> withMaterial
            else -> m.question?.options?.distinct()?.takeIf { it.size >= 2 && letter.char in it && m.question.answer == letter.char }
        } ?: return null
        return Exercise.Recognize(letter.signId, m.video, options, letter.char, m.question?.explanation ?: m.explanation)
    }

    /** Букв в «Быстром раунде». */
    const val QUICK_ROUND_SIZE = 4
    /** Вариантов ответа в «Что означает этот жест?» и «Найди жест». */
    const val OPTIONS = 3

    private fun <T> rotate(list: List<T>, by: Int): List<T> =
        if (list.isEmpty()) list else list.indices.map { list[(it + by) % list.size] }

    private fun video(l: LetterInfo, materials: Map<String, LetterMaterial>) = materials[l.signId]?.video ?: LetterMaterials.PLACEHOLDER

    /** Неверные варианты: сначала буквы уровня, потом прошлых уровней. */
    private fun wrong(l: LetterInfo, pool: List<LetterInfo>, count: Int) = pool.filter { it.char != l.char }.take(count)

    private fun recognize(l: LetterInfo, pool: List<LetterInfo>, materials: Map<String, LetterMaterial>): Exercise.Recognize {
        val m = materials[l.signId]
        return Exercise.Recognize(l.signId, video(l, materials), (listOf(l) + wrong(l, pool, OPTIONS - 1)).map { it.char }, l.char, m?.question?.explanation ?: m?.explanation)
    }

    private fun chooseSign(l: LetterInfo, pool: List<LetterInfo>, materials: Map<String, LetterMaterial>) = Exercise.ChooseSign(
        prompt = l.char,
        options = (listOf(l) + wrong(l, pool, OPTIONS - 1)).map { SignOption(it.signId, video(it, materials)) },
        answerSignId = l.signId,
        explanation = null,
    )

    private fun trueFalse(l: LetterInfo, pool: List<LetterInfo>, matching: Boolean, offset: Int, materials: Map<String, LetterMaterial>): Exercise.TrueFalse {
        val others = pool.filter { it.char != l.char }.map { it.char }
        return Exercise.TrueFalse(
            itemId = l.signId,
            signId = l.signId,
            video = video(l, materials),
            answer = l.char,
            shown = if (matching || others.isEmpty()) l.char else others[offset % others.size],
            alternatives = others,
        )
    }

    /** «Быстрый раунд»: на каждую букву — она и одна другая знакомая. */
    private fun quickRound(letters: List<LetterInfo>, pool: List<LetterInfo>, materials: Map<String, LetterMaterial>) = Exercise.QuickRound(
        items = letters.mapIndexed { i, l ->
            val others = pool.filter { it.char != l.char }
            val other = others.getOrNull((i + 1) % others.size.coerceAtLeast(1))
            QuickItem(l.signId, l.signId, video(l, materials), listOfNotNull(l.char, other?.char), l.char)
        },
    )

    /** Буквы уровней главы до этого уровня. */
    fun previousLetters(course: Course, lessonId: String): List<LetterRef> =
        course.modules.firstOrNull { m -> m.lessons.any { it.id == lessonId } }?.lessons
            ?.takeWhile { it.id != lessonId }?.flatMap { it.letters }.orEmpty()

    /** Найти уровень алфавита и его номер (с 1) по id урока. */
    fun findLevel(course: Course, lessonId: String): Pair<LessonRef, Int>? =
        course.modules.firstNotNullOfOrNull { module ->
            val letterLevels = module.lessons.filter { it.letters.isNotEmpty() }
            letterLevels.indexOfFirst { it.id == lessonId }.takeIf { it >= 0 }?.let { letterLevels[it] to it + 1 }
        }

    /** id старых уроков отдельных букв этого уровня (кроме id самого уровня). */
    fun legacyIds(level: LessonRef): Set<String> =
        level.letters.map { it.legacyLessonId }.filter { it.isNotEmpty() && it != level.id }.toSet()
}

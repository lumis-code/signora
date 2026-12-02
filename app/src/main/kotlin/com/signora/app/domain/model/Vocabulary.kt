package com.signora.app.domain.model

/**
 * Словарь главы из слов (json-файлы в content/vocabulary, зона Акботы).
 *
 * Четыре состояния слова НИКОГДА не смешиваются:
 * 1. слово есть в словаре → доступно для текстовых упражнений (смысл слова);
 * 2. [Gesture.validated] → жест РЖЯ проверен носителем;
 * 3. [Media.video] → есть видео жеста;
 * 4. [Recognition.classId] + распознаватель знает класс → жест можно проверять камерой.
 * Сейчас у всех слов есть только (1): жесты не проверены, видео и распознавания нет.
 */
data class VocabularyChapter(
    val id: String,
    val language: String,
    val title: String,
    val version: Int,
    val words: List<VocabularyWord>,
    val levels: List<VocabularyLevel>,
) {
    private val byId = words.associateBy { it.id }
    fun word(id: String): VocabularyWord? = byId[id]

    /** Номер уровня (с 1) по id урока. */
    fun levelNumber(levelId: String): Int? = levels.indexOfFirst { it.id == levelId }.takeIf { it >= 0 }?.plus(1)

    /** Слова, введённые на уровнях до [levelIndex] (не включая его). */
    fun introducedBefore(levelIndex: Int): List<VocabularyWord> =
        levels.take(levelIndex).flatMap { it.wordIds }.mapNotNull(::word)
}

data class VocabularyLevel(
    val id: String,
    val title: String,
    val wordIds: List<String>,
    /** Уровень-повторение: новых слов нет, смешиваются все слова предыдущих уровней. */
    val review: Boolean = false,
)

/** Статус слова в работе Акботы. Текстовые упражнения доступны при любом статусе. */
enum class ContentStatus {
    /** Черновик: смысл слова записан, жест не проверен. */
    DRAFT,
    /** Ждёт проверки носителем. */
    PENDING_REVIEW,
    /** Жест проверен носителем. */
    VALIDATED,
    /** Жест проверен, видео ещё не записано. */
    MEDIA_PENDING,
    /** Жест проверен, видео есть: можно учить сам жест. */
    READY,
}

data class VocabularyWord(
    /** Стабильный id: прогресс и вопросы ссылаются на него. Не менять после публикации. */
    val id: String,
    /** Слово, как его показываем. */
    val word: String,
    /** Короткий перевод (подпись под словом), например «I». */
    val translation: String? = null,
    /** Группа слов (для смысловых вариантов ответа: местоимение с местоимением). */
    val category: String,
    /** Значение или короткое объяснение по-русски. */
    val meaning: String,
    /** Пример употребления. */
    val example: String? = null,
    /** Учебное объяснение (пишет Акбота). */
    val explanation: String? = null,
    val status: ContentStatus = ContentStatus.DRAFT,
    /** Кто подготовил запись. */
    val author: String? = null,
    /** Откуда материал (словарь, носитель, запись). */
    val source: String? = null,
    val gesture: Gesture = Gesture(),
    val media: Media = Media(),
    val recognition: Recognition = Recognition(),
    /** Дополнительные материалы (ссылки, картинки, заметки) — по желанию автора. */
    val materials: List<Material> = emptyList(),
) {
    /**
     * Жест слова. [signId] — строка в content/signs.csv; [explanation] — как показать жест
     * (пишет автор по записи носителя). Ничего из этого не выдумывается.
     */
    data class Gesture(
        val signId: String? = null,
        val explanation: String? = null,
        val validated: Boolean = false,
        val validatedBy: String? = null,
    )
    /** Видео жеста: [video] — имя файла или ссылка; [poster] — кадр-обложка; [source] — откуда запись. */
    data class Media(val video: String? = null, val poster: String? = null, val source: String? = null)
    /** Класс модели распознавания (для справки; связь — через signs.csv, см. app/docs/first-words.md). */
    data class Recognition(val classId: String? = null)
    data class Material(val type: String, val title: String, val ref: String? = null)

    /** Жест РЖЯ проверен носителем (не путать с «слово есть в словаре»). */
    val gestureValidated: Boolean get() = gesture.validated && gesture.validatedBy != null
    val hasVideo: Boolean get() = !media.video.isNullOrBlank() && media.video != "placeholder"
    /** id жеста для журнала и распознавателя: из signs.csv, а пока его нет — id слова. */
    val gestureId: String get() = gesture.signId ?: id
}

/**
 * Карточка изучения жеста: слово, значение, видео жеста, объяснение жеста, контекст.
 * Пустые поля (видео, объяснение) экран показывает аккуратно пустыми, ничего не подставляя.
 */
data class WordCard(
    val id: String,
    val word: String,
    /** Короткий перевод под словом. */
    val translation: String? = null,
    val meaning: String,
    /** Контекст употребления (пример). */
    val example: String?,
    /** Учебное объяснение слова. */
    val explanation: String?,
    val status: ContentStatus,
    val gestureValidated: Boolean,
    val hasVideo: Boolean,
    /** Видео жеста (null — ещё не загружено). */
    val video: String? = null,
    /** Как показать жест (null — ещё не написано). */
    val gestureExplanation: String? = null,
)

/** Слово уровня внутри урока: [isNew] — вводится на этом уровне. */
data class WordInfo(val id: String, val word: String, val isNew: Boolean)

/** Уровень главы из слов внутри урока. */
data class VocabularyInfo(val number: Int, val words: List<WordInfo>)

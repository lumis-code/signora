// «Золотые» файлы для iOS: настоящий Kotlin-код Android (app/src/main/kotlin, только чтение)
// считает уроки, порядок заданий, прохождения и правила, а iOS-тесты сверяют свои ответы с этим.
// Запуск: ios/tools/make-golden.sh. Android-код здесь не меняется.
package golden

import com.signora.app.data.content.ContentParser
import com.signora.app.data.content.VocabularyParser
import com.signora.app.domain.achievements.AchievementCatalog
import com.signora.app.domain.achievements.AchievementRules
import com.signora.app.domain.achievements.RunRecord
import com.signora.app.domain.check.CheckResult
import com.signora.app.domain.economy.PurchaseRules
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.economy.Slot
import com.signora.app.domain.economy.StreakFreezeRules
import com.signora.app.domain.economy.Wallet
import com.signora.app.domain.model.*
import com.signora.app.domain.placement.PlacementTest
import com.signora.app.domain.plan.ChapterGate
import com.signora.app.domain.plan.PlanGenerator
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.LearningGoal
import com.signora.app.domain.profile.PlacementResult
import com.signora.app.domain.profile.SelfLevel
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.progress.ProgressMath
import com.signora.app.domain.session.*
import com.signora.app.recognition.RecognitionCoverage
import kotlinx.serialization.json.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

lateinit var repo: File

fun main(args: Array<String>) {
    repo = File(args[0])
    val out = File(args[1]).apply { mkdirs() }
    fun write(name: String, e: JsonElement) = File(out, name).writeText(e.toString())

    write("random.json", random())
    val course = ContentParser.parseCourse(File(repo, "app/src/main/assets/mock/course-rsl.json").readText())
    val real = File(repo, "content/lessons").listFiles()!!.filter { it.name.endsWith(".json") }.sortedBy { it.name }
        .map { ContentParser.parseLesson(it.readText()) }
    val vocab = File(repo, "content/vocabulary").listFiles()!!.filter { it.name.endsWith(".json") }.sortedBy { it.name }
        .map { VocabularyParser.parse(it.readText()) }
    val coverage = RecognitionCoverage.compute(
        File(repo, "content/signs.csv").readText(),
        File(repo, "recognition/src/main/assets/models/alphabet_v2.labels.json").readText(),
    )
    val materials = LetterMaterials.index(real)
    fun lesson(id: String, recognizable: Set<String>): Lesson? {
        LevelLessonBuilder.findLevel(course, id)?.let { (ref, n) ->
            return LevelLessonBuilder.build(ref, n, course.language, materials, recognizable, LevelLessonBuilder.previousLetters(course, id))
        }
        vocab.firstOrNull { v -> v.levels.any { it.id == id } }?.let { return VocabularyLessonBuilder.build(it, id, recognizable) }
        return null
    }
    val ids = course.modules.flatMap { it.lessons }.map { it.id } + vocab.flatMap { v -> v.levels.map { it.id } }
    val seeds = listOf(0L, 7L, 42L, -3L, 1234567L)
    val sets = mapOf("none" to emptySet<String>(), "model" to coverage.keys)
    write("lessons.json", buildJsonObject {
        put("coverage", JsonObject(coverage.toSortedMap().mapValues { JsonPrimitive(it.value) }))
        put("materialSignIds", JsonArray(materials.keys.sorted().map(::JsonPrimitive)))
        for ((name, rec) in sets) putJsonObject(name) {
            for (id in ids.distinct()) {
                val l = lesson(id, rec) ?: continue
                putJsonObject(id) {
                    put("built", enc(l))
                    putJsonObject("prepared") { for (s in seeds) put(s.toString(), enc(AttemptOrder.prepare(l, s))) }
                }
            }
        }
    })
    write("sessions.json", buildJsonObject {
        for (id in ids.distinct()) {
            val l = lesson(id, coverage.keys) ?: continue
            putJsonObject(id) {
                for (s in listOf(0L, 42L, 99L)) for (p in listOf("correct", "every3", "wrong")) put("$s/$p", session(l, s, p))
            }
        }
        // Повтор ошибок: урок из ошибок первого уровня.
        val base = lesson("alphabet-01", coverage.keys)!!
        val first = LessonSession(base, 5L, clock = counter())
        playOut(first, "every3")
        first.result().mistakesLesson(base)?.let { put("alphabet-01~review", buildJsonObject { put("5/correct", session(it, 6L, "correct")) }) }
    })
    write("rules.json", rules(course, real, vocab, coverage.keys, ::lesson))
}

fun counter(): () -> Long { var t = 1_700_000_000_000L; return { t += 1500; t } }

// ---------- кодирование в JSON ----------

fun s(v: String?) = if (v == null) JsonNull else JsonPrimitive(v)
fun arr(v: List<String>) = JsonArray(v.map(::JsonPrimitive))
fun pct(f: Float?) = if (f == null) JsonNull else JsonPrimitive(Math.round(f * 100))

fun enc(e: Exercise): JsonObject = buildJsonObject {
    put("type", e.type)
    put("signIds", arr(e.signIds)); put("itemIds", arr(e.itemIds)); put("graded", e.graded); put("explanation", s(e.explanation))
    when (e) {
        is Exercise.WatchLearn -> { put("signId", e.signId); put("video", e.video); put("meaning", e.meaning) }
        is Exercise.Recognize -> { put("signId", e.signId); put("video", e.video); put("options", arr(e.options)); put("answer", e.answer); put("itemId", s(e.itemId)) }
        is Exercise.ChooseSign -> { put("prompt", e.prompt); put("options", JsonArray(e.options.map { buildJsonObject { put("signId", it.signId); put("video", it.video) } })); put("answerSignId", e.answerSignId); put("itemId", s(e.itemId)) }
        is Exercise.MatchPairs -> { put("pairs", JsonArray(e.pairs.map { buildJsonObject { put("itemId", it.itemId); put("signId", it.signId); put("word", it.word); put("video", it.video) } })); put("words", arr(e.words)) }
        is Exercise.TrueFalse -> { put("itemId", e.itemId); put("signId", e.signId); put("video", e.video); put("answer", e.answer); put("shown", e.shown); put("alternatives", arr(e.alternatives)) }
        is Exercise.QuickRound -> put("items", JsonArray(e.items.map { buildJsonObject { put("itemId", it.itemId); put("signId", it.signId); put("video", it.video); put("options", arr(it.options)); put("answer", it.answer) } }))
        is Exercise.Recall -> { put("signId", e.signId); put("video", e.video); put("prompt", e.prompt) }
        is Exercise.Practice -> { put("signId", e.signId); put("video", e.video); put("hint", s(e.hint)); put("target", s(e.target)); put("selfPractice", e.selfPractice); put("word", e.word); put("itemId", s(e.itemId)) }
        is Exercise.Conversation -> { put("title", e.title); put("turns", e.turns.size) }
        is Exercise.LetterIntro -> put("cards", JsonArray(e.cards.map { buildJsonObject { put("char", it.char); put("signId", it.signId); put("available", it.available); put("video", s(it.video)); put("explanation", s(it.explanation)) } }))
        is Exercise.WordIntro -> { val c = e.card; put("card", buildJsonObject { put("id", c.id); put("word", c.word); put("translation", s(c.translation)); put("meaning", c.meaning); put("example", s(c.example)); put("explanation", s(c.explanation)); put("status", c.status.name); put("gestureValidated", c.gestureValidated); put("hasVideo", c.hasVideo); put("video", s(c.video)); put("gestureExplanation", s(c.gestureExplanation)) }) }
        is Exercise.MaterialPending -> { put("char", e.char); put("signId", e.signId) }
    }
}

fun enc(l: Lesson): JsonObject = buildJsonObject {
    put("id", l.id); put("title", l.title); put("language", l.language); put("mock", l.mock)
    put("stages", arr(l.stages.map { it.name }))
    put("exercises", JsonArray(l.exercises.map(::enc)))
    l.level?.let { lv -> put("level", buildJsonObject { put("number", lv.number); put("letters", JsonArray(lv.letters.map { buildJsonObject { put("char", it.char); put("signId", it.signId); put("hasMaterial", it.hasMaterial); put("recognizable", it.recognizable); put("hasVideo", it.hasVideo) } })) }) }
    l.vocabulary?.let { v -> put("vocabulary", buildJsonObject { put("number", v.number); put("words", JsonArray(v.words.map { buildJsonObject { put("id", it.id); put("word", it.word); put("isNew", it.isNew) } })) }) }
}

fun enc(g: Grade): JsonObject = buildJsonObject {
    put("correct", g.correct); put("skipped", g.skipped); put("score", pct(g.score)); put("correctAnswer", s(g.correctAnswer))
    put("unchecked", g.unchecked); put("fixedMistakes", g.fixedMistakes); put("hints", arr(g.hints)); put("aiChecked", g.aiChecked)
    put("wrongItemIds", g.wrongItemIds?.let(::arr) ?: JsonNull)
}

// ---------- прохождение урока по правилам ----------

fun answerFor(e: Exercise, wrong: Boolean, step: Int): Answer = when (e) {
    is Exercise.WatchLearn, is Exercise.LetterIntro, is Exercise.WordIntro, is Exercise.MaterialPending -> Answer.Acknowledge
    is Exercise.Recognize -> Answer.Option(if (wrong) e.options.firstOrNull { it != e.answer } ?: "?" else e.answer)
    is Exercise.ChooseSign -> Answer.Sign(if (wrong) e.options.firstOrNull { it.signId != e.answerSignId }?.signId ?: "?" else e.answerSignId)
    is Exercise.Recall -> Answer.SelfReport(!wrong)
    is Exercise.Practice -> when {
        e.selfPractice && step % 4 == 3 -> Answer.Practiced
        step % 5 == 4 -> Answer.Skip
        else -> Answer.Camera(CheckResult(!wrong, if (wrong) 0.25f else 0.75f, hints = if (wrong) listOf("Подсказка") else emptyList()))
    }
    is Exercise.MatchPairs -> Answer.Items(if (wrong) listOf(e.pairs.first().itemId) else emptyList())
    is Exercise.QuickRound -> Answer.Items(if (wrong) listOf(e.items.last().itemId) else emptyList())
    is Exercise.TrueFalse -> Answer.YesNo(if (wrong) !e.isMatch else e.isMatch)
    is Exercise.Conversation -> Answer.Dialog(if (wrong) 1 else 0)
}

fun isWrong(policy: String, step: Int) = when (policy) { "every3" -> step % 3 == 1; "wrong" -> true; else -> false }

fun playOut(s: LessonSession, policy: String, steps: MutableList<JsonElement>? = null) {
    var step = 0
    while (!s.isFinished && step < 1000) {
        val ex = s.current!!
        val stage = s.currentStage
        val attempt = s.currentAttempt
        val retry = s.isRetryRound
        val g = s.answer(answerFor(ex, isWrong(policy, step), step))
        val canRetry = s.canRetryNow
        steps?.add(buildJsonObject {
            put("ex", enc(ex)); put("stage", s(stage?.name)); put("attempt", attempt); put("retry", retry)
            put("grade", enc(g)); put("xp", s.earnedXp); put("done", s.done); put("canRetry", canRetry)
        })
        if (canRetry && step % 2 == 0) s.retryNow() else s.next()
        step++
    }
}

fun session(l: Lesson, seed: Long, policy: String): JsonObject {
    val attempts = mutableListOf<com.signora.app.domain.progress.Attempt>()
    val s = LessonSession(l, seed, clock = counter(), onAttempt = { attempts += it })
    val steps = mutableListOf<JsonElement>()
    playOut(s, policy, steps)
    val r = s.result()
    return buildJsonObject {
        put("steps", JsonArray(steps))
        put("attempts", JsonArray(attempts.map { a -> buildJsonObject { put("t", a.timestampMs); put("lessonId", a.lessonId); put("type", a.exerciseType); put("signId", s(a.signId)); put("correct", a.correct); put("score", pct(a.score)); put("n", a.attemptNumber) } }))
        put("result", buildJsonObject {
            put("lessonId", r.lessonId); put("xp", r.xp); put("correctFirstTry", r.correctFirstTry); put("graded", r.graded)
            put("mistakes", JsonArray(r.mistakes.map(::enc))); put("newSignIds", arr(r.newSignIds))
            put("startedAtMs", r.startedAtMs); put("finishedAtMs", r.finishedAtMs); put("mistakesCorrected", r.mistakesCorrected)
            put("unresolved", JsonArray(r.unresolved.map(::enc))); put("solved", r.solved)
            put("practised", arr(r.practisedSignIds.sorted())); put("aiVerified", arr(r.aiVerifiedSignIds.sorted()))
            put("letters", JsonArray(r.letters.map { buildJsonObject { put("char", it.char); put("signId", it.signId); put("available", it.available); put("questions", it.questions); put("correctFirstTry", it.correctFirstTry); put("solved", it.solved); put("practised", it.practised); put("aiVerified", it.aiVerified); put("aiAttempted", it.aiAttempted) } }))
            put("words", JsonArray(r.words.map { buildJsonObject { put("id", it.id); put("word", it.word); put("isNew", it.isNew); put("questions", it.questions); put("correctFirstTry", it.correctFirstTry); put("needsPractice", it.needsPractice) } }))
        })
    }
}

// ---------- генератор ----------

fun random(): JsonObject = buildJsonObject {
    for (seed in listOf(0L, 1L, -1L, 42L, 0x5EEDL, 123456789012345L, Long.MIN_VALUE, Long.MAX_VALUE)) {
        val r = Random(seed)
        putJsonObject(seed.toString()) {
            put("ints", JsonArray((0 until 10).map { JsonPrimitive(r.nextInt()) }))
            put("bounded", JsonArray(listOf(1, 2, 3, 5, 7, 8, 10, 33, 100, 1000, 1 shl 20, Int.MAX_VALUE).flatMap { n -> (0 until 3).map { JsonPrimitive(r.nextInt(n)) } }))
            put("shuffled", JsonArray((0 until 12).toList().shuffled(r).map(::JsonPrimitive)))
        }
    }
}

// ---------- правила ----------

val zones = listOf("UTC", "Asia/Oral", "America/New_York")
fun day(s: String) = LocalDate.parse(s)

fun rules(course: Course, real: List<Lesson>, vocab: List<VocabularyChapter>, coverage: Set<String>, lesson: (String, Set<String>) -> Lesson?): JsonObject = buildJsonObject {
    // Серия и минуты.
    val base = 1_764_720_000_000L // 2025-12-03T00:00Z
    val h = 3_600_000L
    val runSets = listOf(
        listOf(base + 10 * h, base - 14 * h, base - 38 * h, base - 62 * h),
        listOf(base + 23 * h, base + 22 * h, base - 2 * h, base - 3 * 24 * h),
        listOf(base - 5 * 24 * h, base - 6 * 24 * h),
        emptyList(),
        listOf(base + 1 * h, base - 20 * h, base - 44 * h, base - 92 * h, base - 116 * h),
    )
    val frozenSets = listOf(emptyList(), listOf("2025-12-01"), listOf("2025-11-30", "2025-11-29"))
    putJsonArray("streak") {
        for (z in zones) for ((i, runs) in runSets.withIndex()) for (today in listOf("2025-12-03", "2025-12-04", "2025-12-05")) for (fz in frozenSets) {
            val zone = ZoneId.of(z)
            val lrs = runs.mapIndexed { k, t -> LessonRun("l$k", "rsl", t - (k + 1) * 61_000L, t, 10, 1, 1) }
            add(buildJsonObject {
                put("zone", z); put("runs", i); put("today", today); put("frozen", arr(fz))
                put("streak", ProgressMath.streakDays(runs, day(today), zone, fz.map(::day).toSet()))
                put("minutes", ProgressMath.todayMinutes(lrs, day(today), zone))
                put("days", arr(runs.map { ProgressMath.day(it, zone).toString() }))
                put("longest", AchievementRules.longestStreak(runs.map { ProgressMath.day(it, zone) }.toSet(), fz.map(::day).toSet()))
            })
        }
    }
    put("runSets", JsonArray(runSets.map { r -> JsonArray(r.map(::JsonPrimitive)) }))
    // Заморозки.
    putJsonArray("freeze") {
        val actives = listOf(listOf("2025-12-01"), listOf("2025-11-28", "2025-12-02"), listOf("2025-11-25"), emptyList())
        val buys = listOf(emptyList(), listOf("2025-11-20"), listOf("2025-11-20", "2025-12-02"), listOf("2025-12-03"))
        for (a in actives) for (f in listOf(emptyList(), listOf("2025-11-30"))) for (b in buys) {
            add(buildJsonObject {
                put("active", arr(a)); put("frozen", arr(f)); put("bought", arr(b)); put("today", "2025-12-03")
                put("plan", arr(StreakFreezeRules.daysToFreeze(a.map(::day).toSet(), f.map(::day).toSet(), b.map(::day), day("2025-12-03")).map { it.toString() }))
            })
        }
    }
    // Магазин.
    putJsonArray("purchase") {
        val wallets = listOf(Wallet(), Wallet(earnedXp = 250), Wallet(earnedXp = 1000, spentXp = 600, freezes = 2), Wallet(earnedXp = 900, owned = setOf("frame_coral", "theme_cocoa")))
        for ((wi, w) in wallets.withIndex()) for (item in Shop.items) {
            add(buildJsonObject { put("wallet", wi); put("item", item.id); put("check", PurchaseRules.check(item, w).toString()) })
        }
    }
    // Повтор урока и XP.
    putJsonArray("replay") {
        val pasts = listOf(emptyList(), listOf(ReplayXp.PastRun("alphabet-01", 1, 40)), listOf(ReplayXp.PastRun("letter-a", 1, 30)), listOf(ReplayXp.PastRun("alphabet-01~review", 1, 0)))
        for ((pi, p) in pasts.withIndex()) for (id in listOf("alphabet-01", "alphabet-01~review", "words-01")) for (xp in listOf(0, 25, 60)) {
            val a = ReplayXp.award(id, xp, p, setOf("letter-a"))
            add(buildJsonObject { put("past", pi); put("id", id); put("xp", xp); put("award", a.xp); put("kind", a.kind.name) })
        }
    }
    // Достижения.
    putJsonArray("achievements") {
        val runs = listOf(
            RunRecord("alphabet-01", "rsl", base, base + 5 * 60_000, 60, 5, 5),
            RunRecord("alphabet-01~review", "rsl", base + h, base + h + 30_000, 0, 1, 1),
            RunRecord("letter-b", "rsl", base - 24 * h, base - 24 * h + 11 * 60_000, 30, 2, 3),
            RunRecord("words-01", "rsl", base - 48 * h, base - 48 * h + 2 * 60_000, 120, 6, 8),
            RunRecord("words-06", "rsl", base - 72 * h, base - 72 * h + 60_000, 80, 4, 4),
            RunRecord("asl-1", "asl", base, base + 60_000, 500, 1, 1),
        )
        val realIds = setOf("alphabet-01", "alphabet-level-02", "words-01", "words-06")
        val verified = mapOf("alphabet-01" to setOf("А", "Б"), "letter-b" to setOf("Б"))
        for (z in zones) for (n in 0..runs.size) for (goal in listOf(5, 10)) {
            val st = AchievementRules.stats(runs.take(n), setOf(day("2025-11-30")), realIds, verified, 33, goal, ZoneId.of(z),
                mapOf("letter-b" to "alphabet-01"), setOf("В"))
            add(buildJsonObject {
                put("zone", z); put("n", n); put("goal", goal)
                put("stats", buildJsonObject { put("lessonsCompleted", st.lessonsCompleted); put("lettersLearned", st.lettersLearned); put("alphabetTotal", st.alphabetTotal); put("dailyGoalDays", st.dailyGoalDays); put("bestStreak", st.bestStreak); put("perfectLessons", st.perfectLessons); put("reviewDays", st.reviewDays); put("lessonXp", st.lessonXp); put("wordsChapterDone", st.wordsChapterDone) })
                put("unlocked", arr(AchievementRules.newlyUnlocked(st, setOf("first_steps")).map { it.id }))
                put("progress", JsonArray(AchievementCatalog.all.map { JsonPrimitive(AchievementRules.progress(it, st)) }))
            })
        }
    }
    // Главы и план.
    val available = course.modules.flatMap { it.lessons }.map { it.id }.filter { lesson(it, coverage) != null }.toSet()
    put("available", arr(available.sorted()))
    val completions = listOf(emptySet(), setOf("alphabet-01"), setOf("alphabet-01", "words-01"), setOf("alphabet-01", "alphabet-level-02", "words-01"),
            setOf("alphabet-01", "words-01", "words-02", "words-03"), setOf("letter-a", "letter-b", "letter-v"))
    put("completions", JsonArray(completions.map { arr(it.toList()) }))
    putJsonArray("plan") {
        val profiles = listOf(UserProfile(), UserProfile(goal = LearningGoal.WORK, dailyGoal = DailyGoal.INTENSE),
            UserProfile(placement = PlacementResult("alphabet", "alphabet-level-03", 2, 4, 0)), UserProfile(placement = PlacementResult("first-words", null, 0, 1, 0), goal = LearningGoal.COMMUNICATION))
        for ((ci, c) in completions.withIndex()) for ((pi, p) in profiles.withIndex()) {
            val plan = PlanGenerator.build(p, course, available, c)
            add(buildJsonObject {
                put("completed", ci); put("profile", pi)
                put("next", s(plan.nextLessonId)); put("start", plan.startModule.id); put("perDay", plan.lessonsPerDay)
                put("focus", arr(plan.focusModules.map { it.id }))
                put("locked", arr(ChapterGate.locked(course, c).sorted())); put("justUnlocked", ChapterGate.justUnlocked(c))
            })
        }
    }
    // Тест уровня.
    putJsonArray("placement") {
        val lessons = available.sorted().mapNotNull { lesson(it, coverage) } + real
        for (answers in listOf("cc", "cw", "ww", "cwcww", "cccccccc", "wcw")) {
            val t = PlacementTest(course, lessons)
            for (ch in answers) { val it = t.current ?: break; t.answer(if (ch == 'c') it.exercise.answer else "?") }
            val r = t.result(5)
            add(buildJsonObject { put("answers", answers); put("items", arr(t.items.map { it.lessonId })); put("module", r.startModuleId); put("lesson", s(r.startLessonId)); put("correct", r.correct); put("total", r.total) })
        }
    }
    // Онбординг нового ученика (как OnboardingViewModel): тест уровня из уроков курса до конца
    // (ответы по кругу из шаблона: c — верно, w — неверно), потом план без пройденных уроков.
    // Доступные уроки — как AssetContentRepository.availableLessonIds (файлы уроков, уровни
    // с материалом или распознаванием, уровни глав из слов).
    fun names(dir: String) = File(repo, dir).list().orEmpty().filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }
    val signs = LetterMaterials.index(real).keys + coverage
    val onboardingAvailable = (names("content/lessons") + names("app/src/main/assets/mock/lessons")).toSet() +
        course.modules.flatMap { it.lessons }.filter { l -> l.letters.isNotEmpty() && l.letters.any { it.signId in signs } }.map { it.id } +
        vocab.flatMap { v -> v.levels.map { it.id } }
    put("onboardingAvailable", arr(onboardingAvailable.sorted()))
    putJsonArray("onboarding") {
        val courseLessons = course.modules.flatMap { it.lessons }.mapNotNull { lesson(it.id, coverage) }
        var n = 0
        for (answers in listOf(null, "c", "w", "cw", "ccw", "wcc", "cccww")) for (goal in listOf<LearningGoal?>(null) + LearningGoal.entries) {
            val daily = DailyGoal.entries[n++ % DailyGoal.entries.size]
            var placement: PlacementResult? = null
            var items = emptyList<String>()
            if (answers != null) {
                val t = PlacementTest(course, courseLessons)
                items = t.items.map { it.lessonId }
                var k = 0
                while (!t.isFinished) { val it = t.current!!; t.answer(if (answers[k++ % answers.length] == 'c') it.exercise.answer else "?") }
                placement = t.result(42)
            }
            val profile = UserProfile(goal = goal, selfLevel = if (answers == null) SelfLevel.NEW else SelfLevel.BASICS, dailyGoal = daily, placement = placement)
            val plan = PlanGenerator.build(profile, course, onboardingAvailable, emptySet())
            add(buildJsonObject {
                put("answers", s(answers)); put("goal", s(goal?.name)); put("daily", daily.name); put("items", arr(items))
                put("placement", if (placement == null) JsonNull else buildJsonObject {
                    put("module", placement.startModuleId); put("lesson", s(placement.startLessonId)); put("correct", placement.correct); put("total", placement.total)
                })
                put("next", s(plan.nextLessonId)); put("start", plan.startModule.id); put("perDay", plan.lessonsPerDay)
                put("focus", arr(plan.focusModules.map { it.id }))
            })
        }
    }
}

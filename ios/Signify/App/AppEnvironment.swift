import Foundation
import Combine
import RecognitionAPI
import SignifyCore
import SignifyData

/// Все зависимости приложения в одном месте (как AppContainer на Android).
final class AppEnvironment: ObservableObject {
    let content: ContentLibrary
    let store: JournalStore
    let profileStore: ProfileStore
    let attemptLog: AttemptLog
    let economy: EconomyRepository
    let achievements: AchievementRepository
    let recognizer: SignRecognizer
    /// Камера урока → распознаватель (один на приложение, как на Android один на урок).
    let signCheck: SignCheck
    /// false, пока нет настоящего распознавателя: камера в уроке = тренировка без проверки ИИ.
    let aiCheckEnabled: Bool
    let strings: L10n
    /// Ежедневное напоминание (порт Reminders.kt): локальные уведомления, время из `profile.reminder`.
    let reminders: Reminders

    @Published var themeMode: ThemeMode { didSet { profileStore.themeMode = themeMode } }
    @Published var locale: AppLocale {
        didSet {
            profileStore.appLocale = locale
            strings.locale = locale
            // Тексты уже поставленных напоминаний — на новом языке.
            rescheduleReminders()
        }
    }
    @Published var profile: UserProfile { didSet { profileStore.profile = profile; changed() } }
    /// Растёт после каждой записи в журнал: экраны, которые читают данные через методы ниже, перерисовываются.
    @Published private(set) var revision = 0
    /// Экран, который открыть при запуске (для скриншотов в CI: -route shop).
    var initialRoute: String?
    /// Режим просмотра: где остановить урок, который откроется первым (-route exercise:…, feedback:…, result).
    var previewLessonStop: LessonPreviewStop?
    /// Режим просмотра: камера урока — подделка с этой подсказкой (-route camerahint:…, Н6).
    var previewCameraAdvice: SignCheck.Advice?
    /// Урок, открытый поверх вкладок.
    @Published var openLesson: LessonLaunch? {
        // Урок закрыт: если он пройден сегодня, сегодняшнее напоминание снимается; модели распознавания
        // больше не нужны — освобождаем память (проверку закрытого урока сначала останавливаем).
        didSet {
            if openLesson == nil, oldValue != nil {
                rescheduleReminders()
                signCheck.stop()
                signCheck.releaseModels()
            }
        }
    }
    /// Разрешение на уведомления: при отказе экраны показывают подсказку, как включить в настройках iPhone;
    /// время выбрано, а разрешение не спрашивали — кнопку «Включить». nil — система ещё не ответила (сразу после запуска).
    @Published private(set) var reminderPermission: ReminderPermission?
    /// Первый запуск: вместо вкладок онбординг. После «Начать учиться» — false навсегда (флаг в профиле).
    @Published private(set) var showsOnboarding: Bool
    /// Онбординг живёт здесь, а не в экране: смена языка интерфейса пересоздаёт экраны (`.id(locale)`),
    /// а ответы ученика и шаг должны остаться.
    private(set) lazy var onboarding = OnboardingModel(flow: OnboardingFlow(content: content, profile: profile, clock: onboardingClock))
    /// Часы онбординга (защита от двойного нажатия). В режиме просмотра идут на секунду за вызов.
    var onboardingClock: () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }

    private let clock: AppClock
    private let journal: VersionedJournalStore
    /// Данные экранов считаются из журнала один раз на изменение (журнал, профиль, день, язык), а не при каждой перерисовке.
    private let summaryMemo = Memo<DataKey, ProgressSummary>()
    private let overviewMemo = Memo<DataKey, LearningOverview?>()
    private let walletMemo = Memo<DataKey, Wallet>()
    private let achievementsMemo = Memo<DataKey, AchievementsState>()
    private let digestMemo = Memo<DataKey, AchievementsDigest>()
    private let unnoticedAchievementsMemo = Memo<DataKey, [AchievementDef]>()
    private let unnoticedFreezesMemo = Memo<DataKey, [LocalDate]>()
    /// Последняя задача напоминаний. Новая отменяет её и ждёт конца: шаги разных вызовов не перемешиваются
    /// (включили и сразу выключили — старая задача не допишет уведомления после очистки).
    private var reminderTask: Task<Void, Never>?
    /// Собранные уроки для экрана уровня (контент в бандле не меняется, поэтому кеш без ключа версии).
    private var lessonInfoCache = [String: Lesson?]()

    init(content: ContentLibrary, store: JournalStore, profileStore: ProfileStore, recognizer: SignRecognizer, clock: AppClock = .system,
         reminderNotifier: ReminderNotifier = MemoryReminderNotifier()) {
        self.content = content
        // Все записи идут через счётчик версий: по нему кеш данных экранов узнаёт об изменениях.
        let journal = VersionedJournalStore(store)
        self.journal = journal
        self.store = journal
        self.profileStore = profileStore
        self.recognizer = recognizer
        self.clock = clock
        signCheck = SignCheck(recognizer, release: RecognizerProvider.release)
        aiCheckEnabled = RecognizerProvider.aiCheckEnabled(recognizer)
        attemptLog = AttemptLog(store: journal, clock: clock)
        economy = EconomyRepository(store: journal, clock: clock)
        achievements = AchievementRepository(store: journal, content: content, dailyGoalMinutes: { profileStore.profile.dailyGoal.minutes }, clock: clock)
        reminders = Reminders(notifier: reminderNotifier, store: journal, clock: clock)
        themeMode = profileStore.themeMode
        // Кто учился до появления онбординга на iOS, сразу попадает на главную (флаг ставится в профиль).
        showsOnboarding = profileStore.needsOnboarding(hasLearningHistory: !store.runs().isEmpty)
        profile = profileStore.profile
        // Первый запуск: язык телефона, если поддерживаем; у тех, кто уже учился, — русский (как на Android).
        let resolved = profileStore.appLocale ?? AppLocale.resolveFirstRun(systemTags: Locale.preferredLanguages,
                                                                           existingUser: !store.runs().isEmpty)
        locale = resolved
        strings = L10n(locale: resolved)
        if profileStore.appLocale == nil { profileStore.appLocale = resolved }
    }

    /// Настоящее приложение: контент из бандла, журналы на телефоне, настройки в UserDefaults.
    static func live() -> AppEnvironment {
        let resources = Bundle.main.resourceURL ?? URL(fileURLWithPath: ".")
        let recognizer = RecognizerProvider.create()
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        return AppEnvironment(content: content, store: StorageProvider.journalStore(), profileStore: ProfileStore(kv: UserDefaults.standard),
                              recognizer: recognizer, reminderNotifier: SystemReminderNotifier())
    }

    /// Сообщить экранам, что данные изменились.
    func changed() { revision &+= 1 }

    func settleStreak() {
        _ = economy.settleStreak()
        changed()
    }

    // MARK: данные для экранов (читают revision, поэтому обновляются сами; считаются один раз на изменение)

    /// Ключ кеша: запись в журнал, изменение профиля (revision), смена дня (серия, минуты за сегодня) и языка интерфейса.
    struct DataKey: Equatable { let journal: Int; let revision: Int; let day: LocalDate; let locale: AppLocale }
    private var dataKey: DataKey { DataKey(journal: journal.version, revision: revision, day: clock.today, locale: locale) }

    func summary() -> ProgressSummary {
        summaryMemo.value(for: dataKey) { _ in attemptLog.summary(language: profile.signLanguageId, frozenDays: economy.frozenDays()) }
    }

    /// Главная, карта, прогресс (HomeViewModel на Android).
    func overview() -> LearningOverview? {
        overviewMemo.value(for: dataKey) { _ in content.overview(profile: profile, summary: summary()) }
    }

    func wallet() -> Wallet { walletMemo.value(for: dataKey) { _ in economy.wallet() } }
    func achievementsState() -> AchievementsState { achievementsMemo.value(for: dataKey) { _ in achievements.state() } }
    /// Достижения по разделам и последние полученные (экраны «Достижения» и «Прогресс»).
    func achievementsDigest() -> AchievementsDigest { digestMemo.value(for: dataKey) { _ in AchievementsDigest(achievementsState()) } }
    func unnoticedAchievements() -> [AchievementDef] { unnoticedAchievementsMemo.value(for: dataKey) { _ in achievements.unnoticed() } }
    func unnoticedFreezes() -> [LocalDate] { unnoticedFreezesMemo.value(for: dataKey) { _ in economy.unnoticedFreezes() } }

    /// Урок для экрана уровня (число заданий, демо). Уровень алфавита собирается из материала —
    /// это делается один раз на id, а не при каждой перерисовке. Сам урок для прохождения строит LessonFlow.
    func lessonInfo(_ id: String) -> Lesson? {
        if let cached = lessonInfoCache[id] { return cached }
        let lesson = content.lesson(id: id)
        lessonInfoCache[id] = .some(lesson)
        return lesson
    }

    func markAchievementsNoticed(_ ids: [String]) { achievements.markNoticed(ids); changed() }
    func markFreezesNoticed() { economy.markFreezesNoticed(); changed() }

    /// «Начать учиться» на плане: профиль с ответами онбординга сохраняется, дальше — главная.
    /// Напоминание ставится на время из онбординга (как OnboardingViewModel на Android).
    func finishOnboarding() {
        profile = onboarding.flow.finishedProfile()
        showsOnboarding = false
        rescheduleReminders()
    }

    // MARK: напоминания

    /// Ученик выбрал время напоминания (nil — «Без напоминаний»). Разрешение на уведомления спрашивается
    /// здесь, а не при первом запуске. Время сохраняется и при отказе: включит в настройках iPhone — заработает.
    func setReminder(_ time: ReminderTime?) {
        profile.reminder = time
        enqueueReminders { env in
            if time != nil { env.reminderPermission = await env.reminders.enable() }
            await env.applyReminders()
        }
    }

    /// Шаг онбординга «Напоминание»: выбрали время — спросить разрешение. Поставится в конце онбординга.
    func askReminderPermission() {
        enqueueReminders { env in env.reminderPermission = await env.reminders.enable() }
    }

    /// Перепланировать: после урока, при открытии приложения и уходе из него, при смене языка.
    /// Онбординг ещё идёт — ничего не ставим (время в профиле появится в конце).
    func rescheduleReminders() {
        enqueueReminders { env in await env.applyReminders() }
    }

    /// Дождаться, пока поставленные задачи напоминаний закончат (для тестов).
    @MainActor func remindersSettled() async {
        while let task = reminderTask {
            await task.value
            if task == reminderTask { return }
        }
    }

    /// Очередь напоминаний: предыдущая задача отменяется (её шаги после отмены пропускаются), новая начинается
    /// только после её конца. Разрешение, которое уже ответила система, записывается и в отменённой задаче.
    private func enqueueReminders(_ work: @escaping @MainActor (AppEnvironment) async -> Void) {
        let previous = reminderTask
        previous?.cancel()
        reminderTask = Task { @MainActor [weak self] in
            if let previous { await previous.value }
            guard let self, !Task.isCancelled else { return }
            await work(self)
        }
    }

    @MainActor private func applyReminders() async {
        guard !Task.isCancelled else { return }
        let time = showsOnboarding ? nil : profile.reminder
        // Тексты берутся здесь, на главном потоке: L10n не потокобезопасен, а schedule зовёт text уже после await.
        let title = strings("reminder_title")
        let texts = Dictionary(uniqueKeysWithValues: ReminderMessage.allCases.map { ($0, strings($0.rawValue)) })
        reminderPermission = await reminders.schedule(time: time, title: title) { texts[$0] ?? "" }
    }

    func lessonFlow(_ lessonId: String) -> LessonFlow {
        // Часы приложения: время урока в журнале и «урок сегодня» у напоминаний считаются по одним часам.
        LessonFlow(lessonId: lessonId, content: content, log: attemptLog, achievements: achievements, aiConnected: aiCheckEnabled,
                   clock: clock.now)
    }
}

// MARK: режим просмотра для CI (скриншоты экранов без данных ученика)

extension AppEnvironment {
    /// `-uiPreview` — журнал и настройки только в памяти (данные на телефоне не трогаются).
    /// `-theme light|dark`, `-locale ru|en`, `-route home|course|progress|settings|shop|achievements|level|chapter|demo|result`,
    /// `-route lesson:<id>` — начало урока, `-route exercise:<тип>` — первое задание этого типа (`Exercise.type`),
    /// `-route feedback:<тип>` — то же задание с неверным ответом (панель ошибки), `-route result` — итог урока.
    /// `-reduceMotion YES` — «Уменьшить движение» без смены настройки симулятора (Motion.forcedByPreview).
    /// `-route camerahint:<hands|light|distance|not_counted>` — задание с камерой и подсказка поверх неё (без настоящей камеры).
    /// `-route onboarding` — первый запуск с начала онбординга; `-route onboarding:<шаг>` — сразу этот шаг
    /// (`OnboardingStep.rawValue`, `placement_question` — первый вопрос теста уровня, `plan` — план после теста).
    /// `-seedLevels N` — пройти первые N уровней алфавита настоящим движком урока (как ученик), чтобы на экранах был прогресс.
    static func fromLaunchArguments() -> AppEnvironment {
        let defaults = UserDefaults.standard
        guard ProcessInfo.processInfo.arguments.contains("-uiPreview") else { return live() }
        let resources = Bundle.main.resourceURL ?? URL(fileURLWithPath: ".")
        let recognizer = RecognizerProvider.create()
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        let kv = MemoryKeyValueStore()
        let profiles = ProfileStore(kv: kv)
        profiles.themeMode = ThemeMode(rawValue: (defaults.string(forKey: "theme") ?? "system").uppercased()) ?? .system
        profiles.appLocale = AppLocale.byTag(defaults.string(forKey: "locale")) ?? .ru
        let route = defaults.string(forKey: "route")
        // -route onboarding… — первый запуск (онбординг), иначе онбординг уже пройден.
        let onboardingStep = route.flatMap(OnboardingPreview.init(route:))
        if onboardingStep == nil { profiles.edit { $0.onboardingCompleted = true } }
        let store = InMemoryJournalStore()
        // Уведомления в памяти: без системного вопроса и настоящих напоминаний на симуляторе.
        let env = AppEnvironment(content: content, store: store, profileStore: profiles, recognizer: recognizer,
                                 reminderNotifier: MemoryReminderNotifier(permission: .allowed))
        if let onboardingStep {
            var t: Int64 = 1_700_000_000_000
            env.onboardingClock = { t += 1000; return t }
            onboardingStep.apply(to: env.onboarding.flow)
        }
        let levels = defaults.integer(forKey: "seedLevels")
        if levels > 0, let course = content.course(language: "rsl") {
            let ids = course.modules.first { $0.id == ChapterGate.alphabetModule }?.lessons.prefix(levels).map(\.id) ?? []
            for id in ids { LessonFlow.playThrough(env.lessonFlow(id)) }
            env.achievements.markNoticed(env.achievements.unnoticed().map(\.id))
        }
        env.previewCameraAdvice = route.flatMap(CameraHintPreview.init(route:))?.advice
        env.initialRoute = route
        env.changed()
        return env
    }
}

extension AppEnvironment {
    /// Первый урок курса (глава букв, глава слов, демо), где есть задание этого типа. Только для режима просмотра.
    func previewLessonId(exerciseType: String) -> String? {
        guard let course = content.course(language: "rsl") else { return nil }
        let ids = course.modules.flatMap { $0.lessons.map(\.id) } + course.demoLessonIds
        return ids.first { id in content.lesson(id: id)?.exercises.contains { $0.type == exerciseType } == true }
    }
}

/// Где остановить урок в режиме просмотра (скриншоты в CI): на задании нужного типа или на итоге.
/// Задания до него проходятся настоящим движком урока верными ответами, как в `-seedLevels`.
struct LessonPreviewStop: Equatable {
    /// Тип задания (`Exercise.type`); nil — пройти урок до итога.
    var exerciseType: String?
    /// Ответить на это задание неверно, чтобы была видна панель ошибки.
    var wrongAnswer = false

    static let result = LessonPreviewStop(exerciseType: nil)

    func apply(to flow: LessonFlow) {
        var steps = 0
        while case .playing(let p) = flow.state, steps < 1000 {
            steps += 1
            if p.grade == nil, let type = exerciseType, p.exercise.type == type {
                if wrongAnswer { flow.answer(Self.incorrectAnswer(p.exercise)) }
                return
            }
            if p.grade == nil { flow.answer(LessonFlow.correctAnswer(p.exercise)) }
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
    }

    /// Неверный ответ там, где он возможен; иначе верный (панель «Верно»).
    static func incorrectAnswer(_ e: Exercise) -> Answer {
        switch e {
        case .recognize(let x): return .option(x.options.first { $0 != x.answer } ?? x.answer)
        case .chooseSign(let x): return .sign(x.options.first { $0.signId != x.answerSignId }?.signId ?? x.answerSignId)
        case .trueFalse(let x): return .yesNo(!x.isMatch)
        case .recall: return .selfReport(false)
        default: return LessonFlow.correctAnswer(e)
        }
    }
}

/// Значение, которое пересчитывается только при смене ключа (кеш для данных экранов).
final class Memo<Key: Equatable, Value> {
    private var stored: (key: Key, value: Value)?

    func value(for key: Key, _ make: (Key) -> Value) -> Value {
        if let stored, stored.key == key { return stored.value }
        let v = make(key)
        stored = (key, v)
        return v
    }
}

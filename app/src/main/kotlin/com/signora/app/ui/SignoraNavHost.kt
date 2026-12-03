package com.signora.app.ui

import com.signora.app.ui.achievements.AchievementsScreen
import androidx.annotation.StringRes
import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.signora.app.AppContainer
import com.signora.app.data.auth.SessionState
import com.signora.app.domain.profile.UserProfile
import com.signora.app.ui.auth.AuthScreen
import com.signora.app.ui.course.ChapterScreen
import com.signora.app.ui.course.CourseScreen
import com.signora.app.ui.course.LevelScreen
import com.signora.app.ui.home.HomeScreen
import com.signora.app.ui.lesson.LessonScreen
import com.signora.app.ui.onboarding.OnboardingScreen
import com.signora.app.ui.progress.ProgressScreen
import com.signora.app.ui.settings.DemoLessonsScreen
import com.signora.app.ui.settings.SettingsScreen
import com.signora.app.ui.splash.BrandSplash
import com.signora.app.ui.shop.ShopScreen
import com.signora.app.ui.theme.SignifyMotion
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.activity.BackEventCompat
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NamedNavArgument
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Адреса экранов. Учебная структура: курс → глава → уровень → урок. */
object Routes {
    const val ONBOARDING = "onboarding"
    const val AUTH = "auth"
    const val SIGN_IN = "sign-in"
    const val HOME = "home"
    const val COURSE = "course"
    const val CHAPTER = "chapter/{chapterId}"
    const val LEVEL = "level/{levelId}"
    const val PROGRESS = "progress"
    const val SETTINGS = "settings"
    const val DEMO = "demo"
    const val LESSON = "lesson/{lessonId}"
    const val SHOP = "shop"
    const val ACHIEVEMENTS = "achievements"
    fun chapter(id: String) = "chapter/$id"
    fun level(id: String) = "level/$id"
    fun lesson(id: String) = "lesson/$id"
}

private data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabRoutes = setOf(Routes.HOME, Routes.COURSE, Routes.PROGRESS, Routes.SETTINGS)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.tab_home, Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Routes.COURSE, R.string.tab_course, Icons.Outlined.Map, Icons.Filled.Map),
    Tab(Routes.PROGRESS, R.string.tab_progress, Icons.Outlined.Insights, Icons.Filled.Insights),
    Tab(Routes.SETTINGS, R.string.tab_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
fun SignoraNavHost(container: AppContainer) {
    // null = ещё читаем сохранённое состояние с диска: показываем фирменный splash.
    val session: SessionState? by container.auth.session.collectAsStateWithLifecycle(initialValue = null)
    val profile: UserProfile? by container.profile.profile.collectAsStateWithLifecycle(initialValue = null)
    val current = session
    val currentProfile = profile
    if (current == null || currentProfile == null) {
        BrandSplash()
        return
    }

    // Имя гостя хранится служебным словом; на экранах показываем переведённое «Гость»/«друг».
    val displayName = current.user?.takeIf { it.email != com.signora.app.data.auth.LocalAuthRepository.GUEST_EMAIL }?.name

    // Стартовый экран выбираем один раз, дальше переходы делает навигация.
    val start = remember { if (currentProfile.onboardingCompleted) Routes.HOME else Routes.ONBOARDING }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = route in tabRoutes

    /**
     * Переход только с экрана, который сейчас на переднем плане. Быстрое двойное нажатие
     * раньше открывало экран дважды, а двойное «Назад» могло закрыть лишний экран.
     */
    fun NavBackStackEntry.go(to: String) {
        if (lifecycle.currentState == Lifecycle.State.RESUMED) nav.navigate(to)
    }
    fun NavBackStackEntry.back() {
        if (lifecycle.currentState == Lifecycle.State.RESUMED) nav.popBackStack()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        bottomBar = {
            AnimatedVisibility(
                visible = showTabs,
                enter = slideInVertically(tween(NAV_MS)) { it },
                exit = slideOutVertically(tween(SignifyMotion.QUICK_MS)) { it },
            ) { BottomTabs(nav, route) }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = start,
            // Нижний отступ задаёт каждый экран сам (tab/page), иначе при появлении
            // и скрытии нижней панели содержимое прыгало во время перехода.
            modifier = Modifier.padding(top = padding.calculateTopPadding()),
            // Короткие переходы (~200 мс), без «сжатия» экрана.
            // Длительности fade и сдвига совпадают: экран не висит невидимым, пока
            // навигация дожидается конца более длинной части анимации.
            enterTransition = {
                if (initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes) fadeIn(tween(NAV_FAST_MS))
                else fadeIn(tween(NAV_MS)) + slideInHorizontally(tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 12 }
            },
            exitTransition = { fadeOut(tween(NAV_FAST_MS)) },
            popEnterTransition = { fadeIn(tween(NAV_MS)) + slideInHorizontally(tween(NAV_MS, easing = FastOutSlowInEasing)) { -it / 24 } },
            popExitTransition = { fadeOut(tween(NAV_MS)) + slideOutHorizontally(tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 12 } },
            // Системный жест «Назад» (predictive back, Android 14+). По умолчанию Navigation
            // уменьшает экран до 70% пружиной: экран медленно сжимался, замирал и только потом
            // исчезал. Теперь экран уезжает к краю и гаснет — с той же скоростью, что и кнопка «Назад».
            predictivePopEnterTransition = { _ -> fadeIn(tween(NAV_MS)) + slideInHorizontally(tween(NAV_MS)) { -it / 24 } },
            predictivePopExitTransition = { edge ->
                val dir = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
                fadeOut(tween(NAV_MS)) + slideOutHorizontally(tween(NAV_MS)) { dir * it / 8 }
            },
        ) {
            page(Routes.ONBOARDING) { _ ->
                OnboardingScreen(
                    container = container,
                    onFinished = { toAccount ->
                        nav.navigate(if (toAccount) Routes.AUTH else Routes.HOME) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                        }
                    },
                    onSignIn = { nav.navigate(Routes.SIGN_IN) },
                )
            }
            page(Routes.SIGN_IN) { _ ->
                AuthScreen(
                    auth = container.auth,
                    startInSignIn = true,
                    onSignedIn = {
                        // Вернувшийся ученик: план уже был, онбординг не повторяем.
                        scope.launch { container.profile.update { it.copy(onboardingCompleted = true) } }
                        nav.navigate(Routes.HOME) { popUpTo(0) }
                    },
                )
            }
            page(Routes.AUTH) { _ ->
                AuthScreen(
                    auth = container.auth,
                    onSignedIn = { nav.navigate(Routes.HOME) { popUpTo(Routes.AUTH) { inclusive = true } } },
                )
            }
            tab(Routes.HOME) { e ->
                HomeScreen(
                    container = container,
                    userName = displayName,
                    onOpenLevel = { e.go(Routes.level(it)) },
                    onOpenChapter = { e.go(Routes.chapter(it)) },
                    onOpenShop = { e.go(Routes.SHOP) },
                )
            }
            tab(Routes.COURSE) { e ->
                CourseScreen(container = container, onOpenLevel = { e.go(Routes.level(it)) })
            }
            page(Routes.CHAPTER, arguments = listOf(navArgument("chapterId") { type = NavType.StringType })) { e ->
                ChapterScreen(
                    container = container,
                    chapterId = e.arguments?.getString("chapterId").orEmpty(),
                    onOpenLevel = { e.go(Routes.level(it)) },
                    onBack = { e.back() },
                )
            }
            page(Routes.LEVEL, arguments = listOf(navArgument("levelId") { type = NavType.StringType })) { e ->
                LevelScreen(
                    container = container,
                    levelId = e.arguments?.getString("levelId").orEmpty(),
                    onStart = { e.go(Routes.lesson(it)) },
                    onBack = { e.back() },
                )
            }
            tab(Routes.PROGRESS) { e ->
                ProgressScreen(
                    container = container,
                    userName = displayName,
                    onOpenShop = { e.go(Routes.SHOP) },
                    onOpenAchievements = { e.go(Routes.ACHIEVEMENTS) },
                )
            }
            page(Routes.ACHIEVEMENTS) { e ->
                AchievementsScreen(container = container, onBack = { e.back() })
            }
            page(Routes.SHOP) { e ->
                ShopScreen(container = container, onBack = { e.back() })
            }
            tab(Routes.SETTINGS) { e ->
                SettingsScreen(
                    container = container,
                    user = current.user,
                    onOpenDemo = { e.go(Routes.DEMO) },
                    onSignIn = { nav.navigate(Routes.AUTH) },
                    onSignOut = {
                        scope.launch { container.auth.signOut() }
                        nav.navigate(Routes.AUTH) { popUpTo(0) }
                    },
                )
            }
            page(Routes.DEMO) { e ->
                DemoLessonsScreen(container = container, onOpenLesson = { e.go(Routes.lesson(it)) }, onBack = { e.back() })
            }
            page(Routes.LESSON, arguments = listOf(navArgument("lessonId") { type = NavType.StringType })) { e ->
                LessonScreen(
                    container = container,
                    lessonId = e.arguments?.getString("lessonId").orEmpty(),
                    onClose = { e.back() },
                    // Этот урок заменяем новым: «назад» из него ведёт туда же, откуда открыли первый.
                    onOpenLesson = { id ->
                        if (e.lifecycle.currentState == Lifecycle.State.RESUMED) {
                            nav.navigate(Routes.lesson(id)) { popUpTo(Routes.LESSON) { inclusive = true } }
                        }
                    },
                )
            }
        }
    }
}

/** Длительности переходов между экранами. */
private const val NAV_MS = 220
private const val NAV_FAST_MS = 150

/** Высота нижней панели вкладок (Material 3) без системной полосы. */
private val TabBarHeight = 80.dp

/** Экран-вкладка: снизу место под панель вкладок. */
private fun NavGraphBuilder.tab(route: String, content: @Composable (NavBackStackEntry) -> Unit) =
    composable(route) { e ->
        val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.fillMaxSize().padding(bottom = TabBarHeight + inset)) { content(e) }
    }

/** Обычный экран без вкладок: снизу только системная полоса. */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) = composable(route, arguments = arguments) { e ->
    Box(Modifier.fillMaxSize().navigationBarsPadding()) { content(e) }
}

@Composable
private fun BottomTabs(nav: NavHostController, route: String?) {
    androidx.compose.foundation.layout.Column {
    androidx.compose.material3.HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = androidx.compose.ui.unit.Dp(0f)) {
        tabs.forEach { tab ->
            val selected = route == tab.route
            NavigationBarItem(
                selected = selected,
                onClick = {
                    if (!selected) {
                        nav.navigate(tab.route) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    // Дизайн A+C: выбранная вкладка тёмным текстом на персиковой плашке (коралл на белом — мало контраста).
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
    }
}

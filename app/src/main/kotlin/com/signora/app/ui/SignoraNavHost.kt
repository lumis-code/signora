package com.signora.app.ui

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
    fun chapter(id: String) = "chapter/$id"
    fun level(id: String) = "level/$id"
    fun lesson(id: String) = "lesson/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Главная", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Routes.COURSE, "Курс", Icons.Outlined.Map, Icons.Filled.Map),
    Tab(Routes.PROGRESS, "Прогресс", Icons.Outlined.Insights, Icons.Filled.Insights),
    Tab(Routes.SETTINGS, "Настройки", Icons.Outlined.Settings, Icons.Filled.Settings),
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

    // Стартовый экран выбираем один раз, дальше переходы делает навигация.
    val start = remember { if (currentProfile.onboardingCompleted) Routes.HOME else Routes.ONBOARDING }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = route in tabs.map { it.route }
    fun openLevel(id: String) = nav.navigate(Routes.level(id))

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { if (showTabs) BottomTabs(nav, route) },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = start,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn() + slideInHorizontally { it / 12 } },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() + slideOutHorizontally { it / 12 } },
        ) {
            composable(Routes.ONBOARDING) {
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
            composable(Routes.SIGN_IN) {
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
            composable(Routes.AUTH) {
                AuthScreen(
                    auth = container.auth,
                    onSignedIn = { nav.navigate(Routes.HOME) { popUpTo(Routes.AUTH) { inclusive = true } } },
                )
            }
            composable(Routes.HOME) {
                HomeScreen(
                    container = container,
                    userName = current.user?.name,
                    onOpenLevel = ::openLevel,
                    onOpenChapter = { nav.navigate(Routes.chapter(it)) },
                )
            }
            composable(Routes.COURSE) {
                CourseScreen(container = container, onOpenChapter = { nav.navigate(Routes.chapter(it)) })
            }
            composable(Routes.CHAPTER, arguments = listOf(navArgument("chapterId") { type = NavType.StringType })) { e ->
                ChapterScreen(
                    container = container,
                    chapterId = e.arguments?.getString("chapterId").orEmpty(),
                    onOpenLevel = ::openLevel,
                    onBack = { nav.popBackStack() },
                )
            }
            composable(Routes.LEVEL, arguments = listOf(navArgument("levelId") { type = NavType.StringType })) { e ->
                LevelScreen(
                    container = container,
                    levelId = e.arguments?.getString("levelId").orEmpty(),
                    onStart = { nav.navigate(Routes.lesson(it)) },
                    onBack = { nav.popBackStack() },
                )
            }
            composable(Routes.PROGRESS) {
                ProgressScreen(container = container)
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    container = container,
                    user = current.user,
                    onOpenDemo = { nav.navigate(Routes.DEMO) },
                    onSignIn = { nav.navigate(Routes.AUTH) },
                    onSignOut = {
                        scope.launch { container.auth.signOut() }
                        nav.navigate(Routes.AUTH) { popUpTo(0) }
                    },
                )
            }
            composable(Routes.DEMO) {
                DemoLessonsScreen(container = container, onOpenLesson = { nav.navigate(Routes.lesson(it)) }, onBack = { nav.popBackStack() })
            }
            composable(Routes.LESSON, arguments = listOf(navArgument("lessonId") { type = NavType.StringType })) { e ->
                LessonScreen(
                    container = container,
                    lessonId = e.arguments?.getString("lessonId").orEmpty(),
                    onClose = { nav.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun BottomTabs(nav: NavHostController, route: String?) {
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
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

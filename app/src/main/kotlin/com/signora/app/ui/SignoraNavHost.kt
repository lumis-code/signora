package com.signora.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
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
import com.signora.app.ui.home.HomeScreen
import com.signora.app.ui.lesson.LessonScreen
import com.signora.app.ui.onboarding.OnboardingScreen
import com.signora.app.ui.progress.ProgressScreen
import kotlinx.coroutines.launch

/** Адреса экранов. */
object Routes {
    const val ONBOARDING = "onboarding"
    const val AUTH = "auth"
    const val SIGN_IN = "sign-in"
    const val HOME = "home"
    const val PROGRESS = "progress"
    const val LESSON = "lesson/{lessonId}"
    fun lesson(id: String) = "lesson/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Уроки", Icons.Filled.Home),
    Tab(Routes.PROGRESS, "Прогресс", Icons.Filled.Insights),
)

@Composable
fun SignoraNavHost(container: AppContainer) {
    // null = ещё читаем сохранённое состояние с диска
    val session: SessionState? by container.auth.session
        .collectAsStateWithLifecycle(initialValue = null)
    val profile: UserProfile? by container.profile.profile
        .collectAsStateWithLifecycle(initialValue = null)
    val current = session
    val currentProfile = profile
    if (current == null || currentProfile == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    // Стартовый экран выбираем один раз, дальше переходы делает навигация.
    // Онбординг показываем, пока профиль не заполнен; аккаунт необязателен (можно гостем).
    val start = remember { if (currentProfile.onboardingCompleted) Routes.HOME else Routes.ONBOARDING }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = route in tabs.map { it.route }

    Scaffold(
        bottomBar = { if (showTabs) BottomTabs(nav, route) },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = start,
            modifier = Modifier.padding(padding),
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
                    onSignedIn = {
                        nav.navigate(Routes.HOME) { popUpTo(Routes.AUTH) { inclusive = true } }
                    },
                )
            }
            composable(Routes.HOME) {
                HomeScreen(
                    container = container,
                    userName = current.user?.name,
                    onOpenLesson = { nav.navigate(Routes.lesson(it)) },
                )
            }
            composable(Routes.PROGRESS) {
                ProgressScreen(
                    container = container,
                    user = current.user,
                    onSignOut = {
                        scope.launch { container.auth.signOut() }
                        nav.navigate(Routes.AUTH) { popUpTo(0) }
                    },
                )
            }
            composable(
                Routes.LESSON,
                arguments = listOf(navArgument("lessonId") { type = NavType.StringType }),
            ) { entry ->
                LessonScreen(
                    container = container,
                    lessonId = entry.arguments?.getString("lessonId").orEmpty(),
                    onClose = { nav.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun BottomTabs(nav: NavHostController, route: String?) {
    NavigationBar {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = route == tab.route,
                onClick = {
                    if (route != tab.route) {
                        nav.navigate(tab.route) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label) },
            )
        }
    }
}

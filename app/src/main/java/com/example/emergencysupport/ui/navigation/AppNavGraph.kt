package com.example.emergencysupport.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import com.example.emergencysupport.ui.component.AppBackground
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.SideNavRail
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.emergencysupport.ui.component.BottomNavBar
import com.example.emergencysupport.ui.screen.ai.AiAssistantScreen
import com.example.emergencysupport.ui.screen.alarm.AlarmScreen
import com.example.emergencysupport.ui.screen.auth.AuthScreen
import com.example.emergencysupport.ui.screen.checklist.ChecklistScreen
import com.example.emergencysupport.ui.screen.guide.GuideScreen
import com.example.emergencysupport.ui.screen.home.HomeScreen
import com.example.emergencysupport.ui.screen.onboarding.OnboardingScreen
import com.example.emergencysupport.ui.screen.planner.PlannerScreen
import com.example.emergencysupport.ui.screen.profile.ProfileScreen
import com.example.emergencysupport.ui.screen.resources.ResourcesScreen
import com.example.emergencysupport.ui.viewmodel.MainViewModel
import com.example.emergencysupport.ui.viewmodel.MeshViewModel
import com.example.emergencysupport.ui.viewmodel.ResearchViewModel
import com.example.emergencysupport.ui.viewmodel.RouteViewModel
import com.example.emergencysupport.ui.screen.mesh.MeshScreen
import com.example.emergencysupport.ui.screen.research.ResearchScreen
import com.example.emergencysupport.ui.screen.route.RouteScreen
import androidx.lifecycle.ViewModelProvider

@Composable
fun AppNavGraph(viewModel: MainViewModel, factory: ViewModelProvider.Factory) {
    val navController = rememberNavController()
    val isFirstLaunch by viewModel.isFirstLaunch.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()

    val startDestination = when {
        !profile.isLoggedIn -> Screen.Auth.route
        isFirstLaunch -> Screen.Onboarding.route
        else -> Screen.Home.route
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute !in setOf(Screen.Onboarding.route, Screen.Auth.route)

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = com.example.emergencysupport.ui.component.isWideLayout(maxWidth.value)
    val navigate: (String) -> Unit = { route ->
        if (route == Screen.Home.route) {
            // «Головна» завжди повертає на саму Головну (раніше відновлювала відкритий з неї розділ).
            if (!navController.popBackStack(Screen.Home.route, inclusive = false)) navController.navigate(Screen.Home.route)
        } else {
            navController.navigate(route) {
                popUpTo(Screen.Home.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    // Розділи, відкриті з Головної: у навігації підсвічуємо «Головну», а в шапці є кнопка «Назад».
    val homeChildren = setOf(Screen.Resources.route, Screen.Planner.route, Screen.Alarm.route, Screen.Guide.route,
        Screen.Checklist.route, Screen.Research.route)
    val navRoute = if (currentRoute in homeChildren) Screen.Home.route else currentRoute
    val goBack: () -> Unit = { if (!navController.popBackStack()) navigate(Screen.Home.route) }
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            if (showBottomBar && !wide) BottomNavBar(currentRoute = navRoute, onNavigate = navigate)
        }
    ) { paddingValues ->
      AppBackground {
       Row(Modifier.fillMaxSize().padding(paddingValues)) {
        if (showBottomBar && wide) SideNavRail(currentRoute = navRoute, onNavigate = navigate)
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.widthIn(max = Layout.MaxContentWidth).fillMaxSize(),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(160)) }
        ) {
            composable(Screen.Auth.route) {
                AuthScreen(
                    onLogin = {
                        viewModel.login(it)
                        navController.navigate(
                            if (isFirstLaunch) Screen.Onboarding.route else Screen.Home.route
                        ) {
                            popUpTo(Screen.Auth.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Onboarding.route) {
                OnboardingScreen(
                    onContinue = {
                        viewModel.finishOnboarding()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Onboarding.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Home.route) {
                HomeScreen(
                    viewModel = viewModel,
                    onOpenAlarm = { navController.navigate(Screen.Alarm.route) },
                    onOpenPlanner = { navController.navigate(Screen.Planner.route) },
                    onOpenResources = { navController.navigate(Screen.Resources.route) },
                    onOpenChecklist = { navController.navigate(Screen.Checklist.route) },
                    onOpenGuide = { navController.navigate(Screen.Guide.route) },
                    onOpenAssistant = { navController.navigate(Screen.AiAssistant.route) },
                    onOpenRoute = { navController.navigate(Screen.Route.route) },
                    onOpenMesh = { navController.navigate(Screen.Mesh.route) },
                    onOpenResearch = { navController.navigate(Screen.Research.route) }
                )
            }

            composable(Screen.Resources.route) {
                androidx.compose.runtime.CompositionLocalProvider(com.example.emergencysupport.ui.component.LocalBackAction provides goBack) {
                    ResourcesScreen(viewModel)
                }
            }

            composable(Screen.Planner.route) {
                androidx.compose.runtime.CompositionLocalProvider(com.example.emergencysupport.ui.component.LocalBackAction provides goBack) {
                    PlannerScreen(viewModel)
                }
            }

            composable(Screen.Alarm.route) {
                androidx.compose.runtime.CompositionLocalProvider(com.example.emergencysupport.ui.component.LocalBackAction provides goBack) {
                    AlarmScreen(viewModel)
                }
            }

            composable(Screen.Guide.route) {
                androidx.compose.runtime.CompositionLocalProvider(com.example.emergencysupport.ui.component.LocalBackAction provides goBack) {
                    GuideScreen()
                }
            }

            composable(Screen.AiAssistant.route) {
                AiAssistantScreen(viewModel)
            }

            composable(Screen.Checklist.route) {
                androidx.compose.runtime.CompositionLocalProvider(com.example.emergencysupport.ui.component.LocalBackAction provides goBack) {
                    ChecklistScreen(viewModel)
                }
            }

            composable(Screen.Profile.route) {
                ProfileScreen(viewModel)
            }

            composable(Screen.Mesh.route) {
                MeshScreen(androidx.lifecycle.viewmodel.compose.viewModel<MeshViewModel>(factory = factory))
            }

            composable(Screen.Route.route) {
                RouteScreen(androidx.lifecycle.viewmodel.compose.viewModel<RouteViewModel>(factory = factory))
            }

            composable(Screen.Research.route) {
                androidx.compose.runtime.CompositionLocalProvider(com.example.emergencysupport.ui.component.LocalBackAction provides goBack) {
                    ResearchScreen(androidx.lifecycle.viewmodel.compose.viewModel<ResearchViewModel>(factory = factory))
                }
            }
        }
        }
       }
      }
    }
    }
}
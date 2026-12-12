package com.example.resqmesh.ui.navigation

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.resqmesh.ui.screens.*
import com.example.resqmesh.util.ResQStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String = "", val icon: ImageVector? = null) {
    object Splash : Screen("splash")
    object Login : Screen("login")
    object Profile : Screen("profile", "Profile", Icons.Default.Person)
    object Home : Screen("home", "Messages", Icons.AutoMirrored.Filled.Chat)
    object Tools : Screen("tools", "Tools", Icons.Default.Build)
    object SurvivalGuide : Screen("survival_guide")
    object SignalFinder : Screen("signal_finder")
    object SOS : Screen("sos")
    object QrScanner : Screen("qr_scanner")
    object Chat : Screen("chat/{peerId}/{peerName}") {
        fun createRoute(peerId: String, peerName: String) = "chat/$peerId/$peerName"
    }
}

@Composable
fun NavGraph(navController: NavHostController) {
    val context = LocalContext.current
    val storage = remember { ResQStorage(context) }
    val scope = rememberCoroutineScope()
    
    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route
    ) {
        composable(Screen.Splash.route) {
            SplashScreen(onTimeout = {
                scope.launch {
                    val name = storage.userName.first()
                    if (!name.isNullOrBlank()) {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    } else {
                        navController.navigate(Screen.Profile.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    }
                }
            })
        }
        composable(Screen.Login.route) {
            ProfileScreen(onProfileComplete = {
                navController.navigate(Screen.Home.route) {
                    popUpTo(Screen.Splash.route) { inclusive = true }
                }
            })
        }
        composable(Screen.Profile.route) {
            ProfileScreen(onProfileComplete = {
                navController.navigate(Screen.Home.route) {
                    popUpTo(Screen.Splash.route) { inclusive = true }
                }
            })
        }
        composable(Screen.Home.route) { backStackEntry ->
            val scanResult = backStackEntry.savedStateHandle.get<String>("scan_result")
            
            HomeScreen(
                onNavigateToSurvivalGuide = {
                    navController.navigate(Screen.SurvivalGuide.route)
                },
                onNavigateToSignalFinder = {
                    navController.navigate(Screen.SignalFinder.route)
                },
                onNavigateToChat = { peerId, peerName ->
                    navController.navigate(Screen.Chat.createRoute(peerId, peerName))
                },
                onNavigateToSOS = {
                    navController.navigate(Screen.SOS.route)
                },
                onNavigateToQrScanner = {
                    navController.navigate(Screen.QrScanner.route)
                },
                onResetProfile = {
                    navController.navigate(Screen.Profile.route) {
                        popUpTo(Screen.Home.route) { inclusive = true }
                    }
                },
                scanResult = scanResult
            )
        }
        composable(Screen.QrScanner.route) {
            QrScannerScreen(
                onResultScanned = { result ->
                    navController.previousBackStackEntry?.savedStateHandle?.set("scan_result", result)
                    navController.popBackStack()
                },
                onBackClick = {
                    navController.popBackStack()
                }
            )
        }
        composable(Screen.SOS.route) {
            SOSScreen(onBackClick = {
                navController.popBackStack()
            })
        }
        composable(Screen.SurvivalGuide.route) {
            SurvivalGuideScreen(onBackClick = {
                navController.popBackStack()
            })
        }
        composable(Screen.SignalFinder.route) {
            SignalFinderScreen(onBackClick = {
                navController.popBackStack()
            })
        }
        composable(Screen.Chat.route) { backStackEntry ->
            val peerId = backStackEntry.arguments?.getString("peerId") ?: ""
            val peerName = backStackEntry.arguments?.getString("peerName") ?: "Unknown"
            ChatScreen(peerId = peerId, peerName = peerName, onBackClick = {
                navController.popBackStack()
            })
        }
    }
}

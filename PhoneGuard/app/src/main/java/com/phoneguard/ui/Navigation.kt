package com.phoneguard.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.phoneguard.ui.screens.AppDetailScreen
import com.phoneguard.ui.screens.AppListScreen
import com.phoneguard.ui.screens.HomeScreen
import com.phoneguard.ui.screens.MonitorScreen
import com.phoneguard.ui.screens.PermissionGuideScreen
import com.phoneguard.ui.screens.SystemScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Početna", Icons.Default.Home),
    Tab("apps", "Aplikacije", Icons.Default.Apps),
    Tab("system", "Sistem", Icons.Default.PhoneAndroid),
    Tab("monitor", "Monitor", Icons.Default.Sensors),
)

@Composable
fun PhoneGuardRoot(requestedRoute: String?, onRouteHandled: () -> Unit) {
    val vm: MainViewModel = viewModel()
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshPermissions()
        vm.refreshSystem()
        vm.ensureMonitor()
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
    }
    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) { nav.navigate(requestedRoute) { launchSingleTop = true }; onRouteHandled() }
    }

    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == current }) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = current == t.route, onClick = { go(t.route) },
                            icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(bottom = pad.calculateBottomPadding())) {
            composable("home") {
                HomeScreen(vm, onOpenApp = { nav.navigate("app/$it") }, onNavigate = { r ->
                    if (tabs.any { it.route == r }) go(r) else nav.navigate(r)
                })
            }
            composable("apps") { AppListScreen(vm) { nav.navigate("app/$it") } }
            composable("app/{pkg}") { e ->
                AppDetailScreen(vm, e.arguments?.getString("pkg").orEmpty()) { nav.popBackStack() }
            }
            composable("system") { SystemScreen(vm) }
            composable("monitor") { MonitorScreen(vm) { nav.navigate("guide") } }
            composable("guide") { PermissionGuideScreen(vm) { nav.popBackStack() } }
        }
    }
}

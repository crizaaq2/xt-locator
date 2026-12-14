package com.xtlocator.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.ui.components.XtBottomBar
import com.xtlocator.app.ui.screens.ActivityScreen
import com.xtlocator.app.ui.screens.BrowserScreen
import com.xtlocator.app.ui.screens.CaptureDetailScreen
import com.xtlocator.app.ui.screens.HomeScreen
import com.xtlocator.app.ui.screens.ProjectEditScreen
import com.xtlocator.app.ui.screens.ProjectsScreen
import com.xtlocator.app.ui.screens.SettingsScreen

/**
 * App shell (spec Phase 2): Scaffold + persistent bottom navigation.
 *
 * WindowInsets are zeroed on the Scaffold because XtTopBar applies the status-bar
 * inset and NavigationBar applies the navigation-bar inset itself.
 */
@Composable
fun AppRoot(vm: AppViewModel) {
    val screen by vm.screen.collectAsState()
    val settings by vm.settings.collectAsState()

    BackHandler(enabled = screen !is Screen.Home) {
        if (isTabRoot(screen)) vm.switchTab(Tab.HOME) else vm.back()
    }

    Scaffold(
        bottomBar = {
            if (screen !is Screen.Settings) {
                XtBottomBar(selected = tabOf(screen), onSelect = vm::switchTab)
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (val current = screen) {
                is Screen.Home -> HomeScreen(vm, settings)
                is Screen.Browser -> BrowserScreen(vm, current.projectId, current.initialUrl)
                is Screen.Projects -> ProjectsScreen(vm)
                is Screen.Activity -> ActivityScreen(vm)
                is Screen.CaptureDetail -> CaptureDetailScreen(vm, current.captureId)
                is Screen.Settings -> SettingsScreen(vm, settings)
                is Screen.ProjectEdit -> ProjectEditScreen(vm, current.projectId)
            }
        }
    }
}

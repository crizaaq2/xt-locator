package com.xtlocator.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.ui.screens.BrowserScreen
import com.xtlocator.app.ui.screens.CaptureDetailScreen
import com.xtlocator.app.ui.screens.CapturesScreen
import com.xtlocator.app.ui.screens.HomeScreen
import com.xtlocator.app.ui.screens.ProjectEditScreen
import com.xtlocator.app.ui.screens.SettingsScreen

@Composable
fun AppRoot(vm: AppViewModel) {
    val screen by vm.screen.collectAsState()
    val settings by vm.settings.collectAsState()

    BackHandler(enabled = screen !is Screen.Home) {
        vm.back()
    }

    when (val current = screen) {
        is Screen.Home -> HomeScreen(vm, settings)
        is Screen.Browser -> BrowserScreen(vm, current.projectId, current.initialUrl)
        is Screen.Captures -> CapturesScreen(vm)
        is Screen.CaptureDetail -> CaptureDetailScreen(vm, current.captureId)
        is Screen.Settings -> SettingsScreen(vm, settings)
        is Screen.ProjectEdit -> ProjectEditScreen(vm, current.projectId)
    }
}

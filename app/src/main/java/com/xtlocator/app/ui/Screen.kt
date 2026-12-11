package com.xtlocator.app.ui

sealed interface Screen {
    data object Home : Screen
    data class Browser(val projectId: String?, val initialUrl: String? = null) : Screen
    data object Captures : Screen
    data class CaptureDetail(val captureId: String) : Screen
    data object Settings : Screen
    data class ProjectEdit(val projectId: String?) : Screen
}

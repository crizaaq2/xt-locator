package com.xtlocator.app.ui

/** Bottom-navigation destinations (spec Phase 2). */
enum class Tab(val label: String) {
    HOME("Home"),
    BROWSER("Browser"),
    PROJECTS("Projects"),
    ACTIVITY("Activity")
}

sealed interface Screen {
    data object Home : Screen
    data class Browser(val projectId: String?, val initialUrl: String? = null) : Screen
    data object Projects : Screen
    data object Activity : Screen
    data class CaptureDetail(val captureId: String) : Screen
    data object Settings : Screen
    data class ProjectEdit(val projectId: String?) : Screen
}

/** Maps any screen to the bottom-nav tab that owns it (detail routes inherit their root). */
fun tabOf(screen: Screen): Tab = when (screen) {
    is Screen.Browser -> Tab.BROWSER
    is Screen.Projects, is Screen.ProjectEdit -> Tab.PROJECTS
    is Screen.Activity, is Screen.CaptureDetail -> Tab.ACTIVITY
    else -> Tab.HOME
}

/** True when the screen is one of the four bottom-nav tab roots. */
fun isTabRoot(screen: Screen): Boolean = when (screen) {
    is Screen.Home, is Screen.Browser, is Screen.Projects, is Screen.Activity -> true
    else -> false
}

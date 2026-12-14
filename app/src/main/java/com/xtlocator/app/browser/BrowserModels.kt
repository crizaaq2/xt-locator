package com.xtlocator.app.browser

/**
 * Viewport emulation modes (spec Phase 3): fixed CSS-pixel widths so that
 * inspector coordinates are identical on every device.
 */
enum class ViewportMode(val cssPx: Int, val label: String) {
    MOBILE(390, "Mobile 390"),
    DESKTOP(1280, "Desktop 1280");

    companion object {
        fun fromPreference(value: String): ViewportMode =
            if (value == "desktop") DESKTOP else MOBILE
    }
}

/** A main-frame load failure surfaced as an in-app error page. */
data class PageError(
    val url: String,
    val description: String
)

/**
 * Live metadata about the current page/session, observed by the UI.
 * Updated on the main thread by [WebViewHost].
 */
data class PageSession(
    val url: String = "",
    val title: String = "",
    val loading: Boolean = false,
    val error: PageError? = null,
    val rendererCrashed: Boolean = false,
    val viewport: ViewportMode = ViewportMode.MOBILE,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val isLocal: Boolean = false,
    val loadedAt: Long = 0L
)

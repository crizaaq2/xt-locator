package com.xtlocator.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xtlocator.app.security.UrlValidator

/**
 * Owns one WebView: configuration, clients, navigation, error and renderer-crash
 * handling (spec Phase 3). The UI observes [session], reacts to [Listener] events
 * and drives navigation through this class; it never configures a WebView itself.
 *
 * The only page-to-native channel is [BRIDGE_NAME].postEvent — a size-capped
 * string sink for inspection events with no eval, file or network capability.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebViewHost(
    context: Context,
    initialViewport: ViewportMode,
    private val listener: Listener,
    onInspectionEvent: (String) -> Unit = {}
) {

    interface Listener {
        fun onPageStarted(url: String)
        fun onTitleChanged(title: String)
        fun onMainFrameError(error: PageError)
        fun onRendererGone(didCrash: Boolean)
        fun onNavigationChanged(canGoBack: Boolean, canGoForward: Boolean)
    }

    var session by mutableStateOf(PageSession(viewport = initialViewport, isSecure = false))
        private set

    /** URL of the most recent navigation attempt; used for crash recovery. */
    var lastLoadUrl: String = ""
        private set

    val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        WebView.setWebContentsDebuggingEnabled(false)

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val target = request.url?.toString() ?: return true
                return !UrlValidator.normalize(target).valid
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!url.isNullOrBlank()) {
                    session = session.copy(url = url, loading = true, error = null)
                }
                listener.onPageStarted(url ?: view.url ?: "")
                listener.onNavigationChanged(view.canGoBack(), view.canGoForward())
            }

            override fun onPageFinished(view: WebView, url: String?) {
                val finished = url ?: view.url ?: ""
                session = session.copy(
                    url = finished,
                    loading = false,
                    title = view.title ?: session.title,
                    loadedAt = System.currentTimeMillis(),
                    isSecure = finished.startsWith("https://")
                )
                listener.onNavigationChanged(view.canGoBack(), view.canGoForward())
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    val failedUrl = request.url?.toString() ?: session.url
                    val pageError = PageError(
                        url = failedUrl,
                        description = error.description?.toString() ?: "The page could not be loaded"
                    )
                    session = session.copy(error = pageError, loading = false)
                    listener.onMainFrameError(pageError)
                }
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                // Returning true keeps the application process alive; the WebView
                // instance itself is dead and must be recreated by the UI.
                session = session.copy(rendererCrashed = true, loading = false)
                listener.onRendererGone(detail?.didCrash() ?: true)
                return true
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView, title: String?) {
                val next = title ?: ""
                session = session.copy(title = next)
                listener.onTitleChanged(next)
            }
        }

        addJavascriptInterface(object {
            @android.webkit.JavascriptInterface
            fun postEvent(json: String) {
                if (json.length <= MAX_BRIDGE_EVENT_CHARS) onInspectionEvent(json)
            }
        }, BRIDGE_NAME)
    }

    /** Validates and starts a navigation. Returns the validator result. */
    fun load(raw: String): UrlValidator.Result {
        val result = UrlValidator.normalize(raw)
        if (!result.valid) return result
        lastLoadUrl = result.url
        session = session.copy(
            url = result.url,
            title = "",
            loading = true,
            error = null,
            rendererCrashed = false,
            isSecure = result.url.startsWith("https://"),
            isLocal = result.isLocal
        )
        webView.loadUrl(result.url)
        return result
    }

    fun reload() {
        session = session.copy(error = null, loading = true)
        webView.reload()
    }

    /** Replays [lastLoadUrl] into a freshly created host after a renderer crash. */
    fun recover(): String = lastLoadUrl

    fun canGoBack(): Boolean = webView.canGoBack()

    fun goBack() {
        webView.goBack()
    }

    fun evaluate(script: String, onResult: ((String?) -> Unit)? = null) {
        webView.evaluateJavascript(script, onResult)
    }

    fun setViewport(mode: ViewportMode) {
        if (session.viewport != mode) session = session.copy(viewport = mode)
    }

    fun destroy() {
        runCatching {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }

    companion object {
        const val BRIDGE_NAME = "XTNative"
        const val MAX_BRIDGE_EVENT_CHARS = 65_536
    }
}

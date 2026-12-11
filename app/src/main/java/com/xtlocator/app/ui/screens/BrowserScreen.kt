package com.xtlocator.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.data.Project
import com.xtlocator.app.security.UrlValidator
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.theme.XtAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

private const val POLL_SCRIPT =
    "(function(){try{return window.XT?window.XT.poll():null}catch(e){return null}})()"
private const val SNAPSHOT_SCRIPT =
    "(function(){try{return window.XT?window.XT.getSnapshot():null}catch(e){return null}})()"

private val INSERTIONS = listOf(
    "before" to "Before",
    "after" to "After",
    "inside" to "Inside",
    "overlay" to "Overlay",
    "empty-region" to "Empty region",
    "approximate-point" to "Approx. point"
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(vm: AppViewModel, projectId: String?, initialUrl: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val appSettings by vm.settings.collectAsState()

    var project by remember { mutableStateOf<Project?>(null) }
    var urlText by rememberSaveable { mutableStateOf("") }
    var pageUrl by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("") }

    var inspectActive by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf("element") }
    var multi by remember { mutableStateOf(false) }

    var selectionCount by remember { mutableStateOf(0) }
    var selectionLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var lastSnapshotGeneration by remember { mutableStateOf(-1) }

    var mode by rememberSaveable { mutableStateOf("EDIT") }
    var insertion by rememberSaveable { mutableStateOf("before") }
    var note by rememberSaveable { mutableStateOf("") }
    var instruction by rememberSaveable { mutableStateOf("") }
    var showFields by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    var injectionReady by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val inspectorScript = remember {
        runCatching {
            context.assets.open("inspector.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    fun stateScript(): String =
        "if(window.XT){window.XT.setInspect($inspectActive);" +
            "window.XT.setTool(${JSONObject.quote(tool)});" +
            "window.XT.setMulti($multi);}"

    val webView = remember {
        WebView(context).apply {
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
                    injectionReady = false
                    if (!url.isNullOrBlank()) {
                        pageUrl = url
                        urlText = url
                    }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    if (!url.isNullOrBlank()) {
                        pageUrl = url
                        urlText = url
                    }
                    pageTitle = view.title ?: ""
                    vm.updateLivePage(projectId, url ?: view.url, view.title)
                    if (inspectorScript.isNotBlank()) {
                        val boot = "if(!window.XT){$inspectorScript}" +
                            "try{${stateScript()}}catch(e){}"
                        view.evaluateJavascript(boot) { injectionReady = true }
                    } else {
                        status = "Inspector asset is missing from this build"
                    }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        status = "Page error: ${error.description}"
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) {
                    pageTitle = title ?: ""
                    vm.updateLivePage(projectId, view.url, title)
                }
            }
        }
    }

    fun loadUrl(raw: String) {
        val result = UrlValidator.normalize(raw)
        if (!result.valid) {
            status = result.error ?: "That URL cannot be opened"
            return
        }
        status = null
        urlText = result.url
        webView.loadUrl(result.url)
    }

    fun setInspect(next: Boolean) {
        inspectActive = next
        if (!next) {
            selectionCount = 0
            selectionLabels = emptyList()
            lastSnapshotGeneration = -1
            vm.live.lastSnapshotJson = null
        }
        if (injectionReady) {
            webView.evaluateJavascript("(function(){try{return window.XT?window.XT.setInspect($next):false}catch(e){return false}})()") {}
        }
    }

    fun chooseTool(next: String) {
        tool = next
        if (injectionReady) {
            webView.evaluateJavascript(
                "(function(){try{return window.XT?window.XT.setTool(${JSONObject.quote(next)}):false}catch(e){return false}})()"
            ) {}
        }
    }

    fun toggleMulti() {
        multi = !multi
        if (injectionReady) {
            webView.evaluateJavascript("(function(){try{return window.XT?window.XT.setMulti($multi):false}catch(e){return false}})()") {}
        }
    }

    fun clearSelection() {
        selectionCount = 0
        selectionLabels = emptyList()
        lastSnapshotGeneration = -1
        vm.live.lastSnapshotJson = null
        if (injectionReady) {
            webView.evaluateJavascript("(function(){try{window.XT&&window.XT.clearSelection();}catch(e){}})()") {}
        }
    }

    LaunchedEffect(projectId) {
        val loaded = projectId?.let { vm.projectById(it) }
        project = loaded
        val start = initialUrl ?: loaded?.baseUrl?.takeIf { it.isNotBlank() }
        if (!start.isNullOrBlank()) {
            loadUrl(start)
        } else {
            status = "Enter a URL above to start inspecting"
        }
    }

    LaunchedEffect(webView) {
        while (isActive) {
            delay(350)
            vm.takePendingHighlight()?.let { selector ->
                if (injectionReady) {
                    webView.evaluateJavascript(
                        "(function(){try{return window.XT?window.XT.highlight(${JSONObject.quote(selector)}):false}catch(e){return false}})()"
                    ) {}
                }
            }
            webView.evaluateJavascript(POLL_SCRIPT) { raw ->
                val text = decodeJsString(raw) ?: return@evaluateJavascript
                val info = runCatching { JSONObject(text) }.getOrNull() ?: return@evaluateJavascript
                val active = info.optBoolean("active", false)
                val count = info.optInt("count", 0)
                val generation = info.optInt("generation", -1)
                val url = info.optString("url", "")
                val title = info.optString("title", "")

                inspectActive = active
                selectionCount = count
                if (url.isNotBlank()) pageUrl = url
                if (title.isNotBlank()) pageTitle = title
                selectionLabels = readLabels(info.optJSONArray("labels"))
                vm.updateLivePage(projectId, url.ifBlank { pageUrl }, title.ifBlank { pageTitle })

                if (count > 0 && generation != lastSnapshotGeneration) {
                    lastSnapshotGeneration = generation
                    webView.evaluateJavascript(SNAPSHOT_SCRIPT) { snapRaw ->
                        val snap = decodeJsString(snapRaw)
                        if (snap != null) vm.updateInspection(active, count, snap)
                    }
                } else if (count == 0) {
                    vm.live.lastSnapshotJson = null
                    vm.updateInspection(active, 0, null)
                } else {
                    vm.updateInspection(active, count, null)
                }
            }
        }
    }

    BackHandler(enabled = true) {
        if (webView.canGoBack()) webView.goBack() else vm.back()
    }

    androidx.compose.runtime.DisposableEffect(webView) {
        onDispose {
            vm.clearLivePage()
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }

    fun saveCapture() {
        if (saving) return
        if (!injectionReady) {
            status = "The page is still loading"
            return
        }
        saving = true
        scope.launch {
            try {
                val snapshot = fetchScriptResult(webView, SNAPSHOT_SCRIPT)
                if (snapshot.isNullOrBlank()) {
                    status = "Select at least one target first"
                    return@launch
                }
                val bitmap = if (appSettings.screenshots) captureViewport(webView) else null
                val result = vm.saveCapture(
                    project = project,
                    mode = mode,
                    insertion = if (mode == "ADD") insertion else "",
                    snapshotJson = snapshot,
                    note = note,
                    instruction = instruction,
                    screenshot = bitmap
                )
                status = result.message
                if (result.ok) {
                    note = ""
                    instruction = ""
                    selectionCount = 0
                    selectionLabels = emptyList()
                    lastSnapshotGeneration = -1
                    if (injectionReady) {
                        webView.evaluateJavascript(
                            "(function(){try{window.XT&&window.XT.clearSelection();}catch(e){}})()"
                        ) {}
                    }
                }
            } finally {
                saving = false
            }
        }
    }

    fun openExternal() {
        val target = pageUrl.ifBlank { urlText }
        if (target.isBlank()) {
            status = "Nothing to open yet"
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
            status = "Opened externally. External tabs cannot be inspected by XT Locator."
        } catch (e: Exception) {
            status = "No app can open that link"
        }
    }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(
            title = project?.name ?: "Browser",
            subtitle = pageTitle.ifBlank { "Inspect a page, then select a target" },
            onBack = { vm.back() },
            actions = {
                TextButton(onClick = { webView.reload() }) { Text("Reload") }
                TextButton(onClick = { openExternal() }) { Text("External") }
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = urlText,
                onValueChange = { urlText = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("URL") },
                placeholder = { Text("https://example.com") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onGo = {
                        focus.clearFocus()
                        loadUrl(urlText)
                    }
                )
            )
            Button(onClick = {
                focus.clearFocus()
                loadUrl(urlText)
            }) { Text("Go") }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = inspectActive,
                onClick = { setInspect(!inspectActive) },
                label = { Text(if (inspectActive) "Inspect ON" else "Inspect") }
            )
            FilterChip(
                selected = tool == "element",
                enabled = inspectActive,
                onClick = { chooseTool("element") },
                label = { Text("Element") }
            )
            FilterChip(
                selected = tool == "region",
                enabled = inspectActive,
                onClick = { chooseTool("region") },
                label = { Text("Region") }
            )
            FilterChip(
                selected = tool == "point",
                enabled = inspectActive,
                onClick = { chooseTool("point") },
                label = { Text("Point") }
            )
            FilterChip(
                selected = multi,
                enabled = inspectActive,
                onClick = { toggleMulti() },
                label = { Text("Multi") }
            )
            TextButton(onClick = { clearSelection() }, enabled = inspectActive) {
                Text("Clear")
            }
            if (pageUrl.startsWith("http://")) {
                Pill("HTTP unencrypted", XtAmber)
            }
        }

        val desktop = appSettings.viewport == "desktop"
        val hScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (desktop) Modifier.horizontalScroll(hScroll) else Modifier)
        ) {
            AndroidView(
                factory = { webView },
                modifier = if (desktop) {
                    Modifier
                        .width(1280.dp)
                        .fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }
            )
        }

        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("EDIT", "FIX", "ADD").forEach { value ->
                        FilterChip(
                            selected = mode == value,
                            onClick = { mode = value },
                            label = { Text(value) }
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (selectionCount == 1) "1 target" else "$selectionCount targets",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (mode == "ADD") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        INSERTIONS.forEach { (value, label) ->
                            FilterChip(
                                selected = insertion == value,
                                onClick = { insertion = value },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                if (selectionLabels.isNotEmpty()) {
                    Text(
                        selectionLabels.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showFields) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Short note (optional)") }
                    )
                    OutlinedTextField(
                        value = instruction,
                        onValueChange = { instruction = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        label = { Text("What should change? (optional)") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showFields = !showFields }) {
                        Text(if (showFields) "Hide note" else "Note / instruction")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { saveCapture() }, enabled = !saving) {
                        Text(if (saving) "Saving…" else "Save capture")
                    }
                }

                status?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun decodeJsString(raw: String?): String? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return try {
        val value = JSONTokener(raw).nextValue()
        if (value is String) value else null
    } catch (e: Exception) {
        null
    }
}

private fun readLabels(array: JSONArray?): List<String> {
    if (array == null || array.length() == 0) return emptyList()
    val out = ArrayList<String>(array.length())
    for (i in 0 until array.length()) {
        val label = array.optString(i, "")
        if (label.isNotBlank()) out += label
    }
    return out
}

private suspend fun fetchScriptResult(webView: WebView, script: String): String? =
    suspendCancellableCoroutine { continuation ->
        webView.evaluateJavascript(script) { raw ->
            if (continuation.isActive) continuation.resume(decodeJsString(raw))
        }
    }

private fun captureViewport(webView: WebView): Bitmap? {
    val width = webView.width
    val height = webView.height
    if (width <= 0 || height <= 0) return null
    return try {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        webView.draw(Canvas(bitmap))
        bitmap
    } catch (e: Exception) {
        null
    }
}

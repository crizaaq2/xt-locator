package com.xtlocator.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.WebView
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.browser.PageError
import com.xtlocator.app.browser.ViewportMode
import com.xtlocator.app.browser.WebViewHost
import com.xtlocator.app.data.Project
import com.xtlocator.app.ui.components.ErrorState
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.theme.XtAmber
import com.xtlocator.app.ui.theme.XtBlue
import com.xtlocator.app.ui.theme.XtMint
import com.xtlocator.app.ui.theme.XtTextDim
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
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

private val MODE_OPTIONS = listOf(
    "EDIT" to "Edit",
    "FIX" to "Fix",
    "ADD" to "Add",
    "INSPECT" to "Inspect"
)

private val PRIORITY_OPTIONS = listOf(
    "low" to "Low",
    "normal" to "Normal",
    "high" to "High"
)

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
    var targetWarning by remember { mutableStateOf<String?>(null) }
    var canUndo by remember { mutableStateOf(false) }

    // Structured inspection events arrive on the bridge binder thread;
    // the poll loop drains this reference on the main thread.
    val pendingInspectionEvent = remember { AtomicReference<JSONObject?>(null) }
    val browserSessionId = remember { UUID.randomUUID().toString() }

    var mode by rememberSaveable { mutableStateOf("EDIT") }
    var insertion by rememberSaveable { mutableStateOf("before") }
    var note by rememberSaveable { mutableStateOf("") }
    var instruction by rememberSaveable { mutableStateOf("") }
    var showFields by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var priority by rememberSaveable { mutableStateOf("normal") }
    var screenshotOn by remember { mutableStateOf(appSettings.screenshots) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var packetPreview by remember { mutableStateOf<String?>(null) }
    var previewLoading by remember { mutableStateOf(false) }

    var injectionReady by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    // Engine recreation (renderer crash) bookkeeping.
    var engineKey by remember { mutableIntStateOf(0) }
    var recoveryUrl by remember { mutableStateOf<String?>(null) }

    val inspectorScript = remember {
        runCatching {
            context.assets.open("inspector.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    fun stateScript(): String =
        "if(window.XT){window.XT.setInspect($inspectActive);" +
            "window.XT.setTool(${JSONObject.quote(tool)});" +
            "window.XT.setMulti($multi);}"

    val host = remember(engineKey, inspectorScript) {
        WebViewHost(
            context = context,
            initialViewport = ViewportMode.fromPreference(appSettings.viewport),
            listener = object : WebViewHost.Listener {
                override fun onPageStarted(url: String) {
                    injectionReady = false
                    if (url.isNotBlank()) {
                        pageUrl = url
                        urlText = url
                    }
                }

                override fun onTitleChanged(title: String) {
                    pageTitle = title
                    vm.updateLivePage(projectId, pageUrl, title)
                }

                override fun onMainFrameError(error: PageError) {
                    // The in-app error page overlay takes over; clear transient status.
                    status = null
                }

                override fun onRendererGone(didCrash: Boolean) {
                    injectionReady = false
                    status = "The page renderer stopped unexpectedly"
                }

                override fun onNavigationChanged(canGoBack: Boolean, canGoForward: Boolean) {
                    // Navigation state is observed through host.session / host.canGoBack().
                }
            },
            onInspectionEvent = { raw ->
                val parsed = parseInspectionEvent(raw)
                if (parsed != null) pendingInspectionEvent.set(parsed)
            }
        )
    }

    LaunchedEffect(appSettings.viewport) {
        host.setViewport(ViewportMode.fromPreference(appSettings.viewport))
    }

    fun loadUrl(raw: String) {
        val result = host.load(raw)
        if (!result.valid) {
            status = result.error ?: "That URL cannot be opened"
            return
        }
        status = null
        urlText = result.url
    }

    fun setInspect(next: Boolean) {
        inspectActive = next
        if (!next) {
            selectionCount = 0
            selectionLabels = emptyList()
            lastSnapshotGeneration = -1
            targetWarning = null
            canUndo = false
            vm.live.lastSnapshotJson = null
        }
        if (injectionReady) {
            host.evaluate("(function(){try{return window.XT?window.XT.setInspect($next):false}catch(e){return false}})()") {}
        }
    }

    fun chooseTool(next: String) {
        tool = next
        if (injectionReady) {
            host.evaluate(
                "(function(){try{return window.XT?window.XT.setTool(${JSONObject.quote(next)}):false}catch(e){return false}})()"
            ) {}
        }
    }

    fun toggleMulti() {
        multi = !multi
        if (injectionReady) {
            host.evaluate("(function(){try{return window.XT?window.XT.setMulti($multi):false}catch(e){return false}})()") {}
        }
    }

    fun clearSelection() {
        selectionCount = 0
        selectionLabels = emptyList()
        lastSnapshotGeneration = -1
        targetWarning = null
        vm.live.lastSnapshotJson = null
        if (injectionReady) {
            host.evaluate("(function(){try{window.XT&&window.XT.clearSelection();}catch(e){}})()") {}
        }
    }

    fun xtCall(expr: String) {
        if (!injectionReady) return
        host.evaluate(
            "(function(){try{return window.XT?window.XT.$expr:false}catch(e){return false}})()"
        ) {}
    }

    fun applySnapshot(active: Boolean, count: Int, snap: String?) {
        if (snap != null) {
            vm.updateInspection(active, count, snap)
            targetWarning = snapshotWarning(snap)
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

    // Renderer-crash recovery: replay the last URL into the fresh engine.
    LaunchedEffect(engineKey) {
        if (engineKey == 0) return@LaunchedEffect
        val url = recoveryUrl ?: host.lastLoadUrl.ifBlank { vm.lastUrl }
        recoveryUrl = null
        if (url.isNotBlank()) {
            loadUrl(url)
        } else {
            status = "Enter a URL above to start inspecting"
        }
    }

    // Page finished: persist URL, refresh live page, inject the inspector.
    val loadedAt = host.session.loadedAt
    LaunchedEffect(host, loadedAt) {
        val s = host.session
        if (s.loadedAt <= 0L || s.error != null || s.rendererCrashed) return@LaunchedEffect
        pageUrl = s.url
        urlText = s.url
        pageTitle = s.title
        vm.updateLivePage(projectId, s.url, s.title)
        vm.rememberLastUrl(s.url)
        if (inspectorScript.isNotBlank()) {
            val boot = "if(!window.XT){$inspectorScript}" +
                "try{${stateScript()}}catch(e){}"
            host.evaluate(boot) { injectionReady = true }
        } else {
            status = "Inspector asset is missing from this build"
        }
    }

    LaunchedEffect(host) {
        while (isActive) {
            delay(350)
            vm.takePendingHighlight()?.let { selector ->
                if (injectionReady) {
                    host.evaluate(
                        "(function(){try{return window.XT?window.XT.highlight(${JSONObject.quote(selector)}):false}catch(e){return false}})()"
                    ) {}
                }
            }
            // Structured bridge events (arrive off the main thread) drive
            // immediate selection-count updates and snapshot refreshes.
            val event = pendingInspectionEvent.getAndSet(null)
            if (event != null) {
                val eventCount = event.optInt("count", -1)
                val eventGen = event.optInt("generation", -1)
                if (eventCount >= 0) selectionCount = eventCount
                if (eventCount > 0 && eventGen != lastSnapshotGeneration) {
                    lastSnapshotGeneration = eventGen
                    host.evaluate(SNAPSHOT_SCRIPT) { snapRaw ->
                        applySnapshot(inspectActive, eventCount, decodeJsString(snapRaw))
                    }
                } else if (eventCount == 0) {
                    lastSnapshotGeneration = -1
                    selectionLabels = emptyList()
                    vm.live.lastSnapshotJson = null
                    vm.updateInspection(inspectActive, 0, null)
                    targetWarning = null
                }
            }
            host.evaluate(POLL_SCRIPT) { raw ->
                val text = decodeJsString(raw) ?: return@evaluate
                val info = runCatching { JSONObject(text) }.getOrNull() ?: return@evaluate
                val active = info.optBoolean("active", false)
                val count = info.optInt("count", 0)
                val generation = info.optInt("generation", -1)
                val url = info.optString("url", "")
                val title = info.optString("title", "")

                inspectActive = active
                selectionCount = count
                canUndo = info.optBoolean("can_undo", false)
                if (url.isNotBlank()) pageUrl = url
                if (title.isNotBlank()) pageTitle = title
                selectionLabels = readLabels(info.optJSONArray("labels"))
                vm.updateLivePage(projectId, url.ifBlank { pageUrl }, title.ifBlank { pageTitle })

                if (count > 0 && generation != lastSnapshotGeneration) {
                    lastSnapshotGeneration = generation
                    host.evaluate(SNAPSHOT_SCRIPT) { snapRaw ->
                        applySnapshot(active, count, decodeJsString(snapRaw))
                    }
                } else if (count == 0) {
                    vm.live.lastSnapshotJson = null
                    vm.updateInspection(active, 0, null)
                    targetWarning = null
                } else {
                    vm.updateInspection(active, count, null)
                }
            }
        }
    }

    BackHandler(enabled = true) {
        if (host.canGoBack()) host.goBack() else vm.back()
    }

    DisposableEffect(host) {
        onDispose {
            vm.clearLivePage()
            host.destroy()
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
                val snapshot = fetchScriptResult(host, SNAPSHOT_SCRIPT)
                if (snapshot.isNullOrBlank()) {
                    status = "Select at least one target first"
                    return@launch
                }
                val bitmap = if (appSettings.screenshots && screenshotOn) {
                    captureViewport(host.webView)
                } else {
                    null
                }
                val result = vm.saveCapture(
                    project = project,
                    mode = mode,
                    insertion = if (mode == "ADD") insertion else "",
                    snapshotJson = snapshot,
                    note = note,
                    instruction = instruction,
                    screenshot = bitmap,
                    priority = priority,
                    browserSessionId = browserSessionId
                )
                status = result.message
                if (result.ok) {
                    note = ""
                    instruction = ""
                    selectionCount = 0
                    selectionLabels = emptyList()
                    lastSnapshotGeneration = -1
                    targetWarning = null
                    canUndo = false
                    clearSelection()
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

    // Builds the current packet without persisting a capture; used by
    // Copy packet, Send to agent and the Advanced Details preview.
    suspend fun buildPreview(): String? {
        val snapshot = fetchScriptResult(host, SNAPSHOT_SCRIPT)
        if (snapshot.isNullOrBlank()) return null
        return vm.previewPacket(
            project = project,
            mode = mode,
            insertion = insertion,
            snapshotJson = snapshot,
            note = note,
            instruction = instruction,
            priority = priority,
            browserSessionId = browserSessionId
        )
    }

    fun copyPacket() {
        scope.launch {
            val packet = buildPreview()
            if (packet == null) {
                status = "Select at least one target first"
                return@launch
            }
            vm.copyText("XT Locator packet", packet)
            status = "Packet copied"
        }
    }

    fun sendPacket() {
        scope.launch {
            val packet = buildPreview()
            if (packet == null) {
                status = "Select at least one target first"
                return@launch
            }
            try {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, packet)
                    putExtra(Intent.EXTRA_SUBJECT, "XT Locator task packet")
                }
                context.startActivity(Intent.createChooser(send, "Send packet to agent"))
                status = "Pick an agent app, or use Copy packet"
            } catch (e: Exception) {
                status = "No app can receive the packet"
            }
        }
    }

    val session = host.session
    val pageError = session.error

    val suggestedTitle = run {
        val first = selectionLabels.firstOrNull() ?: ""
        if (first.isBlank()) {
            ""
        } else {
            val verb = when (mode) {
                "EDIT" -> "Edit"
                "FIX" -> "Fix"
                "ADD" -> "Add"
                else -> "Inspect"
            }
            "$verb ${first.take(60)}"
        }
    }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(
            title = project?.name ?: "Browser",
            subtitle = pageTitle.ifBlank { "Inspect a page, then select a target" },
            onBack = { vm.back() },
            actions = {
                TextButton(onClick = { host.reload() }) { Text("Reload") }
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
            FilterChip(
                selected = false,
                enabled = inspectActive && selectionCount == 1,
                onClick = { xtCall("cycle(\"parent\")") },
                label = { Text("Parent") }
            )
            FilterChip(
                selected = false,
                enabled = inspectActive && selectionCount == 1,
                onClick = { xtCall("cycle(\"child\")") },
                label = { Text("Child") }
            )
            TextButton(
                onClick = { xtCall("undo()") },
                enabled = inspectActive && canUndo
            ) {
                Text("Undo")
            }
            TextButton(onClick = { clearSelection() }, enabled = inspectActive) {
                Text("Clear")
            }
            if (session.isSecure) Pill("HTTPS", XtMint)
            if (session.isLocal) Pill("Local", XtBlue)
            if (pageUrl.startsWith("http://")) {
                Pill("HTTP unencrypted", XtAmber)
            }
            Pill(session.viewport.label, XtTextDim)
        }

        val hScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(hScroll),
                contentAlignment = Alignment.TopStart
            ) {
                key(engineKey) {
                    AndroidView(
                        factory = { host.webView },
                        modifier = Modifier
                            .width(session.viewport.cssPx.dp)
                            .fillMaxHeight()
                    )
                }
            }

            when {
                session.rendererCrashed -> Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                        ErrorState(
                            title = "Page renderer stopped",
                            body = "The website's renderer process crashed. " +
                                "This can happen on heavy pages. The page will reload in a fresh engine.",
                            retryLabel = "Reload page",
                            onRetry = {
                                recoveryUrl = session.url.ifBlank { vm.lastUrl }
                                engineKey++
                            }
                        )
                    }
                }

                pageError != null && !session.loading -> Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                        ErrorState(
                            title = "Page didn't load",
                            body = pageError.description + "\n" + pageError.url,
                            retryLabel = "Try again",
                            onRetry = { host.reload() }
                        )
                    }
                }
            }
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
                    MODE_OPTIONS.forEach { (value, label) ->
                        FilterChip(
                            selected = mode == value,
                            onClick = { mode = value },
                            label = { Text(label) }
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
                        "Page: " + pageTitle.ifBlank { pageUrl.ifBlank { "current page" } },
                        style = MaterialTheme.typography.labelSmall,
                        color = XtTextDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        selectionLabels.forEachIndexed { index, label ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .widthIn(max = 280.dp)
                                )
                                TextButton(
                                    onClick = { xtCall("removeAt($index)") },
                                    enabled = inspectActive
                                ) {
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }

                if (showFields) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Short title (optional)") }
                    )
                    if (note.isBlank() && suggestedTitle.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Suggested: $suggestedTitle",
                                style = MaterialTheme.typography.labelSmall,
                                color = XtTextDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { note = suggestedTitle }) {
                                Text("Use")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = instruction,
                        onValueChange = { instruction = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        label = { Text("What should change? (optional)") }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Priority",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PRIORITY_OPTIONS.forEach { (value, label) ->
                            FilterChip(
                                selected = priority == value,
                                onClick = { priority = value },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Include screenshot",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                if (appSettings.screenshots) {
                                    "Viewport image stored on this device only."
                                } else {
                                    "Disabled in Settings."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = screenshotOn && appSettings.screenshots,
                            enabled = appSettings.screenshots,
                            onCheckedChange = { screenshotOn = it }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showFields = !showFields }) {
                        Text(if (showFields) "Hide note" else "Note / instruction")
                    }
                    TextButton(onClick = { showAdvanced = !showAdvanced }) {
                        Text(if (showAdvanced) "Hide details" else "Advanced")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { saveCapture() }, enabled = !saving) {
                        Text(if (saving) "Saving…" else "Create task")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)
                ) {
                    TextButton(onClick = { copyPacket() }) { Text("Copy packet") }
                    TextButton(onClick = { sendPacket() }) { Text("Send to agent") }
                }

                if (showAdvanced) {
                    LaunchedEffect(
                        showAdvanced,
                        mode,
                        insertion,
                        note,
                        instruction,
                        priority,
                        selectionCount,
                        lastSnapshotGeneration
                    ) {
                        previewLoading = true
                        packetPreview = buildPreview()
                        previewLoading = false
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            when {
                                previewLoading -> "Building packet…"
                                packetPreview != null -> packetPreview!!
                                else -> "No packet yet — select at least one target."
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                targetWarning?.let { warning ->
                    Text(
                        warning,
                        style = MaterialTheme.typography.labelMedium,
                        color = XtAmber
                    )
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

/**
 * Validates a structured inspection event from the bridge.
 * Only `selection_changed` (schema v2) is accepted; anything else is
 * dropped so a compromised page cannot drive app state directly.
 */
private fun parseInspectionEvent(raw: String?): JSONObject? {
    if (raw.isNullOrBlank()) return null
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val type = obj.optString("type", "")
    if (type !in INSPECTION_EVENT_TYPES) return null
    if (obj.optInt("v", -1) != 2) return null
    return obj
}

/**
 * Returns an amber warning line when any target in the snapshot is
 * ambiguous or stale, else null.
 */
private fun snapshotWarning(snapshot: String): String? {
    val targets = runCatching { JSONObject(snapshot).optJSONArray("targets") }.getOrNull()
        ?: return null
    var ambiguous = 0
    var stale = 0
    for (i in 0 until targets.length()) {
        val t = targets.optJSONObject(i) ?: continue
        val conf = t.optJSONObject("confidence")
        if (conf != null && conf.optString("level", "") == "ambiguous") ambiguous++
        if (t.optBoolean("stale", false)) stale++
    }
    return when {
        ambiguous > 0 && stale > 0 ->
            "$ambiguous ambiguous, $stale stale target(s) — reselect before saving"
        ambiguous > 0 ->
            "$ambiguous ambiguous target(s) — locators may match multiple elements"
        stale > 0 ->
            "$stale stale target(s) — the page changed; reselect before saving"
        else -> null
    }
}

private val INSPECTION_EVENT_TYPES = setOf("selection_changed")

private suspend fun fetchScriptResult(host: WebViewHost, script: String): String? =
    suspendCancellableCoroutine { continuation ->
        host.evaluate(script) { raw ->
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

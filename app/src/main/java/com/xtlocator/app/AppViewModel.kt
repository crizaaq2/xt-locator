package com.xtlocator.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.webkit.WebSettings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xtlocator.app.data.AppSettings
import com.xtlocator.app.data.Capture
import com.xtlocator.app.data.CaptureStatus
import com.xtlocator.app.data.ImportResult
import com.xtlocator.app.data.Project
import com.xtlocator.app.data.XtlRepository
import com.xtlocator.app.locator.LocatorPacketBuilder
import com.xtlocator.app.locator.PromptBuilder
import com.xtlocator.app.mcp.McpServer
import com.xtlocator.app.security.UrlValidator
import com.xtlocator.app.ui.Screen
import com.xtlocator.app.ui.Tab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class McpStatus(
    val running: Boolean = false,
    val port: Int = 0,
    val error: String? = null
)

data class SaveCaptureResult(
    val ok: Boolean,
    val captureId: String? = null,
    val message: String = ""
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as XTLocatorApp).container
    private val prefs = container.prefs
    val repository: XtlRepository = container.repository
    val live = container.liveState

    private val _settings = MutableStateFlow(prefs.read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _screen = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val backStack = ArrayDeque<Screen>()

    private val _mcpStatus = MutableStateFlow(McpStatus())
    val mcpStatus: StateFlow<McpStatus> = _mcpStatus.asStateFlow()

    private var mcpServer: McpServer? = null

    init {
        viewModelScope.launch { repository.refresh() }
    }

    // ------------------------------------------------------------------ settings

    fun setTheme(value: String) {
        prefs.setTheme(value)
        _settings.value = prefs.read()
    }

    fun setViewport(value: String) {
        prefs.setViewport(value)
        _settings.value = prefs.read()
    }

    // ------------------------------------------------------- browser persistence

    /** Last visited page URL (persisted across restarts). */
    val lastUrl: String get() = prefs.getLastUrl()

    /** Persists [url] as the last visited page; only valid http(s) URLs are stored. */
    fun rememberLastUrl(url: String) {
        val result = UrlValidator.normalize(url)
        if (result.valid && result.url != prefs.getLastUrl()) {
            prefs.setLastUrl(result.url)
        }
    }

    fun setScreenshots(value: Boolean) {
        prefs.setScreenshots(value)
        _settings.value = prefs.read()
    }

    fun regenerateMcpToken(): String {
        val token = prefs.regenerateToken()
        _settings.value = prefs.read()
        if (_mcpStatus.value.running) {
            stopMcp()
            startMcp()
        }
        return token
    }

    fun mcpEndpoint(): String = "http://127.0.0.1:${_settings.value.mcpPort}/mcp"

    fun copyMcpToken(): String {
        copyToClipboard("XT Locator MCP token", _settings.value.mcpToken)
        return "MCP token copied"
    }

    // ---------------------------------------------------------------- navigation

    /** Last browser context, restored when the Browser tab is re-selected. */
    private var lastBrowser: Screen.Browser = Screen.Browser(null, null)

    private fun rememberBrowserContext() {
        (_screen.value as? Screen.Browser)?.let { lastBrowser = it }
    }

    fun navigate(next: Screen) {
        if (next == _screen.value) return
        rememberBrowserContext()
        backStack.addLast(_screen.value)
        _screen.value = next
    }

    fun back() {
        rememberBrowserContext()
        val previous = backStack.removeLastOrNull()
        _screen.value = previous ?: Screen.Home
    }

    /**
     * Bottom-nav tab switch: replaces the current screen, drops the detail stack
     * and restores the Browser tab's last context.
     */
    fun switchTab(tab: Tab) {
        rememberBrowserContext()
        val current = _screen.value
        val target = when (tab) {
            Tab.HOME -> Screen.Home
            Tab.BROWSER -> if (current is Screen.Browser) current else lastBrowser
            Tab.PROJECTS -> Screen.Projects
            Tab.ACTIVITY -> Screen.Activity
        }
        if (target == current) return
        backStack.clear()
        _screen.value = target
    }

    fun goHome() {
        rememberBrowserContext()
        backStack.clear()
        _screen.value = Screen.Home
    }

    fun openProject(project: Project) {
        viewModelScope.launch {
            repository.touchProject(project.id)
            val start = project.baseUrl.takeIf { it.isNotBlank() }
            navigate(Screen.Browser(project.id, start))
        }
    }

    // ------------------------------------------------------------------ projects

    suspend fun projectById(id: String): Project? = repository.getProject(id)

    fun saveProject(
        existing: Project?,
        name: String,
        baseUrl: String,
        notes: String,
        framework: String,
        styling: String,
        designTokens: String,
        codingRules: String,
        repoHint: String,
        onSaved: (String) -> Unit
    ) {
        val cleanName = name.trim().ifBlank { "Untitled project" }
        val now = System.currentTimeMillis()
        val project = Project(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = cleanName,
            baseUrl = baseUrl.trim(),
            notes = notes.trim(),
            framework = framework.trim(),
            styling = styling.trim(),
            designTokens = designTokens.trim(),
            codingRules = codingRules.trim(),
            repoHint = repoHint.trim(),
            createdAt = existing?.createdAt ?: now,
            lastOpenedAt = existing?.lastOpenedAt ?: now,
            archived = existing?.archived ?: false
        )
        viewModelScope.launch {
            repository.upsertProject(project)
            onSaved(project.id)
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            repository.deleteProject(id)
            if ((_screen.value as? Screen.Browser)?.projectId == id) {
                goHome()
            }
        }
    }

    // ------------------------------------------------------------------ captures

    fun captureById(id: String): Capture? = repository.captureNow(id)

    suspend fun loadCapture(id: String): Capture? = repository.getCapture(id)

    suspend fun saveCapture(
        project: Project?,
        mode: String,
        insertion: String,
        snapshotJson: String,
        note: String,
        instruction: String,
        screenshot: Bitmap?,
        priority: String = "normal",
        browserSessionId: String = ""
    ): SaveCaptureResult {
        if (mode !in setOf("EDIT", "FIX", "ADD", "INSPECT")) {
            return SaveCaptureResult(false, message = "Unknown capture mode")
        }
        if (snapshotJson.length > MAX_SNAPSHOT_CHARS) {
            return SaveCaptureResult(false, message = "Selection data is too large")
        }
        val snapshot = try {
            JSONObject(snapshotJson)
        } catch (e: Exception) {
            return SaveCaptureResult(false, message = "Could not read the selection snapshot")
        }
        val targets = snapshot.optJSONArray("targets")
        if (targets == null || targets.length() == 0) {
            return SaveCaptureResult(false, message = "Select at least one target first")
        }
        if (targets.length() > 50) {
            return SaveCaptureResult(false, message = "At most 50 targets per capture")
        }

        val id = UUID.randomUUID().toString()
        val screenshotPath = if (screenshot != null) {
            withContext(Dispatchers.IO) { saveScreenshot(id, screenshot) }
        } else null

        val app = getApplication<Application>()
        val result = LocatorPacketBuilder.build(
            captureId = id,
            project = project,
            mode = mode,
            insertion = insertion,
            snapshot = snapshot,
            note = note.trim(),
            instruction = instruction.trim(),
            appVersion = appVersion(app),
            webViewVersion = webViewVersion(app),
            androidSdk = Build.VERSION.SDK_INT,
            screenshotPath = screenshotPath,
            priority = priority,
            browserSessionId = browserSessionId
        ) ?: return SaveCaptureResult(false, message = "No targets to save")

        val capture = Capture(
            id = id,
            projectId = project?.id,
            url = result.pageUrl,
            action = mode,
            note = note.trim(),
            instruction = instruction.trim(),
            packetJson = result.packetJson,
            targetCount = result.targetCount,
            targetLabels = result.targetLabels.joinToString(" | "),
            status = CaptureStatus.NEW,
            createdAt = System.currentTimeMillis(),
            screenshotPath = screenshotPath,
            pageFingerprint = result.pageFingerprint
        )
        repository.insertCapture(capture)
        live.lastCaptureId = id
        live.lastSnapshotJson = null
        copyToClipboard("XT Locator packet", result.packetJson)
        return SaveCaptureResult(
            ok = true,
            captureId = id,
            message = "Saved ${result.targetCount} target(s) and copied the packet"
        )
    }

    fun copyCapturePacket(capture: Capture): String {
        copyToClipboard("XT Locator packet", capture.packetJson)
        return "Packet copied"
    }

    /**
     * Builds the packet for the current selection without persisting a
     * capture. Used by Copy Packet, Send to agent and the Advanced
     * Details preview. Returns null when the selection is not valid.
     */
    suspend fun previewPacket(
        project: Project?,
        mode: String,
        insertion: String,
        snapshotJson: String,
        note: String,
        instruction: String,
        priority: String,
        browserSessionId: String = ""
    ): String? {
        if (mode !in setOf("EDIT", "FIX", "ADD", "INSPECT")) return null
        if (snapshotJson.length > MAX_SNAPSHOT_CHARS) return null
        val snapshot = try {
            JSONObject(snapshotJson)
        } catch (e: Exception) {
            return null
        }
        val targets = snapshot.optJSONArray("targets")
        if (targets == null || targets.length() == 0 || targets.length() > 50) return null

        val app = getApplication<Application>()
        return LocatorPacketBuilder.build(
            captureId = "preview",
            project = project,
            mode = mode,
            insertion = if (mode == "ADD") insertion else "",
            snapshot = snapshot,
            note = note.trim(),
            instruction = instruction.trim(),
            appVersion = appVersion(app),
            webViewVersion = webViewVersion(app),
            androidSdk = Build.VERSION.SDK_INT,
            screenshotPath = null,
            priority = priority,
            browserSessionId = browserSessionId
        )?.packetJson
    }

    fun copyText(label: String, text: String) {
        copyToClipboard(label, text)
    }

    fun copyPrompt(capture: Capture): String {
        val prompt = PromptBuilder.build(capture, capture.packetJson)
        copyToClipboard("XT Locator prompt", prompt)
        return "AI prompt copied"
    }

    fun promptFor(capture: Capture): String = PromptBuilder.build(capture, capture.packetJson)

    fun updateCaptureStatus(id: String, status: String) {
        viewModelScope.launch { repository.updateCaptureStatus(id, status) }
    }

    fun deleteCapture(id: String) {
        viewModelScope.launch {
            repository.deleteCapture(id)
            if ((_screen.value as? Screen.CaptureDetail)?.captureId == id) back()
        }
    }

    // ---------------------------------------------------------------------- live

    fun updateLivePage(projectId: String?, url: String?, title: String?) {
        live.projectId = projectId
        live.url = url
        live.title = title
    }

    fun updateInspection(active: Boolean, count: Int, snapshotJson: String?) {
        live.inspecting = active
        live.selectionCount = count
        if (snapshotJson != null) live.lastSnapshotJson = snapshotJson
        if (count == 0 && !active) live.lastSnapshotJson = null
    }

    fun clearLivePage() {
        live.projectId = null
        live.url = null
        live.title = null
        live.inspecting = false
        live.selectionCount = 0
        live.lastSnapshotJson = null
    }

    fun takePendingHighlight(): String? {
        val value = live.pendingHighlightSelector
        if (value != null) live.pendingHighlightSelector = null
        return value
    }

    // ------------------------------------------------------------------- import/export

    suspend fun exportJsonTo(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val json = repository.exportAll()
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: return@withContext "Could not open the destination file"
            null
        } catch (e: Exception) {
            "Export failed: ${e.message}"
        }
    }

    suspend fun importJsonFrom(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        try {
            val text = getApplication<Application>().contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() }
                ?: return@withContext ImportResult(0, 0, "Could not open the selected file")
            repository.importAll(text)
        } catch (e: Exception) {
            ImportResult(0, 0, "Import failed: ${e.message}")
        }
    }

    suspend fun exportSkillTo(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val text = getApplication<Application>().assets
                .open("skill/xt-locator/SKILL.md").bufferedReader().use { it.readText() }
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: return@withContext "Could not open the destination file"
            null
        } catch (e: Exception) {
            "Skill export failed: ${e.message}"
        }
    }

    suspend fun clearAllData() = withContext(Dispatchers.IO) {
        repository.clearAll()
    }

    // ------------------------------------------------------------------------ MCP

    fun syncMcp() {
        val s = _settings.value
        if (s.mcpEnabled) startMcp() else stopMcp()
    }

    fun setMcpEnabled(enabled: Boolean) {
        prefs.setMcpEnabled(enabled)
        _settings.value = prefs.read()
        if (enabled) startMcp() else stopMcp()
    }

    fun setMcpPort(port: Int) {
        val clamped = port.coerceIn(1024, 65535)
        val wasEnabled = _settings.value.mcpEnabled
        stopMcp()
        prefs.setMcpPort(clamped)
        _settings.value = prefs.read()
        if (wasEnabled) startMcp()
    }

    fun startMcp() {
        if (mcpServer != null) return
        val s = _settings.value
        try {
            val server = McpServer(
                port = s.mcpPort,
                token = s.mcpToken,
                repo = repository,
                live = live,
                appVersion = appVersion(getApplication())
            )
            server.start(fi.iki.elonen.NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            mcpServer = server
            _mcpStatus.value = McpStatus(running = true, port = s.mcpPort)
        } catch (e: Exception) {
            mcpServer = null
            _mcpStatus.value = McpStatus(
                running = false,
                port = s.mcpPort,
                error = "Could not start on 127.0.0.1:${s.mcpPort}: ${e.message}"
            )
        }
    }

    fun stopMcp() {
        mcpServer?.stop()
        mcpServer = null
        val s = _settings.value
        _mcpStatus.value = McpStatus(running = false, port = s.mcpPort)
    }

    override fun onCleared() {
        stopMcp()
        super.onCleared()
    }

    // --------------------------------------------------------------------- helpers

    private fun copyToClipboard(label: String, text: String) {
        val cm = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun saveScreenshot(id: String, bitmap: Bitmap): String? {
        return try {
            val dir = File(getApplication<Application>().filesDir, "screenshots")
            if (!dir.exists()) dir.mkdirs()
            val target = if (bitmap.width > 1280) {
                val height = (bitmap.height * (1280f / bitmap.width)).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, 1280, height, true)
            } else bitmap
            val file = File(dir, "$id.jpg")
            FileOutputStream(file).use { out ->
                target.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (target !== bitmap) target.recycle()
            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    private fun appVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }

    private fun webViewVersion(context: Context): String = try {
        val ua = WebSettings.getDefaultUserAgent(context)
        Regex("Chrome/[0-9.]+").find(ua)?.value ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }

    private companion object {
        const val MAX_SNAPSHOT_CHARS = 2_000_000
    }
}

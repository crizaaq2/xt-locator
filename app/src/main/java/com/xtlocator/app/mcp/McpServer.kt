package com.xtlocator.app.mcp

import com.xtlocator.app.LiveState
import com.xtlocator.app.data.Capture
import com.xtlocator.app.data.Project
import com.xtlocator.app.data.XtlRepository
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject

/**
 * Small, loopback-only MCP endpoint.
 *
 * This is intentionally not the Version 4 cloud relay: it binds to 127.0.0.1 and
 * lives only while the Android app is in the foreground. It speaks JSON-RPC 2.0
 * over HTTP POST /mcp and exposes a read-mostly set of XT Locator tools.
 */
class McpServer(
    port: Int,
    private val token: String,
    private val repo: XtlRepository,
    private val live: LiveState,
    private val appVersion: String
) : NanoHTTPD("127.0.0.1", port) {

    override fun serve(session: IHTTPSession): Response {
        if (session.uri == "/health") {
            val body = JSONObject()
                .put("ok", true)
                .put("server", "xt-locator")
                .put("version", appVersion)
                .toString()
            return json(Response.Status.OK, body)
        }
        if (session.uri != "/mcp") {
            return json(
                Response.Status.NOT_FOUND,
                JSONObject().put("error", "Not found. MCP endpoint is POST /mcp").toString()
            )
        }
        if (session.method != Method.POST) {
            return json(
                Response.Status.METHOD_NOT_ALLOWED,
                JSONObject().put("error", "Use POST /mcp").toString()
            )
        }
        val auth = session.headers["authorization"]
        if (token.isNotBlank() && auth != "Bearer $token") {
            return json(
                Response.Status.UNAUTHORIZED,
                JSONObject().put("error", "Missing or invalid bearer token").toString()
            )
        }
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
        if (length > MAX_BODY_BYTES) {
            return json(
                Response.Status.PAYLOAD_TOO_LARGE,
                JSONObject().put("error", "Request body too large").toString()
            )
        }

        val body = try {
            val files = HashMap<String, String>()
            session.parseBody(files)
            files["postData"] ?: ""
        } catch (e: Exception) {
            return json(
                Response.Status.BAD_REQUEST,
                JSONObject().put("error", "Could not read request body: ${e.message}").toString()
            )
        }
        if (body.isBlank()) {
            return json(
                Response.Status.BAD_REQUEST,
                rpcError(null, -32700, "Empty request body").toString()
            )
        }

        val request = try {
            JSONObject(body)
        } catch (e: Exception) {
            return json(
                Response.Status.BAD_REQUEST,
                rpcError(null, -32700, "Parse error").toString()
            )
        }

        val id: Any? = if (request.has("id")) request.get("id") else null
        val method = request.optString("method", "")
        val params = request.optJSONObject("params") ?: JSONObject()

        if (method.startsWith("notifications/")) {
            return newFixedLengthResponse(Response.Status.ACCEPTED, "application/json", "")
        }

        val response: JSONObject = when (method) {
            "initialize" -> rpcResult(id, initializeResult(params))
            "ping" -> rpcResult(id, JSONObject())
            "tools/list" -> rpcResult(id, JSONObject().put("tools", toolDefinitions()))
            "tools/call" -> callTool(id, params)
            "" -> rpcError(id, -32600, "Missing method")
            else -> rpcError(id, -32601, "Unknown method: $method")
        }

        val text = response.toString()
        if (text.length > MAX_RESPONSE_CHARS) {
            return json(
                Response.Status.OK,
                rpcError(id, -32603, "Response too large; narrow the request").toString()
            )
        }
        return json(Response.Status.OK, text)
    }

    private fun initializeResult(params: JSONObject): JSONObject {
        val requested = params.optString("protocolVersion", "2025-03-26")
        return JSONObject().apply {
            put("protocolVersion", requested)
            put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
            put("serverInfo", JSONObject().apply {
                put("name", "xt-locator")
                put("version", appVersion)
            })
            put("instructions", "XT Locator exposes saved captures, project context and the active " +
                "browser page. Prefer xt_get_selected_targets for the current selection. " +
                "This endpoint is loopback-only and available while the app is in the foreground.")
        }
    }

    private fun callTool(id: Any?, params: JSONObject): JSONObject {
        val name = params.optString("name", "")
        val args = params.optJSONObject("arguments") ?: JSONObject()
        return try {
            val result: JSONObject = when (name) {
                "xt_get_status" -> xtGetStatus()
                "xt_get_active_page" -> xtGetActivePage()
                "xt_get_project_context" -> xtGetProjectContext(args)
                "xt_get_selected_targets" -> xtGetSelectedTargets()
                "xt_list_projects" -> xtListProjects()
                "xt_list_captures" -> xtListCaptures(args)
                "xt_get_capture" -> xtGetCapture(args)
                "xt_highlight_target" -> xtHighlightTarget(args)
                else -> return rpcError(id, -32602, "Unknown tool: $name")
            }
            rpcResult(id, JSONObject().apply {
                put("content", JSONArray().put(JSONObject().apply {
                    put("type", "text")
                    put("text", result.toString(2))
                }))
                put("isError", false)
            })
        } catch (e: Exception) {
            rpcResult(id, JSONObject().apply {
                put("content", JSONArray().put(JSONObject().apply {
                    put("type", "text")
                    put("text", "Error: ${e.message}")
                }))
                put("isError", true)
            })
        }
    }

    private fun xtGetStatus(): JSONObject {
        val active = !live.url.isNullOrBlank()
        val project = live.projectId?.let { repo.projectNow(it) }
        return JSONObject().apply {
            put("ok", true)
            put("app", "XT Locator Android")
            put("version", appVersion)
            put("device_bridge", JSONObject().apply {
                put("mode", "android-webview")
                put("foreground_only", true)
                put("paired", active)
            })
            put("cloud_relay", JSONObject().apply {
                put("configured", false)
                put("note", "This build exposes a loopback MCP endpoint only; the Version 4 cloud relay is not configured.")
            })
            put("active_page", JSONObject().apply {
                put("open", active)
                put("url", live.url ?: JSONObject.NULL)
                put("title", live.title ?: JSONObject.NULL)
                put("inspecting", live.inspecting)
                put("selection_count", live.selectionCount)
            })
            put("project", project?.let { JSONObject().put("id", it.id).put("name", it.name) } ?: JSONObject.NULL)
            put("last_capture_id", live.lastCaptureId ?: JSONObject.NULL)
            put("capture_count", repo.capturesNow().size)
            put("project_count", repo.projectsNow().size)
        }
    }

    private fun xtGetActivePage(): JSONObject {
        val url = live.url
        if (url.isNullOrBlank()) {
            return JSONObject().apply {
                put("open", false)
                put("message", "No page is open in the XT Locator browser.")
            }
        }
        val project = live.projectId?.let { repo.projectNow(it) }
        return JSONObject().apply {
            put("open", true)
            put("url", url)
            put("title", live.title ?: "")
            put("project", project?.let { JSONObject().put("id", it.id).put("name", it.name) } ?: JSONObject.NULL)
            put("inspecting", live.inspecting)
            put("selection_count", live.selectionCount)
            put("tab", "single")
            put("captured_at_epoch_ms", System.currentTimeMillis())
        }
    }

    private fun xtGetProjectContext(args: JSONObject): JSONObject {
        val requested = args.optString("project_id", "")
        val project: Project? = when {
            requested.isNotBlank() -> repo.projectNow(requested)
            !live.projectId.isNullOrBlank() -> repo.projectNow(live.projectId!!)
            else -> repo.projectsNow().firstOrNull()
        }
        if (project == null) {
            return JSONObject().apply {
                put("found", false)
                put("message", "No project matched. Create or import a project in XT Locator.")
            }
        }
        val captures = repo.capturesNow().filter { it.projectId == project.id }
        return JSONObject().apply {
            put("found", true)
            put("project", JSONObject().apply {
                put("id", project.id)
                put("name", project.name)
                put("base_url", project.baseUrl)
                put("notes", project.notes)
                put("framework", project.framework)
                put("styling", project.styling)
                put("design_tokens", project.designTokens)
                put("coding_rules", project.codingRules)
                put("repo_hint", project.repoHint)
                put("created_at", project.createdAt)
                put("last_opened_at", project.lastOpenedAt)
            })
            put("capture_count", captures.size)
            put("last_capture_id", captures.firstOrNull()?.id ?: JSONObject.NULL)
        }
    }

    private fun xtGetSelectedTargets(): JSONObject {
        val liveSnapshot = live.lastSnapshotJson
        if (!liveSnapshot.isNullOrBlank()) {
            val parsed = runCatching { JSONObject(liveSnapshot) }.getOrNull()
            if (parsed != null) {
                return JSONObject().apply {
                    put("found", (parsed.optJSONArray("targets")?.length() ?: 0) > 0)
                    put("source", "live_selection")
                    put("inspect_active", live.inspecting)
                    put("selection_count", live.selectionCount)
                    put("snapshot", parsed)
                }
            }
        }
        val lastCapture = live.lastCaptureId?.let { repo.captureNow(it) }
            ?: repo.capturesNow().firstOrNull()
        if (lastCapture != null) {
            val packet = runCatching { JSONObject(lastCapture.packetJson) }.getOrNull()
            return JSONObject().apply {
                put("found", (packet?.optJSONArray("targets")?.length() ?: 0) > 0)
                put("source", "last_capture")
                put("capture_id", lastCapture.id)
                put("targets", packet?.optJSONArray("targets") ?: JSONArray())
                put("note", "No live selection is available; returning the most recent saved capture.")
            }
        }
        return JSONObject().apply {
            put("found", false)
            put("message", "No selected targets. Open a page, enable Inspect, and select a target.")
        }
    }

    private fun xtListProjects(): JSONObject {
        val projects = JSONArray()
        repo.projectsNow().forEach { p ->
            projects.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("base_url", p.baseUrl)
                put("framework", p.framework)
                put("last_opened_at", p.lastOpenedAt)
                put("capture_count", repo.capturesNow().count { it.projectId == p.id })
            })
        }
        return JSONObject().apply {
            put("count", projects.length())
            put("projects", projects)
        }
    }

    private fun xtListCaptures(args: JSONObject): JSONObject {
        val projectId = args.optString("project_id", "")
        val limit = args.optInt("limit", 20).coerceIn(1, 100)
        val filtered = repo.capturesNow()
            .filter { projectId.isBlank() || it.projectId == projectId }
            .take(limit)
        val array = JSONArray()
        filtered.forEach { c ->
            array.put(JSONObject().apply {
                put("id", c.id)
                put("project_id", c.projectId ?: JSONObject.NULL)
                put("url", c.url)
                put("action", c.action)
                put("note", c.note)
                put("instruction", c.instruction)
                put("target_count", c.targetCount)
                put("status", c.status)
                put("created_at", c.createdAt)
                put("page_fingerprint", c.pageFingerprint)
            })
        }
        return JSONObject().apply {
            put("count", array.length())
            put("captures", array)
        }
    }

    private fun xtGetCapture(args: JSONObject): JSONObject {
        val id = args.optString("capture_id", "")
        val capture: Capture? = if (id.isNotBlank()) repo.captureNow(id) else repo.capturesNow().firstOrNull()
        if (capture == null) {
            return JSONObject().apply {
                put("found", false)
                put("message", "No matching capture.")
            }
        }
        val packet = runCatching { JSONObject(capture.packetJson) }.getOrNull()
        return JSONObject().apply {
            put("found", true)
            put("capture", JSONObject().apply {
                put("id", capture.id)
                put("project_id", capture.projectId ?: JSONObject.NULL)
                put("url", capture.url)
                put("action", capture.action)
                put("note", capture.note)
                put("instruction", capture.instruction)
                put("target_count", capture.targetCount)
                put("status", capture.status)
                put("created_at", capture.createdAt)
                put("page_fingerprint", capture.pageFingerprint)
                put("packet", packet ?: JSONObject.NULL)
            })
        }
    }

    private fun xtHighlightTarget(args: JSONObject): JSONObject {
        val selector = args.optString("selector", "")
        if (selector.isBlank() || selector.length > 500 || selector.any { it.code < 0x20 }) {
            return JSONObject().apply {
                put("queued", false)
                put("message", "Provide a CSS selector up to 500 characters.")
            }
        }
        if (!live.inspecting && live.url.isNullOrBlank()) {
            return JSONObject().apply {
                put("queued", false)
                put("message", "No active XT Locator page is open.")
            }
        }
        live.pendingHighlightSelector = selector
        return JSONObject().apply {
            put("queued", true)
            put("selector", selector)
            put("note", "The highlight runs on the next browser poll (about 300 ms).")
        }
    }

    private fun toolDefinitions(): JSONArray = JSONArray().apply {
        put(tool(
            "xt_get_status",
            "Return XT Locator app, bridge, MCP, project and active-page status.",
            JSONObject()
        ))
        put(tool(
            "xt_get_active_page",
            "Return the currently open browser page URL, title and inspection state.",
            JSONObject()
        ))
        put(tool(
            "xt_get_project_context",
            "Return the active or requested project's framework, styling, tokens, rules and capture count.",
            JSONObject().put("type", "object").put("properties", JSONObject().apply {
                put("project_id", JSONObject().put("type", "string"))
            })
        ))
        put(tool(
            "xt_get_selected_targets",
            "Return the live selected targets, or the most recent saved capture when no live selection exists.",
            JSONObject()
        ))
        put(tool("xt_list_projects", "List projects with capture counts.", JSONObject()))
        put(tool(
            "xt_list_captures",
            "List saved captures, newest first.",
            JSONObject().put("type", "object").put("properties", JSONObject().apply {
                put("project_id", JSONObject().put("type", "string"))
                put("limit", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 100))
            })
        ))
        put(tool(
            "xt_get_capture",
            "Return one saved capture, including its full locator packet.",
            JSONObject().put("type", "object").put("properties", JSONObject().apply {
                put("capture_id", JSONObject().put("type", "string"))
            })
        ))
        put(tool(
            "xt_highlight_target",
            "Queue a visible highlight for a CSS selector in the open XT Locator page.",
            JSONObject().put("type", "object").put("properties", JSONObject().apply {
                put("selector", JSONObject().put("type", "string"))
            }).put("required", JSONArray().put("selector"))
        ))
    }

    private fun tool(name: String, description: String, inputSchema: JSONObject): JSONObject =
        JSONObject().apply {
            put("name", name)
            put("description", description)
            put("inputSchema", if (inputSchema.length() == 0) {
                JSONObject().put("type", "object").put("properties", JSONObject())
            } else inputSchema)
        }

    private fun rpcResult(id: Any?, result: JSONObject): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id ?: JSONObject.NULL)
        put("result", result)
    }

    private fun rpcError(id: Any?, code: Int, message: String): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id ?: JSONObject.NULL)
        put("error", JSONObject().put("code", code).put("message", message))
    }

    private fun json(status: Response.Status, body: String): Response {
        val response = newFixedLengthResponse(status, "application/json", body)
        response.addHeader("Cache-Control", "no-store")
        return response
    }

    private companion object {
        const val MAX_BODY_BYTES = 1_048_576L
        const val MAX_RESPONSE_CHARS = 524_288
    }
}

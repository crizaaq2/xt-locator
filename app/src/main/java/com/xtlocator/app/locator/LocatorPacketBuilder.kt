package com.xtlocator.app.locator

import com.xtlocator.app.data.Project
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object LocatorPacketBuilder {

    const val SCHEMA_VERSION = "2.0"

    data class BuildResult(
        val packetJson: String,
        val pageFingerprint: String,
        val targetCount: Int,
        val targetLabels: List<String>,
        val pageUrl: String,
        val pageTitle: String
    )

    fun build(
        captureId: String,
        project: Project?,
        mode: String,
        insertion: String,
        snapshot: JSONObject,
        note: String,
        instruction: String,
        appVersion: String,
        webViewVersion: String,
        androidSdk: Int,
        screenshotPath: String?,
        priority: String = "normal",
        browserSessionId: String = "",
        now: Long = System.currentTimeMillis()
    ): BuildResult? {
        val rawTargets = snapshot.optJSONArray("targets")
        if (rawTargets == null || rawTargets.length() == 0) return null

        val targets = JSONArray()
        for (i in 0 until rawTargets.length()) {
            val t = rawTargets.optJSONObject(i) ?: continue
            targets.put(normalizeTarget(t))
        }
        if (targets.length() == 0) return null

        val page = enrichPage(snapshot.optJSONObject("page") ?: JSONObject())
        val pageUrl = page.optString("url", "")
        val pageTitle = page.optString("title", "")
        val fingerprint = fingerprint(pageUrl, pageTitle, targets)

        val packet = JSONObject().apply {
            put("schema", "xt-locator-capture")
            put("schema_version", SCHEMA_VERSION)
            put("capture_id", captureId)
            put("created_at", isoTimestamp(now))
            put("created_at_epoch_ms", now)
            put("mode", mode)
            put("insertion", insertion)
            put(
                "browser_session_id",
                if (browserSessionId.isBlank()) JSONObject.NULL else browserSessionId
            )

            put("project", JSONObject().apply {
                if (project == null) {
                    put("id", JSONObject.NULL)
                    put("name", JSONObject.NULL)
                    put("base_url", JSONObject.NULL)
                    put("framework", "")
                    put("styling", "")
                    put("design_tokens", "")
                    put("coding_rules", "")
                    put("repo_hint", "")
                    put("notes", "")
                } else {
                    put("id", project.id)
                    put("name", project.name)
                    put("base_url", project.baseUrl)
                    put("framework", project.framework)
                    put("styling", project.styling)
                    put("design_tokens", project.designTokens)
                    put("coding_rules", project.codingRules)
                    put("repo_hint", project.repoHint)
                    put("notes", project.notes)
                }
            })

            put("page", page)

            put("request", JSONObject().apply {
                put("action", mode.lowercase(Locale.US))
                if (note.isNotBlank()) put("title", note.take(200))
                put("instruction", instruction)
                put("priority", priority.lowercase(Locale.US).let {
                    if (it in setOf("low", "normal", "high")) it else "normal"
                })
            })

            put("evidence", JSONObject().apply {
                put("screenshot_ref", screenshotPath ?: JSONObject.NULL)
                put("screenshot_consent", screenshotPath != null)
            })

            put("action", JSONObject().apply {
                put("mode", mode)
                put("insertion", insertion)
                put("instruction", instruction)
                put("note", note)
            })
            put("targets", targets)
            put("page_fingerprint", fingerprint)
            put("screenshot_path", screenshotPath ?: JSONObject.NULL)

            put("environment", JSONObject().apply {
                put("app", "XT Locator Android")
                put("app_version", appVersion)
                put("android_sdk", androidSdk)
                put("webview", webViewVersion)
                put("bridge", "compose-webview-polling")
                put("network", "device")
            })

            put("privacy", JSONObject().apply {
                put("form_values_captured", false)
                put("input_values_captured", false)
                put("cookies_captured", false)
                put("storage_captured", false)
                put("note", "Only structural DOM metadata, locators, geometry and visible text are captured.")
            })

            put("limitations", JSONArray().apply {
                put("DOM selection is limited to the top-level document; cross-origin iframes are not inspected.")
                put("Packets may contain visible page text; review before sharing.")
            })
        }

        val labels = mutableListOf<String>()
        for (i in 0 until targets.length()) {
            val t = targets.optJSONObject(i) ?: continue
            val label = t.optString("label", "").ifBlank {
                t.optString("accessible_name", "").ifBlank {
                    t.optString("text", "").ifBlank { t.optString("tag", "target") }
                }
            }
            labels += label.take(80)
        }

        return BuildResult(
            packetJson = packet.toString(2),
            pageFingerprint = fingerprint,
            targetCount = targets.length(),
            targetLabels = labels,
            pageUrl = pageUrl,
            pageTitle = pageTitle
        )
    }

    /**
     * Deep-copies a snapshot target and fills the schema 2.0 normalized
     * fields while preserving every legacy field PromptBuilder, McpServer
     * and CaptureDetailScreen already read.
     */
    fun normalizeTarget(target: JSONObject): JSONObject {
        val out = JSONObject(target.toString())
        val kind = target.optString("kind", "element").ifBlank { "element" }

        if (out.optString("target_type").isBlank()) out.put("target_type", kind)
        if (!out.has("stable_xt_id")) out.put("stable_xt_id", target.optString("xt_id", ""))
        if (!out.has("existing_html_id")) out.put("existing_html_id", target.optString("html_id", ""))
        if (!out.has("runtime_target_id")) out.put("runtime_target_id", "")
        if (!out.has("selector_candidates")) out.put("selector_candidates", JSONArray())
        if (!out.has("ancestor_summary")) {
            out.put("ancestor_summary", ancestorSummary(target.optJSONArray("ancestors")))
        }

        val geometry = target.optJSONObject("geometry")
        val rect = geometry?.optJSONObject("rect")
        if (!out.has("rect_viewport") && rect != null) {
            out.put("rect_viewport", JSONObject(rect.toString()))
        }
        val pageRect = geometry?.optJSONObject("page_rect")
        if (!out.has("rect_document") && pageRect != null) {
            out.put("rect_document", JSONObject(pageRect.toString()))
        }

        if (out.optJSONObject("confidence") == null) {
            out.put("confidence", JSONObject().apply {
                put("level", "low")
                put("score", 0)
                put("basis", "no-locator-candidates")
            })
        }
        if (!out.has("stale")) out.put("stale", false)
        if (!out.has("stale_reasons")) out.put("stale_reasons", JSONArray())
        return out
    }

    private fun ancestorSummary(ancestors: JSONArray?): String {
        if (ancestors == null || ancestors.length() == 0) return ""
        val parts = mutableListOf<String>()
        for (i in 0 until ancestors.length()) {
            val a = ancestors.optJSONObject(i) ?: continue
            val tag = a.optString("tag", "")
            if (tag.isBlank()) continue
            val id = a.optString("id", "")
            parts += if (id.isBlank()) tag else "$tag#$id"
        }
        return parts.joinToString(" > ").take(300)
    }

    /**
     * Adds the schema 2.0 page fields (origin, route, scroll) to a copy of
     * the inspector's pageInfo without dropping any legacy page keys.
     */
    fun enrichPage(page: JSONObject): JSONObject {
        val out = JSONObject(page.toString())
        if (out.optString("origin").isBlank()) {
            out.put("origin", originOf(out.optString("url", "")))
        }
        if (out.optString("route").isBlank()) {
            out.put("route", routeOf(out.optString("url", "")))
        }
        if (!out.has("scroll")) {
            val viewport = out.optJSONObject("viewport")
            out.put("scroll", JSONObject().apply {
                put("x", viewport?.optInt("scroll_x", 0) ?: 0)
                put("y", viewport?.optInt("scroll_y", 0) ?: 0)
            })
        }
        return out
    }

    fun originOf(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = java.net.URI(url)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return ""
            val host = uri.host ?: return ""
            val port = uri.port
            if (port == -1 || port == defaultPort(scheme)) {
                "$scheme://$host"
            } else {
                "$scheme://$host:$port"
            }
        } catch (e: Exception) {
            ""
        }
    }

    fun routeOf(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = java.net.URI(url)
            val path = uri.path ?: ""
            if (path.isEmpty()) "/" else path
        } catch (e: Exception) {
            ""
        }
    }

    private fun defaultPort(scheme: String): Int = when (scheme) {
        "http" -> 80
        "https" -> 443
        "ws" -> 80
        "wss" -> 443
        else -> -1
    }

    fun fingerprint(pageUrl: String, pageTitle: String, targets: JSONArray): String {
        val sb = StringBuilder()
        sb.append(pageUrl).append('|').append(pageTitle)
        for (i in 0 until targets.length()) {
            val t = targets.optJSONObject(i) ?: continue
            sb.append('|')
                .append(t.optString("kind"))
                .append(':')
                .append(t.optString("tag"))
                .append(':')
                .append(t.optString("accessible_name"))
                .append(':')
                .append(t.optJSONObject("locators")?.optString("css"))
                .append(':')
                .append(t.optJSONObject("geometry")?.optJSONObject("rect")?.optInt("width"))
                .append('x')
                .append(t.optJSONObject("geometry")?.optJSONObject("rect")?.optInt("height"))
        }
        return sha256(sb.toString())
    }

    fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isoTimestamp(epochMs: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(epochMs))
    }
}

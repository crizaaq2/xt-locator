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
        now: Long = System.currentTimeMillis()
    ): BuildResult? {
        val targets = snapshot.optJSONArray("targets")
        if (targets == null || targets.length() == 0) return null

        val page = snapshot.optJSONObject("page") ?: JSONObject()
        val pageUrl = page.optString("url", "")
        val pageTitle = page.optString("title", "")
        val fingerprint = fingerprint(pageUrl, pageTitle, targets)

        val packet = JSONObject().apply {
            put("schema", "xt-locator-capture")
            put("schema_version", "1.0")
            put("capture_id", captureId)
            put("created_at", isoTimestamp(now))
            put("created_at_epoch_ms", now)
            put("mode", mode)
            put("insertion", insertion)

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

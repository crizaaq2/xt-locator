package com.xtlocator.app.locator

import com.xtlocator.app.data.Capture
import org.json.JSONObject

object PromptBuilder {

    fun build(capture: Capture, prettyPacket: String): String {
        val packet = runCatching { JSONObject(capture.packetJson) }.getOrDefault(JSONObject())
        val project = packet.optJSONObject("project") ?: JSONObject()
        val page = packet.optJSONObject("page") ?: JSONObject()
        val targets = packet.optJSONArray("targets")
        val mode = capture.action

        val sb = StringBuilder()
        sb.appendLine("You are working on an existing, production web application. Make the requested change inside the existing codebase.")
        sb.appendLine()
        sb.appendLine("## Task")
        sb.appendLine("Mode: $mode")
        sb.appendLine("Target page: ${capture.url}")
        if (capture.instruction.isNotBlank()) {
            sb.appendLine("Instruction: ${capture.instruction}")
        } else {
            sb.appendLine("Instruction: Apply the ${mode.lowercase()} described by the captured targets.")
        }
        if (capture.note.isNotBlank()) {
            sb.appendLine("Reviewer note: ${capture.note}")
        }
        sb.appendLine()

        if (!project.isNull("id")) {
            sb.appendLine("## Project context")
            sb.appendLine("- Project: ${project.optString("name")}")
            if (project.optString("base_url").isNotBlank()) sb.appendLine("- Base URL: ${project.optString("base_url")}")
            if (project.optString("framework").isNotBlank()) sb.appendLine("- Framework: ${project.optString("framework")}")
            if (project.optString("styling").isNotBlank()) sb.appendLine("- Styling system: ${project.optString("styling")}")
            if (project.optString("repo_hint").isNotBlank()) sb.appendLine("- Repository/path hints: ${project.optString("repo_hint")}")
            if (project.optString("design_tokens").isNotBlank()) {
                sb.appendLine("- Design tokens:")
                sb.appendLine(project.optString("design_tokens"))
            }
            if (project.optString("coding_rules").isNotBlank()) {
                sb.appendLine("- Project rules:")
                sb.appendLine(project.optString("coding_rules"))
            }
            if (project.optString("notes").isNotBlank()) {
                sb.appendLine("- Notes:")
                sb.appendLine(project.optString("notes"))
            }
            sb.appendLine()
        }

        sb.appendLine("## Captured targets")
        sb.appendLine("Page title: ${page.optString("title")}")
        sb.appendLine("Viewport: ${page.optJSONObject("viewport")?.optInt("width")}x${page.optJSONObject("viewport")?.optInt("height")} @ ${page.optJSONObject("viewport")?.optDouble("dpr", 1.0)}x")
        if (targets != null) {
            for (i in 0 until targets.length()) {
                val t = targets.optJSONObject(i) ?: continue
                val locators = t.optJSONObject("locators") ?: JSONObject()
                val rect = t.optJSONObject("geometry")?.optJSONObject("rect") ?: JSONObject()
                sb.appendLine()
                sb.appendLine("### Target ${i + 1}: ${t.optString("label", t.optString("tag", "target"))}")
                sb.appendLine("- Kind: ${t.optString("kind")}")
                sb.appendLine("- Tag: ${t.optString("tag")}")
                if (t.optString("role").isNotBlank()) sb.appendLine("- Role: ${t.optString("role")}")
                if (t.optString("accessible_name").isNotBlank()) sb.appendLine("- Accessible name: ${t.optString("accessible_name")}")
                if (t.optString("text").isNotBlank()) sb.appendLine("- Visible text: ${t.optString("text")}")
                sb.appendLine("- CSS selector: ${locators.optString("css")}")
                sb.appendLine("- XPath: ${locators.optString("xpath")}")
                sb.appendLine("- Box: ${rect.optInt("x")},${rect.optInt("y")} ${rect.optInt("width")}x${rect.optInt("height")}")
                val attrs = t.optJSONObject("attributes")
                if (attrs != null && attrs.length() > 0) {
                    sb.appendLine("- Attributes: ${attrs.toString()}")
                }
                val domPath = t.optJSONArray("dom_path")
                if (domPath != null) sb.appendLine("- DOM path: ${domPath.toString()}")
                val ancestors = t.optJSONArray("ancestors")
                if (ancestors != null && ancestors.length() > 0) {
                    sb.appendLine("- Ancestors: ${ancestors.toString()}")
                }
                val siblings = t.optJSONArray("nearby_siblings")
                if (siblings != null && siblings.length() > 0) {
                    sb.appendLine("- Nearby siblings: ${siblings.toString()}")
                }
                val style = t.optJSONObject("computed_style")
                if (style != null && style.length() > 0) {
                    sb.appendLine("- Computed style subset: ${style.toString()}")
                }
                sb.appendLine("- Fingerprint: ${t.optString("fingerprint")}")
            }
        }
        sb.appendLine()
        sb.appendLine("## Change semantics")
        sb.appendLine(insertionSemantics(capture.action, packet.optString("insertion", "inside")))
        sb.appendLine()
        sb.appendLine("## Rules")
        sb.appendLine("1. Work inside the existing application structure. Reuse the project's framework, components, styling system and conventions.")
        sb.appendLine("2. Do not replace the whole page, rebuild the app from scratch, or introduce placeholder/temporary markup.")
        sb.appendLine("3. Use the captured locators as strong evidence, but verify them against the current source because the page may have changed.")
        sb.appendLine("4. Preserve existing behavior, accessibility, keyboard support and responsive layout.")
        sb.appendLine("5. Keep the change minimal and consistent with surrounding code. No new dependencies unless necessary.")
        sb.appendLine("6. After editing, verify the page at mobile (about 390px wide) and desktop (about 1280px wide) sizes.")
        sb.appendLine("7. Report exactly which files changed and what was verified. If the target cannot be found, say so instead of guessing.")
        sb.appendLine()
        sb.appendLine("## Capture packet (JSON)")
        sb.appendLine("```json")
        sb.appendLine(prettyPacket)
        sb.appendLine("```")
        return sb.toString()
    }

    private fun insertionSemantics(mode: String, insertion: String): String = when (mode) {
        "EDIT" -> "Modify the captured element(s) in place. Preserve identity, structure and behavior unless the instruction says otherwise."
        "FIX" -> "Fix the defect visible in the captured element(s). Keep the public interface and surrounding layout stable."
        "INSPECT" -> "Inspect and report on the captured element(s). Do not modify the page; describe structure, state and any issues found."
        "ADD" -> when (insertion) {
            "before" -> "Insert the new UI immediately before the captured element."
            "after" -> "Insert the new UI immediately after the captured element."
            "replace" -> "Replace the captured element with the new UI while preserving its role in the layout."
            "overlay" -> "Add the new UI as an overlay anchored to the captured element, without changing document flow."
            "empty-region" -> "Insert the new UI into the captured empty region and match the surrounding layout rhythm."
            "approximate-point" -> "Insert the new UI near the captured point. Confirm the intended container before editing."
            else -> "Insert the new UI inside the captured element at a sensible position."
        }
        else -> "Apply the requested change to the captured element(s)."
    }
}

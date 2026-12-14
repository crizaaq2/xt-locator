package com.xtlocator.app.locator

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorPacketBuilderTest {

    private fun elementTarget(): JSONObject = JSONObject(
        """
        {
          "kind": "element",
          "tag": "button",
          "role": "button",
          "accessible_name": "Save",
          "label": "Save button",
          "text": "Save",
          "xt_id": "xt-7",
          "html_id": "save-btn",
          "runtime_target_id": "rt-1",
          "selector_candidates": ["#save-btn"],
          "confidence": {"level": "medium", "score": 2, "basis": "html-id"},
          "stale": false,
          "stale_reasons": [],
          "locators": {"css": "#save-btn", "xpath": "//button[@id='save-btn']"},
          "geometry": {
            "rect": {"x": 4, "y": 8, "width": 120, "height": 40},
            "page_rect": {"x": 4, "y": 108, "width": 120, "height": 40}
          },
          "ancestors": [{"tag": "div", "id": "form"}],
          "dom_path": ["body", "div#form"],
          "attributes": {"type": "button"},
          "computed_style": {},
          "nearby_siblings": [],
          "fingerprint": "abc123"
        }
        """.trimIndent()
    )

    private fun snapshot(vararg targets: JSONObject): JSONObject = JSONObject().apply {
        put(
            "page",
            JSONObject(
                """
                {
                  "url": "https://example.com:8443/a/b?x=1",
                  "title": "Example",
                  "route": "/a/b",
                  "viewport": {"width": 390, "height": 844, "dpr": 3, "scroll_x": 0, "scroll_y": 120}
                }
                """.trimIndent()
            )
        )
        put("targets", org.json.JSONArray().apply { targets.forEach { put(it) } })
    }

    private fun build(
        snapshot: JSONObject,
        mode: String = "EDIT",
        insertion: String = "",
        note: String = "",
        instruction: String = "",
        screenshotPath: String? = null,
        priority: String = "normal",
        browserSessionId: String = ""
    ): LocatorPacketBuilder.BuildResult =
        LocatorPacketBuilder.build(
            captureId = "cap-1",
            project = null,
            mode = mode,
            insertion = insertion,
            snapshot = snapshot,
            note = note,
            instruction = instruction,
            appVersion = "1.0",
            webViewVersion = "120",
            androidSdk = 35,
            screenshotPath = screenshotPath,
            priority = priority,
            browserSessionId = browserSessionId,
            now = 1_700_000_000_000L
        ) ?: error("build returned null")

    @Test
    fun schemaVersionIsTwoPointZero() {
        val packet = JSONObject(build(snapshot(elementTarget())).packetJson)
        assertEquals("2.0", packet.optString("schema_version"))
        assertEquals("xt-locator-capture", packet.optString("schema"))
    }

    @Test
    fun requestBlockCarriesLowercaseAction() {
        val result = build(
            snapshot(elementTarget()),
            mode = "EDIT",
            note = "Fix the save button",
            instruction = "Make it mint green"
        )
        val packet = JSONObject(result.packetJson)
        val request = packet.optJSONObject("request")
        assertNotNull(request)
        assertEquals("edit", request!!.optString("action"))
        assertEquals("Fix the save button", request.optString("title"))
        assertEquals("Make it mint green", request.optString("instruction"))
        assertEquals("normal", request.optString("priority"))
    }

    @Test
    fun requestTitleOmittedWhenNoteBlank() {
        val packet = JSONObject(build(snapshot(elementTarget()), mode = "FIX").packetJson)
        val request = packet.optJSONObject("request")
        assertNotNull(request)
        assertEquals("fix", request!!.optString("action"))
        assertFalse(request.has("title"))
    }

    @Test
    fun pageCarriesOriginRouteScroll() {
        val packet = JSONObject(build(snapshot(elementTarget())).packetJson)
        val page = packet.optJSONObject("page")
        assertNotNull(page)
        assertEquals("https://example.com:8443", page!!.optString("origin"))
        assertEquals("/a/b", page.optString("route"))
        val scroll = page.optJSONObject("scroll")
        assertNotNull(scroll)
        assertEquals(0, scroll!!.optInt("x"))
        assertEquals(120, scroll.optInt("y"))
        // Legacy page keys survive for existing consumers.
        assertEquals("Example", page.optString("title"))
        assertEquals(390, page.optJSONObject("viewport")!!.optInt("width"))
    }

    @Test
    fun originOfStripsDefaultPort() {
        assertEquals("https://example.com", LocatorPacketBuilder.originOf("https://example.com/path"))
        assertEquals("http://example.com", LocatorPacketBuilder.originOf("http://example.com:80/"))
        assertEquals("", LocatorPacketBuilder.originOf("not a url"))
    }

    @Test
    fun targetsExposeNormalizedLocatorFields() {
        val packet = JSONObject(build(snapshot(elementTarget())).packetJson)
        val target = packet.optJSONArray("targets")!!.optJSONObject(0)!!
        assertEquals("element", target.optString("target_type"))
        assertEquals("xt-7", target.optString("stable_xt_id"))
        assertEquals("save-btn", target.optString("existing_html_id"))
        assertEquals("rt-1", target.optString("runtime_target_id"))
        assertTrue(target.has("selector_candidates"))
        assertEquals("div#form", target.optString("ancestor_summary"))
        assertNotNull(target.optJSONObject("rect_viewport"))
        assertNotNull(target.optJSONObject("rect_document"))
        assertEquals(120, target.optJSONObject("rect_viewport")!!.optInt("width"))
        assertNotNull(target.optJSONObject("confidence"))
        assertFalse(target.optBoolean("stale", true))
        // Legacy fields PromptBuilder/McpServer read are preserved.
        assertEquals("element", target.optString("kind"))
        assertEquals("button", target.optString("tag"))
        assertEquals("Save", target.optString("accessible_name"))
        assertEquals("#save-btn", target.optJSONObject("locators")!!.optString("css"))
        assertEquals(4, target.optJSONObject("geometry")!!.optJSONObject("rect")!!.optInt("x"))
        assertNotNull(target.optJSONObject("attributes"))
        assertEquals("abc123", target.optString("fingerprint"))
    }

    @Test
    fun regionTargetGainsNormalizedDefaults() {
        val region = JSONObject(
            """
            {
              "kind": "region",
              "tag": "div",
              "label": "Region 300x200",
              "locators": {"css": "", "xpath": ""},
              "geometry": {
                "rect": {"x": 10, "y": 20, "width": 300, "height": 200},
                "page_rect": {"x": 10, "y": 120, "width": 300, "height": 200}
              }
            }
            """.trimIndent()
        )
        val packet = JSONObject(build(snapshot(region)).packetJson)
        val target = packet.optJSONArray("targets")!!.optJSONObject(0)!!
        assertEquals("region", target.optString("target_type"))
        assertEquals("", target.optString("stable_xt_id"))
        assertEquals("low", target.optJSONObject("confidence")!!.optString("level"))
        assertFalse(target.optBoolean("stale", true))
        assertEquals(300, target.optJSONObject("rect_viewport")!!.optInt("width"))
    }

    @Test
    fun evidenceBlockReportsNoConsentWhenScreenshotAbsent() {
        val packet = JSONObject(build(snapshot(elementTarget())).packetJson)
        val evidence = packet.optJSONObject("evidence")
        assertNotNull(evidence)
        assertTrue(evidence!!.isNull("screenshot_ref"))
        assertFalse(evidence.optBoolean("screenshot_consent", true))
    }

    @Test
    fun evidenceBlockReportsConsentWhenScreenshotPresent() {
        val packet = JSONObject(
            build(snapshot(elementTarget()), screenshotPath = "/tmp/shot.png").packetJson
        )
        val evidence = packet.optJSONObject("evidence")
        assertEquals("/tmp/shot.png", evidence!!.optString("screenshot_ref"))
        assertTrue(evidence.optBoolean("screenshot_consent", false))
    }

    @Test
    fun insertionSurvivesForAddModeAndClearsOtherwise() {
        val addPacket = JSONObject(
            build(snapshot(elementTarget()), mode = "ADD", insertion = "empty-region").packetJson
        )
        assertEquals("empty-region", addPacket.optString("insertion"))
        assertEquals("empty-region", addPacket.optJSONObject("action")!!.optString("insertion"))
        assertEquals("add", addPacket.optJSONObject("request")!!.optString("action"))

        val editPacket = JSONObject(build(snapshot(elementTarget()), mode = "EDIT").packetJson)
        assertEquals("", editPacket.optString("insertion"))
        assertEquals("EDIT", editPacket.optJSONObject("action")!!.optString("mode"))
    }

    @Test
    fun browserSessionIdIsPassedThroughOrNull() {
        val withId = JSONObject(
            build(snapshot(elementTarget()), browserSessionId = "sess-42").packetJson
        )
        assertEquals("sess-42", withId.optString("browser_session_id"))
        val withoutId = JSONObject(build(snapshot(elementTarget())).packetJson)
        assertTrue(withoutId.isNull("browser_session_id"))
    }

    @Test
    fun priorityIsPassedThroughWhenKnown() {
        listOf("low", "normal", "high").forEach { value ->
            val packet = JSONObject(build(snapshot(elementTarget()), priority = value).packetJson)
            assertEquals(value, packet.optJSONObject("request")!!.optString("priority"))
        }
    }

    @Test
    fun unknownPriorityFallsBackToNormal() {
        val packet = JSONObject(
            build(snapshot(elementTarget()), priority = "urgent-now").packetJson
        )
        assertEquals("normal", packet.optJSONObject("request")!!.optString("priority"))
    }

    @Test
    fun inspectModeRoundTripsInPacket() {
        val packet = JSONObject(build(snapshot(elementTarget()), mode = "INSPECT").packetJson)
        assertEquals("INSPECT", packet.optString("mode"))
        assertEquals("inspect", packet.optJSONObject("request")!!.optString("action"))
        assertEquals("INSPECT", packet.optJSONObject("action")!!.optString("mode"))
        assertEquals("", packet.optString("insertion"))
    }

    @Test
    fun sampleCliParsesBuilderOutput() {
        val packet = JSONObject(build(snapshot(elementTarget()), mode = "INSPECT", priority = "high").packetJson)
        assertEquals("2.0", packet.optString("schema_version"))
        assertTrue(packet.optJSONArray("targets")!!.length() > 0)
        assertEquals("xt-locator-capture", packet.optString("schema"))
    }

    @Test
    fun emptyTargetsReturnsNull() {
        val empty = JSONObject().apply {
            put("page", JSONObject().put("url", "https://example.com"))
            put("targets", org.json.JSONArray())
        }
        assertNull(
            LocatorPacketBuilder.build(
                captureId = "c",
                project = null,
                mode = "EDIT",
                insertion = "",
                snapshot = empty,
                note = "",
                instruction = "",
                appVersion = "1",
                webViewVersion = "1",
                androidSdk = 35,
                screenshotPath = null
            )
        )
    }

    @Test
    fun fingerprintIsStableForIdenticalInputs() {
        val a = build(snapshot(elementTarget())).packetJson
        val b = build(snapshot(elementTarget())).packetJson
        assertEquals(
            JSONObject(a).optString("page_fingerprint"),
            JSONObject(b).optString("page_fingerprint")
        )
    }
}

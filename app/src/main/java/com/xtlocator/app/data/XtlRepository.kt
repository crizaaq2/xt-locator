package com.xtlocator.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class XtlRepository(private val helper: XtlDatabase) {

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val _captures = MutableStateFlow<List<Capture>>(emptyList())
    val captures: StateFlow<List<Capture>> = _captures.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _projects.value = queryProjects()
        _captures.value = queryCaptures(null)
    }

    suspend fun refreshProjects() = withContext(Dispatchers.IO) {
        _projects.value = queryProjects()
    }

    suspend fun refreshCaptures() = withContext(Dispatchers.IO) {
        _captures.value = queryCaptures(null)
    }

    fun projectNow(id: String): Project? = _projects.value.firstOrNull { it.id == id }

    fun captureNow(id: String): Capture? = _captures.value.firstOrNull { it.id == id }

    fun projectsNow(): List<Project> = _projects.value

    fun capturesNow(): List<Capture> = _captures.value

    suspend fun getProject(id: String): Project? = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            "projects", null, "id = ?", arrayOf(id), null, null, null
        ).use { c -> if (c.moveToFirst()) c.toProject() else null }
    }

    suspend fun getCapture(id: String): Capture? = withContext(Dispatchers.IO) {
        helper.readableDatabase.query(
            "captures", null, "id = ?", arrayOf(id), null, null, null
        ).use { c -> if (c.moveToFirst()) c.toCapture() else null }
    }

    suspend fun upsertProject(project: Project) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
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
            put("archived", if (project.archived) 1 else 0)
        }
        helper.writableDatabase.insertWithOnConflict(
            "projects", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
        _projects.value = queryProjects()
    }

    suspend fun touchProject(id: String) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put("last_opened_at", System.currentTimeMillis()) }
        helper.writableDatabase.update("projects", values, "id = ?", arrayOf(id))
        _projects.value = queryProjects()
    }

    suspend fun deleteProject(id: String) = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("captures", "project_id = ?", arrayOf(id))
            db.delete("projects", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _projects.value = queryProjects()
        _captures.value = queryCaptures(null)
    }

    suspend fun insertCapture(capture: Capture) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("id", capture.id)
            put("project_id", capture.projectId)
            put("url", capture.url)
            put("action", capture.action)
            put("note", capture.note)
            put("instruction", capture.instruction)
            put("packet_json", capture.packetJson)
            put("target_count", capture.targetCount)
            put("target_labels", capture.targetLabels)
            put("status", capture.status)
            put("created_at", capture.createdAt)
            put("screenshot_path", capture.screenshotPath)
            put("page_fingerprint", capture.pageFingerprint)
        }
        helper.writableDatabase.insertWithOnConflict(
            "captures", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
        _captures.value = queryCaptures(null)
    }

    suspend fun updateCaptureStatus(id: String, status: String) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put("status", status) }
        helper.writableDatabase.update("captures", values, "id = ?", arrayOf(id))
        _captures.value = queryCaptures(null)
    }

    suspend fun deleteCapture(id: String) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete("captures", "id = ?", arrayOf(id))
        _captures.value = queryCaptures(null)
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete("captures", null, null)
        helper.writableDatabase.delete("projects", null, null)
        _projects.value = emptyList()
        _captures.value = emptyList()
    }

    suspend fun exportAll(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("schema", "xt-locator-export")
        root.put("version", 1)
        root.put("exported_at", System.currentTimeMillis())
        val projectsArray = JSONArray()
        queryProjects().forEach { p ->
            projectsArray.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("base_url", p.baseUrl)
                put("notes", p.notes)
                put("framework", p.framework)
                put("styling", p.styling)
                put("design_tokens", p.designTokens)
                put("coding_rules", p.codingRules)
                put("repo_hint", p.repoHint)
                put("created_at", p.createdAt)
                put("last_opened_at", p.lastOpenedAt)
                put("archived", p.archived)
            })
        }
        val capturesArray = JSONArray()
        queryCaptures(null).forEach { c ->
            val packet = runCatching { JSONObject(c.packetJson) }.getOrNull()
            capturesArray.put(JSONObject().apply {
                put("id", c.id)
                put("project_id", c.projectId ?: JSONObject.NULL)
                put("url", c.url)
                put("action", c.action)
                put("note", c.note)
                put("instruction", c.instruction)
                put("target_count", c.targetCount)
                put("target_labels", c.targetLabels)
                put("status", c.status)
                put("created_at", c.createdAt)
                put("screenshot_path", c.screenshotPath ?: JSONObject.NULL)
                put("page_fingerprint", c.pageFingerprint)
                put("packet", packet ?: JSONObject.NULL)
            })
        }
        root.put("projects", projectsArray)
        root.put("captures", capturesArray)
        root.toString(2)
    }

    suspend fun importAll(json: String): ImportResult = withContext(Dispatchers.IO) {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            return@withContext ImportResult(0, 0, "Not valid JSON: ${e.message}")
        }
        val schema = root.optString("schema")
        if (schema != "xt-locator-export") {
            return@withContext ImportResult(0, 0, "Unsupported export schema: '$schema'")
        }
        var projectCount = 0
        var captureCount = 0
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val projectsArray = root.optJSONArray("projects") ?: JSONArray()
            for (i in 0 until projectsArray.length()) {
                val o = projectsArray.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { return@withContext ImportResult(projectCount, captureCount, "Project $i is missing an id") }
                val name = o.optString("name").ifBlank { "Imported project" }
                val now = System.currentTimeMillis()
                val values = ContentValues().apply {
                    put("id", id)
                    put("name", name)
                    put("base_url", o.optString("base_url"))
                    put("notes", o.optString("notes"))
                    put("framework", o.optString("framework"))
                    put("styling", o.optString("styling"))
                    put("design_tokens", o.optString("design_tokens"))
                    put("coding_rules", o.optString("coding_rules"))
                    put("repo_hint", o.optString("repo_hint"))
                    put("created_at", o.optLong("created_at", now))
                    put("last_opened_at", o.optLong("last_opened_at", now))
                    put("archived", if (o.optBoolean("archived", false)) 1 else 0)
                }
                db.insertWithOnConflict("projects", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                projectCount++
            }
            val capturesArray = root.optJSONArray("captures") ?: JSONArray()
            for (i in 0 until capturesArray.length()) {
                val o = capturesArray.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { return@withContext ImportResult(projectCount, captureCount, "Capture $i is missing an id") }
                val packet = o.optJSONObject("packet")
                if (packet == null) {
                    return@withContext ImportResult(projectCount, captureCount, "Capture $i has no packet object")
                }
                val values = ContentValues().apply {
                    put("id", id)
                    put("project_id", if (o.isNull("project_id")) null else o.optString("project_id"))
                    put("url", o.optString("url"))
                    put("action", o.optString("action", "EDIT"))
                    put("note", o.optString("note"))
                    put("instruction", o.optString("instruction"))
                    put("packet_json", packet.toString())
                    put("target_count", o.optInt("target_count", packet.optJSONArray("targets")?.length() ?: 0))
                    put("target_labels", o.optString("target_labels"))
                    put("status", o.optString("status", CaptureStatus.NEW))
                    put("created_at", o.optLong("created_at", System.currentTimeMillis()))
                    put("screenshot_path", if (o.isNull("screenshot_path")) null else o.optString("screenshot_path"))
                    put("page_fingerprint", o.optString("page_fingerprint"))
                }
                db.insertWithOnConflict("captures", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                captureCount++
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            return@withContext ImportResult(projectCount, captureCount, "Import failed: ${e.message}")
        } finally {
            db.endTransaction()
        }
        _projects.value = queryProjects()
        _captures.value = queryCaptures(null)
        ImportResult(projectCount, captureCount, null)
    }

    private fun queryProjects(): List<Project> {
        val result = mutableListOf<Project>()
        helper.readableDatabase.query(
            "projects", null, null, null, null, null,
            "last_opened_at DESC, created_at DESC"
        ).use { c ->
            while (c.moveToNext()) result += c.toProject()
        }
        return result
    }

    private fun queryCaptures(projectId: String?): List<Capture> {
        val result = mutableListOf<Capture>()
        val selection = if (projectId == null) null else "project_id = ?"
        val args = if (projectId == null) null else arrayOf(projectId)
        helper.readableDatabase.query(
            "captures", null, selection, args, null, null, "created_at DESC"
        ).use { c ->
            while (c.moveToNext()) result += c.toCapture()
        }
        return result
    }

    private fun android.database.Cursor.toProject(): Project = Project(
        id = getString(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        baseUrl = getString(getColumnIndexOrThrow("base_url")) ?: "",
        notes = getString(getColumnIndexOrThrow("notes")) ?: "",
        framework = getString(getColumnIndexOrThrow("framework")) ?: "",
        styling = getString(getColumnIndexOrThrow("styling")) ?: "",
        designTokens = getString(getColumnIndexOrThrow("design_tokens")) ?: "",
        codingRules = getString(getColumnIndexOrThrow("coding_rules")) ?: "",
        repoHint = getString(getColumnIndexOrThrow("repo_hint")) ?: "",
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        lastOpenedAt = getLong(getColumnIndexOrThrow("last_opened_at")),
        archived = getInt(getColumnIndexOrThrow("archived")) != 0
    )

    private fun android.database.Cursor.toCapture(): Capture {
        val projectIndex = getColumnIndexOrThrow("project_id")
        return Capture(
            id = getString(getColumnIndexOrThrow("id")),
            projectId = if (isNull(projectIndex)) null else getString(projectIndex),
            url = getString(getColumnIndexOrThrow("url")) ?: "",
            action = getString(getColumnIndexOrThrow("action")) ?: "EDIT",
            note = getString(getColumnIndexOrThrow("note")) ?: "",
            instruction = getString(getColumnIndexOrThrow("instruction")) ?: "",
            packetJson = getString(getColumnIndexOrThrow("packet_json")) ?: "{}",
            targetCount = getInt(getColumnIndexOrThrow("target_count")),
            targetLabels = getString(getColumnIndexOrThrow("target_labels")) ?: "",
            status = getString(getColumnIndexOrThrow("status")) ?: CaptureStatus.NEW,
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            screenshotPath = getString(getColumnIndexOrThrow("screenshot_path")),
            pageFingerprint = getString(getColumnIndexOrThrow("page_fingerprint")) ?: ""
        )
    }
}

data class ImportResult(
    val projects: Int,
    val captures: Int,
    val error: String?
) {
    val ok: Boolean get() = error == null
}

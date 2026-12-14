package com.xtlocator.app.data

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

data class AppSettings(
    val theme: String = "dark",
    val viewport: String = "mobile",
    val screenshots: Boolean = true,
    val mcpEnabled: Boolean = false,
    val mcpPort: Int = 8765,
    val mcpToken: String = ""
)

class Prefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xt_locator_prefs", Context.MODE_PRIVATE)

    fun read(): AppSettings {
        val token = prefs.getString(KEY_MCP_TOKEN, null) ?: newToken().also {
            prefs.edit().putString(KEY_MCP_TOKEN, it).apply()
        }
        return AppSettings(
            theme = prefs.getString(KEY_THEME, "dark") ?: "dark",
            viewport = prefs.getString(KEY_VIEWPORT, "mobile") ?: "mobile",
            screenshots = prefs.getBoolean(KEY_SCREENSHOTS, true),
            mcpEnabled = prefs.getBoolean(KEY_MCP_ENABLED, false),
            mcpPort = prefs.getInt(KEY_MCP_PORT, 8765),
            mcpToken = token
        )
    }

    fun setTheme(value: String) = prefs.edit().putString(KEY_THEME, value).apply()

    fun setViewport(value: String) = prefs.edit().putString(KEY_VIEWPORT, value).apply()

    fun setScreenshots(value: Boolean) = prefs.edit().putBoolean(KEY_SCREENSHOTS, value).apply()

    fun setMcpEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_MCP_ENABLED, value).apply()

    fun setMcpPort(value: Int) = prefs.edit().putInt(KEY_MCP_PORT, value).apply()

    fun regenerateToken(): String = newToken().also {
        prefs.edit().putString(KEY_MCP_TOKEN, it).apply()
    }

    /** Last visited browser URL; restored when the Browser tab opens without a target. */
    fun getLastUrl(): String = prefs.getString(KEY_LAST_URL, "") ?: ""

    fun setLastUrl(value: String) {
        prefs.edit().putString(KEY_LAST_URL, value).apply()
    }

    private fun newToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_VIEWPORT = "viewport"
        const val KEY_SCREENSHOTS = "screenshots"
        const val KEY_MCP_ENABLED = "mcp_enabled"
        const val KEY_MCP_PORT = "mcp_port"
        const val KEY_MCP_TOKEN = "mcp_token"
        const val KEY_LAST_URL = "last_url"
    }
}

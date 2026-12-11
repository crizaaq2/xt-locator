package com.xtlocator.app.data

data class Project(
    val id: String,
    val name: String,
    val baseUrl: String = "",
    val notes: String = "",
    val framework: String = "",
    val styling: String = "",
    val designTokens: String = "",
    val codingRules: String = "",
    val repoHint: String = "",
    val createdAt: Long = 0L,
    val lastOpenedAt: Long = 0L,
    val archived: Boolean = false
)

data class Capture(
    val id: String,
    val projectId: String?,
    val url: String,
    val action: String,
    val note: String,
    val instruction: String,
    val packetJson: String,
    val targetCount: Int,
    val targetLabels: String,
    val status: String,
    val createdAt: Long,
    val screenshotPath: String?,
    val pageFingerprint: String
)

object CaptureStatus {
    const val NEW = "new"
    const val APPLIED = "applied"
    const val FAILED = "failed"
    const val ARCHIVED = "archived"
}

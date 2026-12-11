package com.xtlocator.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class XtlDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE projects (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                base_url TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                framework TEXT NOT NULL DEFAULT '',
                styling TEXT NOT NULL DEFAULT '',
                design_tokens TEXT NOT NULL DEFAULT '',
                coding_rules TEXT NOT NULL DEFAULT '',
                repo_hint TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                last_opened_at INTEGER NOT NULL,
                archived INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE captures (
                id TEXT PRIMARY KEY NOT NULL,
                project_id TEXT,
                url TEXT NOT NULL,
                action TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                instruction TEXT NOT NULL DEFAULT '',
                packet_json TEXT NOT NULL,
                target_count INTEGER NOT NULL DEFAULT 0,
                target_labels TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT 'new',
                created_at INTEGER NOT NULL,
                screenshot_path TEXT,
                page_fingerprint TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_captures_project ON captures(project_id, created_at DESC)")
        db.execSQL("CREATE INDEX idx_captures_created ON captures(created_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the initial schema. Future migrations belong here.
    }

    private companion object {
        const val DB_NAME = "xt_locator.db"
        const val DB_VERSION = 1
    }
}

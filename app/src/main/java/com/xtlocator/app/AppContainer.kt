package com.xtlocator.app

import android.content.Context
import com.xtlocator.app.data.Prefs
import com.xtlocator.app.data.XtlDatabase
import com.xtlocator.app.data.XtlRepository

class AppContainer(context: Context) {
    val database = XtlDatabase(context)
    val repository = XtlRepository(database)
    val prefs = Prefs(context)
    val liveState = LiveState()
}

class LiveState {
    @Volatile var projectId: String? = null
    @Volatile var url: String? = null
    @Volatile var title: String? = null
    @Volatile var inspecting: Boolean = false
    @Volatile var selectionCount: Int = 0
    @Volatile var lastSnapshotJson: String? = null
    @Volatile var lastCaptureId: String? = null
    @Volatile var pendingHighlightSelector: String? = null
}

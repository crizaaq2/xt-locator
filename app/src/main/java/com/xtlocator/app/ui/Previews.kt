package com.xtlocator.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.xtlocator.app.ui.components.EmptyState
import com.xtlocator.app.ui.components.ErrorState
import com.xtlocator.app.ui.components.LoadingState
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.StatusDot
import com.xtlocator.app.ui.components.SuccessBanner
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.theme.XtStatus
import com.xtlocator.app.ui.theme.XTTheme
import com.xtlocator.app.ui.theme.XtSpacing

/**
 * Internal design-approval previews (spec Phase 1 exit criteria).
 * Run in Android Studio preview pane; CI does not render these.
 */

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StatesPreview() {
    XTTheme(themeMode = "dark") {
        Surface {
            Column(
                Modifier.fillMaxWidth().padding(XtSpacing.md),
                verticalArrangement = Arrangement.spacedBy(XtSpacing.sm)
            ) {
                Pill("EDIT", XtStatus.Info)
                Pill("applied", XtStatus.Success)
                Pill("failed", XtStatus.Error)
                StatusDot(XtStatus.Warning)
                LoadingState("Loading captures…")
                ErrorState(
                    title = "Page unavailable",
                    body = "Could not reach host. Check the URL or your network.",
                    retryLabel = "Retry",
                    onRetry = {}
                )
                SuccessBanner("Packet copied to clipboard")
                XtCard {
                    MaterialTheme.typography.bodyMedium.let {
                        androidx.compose.material3.Text("Sample card using tokens", style = it)
                    }
                }
                EmptyState(
                    title = "No projects yet",
                    body = "Create a project to start capturing targets.",
                    actionLabel = "New project",
                    onAction = {}
                )
            }
        }
    }
}

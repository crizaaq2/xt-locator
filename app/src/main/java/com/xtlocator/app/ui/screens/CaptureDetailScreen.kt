package com.xtlocator.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.data.CaptureStatus
import com.xtlocator.app.ui.components.ConfirmDialog
import com.xtlocator.app.ui.components.EmptyState
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.components.relativeTime
import org.json.JSONObject
import java.io.File

@Composable
fun CaptureDetailScreen(vm: AppViewModel, captureId: String) {
    val captures by vm.repository.captures.collectAsState()
    val capture = captures.firstOrNull { it.id == captureId }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (capture == null) {
        Column(Modifier.fillMaxSize()) {
            XtTopBar(title = "Capture", onBack = { vm.back() })
            XtCard(Modifier.padding(18.dp)) {
                EmptyState(
                    title = "Capture not found",
                    body = "It may have been deleted on this device.",
                    actionLabel = "Back",
                    onAction = { vm.back() }
                )
            }
        }
        return
    }

    val packet = remember(capture.id) { runCatching { JSONObject(capture.packetJson) }.getOrNull() }
    val targets = packet?.optJSONArray("targets")
    val bitmap = remember(capture.screenshotPath) {
        capture.screenshotPath
            ?.takeIf { File(it).exists() }
            ?.let { path -> runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() }
    }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(
            title = capture.action,
            subtitle = relativeTime(capture.createdAt),
            onBack = { vm.back() }
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            XtCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(capture.action, actionColor(capture.action))
                    Pill(capture.status, statusColor(capture.status))
                    Pill("${capture.targetCount} targets", MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    capture.url,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Fingerprint ${capture.pageFingerprint.take(16)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (capture.instruction.isNotBlank() || capture.note.isNotBlank()) {
                XtCard {
                    if (capture.instruction.isNotBlank()) {
                        Text("Instruction", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(capture.instruction, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (capture.instruction.isNotBlank() && capture.note.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                    }
                    if (capture.note.isNotBlank()) {
                        Text("Note", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(capture.note, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (bitmap != null) {
                XtCard {
                    Text("Screenshot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Captured page screenshot",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            XtCard {
                Text("Targets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                if (targets == null || targets.length() == 0) {
                    Text("No target details in this packet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    for (i in 0 until targets.length()) {
                        val t = targets.optJSONObject(i) ?: continue
                        val css = t.optJSONObject("locators")?.optString("css").orEmpty()
                        Text(
                            "${i + 1}. ${t.optString("label", t.optString("tag", "target"))}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${t.optString("tag")} · $css",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            XtCard {
                Text("Status", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        CaptureStatus.NEW,
                        CaptureStatus.APPLIED,
                        CaptureStatus.FAILED,
                        CaptureStatus.ARCHIVED
                    ).forEach { status ->
                        FilterChip(
                            selected = capture.status == status,
                            onClick = {
                                vm.updateCaptureStatus(capture.id, status)
                                message = "Status set to $status"
                            },
                            label = { Text(status) }
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { message = vm.copyCapturePacket(capture) },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy packet") }
                OutlinedButton(
                    onClick = { message = vm.copyPrompt(capture) },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy prompt") }
            }

            val notice = message
            if (notice != null) {
                Text(
                    notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            XtCard {
                Text("Packet JSON", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                SelectionContainer {
                    Text(
                        capture.packetJson,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            }

            OutlinedButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Delete capture", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete capture?",
            message = "This removes the saved packet from the device. The clipboard copy is unaffected.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { vm.deleteCapture(capture.id) },
            onDismiss = { confirmDelete = false }
        )
    }
}

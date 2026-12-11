package com.xtlocator.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.ui.Screen
import com.xtlocator.app.ui.components.EmptyState
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.components.relativeTime
import com.xtlocator.app.ui.theme.XtAmber
import com.xtlocator.app.ui.theme.XtBlue
import com.xtlocator.app.ui.theme.XtMint
import com.xtlocator.app.ui.theme.XtRed

@Composable
fun CapturesScreen(vm: AppViewModel) {
    val projects by vm.repository.projects.collectAsState()
    val captures by vm.repository.captures.collectAsState()
    var filter by remember { mutableStateOf("all") }
    val filtered = remember(captures, filter) {
        if (filter == "all") captures else captures.filter { it.projectId == filter }
    }
    val projectNames = remember(projects) { projects.associate { it.id to it.name } }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(
            title = "Captures",
            subtitle = "${filtered.size} saved",
            onBack = { vm.back() }
        )
        if (captures.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = filter == "all",
                        onClick = { filter = "all" },
                        label = { Text("All") }
                    )
                }
                items(projects, key = { "project_${it.id}" }) { project ->
                    FilterChip(
                        selected = filter == project.id,
                        onClick = { filter = project.id },
                        label = { Text(project.name, maxLines = 1) }
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    XtCard {
                        EmptyState(
                            title = "No captures here",
                            body = if (captures.isEmpty()) {
                                "Open a page and capture a visual target to build your first packet."
                            } else {
                                "This project has no captures yet, or the filter hides them."
                            }
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { capture ->
                    XtCard(onClick = { vm.navigate(Screen.CaptureDetail(capture.id)) }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill(capture.action, actionColor(capture.action))
                                Pill(capture.status, statusColor(capture.status))
                            }
                            Text(
                                relativeTime(capture.createdAt),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            capture.url,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${capture.targetCount} target(s)" +
                                (capture.projectId?.let { " · ${projectNames[it]}" } ?: "") +
                                (capture.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

fun statusColor(status: String) = when (status) {
    "applied" -> XtMint
    "failed" -> XtRed
    "archived" -> XtAmber
    else -> XtBlue
}

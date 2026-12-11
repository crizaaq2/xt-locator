package com.xtlocator.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.data.AppSettings
import com.xtlocator.app.data.Project
import com.xtlocator.app.security.UrlValidator
import com.xtlocator.app.ui.Screen
import com.xtlocator.app.ui.components.EmptyState
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.SectionHeader
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.components.relativeTime
import com.xtlocator.app.ui.theme.XtAmber
import com.xtlocator.app.ui.theme.XtBlue
import com.xtlocator.app.ui.theme.XtMint

@Composable
fun HomeScreen(vm: AppViewModel, settings: AppSettings) {
    val projects by vm.repository.projects.collectAsState()
    val captures by vm.repository.captures.collectAsState()
    var quickUrl by rememberSaveable { mutableStateOf("") }
    var quickError by remember { mutableStateOf<String?>(null) }
    val counts = remember(captures) {
        captures.groupingBy { it.projectId }.eachCount()
    }

    Column(Modifier.fillMaxWidth()) {
        XtTopBar(
            title = "XT Locator",
            subtitle = "Visual target capture for AI coding",
            actions = {
                TextButton(onClick = { vm.navigate(Screen.Settings) }) { Text("Settings") }
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp, end = 18.dp, top = 6.dp, bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                XtCard {
                    Text(
                        "Point at a page. Keep the exact target.",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Open a site, switch on Inspect, then select the element or empty region. " +
                            "XT Locator saves a structured packet and copies it to the clipboard for your AI coding tool.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("${projects.size} projects", XtBlue)
                        Pill("${captures.size} captures", XtMint)
                        Pill(
                            if (settings.mcpEnabled) "MCP on" else "MCP off",
                            if (settings.mcpEnabled) XtMint else XtAmber
                        )
                    }
                }
            }

            item {
                XtCard {
                    Text("Quick open", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    val fieldError = quickError
                    OutlinedTextField(
                        value = quickUrl,
                        onValueChange = {
                            quickUrl = it
                            quickError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("https://example.com/page") },
                        singleLine = true,
                        isError = fieldError != null,
                        supportingText = if (fieldError != null) {
                            { Text(fieldError) }
                        } else null
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val result = UrlValidator.normalize(quickUrl)
                            if (!result.valid) {
                                quickError = result.error
                            } else {
                                vm.navigate(Screen.Browser(null, result.url))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open in browser")
                    }
                    Text(
                        "Only http and https pages can be opened. Credentials inside URLs are refused.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            item {
                SectionHeader("Projects") {
                    TextButton(onClick = { vm.navigate(Screen.ProjectEdit(null)) }) {
                        Text("New project")
                    }
                }
            }

            if (projects.isEmpty()) {
                item {
                    XtCard {
                        EmptyState(
                            title = "No projects yet",
                            body = "A project stores the base URL, framework, design tokens and coding rules " +
                                "that travel with every capture.",
                            actionLabel = "Create the first project",
                            onAction = { vm.navigate(Screen.ProjectEdit(null)) }
                        )
                    }
                }
            } else {
                items(projects, key = { it.id }) { project ->
                    ProjectRow(
                        project = project,
                        captureCount = counts[project.id] ?: 0,
                        onOpen = { vm.openProject(project) },
                        onEdit = { vm.navigate(Screen.ProjectEdit(project.id)) }
                    )
                }
            }

            item {
                SectionHeader("Recent captures") {
                    if (captures.isNotEmpty()) {
                        TextButton(onClick = { vm.navigate(Screen.Captures) }) { Text("View all") }
                    }
                }
            }

            if (captures.isEmpty()) {
                item {
                    XtCard {
                        EmptyState(
                            title = "Nothing captured yet",
                            body = "Open a page, enable Inspect and select a target. Captures appear here " +
                                "with a copy-ready packet and AI prompt."
                        )
                    }
                }
            } else {
                items(captures.take(5), key = { it.id }) { capture ->
                    XtCard(onClick = { vm.navigate(Screen.CaptureDetail(capture.id)) }) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Pill(capture.action, actionColor(capture.action))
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
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${capture.targetCount} target(s) · ${capture.targetLabels.take(90)}",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Text(
                    "Version 4 spec note: this build provides a loopback MCP endpoint while the app is in the " +
                        "foreground. The cloud relay and persistent device bridge described in Section 41 are not configured.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProjectRow(
    project: Project,
    captureCount: Int,
    onOpen: () -> Unit,
    onEdit: () -> Unit
) {
    XtCard(onClick = onOpen) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (project.baseUrl.isNotBlank()) {
                    Text(
                        project.baseUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (project.framework.isNotBlank()) {
                    Text(
                        project.framework,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                Pill("$captureCount", XtBlue)
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onEdit) { Text("Edit") }
            }
        }
    }
}

fun actionColor(action: String) = when (action) {
    "EDIT" -> XtBlue
    "FIX" -> XtAmber
    else -> XtMint
}

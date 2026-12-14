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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.data.Project
import com.xtlocator.app.ui.Screen
import com.xtlocator.app.ui.components.EmptyState
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.theme.XtBlue

/**
 * Projects tab (spec Phase 2 / wireframe 5): list, search, create.
 * Primary action: New project.
 */
@Composable
fun ProjectsScreen(vm: AppViewModel) {
    val projects by vm.repository.projects.collectAsState()
    val captures by vm.repository.captures.collectAsState()
    var query by remember { mutableStateOf("") }
    val counts = remember(captures) {
        captures.groupingBy { it.projectId }.eachCount()
    }
    val filtered = remember(projects, query) {
        val q = query.trim()
        if (q.isEmpty()) projects
        else projects.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.baseUrl.contains(q, ignoreCase = true) ||
                it.framework.contains(q, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(
            title = "Projects",
            subtitle = "${projects.size} total",
            actions = {
                TextButton(onClick = { vm.navigate(Screen.ProjectEdit(null)) }) {
                    Text("New")
                }
            }
        )
        if (projects.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                label = { Text("Search projects") },
                singleLine = true
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    XtCard {
                        if (projects.isEmpty()) {
                            EmptyState(
                                title = "No projects yet",
                                body = "A project stores the base URL, framework, design tokens and " +
                                    "coding rules that travel with every capture.",
                                actionLabel = "Create the first project",
                                onAction = { vm.navigate(Screen.ProjectEdit(null)) }
                            )
                        } else {
                            EmptyState(
                                title = "No matches",
                                body = "No project matches \"$query\"."
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { project ->
                    ProjectRow(
                        project = project,
                        captureCount = counts[project.id] ?: 0,
                        onOpen = { vm.openProject(project) },
                        onEdit = { vm.navigate(Screen.ProjectEdit(project.id)) }
                    )
                }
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
            Column(horizontalAlignment = Alignment.End) {
                Pill("$captureCount", XtBlue)
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onEdit) { Text("Edit") }
            }
        }
    }
}

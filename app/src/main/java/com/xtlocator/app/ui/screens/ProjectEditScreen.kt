package com.xtlocator.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.data.Project
import com.xtlocator.app.security.UrlValidator
import com.xtlocator.app.ui.components.ConfirmDialog
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.components.XtTopBar

@Composable
fun ProjectEditScreen(vm: AppViewModel, projectId: String?) {
    var existing by remember { mutableStateOf<Project?>(null) }
    var loaded by remember { mutableStateOf(projectId == null) }
    var name by rememberSaveable { mutableStateOf("") }
    var baseUrl by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var framework by rememberSaveable { mutableStateOf("") }
    var styling by rememberSaveable { mutableStateOf("") }
    var tokens by rememberSaveable { mutableStateOf("") }
    var rules by rememberSaveable { mutableStateOf("") }
    var repoHint by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(projectId) {
        if (projectId != null && !loaded) {
            val project = vm.projectById(projectId)
            if (project != null) {
                existing = project
                name = project.name
                baseUrl = project.baseUrl
                notes = project.notes
                framework = project.framework
                styling = project.styling
                tokens = project.designTokens
                rules = project.codingRules
                repoHint = project.repoHint
            }
            loaded = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(
            title = if (projectId == null) "New project" else "Edit project",
            subtitle = "Context carried into every capture",
            onBack = { vm.back() }
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            XtCard {
                Text(
                    "Identity",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Project name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = error != null && name.isBlank()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; error = null },
                    label = { Text("Base URL (optional)") },
                    placeholder = { Text("https://app.example.com") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = repoHint,
                    onValueChange = { repoHint = it },
                    label = { Text("Repository or path hints (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4
                )
            }

            XtCard {
                Text(
                    "Technical context",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = framework,
                    onValueChange = { framework = it },
                    label = { Text("Framework") },
                    placeholder = { Text("Next.js App Router, React, Vue, Laravel Blade...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = styling,
                    onValueChange = { styling = it },
                    label = { Text("Styling system") },
                    placeholder = { Text("Tailwind CSS, CSS Modules, SCSS, styled-components...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tokens,
                    onValueChange = { tokens = it },
                    label = { Text("Design tokens") },
                    placeholder = { Text("colors, spacing, radius, fonts") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = rules,
                    onValueChange = { rules = it },
                    label = { Text("Coding rules") },
                    placeholder = { Text("Conventions the AI must follow when editing this project") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8
                )
            }

            val message = error
            if (message != null) {
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    if (name.isBlank()) {
                        error = "Project name is required"
                        return@Button
                    }
                    var normalizedBase = ""
                    if (baseUrl.isNotBlank()) {
                        val result = UrlValidator.normalize(baseUrl)
                        if (!result.valid) {
                            error = "Base URL: ${result.error}"
                            return@Button
                        }
                        normalizedBase = result.url
                    }
                    vm.saveProject(
                        existing = existing,
                        name = name,
                        baseUrl = normalizedBase,
                        notes = notes,
                        framework = framework,
                        styling = styling,
                        designTokens = tokens,
                        codingRules = rules,
                        repoHint = repoHint
                    ) {
                        vm.back()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (projectId == null) "Create project" else "Save changes")
            }

            if (existing != null) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Delete project", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = "Delete project?",
            message = "The project and all of its saved captures will be removed from this device. " +
                "Export first if you need a copy.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { existing?.let { vm.deleteProject(it.id) } },
            onDismiss = { confirmDelete = false }
        )
    }
}

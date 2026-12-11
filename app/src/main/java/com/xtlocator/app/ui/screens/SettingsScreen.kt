package com.xtlocator.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.xtlocator.app.AppViewModel
import com.xtlocator.app.data.AppSettings
import com.xtlocator.app.ui.components.ConfirmDialog
import com.xtlocator.app.ui.components.Pill
import com.xtlocator.app.ui.components.XtCard
import com.xtlocator.app.ui.components.XtTopBar
import com.xtlocator.app.ui.theme.XtAmber
import com.xtlocator.app.ui.theme.XtMint
import com.xtlocator.app.ui.theme.XtRed
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vm: AppViewModel, settings: AppSettings) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val mcp by vm.mcpStatus.collectAsState()
    var status by remember { mutableStateOf<String?>(null) }
    var revealToken by rememberSaveable { mutableStateOf(false) }
    var portText by rememberSaveable(settings.mcpPort) { mutableStateOf(settings.mcpPort.toString()) }
    var confirmClear by remember { mutableStateOf(false) }

    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val error = vm.exportJsonTo(uri)
                status = error ?: "Export written to the selected file"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = vm.importJsonFrom(uri)
                status = if (result.ok) {
                    "Imported ${result.projects} project(s) and ${result.captures} capture(s)"
                } else {
                    result.error
                }
            }
        }
    }

    val skillLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val error = vm.exportSkillTo(uri)
                status = error ?: "SKILL.md exported"
            }
        }
    }

    val clearLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val error = vm.exportJsonTo(uri)
                status = error ?: "Backup exported before clearing"
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        XtTopBar(title = "Settings", subtitle = "Version $versionName", onBack = { vm.back() })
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
                Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("system" to "System", "dark" to "Dark", "light" to "Light").forEach { (value, label) ->
                        FilterChip(
                            selected = settings.theme == value,
                            onClick = { vm.setTheme(value) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            XtCard {
                Text("Browser", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("Default viewport", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.viewport == "mobile",
                        onClick = { vm.setViewport("mobile") },
                        label = { Text("Mobile 390") }
                    )
                    FilterChip(
                        selected = settings.viewport == "desktop",
                        onClick = { vm.setViewport("desktop") },
                        label = { Text("Desktop 1280") }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Save screenshots with captures", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "A compressed screenshot is stored on this device and referenced in the packet.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.screenshots,
                        onCheckedChange = { vm.setScreenshots(it) }
                    )
                }
            }

            XtCard {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Local MCP endpoint", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Loopback only, while the app is in the foreground.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.mcpEnabled,
                        onCheckedChange = { enabled ->
                            vm.setMcpEnabled(enabled)
                            status = if (enabled) "MCP starting on 127.0.0.1:${settings.mcpPort}" else "MCP stopped"
                        }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(if (mcp.running) "running" else "stopped", if (mcp.running) XtMint else XtRed)
                    Pill("127.0.0.1", XtAmber)
                }
                mcp.error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                Text("Endpoint", style = MaterialTheme.typography.labelMedium)
                SelectionContainer {
                    Text(
                        vm.mcpEndpoint(),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text("Port") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Button(onClick = {
                        val port = portText.toIntOrNull()
                        if (port == null || port !in 1024..65535) {
                            status = "Port must be between 1024 and 65535"
                        } else {
                            vm.setMcpPort(port)
                            status = "MCP port set to $port"
                        }
                    }) { Text("Apply") }
                }
                Spacer(Modifier.height(10.dp))
                Text("Bearer token", style = MaterialTheme.typography.labelMedium)
                SelectionContainer {
                    Text(
                        if (revealToken) settings.mcpToken else "••••••••••••••••••••••••",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    TextButton(onClick = { revealToken = !revealToken }) {
                        Text(if (revealToken) "Hide" else "Reveal")
                    }
                    TextButton(onClick = { status = vm.copyMcpToken() }) { Text("Copy token") }
                    TextButton(onClick = {
                        vm.regenerateMcpToken()
                        status = "New token generated; restart clients"
                    }) { Text("Regenerate") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Send Authorization: Bearer <token> with POST /mcp. This endpoint is not the Version 4 " +
                        "cloud relay: it cannot be reached from another device, does not survive backgrounding, " +
                        "and exposes no inbound public port. Use it for local tooling and testing only.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            XtCard {
                Text("Data", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        exportLauncher.launch("xt-locator-export-${System.currentTimeMillis()}.json")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export projects and captures") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import from JSON") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        skillLauncher.launch("SKILL.md")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export xt-locator SKILL.md") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { clearLauncher.launch("xt-locator-backup-${System.currentTimeMillis()}.json") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export backup now") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear all local data", color = MaterialTheme.colorScheme.error)
                }
            }

            val notice = status
            if (notice != null) {
                Text(
                    notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            XtCard {
                Text("Privacy and limits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Captures store structural DOM metadata, locators, geometry, visible text and an optional " +
                        "screenshot. Form values, cookies, storage and session data are never collected. " +
                        "Packets may still contain visible page text, so review before sharing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Only the top-level document is inspected. Cross-origin iframes and shadow DOM internals " +
                        "are outside the capture boundary.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear all data?",
            message = "Every project and capture on this device will be deleted. Export a backup first if you need one.",
            confirmLabel = "Clear",
            destructive = true,
            onConfirm = {
                scope.launch {
                    vm.clearAllData()
                    status = "All local data cleared"
                }
            },
            onDismiss = { confirmClear = false }
        )
    }
}

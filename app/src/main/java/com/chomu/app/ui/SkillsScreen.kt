package com.chomu.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chomu.app.ChomuApplication
import com.chomu.app.skills.SkillRegistry
import com.chomu.app.skills.SkillRow
import kotlinx.coroutines.launch

@Composable
fun SkillsScreen(app: ChomuApplication) {
    val scope = rememberCoroutineScope()
    var registry by remember { mutableStateOf<SkillRegistry?>(null) }
    var rows by remember { mutableStateOf(app.skills.rows(null)) }
    var status by remember { mutableStateOf("Loading CHOMU-SKILLS registry…") }
    var loading by remember { mutableStateOf(false) }

    fun refreshRegistry() {
        if (loading) return
        loading = true
        status = "Refreshing registry…"
        scope.launch {
            val result = app.skills.fetchRegistry()
            loading = false
            result.onSuccess { reg ->
                registry = reg
                rows = app.skills.rows(reg)
                status = "${reg.skills.size} skills available · registry v${reg.version} (${reg.name})"
            }.onFailure { err ->
                rows = app.skills.rows(registry)
                status = "Registry unavailable (${err.message ?: "error"}). Built-in skills still work offline."
            }
        }
    }

    fun install(row: SkillRow) {
        val reg = registry ?: return
        val skill = reg.skills.firstOrNull { it.id == row.id } ?: return
        loading = true
        status = "Installing ${row.name}…"
        scope.launch {
            val result = app.skills.install(skill, reg)
            loading = false
            result.onSuccess { installed ->
                status = "Installed ${installed.name} v${installed.version} (${installed.license}) with SHA-256 verified."
            }.onFailure { err ->
                status = "Install failed: ${err.message ?: "unknown error"}"
            }
            rows = app.skills.rows(reg)
        }
    }

    fun uninstall(row: SkillRow) {
        app.skills.uninstall(row.id)
        rows = app.skills.rows(registry)
        status = "Removed ${row.name}."
    }

    LaunchedEffect(Unit) {
        if (registry == null) refreshRegistry()
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Skills", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ChomuAmber)
                Text("SKILL.md playbooks with SHA-256 verification", style = MaterialTheme.typography.labelMedium, color = ChomuMuted)
            }
            OutlinedButton(onClick = { refreshRegistry() }, enabled = !loading) { Text("Refresh") }
        }
        Spacer(Modifier.width(8.dp))
        Text(status, style = MaterialTheme.typography.bodySmall, color = ChomuMuted, modifier = Modifier.padding(vertical = 8.dp))
        if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ChomuAmber)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(rows, key = { it.id }) { row ->
                SkillCard(
                    row = row,
                    busy = loading,
                    onInstall = { install(row) },
                    onUninstall = { uninstall(row) }
                )
            }
        }
    }
}

@Composable
private fun SkillCard(row: SkillRow, busy: Boolean, onInstall: () -> Unit, onUninstall: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ChomuSurface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ChomuText,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    when {
                        row.builtIn -> "built-in v${row.version}"
                        row.updateAvailable -> "update → v${row.availableVersion}"
                        row.installedVersion != null -> "installed v${row.installedVersion}"
                        else -> "available v${row.version.ifBlank { "?" }}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        row.builtIn -> ChomuGreen
                        row.updateAvailable -> ChomuAmber
                        row.installedVersion != null -> ChomuGreen
                        else -> ChomuMuted
                    }
                )
            }
            if (row.description.isNotBlank()) {
                Text(row.description, style = MaterialTheme.typography.bodySmall, color = ChomuMuted)
            }
            Text(
                "${row.id} · ${row.license} · ${row.source}",
                style = MaterialTheme.typography.labelSmall,
                color = ChomuMuted
            )
            if (!row.builtIn) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (row.availableVersion != null && (row.installedVersion == null || row.updateAvailable)) {
                        Button(onClick = onInstall, enabled = !busy) {
                            Text(if (row.installedVersion == null) "Install" else "Update")
                        }
                    }
                    if (row.installedVersion != null) {
                        OutlinedButton(onClick = onUninstall, enabled = !busy) { Text("Uninstall") }
                    }
                }
            }
        }
    }
}

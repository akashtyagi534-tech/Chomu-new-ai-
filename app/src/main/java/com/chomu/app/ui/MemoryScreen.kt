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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chomu.app.ChomuApplication
import com.chomu.app.core.MemoryFact
import com.chomu.app.data.SaveResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MemoryScreen(app: ChomuApplication) {
    val scope = rememberCoroutineScope()
    var facts by remember { mutableStateOf(app.db.listFacts(200)) }
    var key by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            facts = withContext(Dispatchers.IO) { app.db.listFacts(200) }
        }
    }

    fun save() {
        val k = key.trim()
        val v = value.trim()
        scope.launch {
            val result = withContext(Dispatchers.IO) { app.db.saveFact(k, v) }
            status = when (result) {
                SaveResult.SAVED -> "Saved \"$k\"."
                SaveResult.REJECTED_SECRET -> "Not saved: that looks like a secret, password or key."
                SaveResult.EMPTY -> "Enter both a label and a value."
            }
            if (result == SaveResult.SAVED) {
                key = ""
                value = ""
                facts = withContext(Dispatchers.IO) { app.db.listFacts(200) }
            }
        }
    }

    val filtered = if (query.isBlank()) facts else facts.filter {
        it.key.contains(query.trim(), ignoreCase = true) || it.value.contains(query.trim(), ignoreCase = true)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Memory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ChomuAmber)
                Text("Facts saved on this phone (SQLite WAL)", style = MaterialTheme.typography.labelMedium, color = ChomuMuted)
            }
            if (facts.isNotEmpty()) {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { app.db.clearFacts() }
                        facts = emptyList()
                        status = "All facts cleared."
                    }
                }) { Text("Clear all", color = ChomuRed) }
            }
        }

        Spacer(Modifier.padding(top = 6.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search memories", color = ChomuMuted) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = fieldColors()
        )

        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            colors = CardDefaults.cardColors(containerColor = ChomuSurface)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        modifier = Modifier.weight(0.42f),
                        placeholder = { Text("Label", color = ChomuMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors()
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        modifier = Modifier.weight(0.58f),
                        placeholder = { Text("Fact value", color = ChomuMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors()
                    )
                }
                Button(onClick = { save() }, enabled = key.isNotBlank() && value.isNotBlank()) { Text("Save fact") }
                status?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = ChomuMuted) }
            }
        }

        Spacer(Modifier.padding(top = 4.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Text(
                        if (facts.isEmpty()) "No memories yet. Say \"remember my name is …\" or add one above."
                        else "No facts match \"$query\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChomuMuted,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }
            items(filtered, key = { it.id }) { fact -> FactRow(fact) {
                scope.launch {
                    withContext(Dispatchers.IO) { app.db.deleteFact(fact.id) }
                    facts = withContext(Dispatchers.IO) { app.db.listFacts(200) }
                }
            } }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ChomuAmber,
    unfocusedBorderColor = Color(0xFF3A4478),
    focusedContainerColor = ChomuSurface,
    unfocusedContainerColor = ChomuSurface,
    cursorColor = ChomuAmber
)

@Composable
private fun FactRow(fact: MemoryFact, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ChomuSurface)
    ) {
        Row(modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(fact.key, style = MaterialTheme.typography.titleSmall, color = ChomuAmber, fontWeight = FontWeight.SemiBold)
                Text(fact.value, style = MaterialTheme.typography.bodySmall, color = ChomuText)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete memory", tint = ChomuRed)
            }
        }
    }
}

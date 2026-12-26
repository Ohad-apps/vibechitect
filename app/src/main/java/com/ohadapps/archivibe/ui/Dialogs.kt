
package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.ai.CURATED_MODELS
import com.ohadapps.vibechitect.ai.ModelProbe
import com.ohadapps.vibechitect.ai.NvidiaClient
import com.ohadapps.vibechitect.ai.listModels
import com.ohadapps.vibechitect.ai.probe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.ohadapps.vibechitect.data.SecureSettings


/** Settings + model picker: the only dialogs besides Export/Improve/Render. */

@Composable
fun SettingsDialog(pal: Palette, settings: SecureSettings, dark: Boolean,
                   onTheme: (Boolean) -> Unit, onClose: () -> Unit, onPickModel: () -> Unit = {}) {
    var key by remember { mutableStateOf(settings.apiKey()) }
    var model by remember { mutableStateOf(settings.model) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Column {
                Text("NVIDIA Build API key (BYOK) for Improve + Render. Stored encrypted in Android Keystore, never in the project file. Sketching and the live plan work without a key.",
                    fontSize = 13.sp, color = pal.muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(key, { key = it }, label = { Text("API key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(model, { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedButton(onClick = {
                    settings.saveApiKey(key.trim()); onPickModel()
                }) { Text("Choose model… (life check + speed)") }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark Drafting theme", Modifier.weight(1f))
                    Switch(checked = dark, onCheckedChange = onTheme)
                }
                Text("Light Blueprint is the default. Default model: Nemotron 3.5 Super VL (reads your sketch). No camera permission, no photo import.",
                    fontSize = 12.sp, color = pal.muted)
            }
        },
        confirmButton = {
            Button(onClick = {
                settings.saveApiKey(key.trim())
                settings.model = model.trim().ifBlank { SecureSettings.DEFAULT_MODEL }
                onClose()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}


/** Accessible model picker: catalogue fetch, parallel life checks, speed per model. */
@Composable
fun ModelPickerDialog(pal: Palette, settings: SecureSettings, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf(CURATED_MODELS) }
    var probes by remember { mutableStateOf<Map<String, ModelProbe>>(emptyMap()) }
    var checking by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("Tap Check all to life-check every model and measure its speed. Nothing switches without your tap.") }
    var custom by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(settings.model) }
    val key = settings.apiKey()

    fun checkAll() {
        if (key.isBlank()) { note = "Add your NVIDIA API key in Settings first."; return }
        checking = true; note = "Checking ${models.size} models in parallel…"
        scope.launch {
            val results = coroutineScope {
                models.map { m -> async { NvidiaClient.probe(key, m) } }.awaitAll()
            }
            probes = results.associateBy { it.model }
            val alive = results.filter { it.alive }.sortedBy { it.millis }
            note = if (alive.isEmpty()) "No model answered. Check the key or retry."
            else "Alive: ${alive.size}/${results.size}. Fastest: ${alive.first().model.substringAfterLast('/')} (${alive.first().millis} ms)."
            checking = false
        }
    }
    fun fetchCatalogue() {
        if (key.isBlank()) { note = "Add your NVIDIA API key in Settings first."; return }
        checking = true; note = "Fetching model catalogue from NVIDIA…"
        scope.launch {
            NvidiaClient.listModels(key)
                .onSuccess { all ->
                    val chat = all.filter { id ->
                        listOf("nemotron", "kimi", "glm", "step", "minimax", "inkling",
                            "llama", "qwen", "deepseek", "mistral").any { id.lowercase().contains(it) }
                    }
                    models = (CURATED_MODELS + chat).distinct().take(24)
                    note = "Catalogue loaded: ${all.size} models, showing ${models.size} chat models. Tap Check all."
                }
                .onFailure { note = "Catalogue fetch failed: ${it.message}" }
            checking = false
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Choose AI model") },
        text = {
            Column {
                Text(note, fontSize = 13.sp, color = pal.muted)
                Spacer(Modifier.height(10.dp))
                Row {
                    Button(onClick = ::checkAll, enabled = !checking) {
                        Text(if (checking) "Checking…" else "✓ Check all (life + speed)")
                    }
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.OutlinedButton(onClick = ::fetchCatalogue, enabled = !checking) {
                        Text("Fetch catalogue")
                    }
                }
                Spacer(Modifier.height(10.dp))
                val sorted = models.sortedWith(compareBy(
                    { probes[it]?.alive != true },
                    { probes[it]?.millis ?: Long.MAX_VALUE }))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(sorted) { model ->
                        val probe = probes[model]
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (model == selected) pal.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { selected = model; settings.model = model }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(when {
                                probe == null -> "○"
                                probe.alive -> "●"
                                else -> "✕"
                            }, color = when {
                                probe == null -> pal.muted
                                probe.alive -> androidx.compose.ui.graphics.Color(0xFF22C55E)
                                else -> pal.danger
                            }, fontSize = 15.sp)
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(model, color = pal.text, fontSize = 13.5.sp,
                                    fontWeight = if (model == selected) FontWeight.Bold else FontWeight.Normal)
                                Text(when {
                                    probe == null -> "not checked yet"
                                    probe.alive -> "alive · ${probe.millis} ms"
                                    else -> "no answer · ${probe.note} · ${probe.millis} ms"
                                }, fontSize = 11.5.sp, color = pal.muted)
                            }
                            if (model == selected) Text("ACTIVE", color = pal.accent,
                                fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider(color = pal.panelBorder)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(custom, { custom = it }, label = { Text("Custom model id") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        if (custom.isNotBlank()) {
                            models = (listOf(custom.trim()) + models).distinct()
                            selected = custom.trim(); settings.model = custom.trim(); custom = ""
                        }
                    }) { Text("Use") }
                }
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Done") } }
    )
}

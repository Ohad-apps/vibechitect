
package com.ohadapps.archivibe.ui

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.archivibe.core.Project
import com.ohadapps.archivibe.data.ProjectStore
import com.ohadapps.archivibe.data.SecureSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AiTerminal(
    pal: Palette, messages: List<ChatMsg>, busy: Boolean, hasKey: Boolean,
    onSend: (String) -> Unit, modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(pal.panel)
            .border(1.dp, pal.panelBorder, RoundedCornerShape(16.dp)).padding(14.dp)
    ) {
        Text("VIBE SKETCH AI · TERMINAL", color = pal.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(if (hasKey) "NVIDIA BUILD BYOK · Fast LLM Active" else "Local commands ready · add NVIDIA key in ⚙",
            color = pal.muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(messages) { msg ->
                if (msg.fromUser) {
                    Text("> ${msg.text}", color = pal.text, fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace)
                } else {
                    Text(msg.text, color = pal.muted, fontSize = 13.5.sp,
                        fontFamily = FontFamily.Monospace)
                }
            }
            if (busy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = pal.accent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("AI is thinking…", color = pal.muted, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                placeholder = { Text("Ask AI or type command…", fontSize = 14.sp) },
                singleLine = true, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (input.isNotBlank()) { onSend(input); input = "" }
                })
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { if (input.isNotBlank()) { onSend(input); input = "" } },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = pal.accent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(52.dp)
            ) { Text("➤", fontSize = 17.sp) }
        }
        Spacer(Modifier.height(6.dp))
        Text("Try: \"create a square 4x5 meters\" · \"הוסף קומה\" · \"גג משופע\"",
            color = pal.muted, fontSize = 11.sp)
    }
}

@Composable
fun SettingsDialog(pal: Palette, settings: SecureSettings, dark: Boolean,
                   onTheme: (Boolean) -> Unit, onClose: () -> Unit) {
    var key by remember { mutableStateOf(settings.apiKey()) }
    var model by remember { mutableStateOf(settings.model) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Column {
                Text("NVIDIA Build API key (BYOK). Stored encrypted in Android Keystore, never in the project file.",
                    fontSize = 13.sp, color = pal.muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(key, { key = it }, label = { Text("API key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(model, { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark Drafting theme", Modifier.weight(1f))
                    Switch(checked = dark, onCheckedChange = onTheme)
                }
                Text("Light Blueprint is the default. No camera permission, no photo import, no extra models.",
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

@Composable
fun ProjectsDialog(pal: Palette, store: ProjectStore, currentId: String,
                   onOpen: (String) -> Unit, onDelete: (String) -> Unit, onClose: () -> Unit) {
    var refresh by remember { mutableStateOf(0) }
    val projects = remember(refresh) { store.list() }
    val fmtDate = remember { SimpleDateFormat("d MMM yyyy HH:mm", Locale.US) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Projects") },
        text = {
            if (projects.isEmpty()) Text("No saved projects yet. Autosave keeps the current plan.")
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(projects) { meta ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable { onOpen(meta.id) }.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(meta.name + if (meta.id == currentId) "  (current)" else "",
                                fontWeight = FontWeight.SemiBold, color = pal.text)
                            Text(fmtDate.format(Date(meta.updatedAt)), fontSize = 12.sp, color = pal.muted)
                        }
                        if (meta.id != currentId) {
                            TextButton(onClick = { onDelete(meta.id); refresh++ }) {
                                Text("Delete", color = pal.danger)
                            }
                        }
                    }
                    HorizontalDivider(color = pal.panelBorder)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

@Composable
fun HistoryDialog(pal: Palette, store: ProjectStore, project: Project,
                  onRestore: (Project) -> Unit, onSaveVersion: (String) -> Unit, onClose: () -> Unit) {
    var refresh by remember { mutableStateOf(0) }
    var label by remember { mutableStateOf("") }
    val versions = remember(refresh, project.id) { store.versions(project.id) }
    val fmtDate = remember { SimpleDateFormat("d MMM HH:mm:ss", Locale.US) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("History & versions") },
        text = {
            Column {
                Text("Undo/redo covers this session. Named versions survive restarts and can be restored any time. Restoring is itself undoable.",
                    fontSize = 13.sp, color = pal.muted)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(label, { label = it }, label = { Text("Version label") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSaveVersion(label.ifBlank { "Version" }); label = ""; refresh++ }) {
                        Text("Save")
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (versions.isEmpty()) Text("No saved versions yet.", color = pal.muted)
                else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(versions) { v ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(v.label, fontWeight = FontWeight.SemiBold, color = pal.text)
                                Text(fmtDate.format(Date(v.createdAt)), fontSize = 12.sp, color = pal.muted)
                            }
                            TextButton(onClick = {
                                store.loadVersion(project.id, v.fileName)?.let(onRestore)
                            }) { Text("Restore") }
                        }
                        HorizontalDivider(color = pal.panelBorder)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

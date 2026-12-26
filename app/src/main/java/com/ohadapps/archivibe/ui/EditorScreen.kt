
package com.ohadapps.vibechitect.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.BuildConfig
import com.ohadapps.vibechitect.ai.AiAction
import com.ohadapps.vibechitect.ai.NvidiaClient
import com.ohadapps.vibechitect.ai.applyAiActions
import com.ohadapps.vibechitect.ai.describeActions
import com.ohadapps.vibechitect.ai.localParseCommand
import com.ohadapps.vibechitect.ai.parseAiJson
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.Room
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.Wall
import com.ohadapps.vibechitect.core.addFloor
import com.ohadapps.vibechitect.core.addOpening
import com.ohadapps.vibechitect.core.addRoof
import com.ohadapps.vibechitect.core.addRoomRect
import com.ohadapps.vibechitect.core.addStair
import com.ohadapps.vibechitect.core.addWall
import com.ohadapps.vibechitect.core.bevelCorner
import com.ohadapps.vibechitect.core.deleteRoom
import com.ohadapps.vibechitect.core.deleteWall
import com.ohadapps.vibechitect.core.demoProject
import com.ohadapps.vibechitect.core.moveWall
import com.ohadapps.vibechitect.core.nearestCorner
import com.ohadapps.vibechitect.core.nearestWall
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.projectFromJson
import com.ohadapps.vibechitect.core.toJson
import com.ohadapps.vibechitect.core.validateProject
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.data.ProjectStore
import com.ohadapps.vibechitect.data.SecureSettings
import com.ohadapps.vibechitect.export.exportArchivibe
import com.ohadapps.vibechitect.export.exportDxf
import com.ohadapps.vibechitect.export.exportGltf
import com.ohadapps.vibechitect.export.exportIfc
import com.ohadapps.vibechitect.export.exportPdf
import com.ohadapps.vibechitect.export.exportPng
import com.ohadapps.vibechitect.export.exportSvg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class ChatMsg(val fromUser: Boolean, val text: String)
private data class PendingExport(val fileName: String, val bytes: () -> ByteArray)

@Composable
fun EditorScreen(startDemo: Boolean, startDark: Boolean?, startView: String?, startScreen: String? = null) {
    val context = LocalContext.current
    val store = remember { ProjectStore(context) }
    val settings = remember { SecureSettings(context) }
    val scope = rememberCoroutineScope()

    var dark by remember { mutableStateOf(startDark ?: settings.darkTheme) }
    val pal = palette(dark)
    var project by remember {
        mutableStateOf(if (startDemo) demoProject() else store.lastProject() ?: demoProject())
    }
    var tool by remember { mutableStateOf(Tool.ROOM) }
    var view by remember {
        mutableStateOf(when (startView?.lowercase()) {
            "3d" -> ViewMode.THREE_D; "front" -> ViewMode.FRONT
            "side" -> ViewMode.SIDE; "section" -> ViewMode.SECTION; else -> ViewMode.TOP
        })
    }
    val transform = remember { ViewTransform() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var fittedFor by remember { mutableStateOf<String?>(null) }
    var cursor by remember { mutableStateOf(Vec2(4.52, 1.80)) }
    var selectedWallId by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Ready") }
    var terminalOpen by remember { mutableStateOf(true) }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    val messages = remember {
        mutableStateListOf(
            ChatMsg(true, "create a square 4x5 meters"),
            ChatMsg(false, "[AI: Room generated: 4.00m × 5.00m]"),
            ChatMsg(true, "cut 1m in the middle for door"),
            ChatMsg(false, "[AI: Creating 1.00m door opening…]")
        )
    }
    var pendingActions by remember { mutableStateOf<List<AiAction>?>(null) }
    var aiBusy by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(startScreen == "models") }
    var modelName by remember { mutableStateOf(settings.model) }
    var pendingExport by remember { mutableStateOf<PendingExport?>(null) }

    fun commit(next: Project, label: String) {
        val problems = validateProject(next)
        if (problems.isNotEmpty()) { status = "⚠ " + problems.first(); return }
        undoStack.add(project.toJson())
        if (undoStack.size > 120) undoStack.removeAt(0)
        redoStack.clear()
        project = next.copy(updatedAt = System.currentTimeMillis())
        status = label
    }
    fun tryCommit(label: String, block: () -> Project) {
        runCatching { commit(block(), label) }
            .onFailure { status = "⚠ " + (it.message ?: "Operation failed") }
    }
    fun undo() {
        if (undoStack.isEmpty()) { status = "Nothing to undo"; return }
        redoStack.add(project.toJson())
        project = projectFromJson(undoStack.removeAt(undoStack.lastIndex))
        status = "Undo"
    }
    fun redo() {
        if (redoStack.isEmpty()) { status = "Nothing to redo"; return }
        undoStack.add(project.toJson())
        project = projectFromJson(redoStack.removeAt(redoStack.lastIndex))
        status = "Redo"
    }

    // Autosave (debounced) + fit on first layout / project switch
    LaunchedEffect(project) {
        delay(700)
        withContext(Dispatchers.IO) { store.save(project) }
    }
    LaunchedEffect(canvasSize, project.id) {
        if (canvasSize.width > 0 && fittedFor != project.id) {
            transform.fit(project, canvasSize.width.toFloat(), canvasSize.height.toFloat())
            fittedFor = project.id
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val pending = pendingExport
        if (uri != null && pending != null) {
            scope.launch {
                runCatching {
                    val bytes = withContext(Dispatchers.IO) { pending.bytes() }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Could not open destination")
                    }
                }.onSuccess { status = "Exported ${pending.fileName}" }
                    .onFailure { status = "⚠ Export failed: ${it.message}" }
            }
        }
        pendingExport = null
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.readBytes() ?: error("Empty file")
                    }
                    val json = if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                        var found: String? = null
                        java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
                            var entry = zip.nextEntry
                            while (entry != null) {
                                if (entry.name == "model.json") found = zip.readBytes().decodeToString()
                                entry = zip.nextEntry
                            }
                        }
                        found ?: error("No model.json in .vibechitect file")
                    } else bytes.decodeToString()
                    projectFromJson(json)
                }.onSuccess { imported ->
                    undoStack.clear(); redoStack.clear(); fittedFor = null
                    project = imported; status = "Imported ${imported.name}"
                }.onFailure { status = "⚠ Import failed: ${it.message}" }
            }
        }
    }

    fun startExport(kind: String) {
        val base = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "plan" }
        val pending = when (kind) {
            "PDF" -> PendingExport("$base.pdf") { exportPdf(project) }
            "PNG" -> PendingExport("$base.png") { exportPng(project, dark) }
            "SVG" -> PendingExport("$base.svg") { exportSvg(project).toByteArray() }
            "DXF" -> PendingExport("$base.dxf") { exportDxf(project).toByteArray() }
            "IFC" -> PendingExport("$base.ifc") { exportIfc(project).toByteArray() }
            "glTF" -> PendingExport("$base.gltf") { exportGltf(project).toByteArray() }
            else -> PendingExport("$base.vibechitect") { exportArchivibe(project) }
        }
        pendingExport = pending
        exportLauncher.launch(pending.fileName)
    }

    fun sendCommand(raw: String) {
        val command = raw.trim(); if (command.isEmpty() || aiBusy) return
        messages.add(ChatMsg(true, command))
        val local = localParseCommand(command, project)
        if (local != null) {
            pendingActions = local
            messages.add(ChatMsg(false, "[Preview ready — approve to apply]"))
            return
        }
        val key = settings.apiKey()
        if (key.isBlank()) {
            messages.add(ChatMsg(false,
                "No NVIDIA API key yet. Add it in Settings (⚙), or try: \"create a square 4x5 meters\", \"add a floor\", \"cut 1m in the middle for door\"."))
            return
        }
        aiBusy = true
        scope.launch {
            val started = System.currentTimeMillis()
            NvidiaClient.ask(key, settings.model, project, command)
                .onSuccess { reply ->
                    parseAiJson(reply)
                        .onSuccess { actions ->
                            pendingActions = actions
                            messages.add(ChatMsg(false,
                                "[AI answered in ${System.currentTimeMillis() - started}ms — preview ready]"))
                        }
                        .onFailure { messages.add(ChatMsg(false, "⚠ AI reply was not valid tool JSON: ${it.message}")) }
                }
                .onFailure { messages.add(ChatMsg(false, "⚠ ${it.message}")) }
            aiBusy = false
        }
    }

    Surface(color = pal.bg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                pal = pal, project = project, dark = dark,
                onToggleTheme = { dark = !dark; settings.darkTheme = dark },
                onSettings = { showSettings = true }
            )
            MenuBar(
                pal = pal, view = view, onView = { view = it },
                canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty(),
                onUndo = ::undo, onRedo = ::redo,
                onNew = { undoStack.clear(); redoStack.clear(); fittedFor = null; project = newProject(); status = "New project" },
                onDemo = { undoStack.clear(); redoStack.clear(); fittedFor = null; project = demoProject(); status = "Demo plan" },
                onOpen = { showProjects = true },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onSaveVersion = {
                    val v = store.saveVersion(project, "Manual save")
                    status = "Version saved ${v.label}"
                },
                onHistory = { showHistory = true },
                onExport = ::startExport,
                gridM = project.gridM, snap = project.snap,
                onGrid = { g -> project = project.copy(gridM = g) },
                onSnap = { s -> project = project.copy(snap = s) },
                onFit = { if (canvasSize.width > 0) transform.fit(project, canvasSize.width.toFloat(), canvasSize.height.toFloat()) },
                onAddFloor = { tryCommit("Floor added") { addFloor(project, copyWalls = true) } },
                onAddRoof = { type -> tryCommit("Roof added") { addRoof(project, project.activeFloorId, type) } },
                onAddStairs = { tryCommit("Stairs added") { addStair(project, project.activeFloorId, Vec2(0.5, 0.5)) } }
            )
            Row(Modifier.weight(1f).fillMaxWidth()) {
                ToolRail(
                    pal = pal, tool = tool, onTool = { tool = it; view = ViewMode.TOP },
                    onVibeSketch = { terminalOpen = !terminalOpen }
                )
                Box(Modifier.weight(1f).fillMaxHeight()
                    .onSizeChanged { canvasSize = it }) {
                    when (view) {
                        ViewMode.TOP -> PlanCanvas(
                            project = project, palette = pal, tool = tool, transform = transform,
                            selectedWallId = selectedWallId,
                            onCursor = { cursor = it },
                            onRoomRect = { x, y, w, h ->
                                tryCommit("Room ${fmt(w)}×${fmt(h)}m") {
                                    addRoomRect(project, project.activeFloorId, x, y, w, h)
                                }
                            },
                            onCircleRoom = { center, r ->
                                tryCommit("Round room ⌀${fmt(r * 2)}m") { circleRoom(project, center, r) }
                            },
                            onWallLine = { a, b ->
                                tryCommit("Wall ${fmt(hypot(b.x - a.x, b.y - a.y))}m") {
                                    addWall(project, project.activeFloorId, a, b)
                                }
                            },
                            onTapPoint = { pt -> handleTap(project, tool, pt,
                                onSelect = { selectedWallId = it; status = if (it != null) "Wall selected" else "Ready" },
                                onCommit = { next, label -> commit(next, label) },
                                onError = { status = "⚠ $it" }) },
                            onSizeMove = { wallId, dx, dy ->
                                tryCommit("SIZE applied") { moveWall(project, wallId, dx, dy) }
                            }
                        )
                        ViewMode.THREE_D -> ThreeDCanvas(project, pal)
                        else -> ElevationCanvas(project, pal, view)
                    }
                    FloorChips(
                        pal = pal, project = project,
                        onSelectFloor = { id -> project = project.copy(activeFloorId = id); status = "Floor switched" },
                        onAddFloor = { tryCommit("Floor added") { addFloor(project, copyWalls = true) } },
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 14.dp)
                    )
                    selectedWallId?.let { id ->
                        project.walls.firstOrNull { it.id == id }?.let { wall ->
                            WallCard(pal, wall,
                                onDelete = { tryCommit("Wall deleted") { deleteWall(project, id) }; selectedWallId = null },
                                onClose = { selectedWallId = null },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp))
                        }
                    }
                }
                if (terminalOpen) {
                    AiTerminal(
                        pal = pal, messages = messages, busy = aiBusy,
                        hasKey = settings.apiKey().isNotBlank(),
                        modelName = modelName, onPickModel = { showModels = true },
                        onSend = ::sendCommand,
                        modifier = Modifier.width(330.dp).fillMaxHeight().padding(10.dp)
                    )
                }
            }
            StatusBar(pal, project, cursor, status, transform.scale)
        }
    }

    pendingActions?.let { actions ->
        AlertDialog(
            onDismissRequest = { pendingActions = null },
            title = { Text("Preview AI change") },
            text = { Text(describeActions(actions) + "\n\nNothing is applied until you approve. Undo stays available after.") },
            confirmButton = {
                Button(onClick = {
                    applyAiActions(project, actions)
                        .onSuccess { next ->
                            commit(next, "AI change applied")
                            messages.add(ChatMsg(false, "[Applied ✓]"))
                        }
                        .onFailure {
                            status = "⚠ ${it.message}"
                            messages.add(ChatMsg(false, "⚠ Rejected by validation: ${it.message}"))
                        }
                    pendingActions = null
                }) { Text("Approve & apply") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingActions = null
                    messages.add(ChatMsg(false, "[Rejected — model unchanged]"))
                }) { Text("Reject") }
            }
        )
    }
    if (showSettings) {
        SettingsDialog(pal, settings, dark,
            onTheme = { dark = it; settings.darkTheme = it },
            onClose = { showSettings = false; modelName = settings.model; status = "Settings saved" },
            onPickModel = { showSettings = false; showModels = true })
    }
    if (showProjects) {
        ProjectsDialog(pal, store, project.id,
            onOpen = { id -> store.load(id)?.let { undoStack.clear(); redoStack.clear(); fittedFor = null; project = it; status = "Opened ${it.name}" }; showProjects = false },
            onDelete = { id -> store.delete(id) },
            onClose = { showProjects = false })
    }
    if (showModels) {
        ModelPickerDialog(pal, settings, onClose = { showModels = false; modelName = settings.model })
    }
    if (showHistory) {
        HistoryDialog(pal, store, project,
            onRestore = { restored -> commit(restored, "Version restored"); showHistory = false },
            onSaveVersion = { label -> store.saveVersion(project, label); status = "Version saved" },
            onClose = { showHistory = false })
    }
}

private fun circleRoom(project: Project, center: Vec2, radius: Double): Project {
    val segments = 16
    val pts = (0 until segments).map { i ->
        val ang = 2 * Math.PI * i / segments
        Vec2(center.x + cos(ang) * radius, center.y + sin(ang) * radius)
    }
    var next = project
    for (i in pts.indices) {
        next = addWall(next, project.activeFloorId, pts[i], pts[(i + 1) % segments])
    }
    val room = Room(UUID.randomUUID().toString(), project.activeFloorId,
        "Room ${project.rooms.size + 1}", pts)
    return next.copy(rooms = next.rooms + room)
}

private fun handleTap(
    project: Project, tool: Tool, pt: Vec2,
    onSelect: (String?) -> Unit,
    onCommit: (Project, String) -> Unit,
    onError: (String) -> Unit
) {
    runCatching {
        when (tool) {
            Tool.SELECT, Tool.SIZE -> onSelect(nearestWall(project, project.activeFloorId, pt, 0.7)?.id)
            Tool.DOOR, Tool.WINDOW -> {
                val wall = nearestWall(project, project.activeFloorId, pt, 1.0)
                    ?: error("Tap on a wall to place the ${tool.label.lowercase()}")
                val len = wallLength(wall)
                val width = if (tool == Tool.DOOR) 1.0 else 1.2
                val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
                val along = ((pt.x - wall.a.x) * ux + (pt.y - wall.a.y) * uy)
                    .coerceIn(width / 2, max(width / 2, len - width / 2))
                val type = if (tool == Tool.DOOR) OpeningType.DOOR else OpeningType.WINDOW
                onCommit(addOpening(project, wall.id, type, along - width / 2, width),
                    "${tool.label} ${fmt(width)}m placed")
            }
            Tool.BEVEL -> {
                val corner = nearestCorner(project, project.activeFloorId, pt, 1.2)
                    ?: error("Tap a corner to bevel it")
                onCommit(bevelCorner(project, project.activeFloorId, corner, 0.6), "Corner beveled")
            }
            Tool.STAIR -> onCommit(addStair(project, project.activeFloorId, pt), "Stairs placed")
            Tool.ERASE -> {
                val wall = nearestWall(project, project.activeFloorId, pt, 0.7)
                if (wall != null) onCommit(deleteWall(project, wall.id), "Wall deleted")
                else {
                    val room = project.rooms.firstOrNull { r ->
                        r.floorId == project.activeFloorId && pointInPolygon(pt, r.polygon)
                    } ?: error("Nothing to erase here")
                    onCommit(deleteRoom(project, room.id), "Room deleted")
                }
            }
            else -> onSelect(nearestWall(project, project.activeFloorId, pt, 0.7)?.id)
        }
    }.onFailure { onError(it.message ?: "Operation failed") }
}

private fun pointInPolygon(pt: Vec2, polygon: List<Vec2>): Boolean {
    var inside = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
        val a = polygon[i]; val b = polygon[j]
        if ((a.y > pt.y) != (b.y > pt.y) &&
            pt.x < (b.x - a.x) * (pt.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}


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
import com.ohadapps.vibechitect.ai.ActionLog
import com.ohadapps.vibechitect.ai.Actor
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
import com.ohadapps.vibechitect.core.AlignMode
import com.ohadapps.vibechitect.core.addCircleRoom
import com.ohadapps.vibechitect.core.alignRooms
import com.ohadapps.vibechitect.core.arrayRoom
import com.ohadapps.vibechitect.core.distributeRooms
import com.ohadapps.vibechitect.core.duplicateRoom
import com.ohadapps.vibechitect.core.extendWall
import com.ohadapps.vibechitect.core.groupRooms
import com.ohadapps.vibechitect.core.mergeRooms
import com.ohadapps.vibechitect.core.mirrorRoom
import com.ohadapps.vibechitect.core.moveRoom
import com.ohadapps.vibechitect.core.offsetRoom
import com.ohadapps.vibechitect.core.pointInPolygonInclusive
import com.ohadapps.vibechitect.core.setAutoMerge
import com.ohadapps.vibechitect.core.setLayerHidden
import com.ohadapps.vibechitect.core.setLayerLocked
import com.ohadapps.vibechitect.core.splitRoom
import com.ohadapps.vibechitect.core.splitWall
import com.ohadapps.vibechitect.core.trimWall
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
import com.ohadapps.vibechitect.core.Units
import com.ohadapps.vibechitect.core.addComponent
import com.ohadapps.vibechitect.core.addDimension
import com.ohadapps.vibechitect.core.addOpening as addOpeningCore
import com.ohadapps.vibechitect.core.addWallDimension
import com.ohadapps.vibechitect.core.autoGrids
import com.ohadapps.vibechitect.core.deleteComponent
import com.ohadapps.vibechitect.core.duplicateComponent
import com.ohadapps.vibechitect.core.flipOpening
import com.ohadapps.vibechitect.core.moveOpening
import com.ohadapps.vibechitect.core.quantitiesCsv
import com.ohadapps.vibechitect.core.rotateComponent
import com.ohadapps.vibechitect.core.setNorth
import com.ohadapps.vibechitect.core.setWallLength
import com.ohadapps.vibechitect.core.setWallType
import com.ohadapps.vibechitect.core.updateComponentType
import com.ohadapps.vibechitect.core.updateWallType
import com.ohadapps.vibechitect.core.wallTypeOf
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
    var tool by remember {
        mutableStateOf(
            if (startScreen == "snap" || startScreen == "pill") Tool.WALL
            else Tool.ROOM
        )
    }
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
    var selectedWallId by remember {
        mutableStateOf<String?>(if (startScreen == "radial") "wall-shared" else null)
    }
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
    val actionLog = remember { ActionLog() }
    var selectedRoomIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var vibeRegion by remember {
        mutableStateOf(
            if (startScreen == "vibe") listOf(
                Vec2(2.6, 3.4), Vec2(5.2, 3.6), Vec2(7.4, 4.2),
                Vec2(7.3, 5.6), Vec2(4.8, 5.8), Vec2(2.7, 5.2))
            else emptyList())
    }
    var vibeBubbleText by remember { mutableStateOf("") }
    var ortho by remember { mutableStateOf(false) }
    var polar by remember { mutableStateOf(true) }
    var showQuantities by remember { mutableStateOf(startScreen == "quantities") }
    var showSheet by remember { mutableStateOf(startScreen == "sheet") }
    var showWallTypes by remember { mutableStateOf(false) }
    var showComponents by remember { mutableStateOf(startScreen == "components") }
    var radialAt by remember {
        mutableStateOf<androidx.compose.ui.geometry.Offset?>(
            if (startScreen == "radial")
                androidx.compose.ui.geometry.Offset(620f, 430f) else null
        )
    }
    var selectedComponentId by remember { mutableStateOf<String?>(null) }
    var componentTypeId by remember { mutableStateOf("ct-table") }
    var exactLengthWallId by remember { mutableStateOf<String?>(null) }

    fun commit(next: Project, label: String, actor: Actor = Actor.USER) {
        val problems = validateProject(next)
        if (problems.isNotEmpty()) { status = "⚠ " + problems.first(); return }
        undoStack.add(project.toJson())
        if (undoStack.size > 120) undoStack.removeAt(0)
        redoStack.clear()
        project = next.copy(updatedAt = System.currentTimeMillis())
        status = label
        actionLog.record(actor, label)
    }
    fun tryCommit(label: String, block: () -> Project) {
        runCatching { commit(block(), label) }
            .onFailure { status = "⚠ " + (it.message ?: "Operation failed") }
    }
    fun undo() {
        if (undoStack.isEmpty()) { status = "Nothing to undo"; return }
        redoStack.add(project.toJson())
        project = projectFromJson(undoStack.removeAt(undoStack.lastIndex))
        status = "Undo"; actionLog.record(Actor.USER, "Undo")
    }
    fun redo() {
        if (redoStack.isEmpty()) { status = "Nothing to redo"; return }
        undoStack.add(project.toJson())
        project = projectFromJson(redoStack.removeAt(redoStack.lastIndex))
        status = "Redo"; actionLog.record(Actor.USER, "Redo")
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
            "PDF", "PDF50" -> PendingExport("$base-A101-1-50.pdf") {
                exportPdf(project, 50) }
            "PDF100" -> PendingExport("$base-A101-1-100.pdf") {
                exportPdf(project, 100) }
            "CSV" -> PendingExport("$base-quantities.csv") {
                quantitiesCsv(project).toByteArray() }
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

    fun sendCommand(raw: String, region: List<Vec2>? = null) {
        val command = raw.trim(); if (command.isEmpty() || aiBusy) return
        messages.add(ChatMsg(true, command)); actionLog.record(Actor.USER, "Command: $command")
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
            NvidiaClient.ask(key, settings.model, project, command, actionLog, region)
                .onSuccess { reply ->
                    actionLog.record(Actor.AGENT, "Proposed: " + reply.take(160))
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

    fun handleCad(action: String) {
        val sel = selectedRoomIds
        val firstRoom = project.rooms.firstOrNull { it.id in sel }
            ?: project.rooms.firstOrNull { it.floorId == project.activeFloorId }
        fun needRoom(): String? = firstRoom?.id.also {
            if (it == null) status = "⚠ Select a room first (tap it with Select)"
        }
        when (action) {
            "merge" -> {
                val ids = if (sel.size >= 2) sel else
                    project.rooms.filter { it.floorId == project.activeFloorId }
                        .take(2).map { it.id }.toSet()
                tryCommit("Rooms merged") { mergeRooms(project, ids) }
                selectedRoomIds = emptySet()
            }
            "automerge" -> tryCommit(
                if (project.autoMerge) "Auto Merge off" else "Auto Merge on — touching rooms united") {
                setAutoMerge(project, !project.autoMerge) }
            "duplicate" -> needRoom()?.let { id -> tryCommit("Room duplicated") { duplicateRoom(project, id) } }
            "mirror" -> needRoom()?.let { id -> tryCommit("Room mirrored") { mirrorRoom(project, id) } }
            "offset_out" -> needRoom()?.let { id -> tryCommit("Room offset +0.5 m") { offsetRoom(project, id, 0.5) } }
            "offset_in" -> needRoom()?.let { id -> tryCommit("Room offset -0.5 m") { offsetRoom(project, id, -0.5) } }
            "split_room" -> needRoom()?.let { id -> tryCommit("Room split") { splitRoom(project, id) } }
            "array" -> needRoom()?.let { id -> tryCommit("Room array 2x2") { arrayRoom(project, id, 2, 2) } }
            "align_left" -> tryCommit("Rooms aligned left") { alignRooms(project, sel, AlignMode.LEFT) }
            "align_top" -> tryCommit("Rooms aligned top") { alignRooms(project, sel, AlignMode.TOP) }
            "distribute" -> tryCommit("Rooms distributed") { distributeRooms(project, sel) }
            "group" -> tryCommit("Rooms grouped") { groupRooms(project, sel, "group-1") }
            "ungroup" -> tryCommit("Rooms ungrouped") { groupRooms(project, sel, null) }
            "trim" -> selectedWallId?.let { id -> tryCommit("Wall trimmed") { trimWall(project, id) } }
                ?: run { status = "⚠ Select a wall first" }
            "extend" -> selectedWallId?.let { id -> tryCommit("Wall extended") { extendWall(project, id) } }
                ?: run { status = "⚠ Select a wall first" }
            "split_wall" -> selectedWallId?.let { id -> tryCommit("Wall split") { splitWall(project, id) } }
                ?: run { status = "⚠ Select a wall first" }
            "layer_rooms" -> tryCommit("Rooms layer toggled") {
                setLayerHidden(project, "Rooms", "Rooms" !in project.hiddenLayers) }
            "layer_walls" -> tryCommit("Walls layer toggled") {
                setLayerHidden(project, "Walls", "Walls" !in project.hiddenLayers) }
            "lock_rooms" -> tryCommit("Rooms layer lock toggled") {
                setLayerLocked(project, "Rooms", "Rooms" !in project.lockedLayers) }
            "quantities" -> showQuantities = true
            "sheet" -> showSheet = true
            "walltypes" -> showWallTypes = true
            "components" -> showComponents = true
            "autogrids" -> tryCommit("Datum grids generated (A/B/C · 1/2/3)") {
                autoGrids(project) }
            "north_cw" -> tryCommit("North rotated +15°") {
                setNorth(project, project.northDeg + 15.0) }
            "north_ccw" -> tryCommit("North rotated -15°") {
                setNorth(project, project.northDeg - 15.0) }
            "ortho" -> { ortho = !ortho; status = "Ortho lock ${if (ortho) "ON" else "OFF"}" }
            "polar" -> { polar = !polar; status = "Polar 15° ${if (polar) "ON" else "OFF"}" }
        }
    }

    fun handleRadial(action: String) {
        radialAt = null
        val wallId = selectedWallId
        val wall = project.walls.firstOrNull { it.id == wallId }
        if (wall == null) {
            status = "⚠ Long-press near a wall for its radial menu"
            return
        }
        when (action) {
            "move" -> { tool = Tool.SIZE; status = "Drag the wall to move it (SIZE)" }
            "split" -> tryCommit("Wall split") { splitWall(project, wall.id) }
            "door", "window" -> {
                val type = if (action == "door") OpeningType.DOOR else OpeningType.WINDOW
                val width = if (action == "door") 1.0 else 1.2
                val offset = maxOf(0.0, (wallLength(wall) - width) / 2.0)
                tryCommit("${if (action == "door") "Door" else "Window"} centred on wall") {
                    addOpeningCore(project, wall.id, type, offset, width)
                }
            }
            "type" -> showWallTypes = true
            "dimension" -> tryCommit("Associative dimension added") {
                addWallDimension(project, wall.id) }
            "copy" -> tryCommit("Wall copied") {
                addWall(project, wall.floorId,
                    Vec2(wall.a.x + 0.6, wall.a.y + 0.6),
                    Vec2(wall.b.x + 0.6, wall.b.y + 0.6))
            }
            "delete" -> {
                tryCommit("Wall deleted") { deleteWall(project, wall.id) }
                selectedWallId = null
            }
        }
    }

    Surface(color = pal.bg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                pal = pal, project = project, dark = dark,
                onToggleTheme = { dark = !dark; settings.darkTheme = dark },
                onSettings = { showSettings = true },
                ortho = ortho, polar = polar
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
                onAddStairs = { tryCommit("Stairs added") { addStair(project, project.activeFloorId, Vec2(0.5, 0.5)) } },
                autoMerge = project.autoMerge, onCad = ::handleCad,
                ortho = ortho, polar = polar
            )
            Row(Modifier.weight(1f).fillMaxWidth()) {
                ToolRail(
                    pal = pal, tool = tool, onTool = { tool = it; view = ViewMode.TOP },
                    onVibeSketch = { tool = Tool.VIBE; view = ViewMode.TOP; terminalOpen = true; status = "Vibe Sketch: draw around an area, then command the bubble" }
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
                                tryCommit("Round room ⌀${fmt(r * 2)}m") {
                                    addCircleRoom(project, project.activeFloorId, center, r)
                                }
                            },
                            onWallLine = { a, b ->
                                tryCommit("Wall ${fmt(hypot(b.x - a.x, b.y - a.y))}m") {
                                    addWall(project, project.activeFloorId, a, b)
                                }
                            },
                            onTapPoint = { pt ->
                                if (tool == Tool.SELECT) {
                                    val comp = project.components
                                        .filter { it.floorId == project.activeFloorId }
                                        .minByOrNull {
                                            hypot(it.at.x - pt.x, it.at.y - pt.y)
                                        }?.takeIf {
                                            hypot(it.at.x - pt.x, it.at.y - pt.y) < 0.8
                                        }
                                    if (comp != null) {
                                        selectedComponentId = comp.id
                                        selectedWallId = null
                                        status = "Component selected — duplicate / rotate / delete below"
                                    }
                                }
                                if (tool == Tool.SELECT) {
                                    val room = project.rooms.firstOrNull { r ->
                                        r.floorId == project.activeFloorId &&
                                            pointInPolygonInclusive(pt, r.polygon)
                                    }
                                    if (room != null) {
                                        selectedRoomIds = if (room.id in selectedRoomIds)
                                            selectedRoomIds - room.id else selectedRoomIds + room.id
                                        status = "${selectedRoomIds.size} room(s) selected"
                                    }
                                }
                                handleTap(project, tool, pt,
                                onSelect = { selectedWallId = it; status = if (it != null) "Wall selected" else "Ready" },
                                onCommit = { next, label -> commit(next, label) },
                                onError = { status = "⚠ $it" }) },
                            onSizeMove = { wallId, dx, dy ->
                                tryCommit("SIZE applied") { moveWall(project, wallId, dx, dy) }
                            },
                            selectedRoomIds = selectedRoomIds,
                            vibeRegion = vibeRegion,
                            onVibeRegion = { pts ->
                                vibeRegion = pts
                                actionLog.record(Actor.USER, "Vibe Sketch region marked")
                                status = "Region marked — write a command in the bubble"
                            },
                            onMoveRoom = { roomId, dx, dy ->
                                tryCommit("Room moved") { moveRoom(project, roomId, dx, dy) }
                            },
                            onMeasure = { status = it },
                            ortho = ortho, polar = polar,
                            onRadial = { offset, world ->
                                val wall = nearestWall(
                                    project, project.activeFloorId, world, 1.2)
                                if (wall != null) selectedWallId = wall.id
                                radialAt = androidx.compose.ui.geometry.Offset(
                                    offset.x.coerceIn(340f,
                                        maxOf(340f, canvasSize.width - 340f)),
                                    offset.y.coerceIn(340f,
                                        maxOf(340f, canvasSize.height - 340f))
                                )
                                status = "Radial menu — tap or flick"
                            },
                            onDimensionPair = { a, b ->
                                tryCommit("Associative dimension added") {
                                    addDimension(project, project.activeFloorId, a, b)
                                }
                            },
                            onComponentTap = { pt ->
                                tryCommit("Component placed") {
                                    addComponent(project, project.activeFloorId,
                                        componentTypeId, pt)
                                }
                            },
                            selectedComponentId = selectedComponentId,
                            demoInference = startScreen == "snap",
                            demoPill = startScreen == "pill"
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
                    if (vibeRegion.size >= 2) {
                        val cx = vibeRegion.map { it.x }.average()
                        val cy = vibeRegion.map { it.y }.max()
                        val anchor = transform.toScreen(Vec2(cx, cy))
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val xDp = with(density) { (anchor.x - 190f).toDp() }
                        val yDp = with(density) { (anchor.y - 190f).toDp() }
                        Surface(
                            color = pal.panel, shape = RoundedCornerShape(16.dp),
                            shadowElevation = 8.dp,
                            modifier = Modifier.align(Alignment.TopStart)
                                .padding(start = maxOf(8.dp, xDp), top = maxOf(8.dp, yDp))
                                .width(380.dp)
                                .border(1.5.dp, pal.accent, RoundedCornerShape(16.dp))
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text("✦ Vibe Sketch — command for the marked area",
                                    color = pal.accent, fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = vibeBubbleText,
                                    onValueChange = { vibeBubbleText = it },
                                    placeholder = { Text("e.g. add a window on the north wall") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Row {
                                    Button(onClick = {
                                        val cmd = vibeBubbleText.trim()
                                        if (cmd.isNotEmpty()) {
                                            terminalOpen = true
                                            sendCommand(cmd, vibeRegion)
                                            vibeBubbleText = ""
                                        }
                                    }) { Text("Send to agent") }
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(onClick = { vibeRegion = emptyList() }) {
                                        Text("Clear mark")
                                    }
                                }
                            }
                        }
                    }
                    selectedWallId?.let { id ->
                        project.walls.firstOrNull { it.id == id }?.let { wall ->
                            val wallOpenings = project.openings.filter { it.wallId == id }
                            WallCard(pal, wall,
                                onDelete = { tryCommit("Wall deleted") { deleteWall(project, id) }; selectedWallId = null },
                                onClose = { selectedWallId = null },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                                typeName = project.wallTypeOf(wall)?.name?.substringBefore(" "),
                                onCycleType = {
                                    val types = project.wallTypes
                                    if (types.isNotEmpty()) {
                                        val idx = types.indexOfFirst { it.id == wall.typeId }
                                        val next = types[(idx + 1) % types.size]
                                        tryCommit("Wall type: ${next.name}") {
                                            setWallType(project, id, next.id)
                                        }
                                    }
                                },
                                onDimension = {
                                    tryCommit("Associative dimension added") {
                                        addWallDimension(project, id)
                                    }
                                },
                                onExactLength = { exactLengthWallId = id },
                                openingSummary = wallOpenings.firstOrNull()?.let { o ->
                                    "${o.mark.ifBlank { o.type.name.lowercase() }} " +
                                        "${fmt(o.widthM)} m @ ${fmt(o.offsetM)} m"
                                } ?: "",
                                onOpeningMove = { delta ->
                                    wallOpenings.firstOrNull()?.let { o ->
                                        tryCommit("Opening moved") {
                                            moveOpening(project, o.id, delta)
                                        }
                                    }
                                },
                                onOpeningFlip = {
                                    wallOpenings.firstOrNull()?.let { o ->
                                        tryCommit("Door swing flipped") {
                                            flipOpening(project, o.id)
                                        }
                                    }
                                }
                            )
                        }
                    }
                    selectedComponentId?.let { cid ->
                        project.components.firstOrNull { it.id == cid }?.let { inst ->
                            val type = project.componentTypes
                                .firstOrNull { it.id == inst.typeId }
                            Surface(
                                color = pal.panel,
                                shape = RoundedCornerShape(14.dp),
                                shadowElevation = 6.dp,
                                modifier = Modifier.align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp)
                                    .border(1.dp, pal.panelBorder,
                                        RoundedCornerShape(14.dp))
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${type?.name ?: "Component"} · " +
                                            "${inst.rotationDeg.toInt()}°",
                                        color = pal.text, fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    TextButton(onClick = {
                                        tryCommit("Component duplicated") {
                                            duplicateComponent(project, cid)
                                        }
                                    }) { Text("Duplicate") }
                                    TextButton(onClick = {
                                        tryCommit("Component rotated 90°") {
                                            rotateComponent(project, cid)
                                        }
                                    }) { Text("Rotate") }
                                    TextButton(onClick = { showComponents = true }) {
                                        Text("Type…")
                                    }
                                    TextButton(onClick = {
                                        tryCommit("Component deleted") {
                                            deleteComponent(project, cid)
                                        }
                                        selectedComponentId = null
                                    }) { Text("Delete", color = pal.danger) }
                                    TextButton(onClick = {
                                        selectedComponentId = null
                                    }) { Text("Close") }
                                }
                            }
                        }
                    }
                    radialAt?.let { centre ->
                        RadialMenu(
                            pal = pal, centerPx = centre,
                            contextLabel = selectedWallId?.let { id ->
                                project.walls.firstOrNull { it.id == id }?.let { w ->
                                    "Wall ${fmt(wallLength(w))} m"
                                }
                            } ?: "Wall",
                            onAction = ::handleRadial,
                            onDismiss = { radialAt = null }
                        )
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
                            commit(next, "AI change applied", Actor.AGENT)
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
    if (showQuantities) {
        QuantitiesDialog(pal, project,
            onExportCsv = { showQuantities = false; startExport("CSV") },
            onClose = { showQuantities = false })
    }
    if (showSheet) {
        SheetDialog(pal, project,
            onScale = { denom -> project = project.copy(sheetScale = denom) },
            onExportPdf = { denom ->
                showSheet = false
                startExport(if (denom == 100) "PDF100" else "PDF50")
            },
            onClose = { showSheet = false })
    }
    if (showWallTypes) {
        WallTypesDialog(pal, project, selectedWallId,
            onAssign = { typeId ->
                selectedWallId?.let { id ->
                    tryCommit("Wall type assigned") {
                        setWallType(project, id, typeId)
                    }
                }
                showWallTypes = false
            },
            onAdjustThickness = { type, delta ->
                val layers = type.layers.toMutableList()
                val idx = layers.indexOfFirst { it.function == "insulation" }
                    .takeIf { it >= 0 } ?: 0
                val layer = layers[idx]
                val newThickness = (layer.thicknessM + delta).coerceAtLeast(0.01)
                layers[idx] = layer.copy(thicknessM = newThickness)
                tryCommit("Wall type ${type.name} updated — instances follow") {
                    updateWallType(project, type.copy(layers = layers))
                }
            },
            onClose = { showWallTypes = false })
    }
    if (showComponents) {
        ComponentsDialog(pal, project, componentTypeId,
            onPick = { type ->
                componentTypeId = type.id
                tool = Tool.COMPONENT
                view = ViewMode.TOP
                showComponents = false
                status = "Tap the plan to place ${type.name}"
            },
            onAdjustType = { type, dw, dd ->
                tryCommit("Component type ${type.name} resized — instances follow") {
                    updateComponentType(project, type.copy(
                        widthM = (type.widthM + dw).coerceAtLeast(0.1),
                        depthM = (type.depthM + dd).coerceAtLeast(0.1)
                    ))
                }
            },
            onClose = { showComponents = false })
    }
    exactLengthWallId?.let { wallId ->
        val wall = project.walls.firstOrNull { it.id == wallId }
        if (wall != null) {
            var text by remember(wallId) { mutableStateOf(fmt(wallLength(wall))) }
            var error by remember(wallId) { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = { exactLengthWallId = null },
                title = { Text("Exact wall length — tap-to-type") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it; error = null },
                            singleLine = true, label = { Text("Length") }
                        )
                        Text("3.2m · 320cm · 3200mm · 10'6\" · +200",
                            color = pal.muted, fontSize = 12.sp)
                        error?.let {
                            Text("⚠ $it", color = pal.danger, fontSize = 13.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        Units.parseLengthM(text, currentM = wallLength(wall))
                            .onSuccess { len ->
                                tryCommit("Wall length set to ${fmt(len)} m") {
                                    setWallLength(project, wallId, len)
                                }
                                exactLengthWallId = null
                            }
                            .onFailure { error = it.message }
                    }) { Text("Set exact") }
                },
                dismissButton = {
                    TextButton(onClick = { exactLengthWallId = null }) {
                        Text("Cancel")
                    }
                }
            )
        } else exactLengthWallId = null
    }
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

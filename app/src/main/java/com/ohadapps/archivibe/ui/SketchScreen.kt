package com.ohadapps.vibechitect.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.BuildConfig
import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.EditorView
import com.ohadapps.vibechitect.core.EraserSize
import com.ohadapps.vibechitect.core.HouseTemplate
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.SketchStroke
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.addFloor
import com.ohadapps.vibechitect.core.demoStrokes
import com.ohadapps.vibechitect.core.elevationStrokeToPlan
import com.ohadapps.vibechitect.core.ensureFloorForElevation
import com.ohadapps.vibechitect.core.eraseFromStrokes
import com.ohadapps.vibechitect.core.houseTemplate
import com.ohadapps.vibechitect.core.interpretAllFloors
import com.ohadapps.vibechitect.core.interpretSketch
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.setFloorHeight
import com.ohadapps.vibechitect.core.strokesFromProject
import com.ohadapps.vibechitect.data.AppSettings
import com.ohadapps.vibechitect.data.ProjectStore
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
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The one-tool Vibechitect, fully local.
 *
 * Centre: one sketch canvas with camera directions inside the editor.
 * Plan draws walls along the length and width of the house; Front and
 * Side draw elevations, where the vertical axis is height, so drawing
 * higher builds the next floor. Floor chips switch storeys, add a
 * floor, or copy the current floor up. A designed starter house can
 * be loaded and then edited with the same tool. Side: the clean plan
 * of the active floor and the live 3D model. No key, no internet.
 */

private data class Snapshot(val strokes: List<SketchStroke>, val project: Project)
private data class PendingExport(val fileName: String, val bytes: () -> ByteArray)

@Composable
fun SketchScreen(startDemo: Boolean, startDark: Boolean?, startScreen: String? = null) {
    val context = LocalContext.current
    val store = remember { ProjectStore(context) }
    val settings = remember { AppSettings(context) }
    val scope = rememberCoroutineScope()

    var dark by remember { mutableStateOf(startDark ?: settings.darkTheme) }
    val pal = palette(dark)

    val initial = remember {
        when {
            startScreen == "empty" -> Snapshot(emptyList(), newProject("My plan"))
            startScreen == "eraser" -> {
                val cut = eraseFromStrokes(
                    demoStrokes(),
                    listOf(Vec2(2.5, -0.8), Vec2(2.5, 0.8)),
                    EraserSize.MEDIUM.radiusM
                ).strokes
                val base = newProject("Demo plan")
                Snapshot(
                    cut.map { it.copy(floorId = base.activeFloorId) },
                    interpretSketch(base, cut).project
                )
            }
            startDemo || startScreen?.startsWith("camera-") == true ||
                startScreen in listOf("front", "side", "house", "export", "settings") -> {
                val (base, strokes) = houseTemplate(HouseTemplate.TWO_FLOORS)
                Snapshot(strokes, interpretAllFloors(base, strokes).project)
            }
            else -> {
                val saved = store.lastProject()
                val savedStrokes = loadStrokes(context)
                when {
                    saved != null && savedStrokes.isNotEmpty() -> {
                        val strokes = savedStrokes.map {
                            if (it.floorId == null) it.copy(floorId = saved.activeFloorId) else it
                        }
                        Snapshot(strokes, interpretAllFloors(saved, strokes).project)
                    }
                    saved != null && saved.walls.isNotEmpty() ->
                        Snapshot(strokesFromProject(saved), saved)
                    else -> Snapshot(emptyList(), newProject("My plan"))
                }
            }
        }
    }
    var project by remember { mutableStateOf(initial.project) }
    val strokes = remember { mutableStateListOf<SketchStroke>().apply { addAll(initial.strokes) } }
    val currentStroke = remember { mutableStateListOf<Vec2>() }
    var summary by remember { mutableStateOf(interpretAllFloors(initial.project, initial.strokes)) }
    var status by remember {
        mutableStateOf(
            if (initial.strokes.isEmpty()) "Sketch a room outline, or load a starter house"
            else "Live: ${summary.roomCount} room(s) · ${summary.wallCount} walls · " +
                "${project.floors.size} floor(s)"
        )
    }
    val history = remember { mutableStateListOf<Snapshot>() }

    var editorView by remember {
        mutableStateOf(
            when (startScreen) {
                "front" -> EditorView.FRONT
                "side" -> EditorView.SIDE
                else -> EditorView.PLAN
            }
        )
    }

    val scalePx = remember { mutableFloatStateOf(64f) }
    val origin = remember { mutableStateOf(Offset(140f, 560f)) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }
    var hover by remember { mutableStateOf<Offset?>(null) }
    var penWidth by remember { mutableFloatStateOf(4f) }
    var eraserMode by remember { mutableStateOf(startScreen == "eraser") }
    var eraserSize by remember {
        mutableStateOf(if (startScreen == "eraser") EraserSize.MEDIUM else EraserSize.FINE)
    }
    var eraserCursor by remember { mutableStateOf<Offset?>(null) }

    val initialCameraPreset = when (startScreen) {
        "camera-top" -> CameraPreset.TOP
        "camera-front" -> CameraPreset.FRONT
        "camera-side" -> CameraPreset.SIDE
        "camera-corner" -> CameraPreset.CORNER
        "camera-eye" -> CameraPreset.EYE_LEVEL
        else -> CameraPreset.ISOMETRIC
    }
    var camera by remember { mutableStateOf(initialCameraPreset.state()) }
    var cameraPreset by remember { mutableStateOf<CameraPreset?>(initialCameraPreset) }

    var showSettings by remember { mutableStateOf(startScreen == "settings") }
    var showExport by remember { mutableStateOf(startScreen == "export") }
    var showHouse by remember { mutableStateOf(startScreen == "house") }
    var pendingExport by remember { mutableStateOf<PendingExport?>(null) }

    fun pushHistory() {
        history.add(Snapshot(strokes.toList(), project))
        if (history.size > 80) history.removeAt(0)
    }

    fun reinterpret(extra: SketchStroke? = null, announce: Boolean = false) {
        val all = if (extra != null && extra.points.size > 1) strokes + extra else strokes.toList()
        val result = interpretAllFloors(project, all)
        project = result.project
        summary = result
        if (announce) {
            status = when {
                result.roomCount > 0 ->
                    "${result.roomCount} room(s) · ${fmt(result.totalAreaM2)} m² · " +
                        "${result.wallCount} walls · ${project.floors.size} floor(s)"
                result.wallCount > 0 -> "Walls drawn — close a loop to make a room"
                else -> "Sketch a room outline, or load a starter house"
            }
        }
    }

    LaunchedEffect(project, strokes.size) {
        delay(700)
        withContext(Dispatchers.IO) {
            store.save(project)
            saveStrokes(context, strokes.toList())
        }
    }
    LaunchedEffect(canvasSize) {
        if (!fitted && canvasSize.width > 0) {
            scalePx.floatValue = min(canvasSize.width / 13.5f, canvasSize.height / 9.0f)
            origin.value = Offset(canvasSize.width * 0.15f, canvasSize.height * 0.74f)
            fitted = true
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

    fun startExport(kind: String) {
        val base = project.name.ifBlank { "vibechitect" }
            .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "vibechitect" }
        val pending = when (kind) {
            "pdf" -> PendingExport("$base.pdf") { exportPdf(project) }
            "png" -> PendingExport("$base.png") { exportPng(project, dark) }
            "svg" -> PendingExport("$base.svg") { exportSvg(project).toByteArray() }
            "dxf" -> PendingExport("$base.dxf") { exportDxf(project).toByteArray() }
            "ifc" -> PendingExport("$base.ifc") { exportIfc(project).toByteArray() }
            "gltf" -> PendingExport("$base.gltf") { exportGltf(project).toByteArray() }
            else -> PendingExport("$base.vibechitect") { exportArchivibe(project) }
        }
        pendingExport = pending
        exportLauncher.launch(pending.fileName)
    }

    fun loadTemplate(template: HouseTemplate) {
        pushHistory()
        val (base, templateStrokes) = houseTemplate(template)
        project = base
        strokes.clear(); strokes.addAll(templateStrokes)
        editorView = EditorView.PLAN
        eraserMode = false
        reinterpret(announce = true)
        status = "${template.label} loaded — sketch over it, erase, or add a floor"
    }

    val activeFloor = project.floors.firstOrNull { it.id == project.activeFloorId }

    Row(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.weight(1.85f).fillMaxHeight().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vibechitect", color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(pal.accentSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        "v${BuildConfig.VERSION_NAME}", color = pal.accent,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Local engine · no key · no internet",
                    color = pal.muted, fontSize = 12.5.sp, maxLines = 1
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(status, color = pal.muted, fontSize = 13.5.sp, maxLines = 1)
            Spacer(Modifier.height(8.dp))

            // Camera direction in the editor + floors.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorView.entries.forEach { view ->
                    EditorChip(pal, view.label, active = editorView == view) {
                        editorView = view
                        if (view != EditorView.PLAN) eraserMode = false
                        status = view.hint
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text("Floor", color = pal.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                project.floors.sortedBy { it.level }.forEach { floor ->
                    EditorChip(
                        pal,
                        if (floor.level == 0) "Ground" else "Floor ${floor.level}",
                        active = floor.id == project.activeFloorId
                    ) {
                        project = project.copy(activeFloorId = floor.id)
                        status = "${floor.name} · +${fmt(floor.elevationM)} m · " +
                            "height ${fmt(floor.heightM)} m"
                    }
                }
                EditorChip(pal, "+ Floor", active = false) {
                    pushHistory()
                    project = addFloor(project, copyWalls = false)
                    status = "New empty floor — sketch it, or copy the floor below up"
                    reinterpret()
                }
                EditorChip(pal, "Copy up", active = false) {
                    pushHistory()
                    val sourceId = project.activeFloorId
                    val grown = addFloor(project, copyWalls = true)
                    val newFloorId = grown.activeFloorId
                    strokes.addAll(
                        strokes.filter { (it.floorId ?: sourceId) == sourceId }
                            .map { it.copy(floorId = newFloorId) }
                    )
                    project = grown
                    reinterpret(announce = true)
                    status = "Floor copied up — now edit the new storey"
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(pal.panel)
                    .border(1.dp, pal.panelBorder, RoundedCornerShape(18.dp))
                    .onSizeChanged { canvasSize = it }
            ) {
                SketchCanvas(
                    pal = pal,
                    project = project,
                    strokes = strokes,
                    currentStroke = currentStroke,
                    editorView = editorView,
                    scalePx = scalePx.floatValue,
                    origin = origin.value,
                    hover = hover,
                    penWidth = penWidth,
                    eraserCursor = eraserCursor,
                    eraserRadiusPx = (eraserSize.radiusM * scalePx.floatValue).toFloat(),
                    modifier = Modifier.fillMaxSize().pointerInput(editorView) {
                        var drawingId: Long? = null
                        var erasing = false
                        var stylusDown = false
                        var snapshotTaken = false
                        var lastLiveMs = 0L
                        val pointers = mutableMapOf<Long, Offset>()
                        var lastCentroid: Offset? = null
                        var lastSpread = 0f
                        var lastErasePoint: Vec2? = null

                        fun toEditor(pos: Offset): Vec2 = Vec2(
                            ((pos.x - origin.value.x) / scalePx.floatValue).toDouble(),
                            ((origin.value.y - pos.y) / scalePx.floatValue).toDouble()
                        )

                        fun applyErase(from: Vec2, to: Vec2) {
                            val floorId = project.activeFloorId
                            val floorStrokes = strokes.filter {
                                (it.floorId ?: floorId) == floorId
                            }
                            val result = eraseFromStrokes(
                                floorStrokes, listOf(from, to), eraserSize.radiusM
                            )
                            if (result.changed) {
                                if (!snapshotTaken) {
                                    pushHistory(); snapshotTaken = true
                                }
                                val others = strokes.filter {
                                    (it.floorId ?: floorId) != floorId
                                }
                                strokes.clear()
                                strokes.addAll(others)
                                strokes.addAll(result.strokes.map { it.copy(floorId = floorId) })
                                reinterpret()
                            }
                        }

                        fun livePreview() {
                            if (currentStroke.size < 2) return
                            if (editorView == EditorView.PLAN) {
                                reinterpret(
                                    SketchStroke(currentStroke.toList(), project.activeFloorId)
                                )
                            } else {
                                val topZ = currentStroke.maxOf { it.y }
                                val grown = ensureFloorForElevation(project, topZ)
                                if (grown.floors.size != project.floors.size) {
                                    project = grown
                                }
                                elevationStrokeToPlan(
                                    project, editorView, currentStroke.toList()
                                )?.let { reinterpret(it.stroke) }
                            }
                        }

                        fun finishStroke() {
                            if (currentStroke.size < 2) return
                            val raw = currentStroke.toList()
                            val pathLen = raw.zipWithNext()
                                .sumOf { (a, b) -> hypot(a.x - b.x, a.y - b.y) }
                            if (pathLen <= 0.25) {
                                if (snapshotTaken && history.isNotEmpty()) {
                                    history.removeAt(history.lastIndex)
                                }
                                reinterpret()
                                return
                            }
                            if (editorView == EditorView.PLAN) {
                                strokes.add(SketchStroke(raw, project.activeFloorId))
                                reinterpret(announce = true)
                            } else {
                                val topZ = raw.maxOf { it.y }
                                project = ensureFloorForElevation(project, topZ)
                                val converted = elevationStrokeToPlan(project, editorView, raw)
                                if (converted == null) {
                                    reinterpret()
                                    return
                                }
                                converted.floorHeightM?.let { height ->
                                    project = setFloorHeight(
                                        project, converted.floorId, height
                                    )
                                }
                                strokes.add(converted.stroke)
                                project = project.copy(activeFloorId = converted.floorId)
                                reinterpret(announce = true)
                                val floorName = project.floors
                                    .firstOrNull { it.id == converted.floorId }?.name
                                status = "Wall added from ${editorView.label} view" +
                                    (floorName?.let { " on $it" } ?: "") +
                                    " · ${summary.roomCount} room(s) · ${summary.wallCount} walls"
                            }
                        }

                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                for (change in event.changes) {
                                    val id = change.id.value
                                    when {
                                        change.pressed && !change.previousPressed -> {
                                            val isStylus = change.type == PointerType.Stylus ||
                                                change.type == PointerType.Eraser
                                            if (stylusDown && !isStylus) continue
                                            pointers[id] = change.position
                                            if (pointers.size == 2 && drawingId != null) {
                                                currentStroke.clear()
                                                drawingId = null
                                                reinterpret()
                                                lastCentroid = null
                                                continue
                                            }
                                            if (pointers.size == 1) {
                                                if (isStylus) stylusDown = true
                                                erasing = editorView == EditorView.PLAN &&
                                                    (change.type == PointerType.Eraser || eraserMode)
                                                drawingId = id
                                                snapshotTaken = false
                                                if (erasing) {
                                                    eraserCursor = change.position
                                                    val at = toEditor(change.position)
                                                    lastErasePoint = at
                                                    applyErase(at, at)
                                                } else {
                                                    pushHistory(); snapshotTaken = true
                                                    currentStroke.clear()
                                                    currentStroke.add(toEditor(change.position))
                                                }
                                            }
                                            change.consume()
                                        }
                                        change.pressed && change.previousPressed -> {
                                            val previous = pointers[id]
                                            pointers[id] = change.position
                                            when {
                                                pointers.size >= 2 -> {
                                                    val pts = pointers.values.toList()
                                                    val centroid = Offset(
                                                        pts.map { it.x }.average().toFloat(),
                                                        pts.map { it.y }.average().toFloat()
                                                    )
                                                    val spread = pts.maxOf {
                                                        hypot(it.x - centroid.x, it.y - centroid.y)
                                                    }
                                                    lastCentroid?.let { last ->
                                                        origin.value += centroid - last
                                                        if (lastSpread > 10f && spread > 10f) {
                                                            val ratio = (spread / lastSpread)
                                                                .coerceIn(0.8f, 1.25f)
                                                            val newScale = (scalePx.floatValue * ratio)
                                                                .coerceIn(18f, 260f)
                                                            val applied = newScale / scalePx.floatValue
                                                            origin.value = centroid -
                                                                (centroid - origin.value) * applied
                                                            scalePx.floatValue = newScale
                                                        }
                                                    }
                                                    lastCentroid = centroid
                                                    lastSpread = spread
                                                }
                                                id == drawingId && erasing -> {
                                                    eraserCursor = change.position
                                                    val at = toEditor(change.position)
                                                    applyErase(lastErasePoint ?: at, at)
                                                    lastErasePoint = at
                                                }
                                                id == drawingId -> {
                                                    penWidth =
                                                        2.5f + (change.pressure.coerceIn(0f, 1f) * 4f)
                                                    val pt = toEditor(change.position)
                                                    val lastPt = currentStroke.lastOrNull()
                                                    if (lastPt == null ||
                                                        hypot(pt.x - lastPt.x, pt.y - lastPt.y) > 0.04
                                                    ) {
                                                        currentStroke.add(pt)
                                                        val now = System.currentTimeMillis()
                                                        if (now - lastLiveMs > 40) {
                                                            lastLiveMs = now
                                                            livePreview()
                                                        }
                                                    }
                                                }
                                            }
                                            if (previous != null) change.consume()
                                        }
                                        !change.pressed && change.previousPressed -> {
                                            pointers.remove(id)
                                            if (pointers.size < 2) {
                                                lastCentroid = null; lastSpread = 0f
                                            }
                                            if (id == drawingId) {
                                                if (change.type == PointerType.Stylus ||
                                                    change.type == PointerType.Eraser
                                                ) stylusDown = false
                                                if (!erasing) finishStroke()
                                                if (erasing && snapshotTaken) {
                                                    reinterpret(announce = true)
                                                    status = "Erased part of the ink " +
                                                        "(${eraserSize.label} · " +
                                                        "${fmt(eraserSize.diameterM)} m) — " +
                                                        "${summary.roomCount} room(s) · " +
                                                        "${summary.wallCount} walls"
                                                }
                                                eraserCursor = null
                                                lastErasePoint = null
                                                currentStroke.clear()
                                                drawingId = null
                                                erasing = false
                                            }
                                            change.consume()
                                        }
                                        else -> {
                                            if (event.type == PointerEventType.Move) {
                                                when {
                                                    editorView == EditorView.PLAN &&
                                                        (change.type == PointerType.Eraser ||
                                                            (eraserMode &&
                                                                change.type == PointerType.Stylus)) ->
                                                        eraserCursor = change.position
                                                    change.type == PointerType.Stylus ->
                                                        hover = change.position
                                                }
                                            }
                                        }
                                    }
                                }
                                if (event.type == PointerEventType.Exit) {
                                    hover = null; eraserCursor = null
                                }
                            }
                        }
                    }
                )
                EraserControls(
                    pal = pal,
                    eraserMode = eraserMode,
                    eraserSize = eraserSize,
                    onToggle = {
                        if (it && editorView != EditorView.PLAN) {
                            status = "Erase works in Plan view — switch to Plan to cut ink"
                        } else {
                            eraserMode = it
                            status = if (it) {
                                "Eraser ${eraserSize.label} · ${fmt(eraserSize.diameterM)} m — " +
                                    "drag over ink to cut only that part"
                            } else {
                                editorView.hint
                            }
                        }
                    },
                    onSize = {
                        eraserSize = it
                        if (editorView == EditorView.PLAN) {
                            eraserMode = true
                            status = "Eraser ${it.label} · ${fmt(it.diameterM)} m — " +
                                "drag over ink to cut only that part"
                        } else {
                            status = "Eraser ${it.label} ready in Plan view"
                        }
                    },
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MinimalButton(pal, "↩ Undo", enabled = history.isNotEmpty()) {
                    val snap = history.removeAt(history.lastIndex)
                    strokes.clear(); strokes.addAll(snap.strokes)
                    project = snap.project
                    summary = interpretAllFloors(snap.project, snap.strokes)
                    status = "Undo"
                }
                MinimalButton(
                    pal, "Clear floor",
                    enabled = strokes.any {
                        (it.floorId ?: project.activeFloorId) == project.activeFloorId
                    }
                ) {
                    pushHistory()
                    val floorId = project.activeFloorId
                    strokes.removeAll { (it.floorId ?: floorId) == floorId }
                    reinterpret(announce = true)
                }
                Spacer(Modifier.weight(1f))
                MinimalButton(pal, "⌂ House", accent = true) { showHouse = true }
                MinimalButton(pal, "Export") { showExport = true }
                MinimalButton(pal, "⚙ Settings") { showSettings = true }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when (editorView) {
                    EditorView.PLAN ->
                        "Plan: sketch walls along length and width. Close a loop for a room, " +
                            "tick across a wall for a door. Two fingers pan/zoom."
                    EditorView.FRONT ->
                        "Front: draw along the length of the house. The height band you " +
                            "draw in is the floor — draw higher to build the next storey."
                    EditorView.SIDE ->
                        "Side: draw along the width of the house. The height band you " +
                            "draw in is the floor — draw higher to build the next storey."
                },
                color = pal.muted, fontSize = 11.5.sp
            )
        }

        Column(
            Modifier.weight(1f).fillMaxHeight().padding(top = 14.dp, end = 14.dp, bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Live build", color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(
                    "${summary.roomCount} rooms · ${fmt(summary.totalAreaM2)} m² · " +
                        "${project.floors.size} floors",
                    color = pal.muted, fontSize = 12.5.sp, maxLines = 1
                )
            }
            Spacer(Modifier.height(8.dp))
            LiveCard(
                pal,
                "Clean plan · ${activeFloor?.name ?: "Ground floor"}",
                Modifier.weight(1f)
            ) {
                Box(Modifier.fillMaxSize()) {
                    CleanPlanCanvas(project, pal, Modifier.fillMaxSize())
                    if (project.walls.none { it.floorId == project.activeFloorId }) {
                        EmptyHint(pal, "This floor's clean plan appears here as you sketch")
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LiveCard(pal, "3D · sun, shadows, camera presets", Modifier.weight(1.05f)) {
                Box(Modifier.fillMaxSize()) {
                    ThreeDCanvas(
                        project, pal, Modifier.fillMaxSize(),
                        camera = camera,
                        selectedPreset = cameraPreset,
                        onCameraChange = { newCamera, preset ->
                            camera = newCamera
                            cameraPreset = preset
                        }
                    )
                    if (project.walls.isEmpty()) {
                        EmptyHint(pal, "…and the 3D house rises here, live")
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            pal, dark,
            onTheme = { dark = it; settings.darkTheme = it },
            onClose = { showSettings = false }
        )
    }
    if (showExport) {
        ExportDialog(pal, project, onClose = { showExport = false }) { kind ->
            showExport = false
            startExport(kind)
        }
    }
    if (showHouse) {
        AlertDialog(
            onDismissRequest = { showHouse = false },
            title = { Text("Starter house") },
            text = {
                Column {
                    Text(
                        "A designed house from zero, generated on this tablet. " +
                            "Load one, then keep editing with the same tool: " +
                            "sketch, erase, switch floors, draw in Front or Side.",
                        color = pal.muted, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    HouseTemplate.entries.forEach { template ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(pal.accentSoft)
                                .clickable {
                                    showHouse = false
                                    loadTemplate(template)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    template.label, color = pal.text,
                                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                                )
                                Text(template.blurb, color = pal.muted, fontSize = 12.5.sp)
                            }
                            Text("Load", color = pal.accent, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHouse = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EditorChip(
    pal: Palette,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (active) pal.accent else pal.accentSoft)
            .border(1.dp, if (active) pal.accent else pal.panelBorder, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (active) Color.White else pal.accent,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun EraserControls(
    pal: Palette,
    eraserMode: Boolean,
    eraserSize: EraserSize,
    onToggle: (Boolean) -> Unit,
    onSize: (EraserSize) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(pal.panel.copy(alpha = 0.92f))
            .border(1.dp, pal.panelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(if (!eraserMode) pal.accent else pal.accentSoft)
                .clickable { onToggle(false) }
                .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            Text(
                "✏ Sketch",
                color = if (!eraserMode) Color.White else pal.accent,
                fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
        }
        Box(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(if (eraserMode) pal.danger else pal.accentSoft)
                .clickable { onToggle(true) }
                .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            Text(
                "⌫ Erase",
                color = if (eraserMode) Color.White else pal.accent,
                fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
        }
        EraserSize.entries.forEach { size ->
            val active = eraserMode && size == eraserSize
            Column(
                Modifier.clip(RoundedCornerShape(10.dp))
                    .background(if (active) pal.danger.copy(alpha = 0.14f) else Color.Transparent)
                    .border(
                        1.dp,
                        if (active) pal.danger else pal.panelBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSize(size) }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val dot = when (size) {
                    EraserSize.FINE -> 8.dp
                    EraserSize.MEDIUM -> 13.dp
                    EraserSize.LARGE -> 18.dp
                    EraserSize.XL -> 24.dp
                }
                Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(dot).clip(RoundedCornerShape(999.dp))
                            .background(if (active) pal.danger else pal.muted)
                    )
                }
                Text(
                    "${size.label} ${fmt(size.diameterM)}m",
                    color = if (active) pal.danger else pal.muted,
                    fontSize = 10.sp, maxLines = 1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun MinimalButton(
    pal: Palette,
    label: String,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    if (accent) {
        Button(
            onClick = onClick, enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = pal.accent),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.height(46.dp)
        ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
    } else {
        OutlinedButton(
            onClick = onClick, enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.height(46.dp)
        ) {
            Text(
                label, fontSize = 14.sp, maxLines = 1,
                color = if (enabled) pal.text else pal.muted
            )
        }
    }
}

@Composable
private fun LiveCard(
    pal: Palette,
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(pal.panel)
            .border(1.dp, pal.panelBorder, RoundedCornerShape(18.dp)).padding(10.dp)
    ) {
        Text(title, color = pal.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp))) { content() }
    }
}

@Composable
private fun EmptyHint(pal: Palette, text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = pal.muted, fontSize = 13.sp)
    }
}

@Composable
private fun ExportDialog(
    pal: Palette,
    project: Project,
    onClose: () -> Unit,
    onExport: (String) -> Unit
) {
    val options = listOf(
        "pdf" to "PDF sheet · scaled 1:${project.sheetScale}, title block, quantities",
        "png" to "PNG plan image",
        "svg" to "SVG vector plan",
        "dxf" to "DXF · layered CAD drawing (metres)",
        "ifc" to "IFC4 · BIM model (walls, spaces, openings)",
        "gltf" to "glTF · 3D model",
        "project" to "Vibechitect project file (model + SVG + quantities)"
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Export") },
        text = {
            Column {
                if (project.walls.isEmpty()) {
                    Text(
                        "Nothing drawn yet — exports will be empty until you sketch.",
                        color = pal.danger, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                }
                options.forEach { (kind, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable { onExport(kind) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            kind.uppercase(), color = pal.accent, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.width(64.dp)
                        )
                        Text(label, color = pal.text, fontSize = 13.5.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

// ---------------------------------------------------------------------------
// Editor canvas: Plan (length × width), Front (length × height),
// Side (width × height). One coordinate transform serves all three.
// ---------------------------------------------------------------------------

@Composable
private fun SketchCanvas(
    pal: Palette,
    project: Project,
    strokes: List<SketchStroke>,
    currentStroke: List<Vec2>,
    editorView: EditorView,
    scalePx: Float,
    origin: Offset,
    hover: Offset?,
    penWidth: Float,
    eraserCursor: Offset? = null,
    eraserRadiusPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        fun toScreen(p: Vec2) = Offset(
            origin.x + (p.x * scalePx).toFloat(),
            origin.y - (p.y * scalePx).toFloat()
        )
        val minH = floor(((0f - origin.x) / scalePx).toDouble() * 2) / 2
        val maxH = ((size.width - origin.x) / scalePx).toDouble()
        val minV = floor(((origin.y - size.height) / scalePx).toDouble() * 2) / 2
        val maxV = (origin.y / scalePx).toDouble()

        var gx = minH
        while (gx <= maxH) {
            val major = abs(gx - Math.round(gx)) < 0.01
            val x = origin.x + (gx * scalePx).toFloat()
            drawLine(
                if (major) pal.gridMajor else pal.gridMinor,
                Offset(x, 0f), Offset(x, size.height), if (major) 1.4f else 1f
            )
            gx += 0.5
        }
        var gy = minV
        while (gy <= maxV) {
            val major = abs(gy - Math.round(gy)) < 0.01
            val y = origin.y - (gy * scalePx).toFloat()
            drawLine(
                if (major) pal.gridMajor else pal.gridMinor,
                Offset(0f, y), Offset(size.width, y), if (major) 1.4f else 1f
            )
            gy += 0.5
        }
        drawLine(
            pal.accent.copy(alpha = 0.35f),
            Offset(origin.x, 0f), Offset(origin.x, size.height), 1.6f
        )
        drawLine(
            pal.accent.copy(alpha = 0.35f),
            Offset(0f, origin.y), Offset(size.width, origin.y), 1.6f
        )

        if (editorView == EditorView.PLAN) {
            // Ghost of interpreted walls under the ink, active floor only.
            project.walls.filter { it.floorId == project.activeFloorId }.forEach { wall ->
                drawLine(
                    pal.accent.copy(alpha = 0.28f), toScreen(wall.a), toScreen(wall.b),
                    strokeWidth = max(6f, (wall.thicknessM * scalePx).toFloat()),
                    cap = StrokeCap.Round
                )
            }
            // Faint footprint of the floor below, to align storeys.
            val activeLevel = project.floors
                .firstOrNull { it.id == project.activeFloorId }?.level ?: 0
            val below = project.floors.firstOrNull { it.level == activeLevel - 1 }
            if (below != null) {
                project.walls.filter { it.floorId == below.id }.forEach { wall ->
                    drawLine(
                        pal.muted.copy(alpha = 0.22f), toScreen(wall.a), toScreen(wall.b),
                        strokeWidth = 3f, cap = StrokeCap.Round
                    )
                }
            }
        } else {
            // Elevation ghost: every floor as a labelled height band,
            // walls as rectangles, openings in colour.
            val front = editorView == EditorView.FRONT
            fun horiz(v: Vec2) = if (front) v.x else v.y
            project.floors.sortedBy { it.level }.forEach { floor ->
                val bandTop = toScreen(Vec2(minH, floor.elevationM + floor.heightM)).y
                val bandBottom = toScreen(Vec2(minH, floor.elevationM)).y
                if (floor.id == project.activeFloorId) {
                    drawRect(
                        pal.accent.copy(alpha = 0.06f),
                        topLeft = Offset(0f, bandTop),
                        size = Size(size.width, bandBottom - bandTop)
                    )
                }
                drawLine(
                    pal.accent.copy(alpha = 0.55f),
                    Offset(0f, bandBottom), Offset(size.width, bandBottom), 2f
                )
                // Far walls first, facade last, so openings stay visible.
                project.walls.filter { it.floorId == floor.id }
                    .sortedByDescending { wall ->
                        if (front) min(wall.a.y, wall.b.y) else min(wall.a.x, wall.b.x)
                    }
                    .forEach { wall ->
                    val h1 = horiz(wall.a); val h2 = horiz(wall.b)
                    val left = min(h1, h2)
                    val widthM = max(0.15, abs(h2 - h1))
                    val topLeft = toScreen(Vec2(left, floor.elevationM + wall.heightM))
                    val rectSize = Size(
                        (widthM * scalePx).toFloat(),
                        (wall.heightM * scalePx).toFloat()
                    )
                    drawRect(pal.wallFill.copy(alpha = 0.62f), topLeft = topLeft, size = rectSize)
                    drawRect(pal.wall, topLeft = topLeft, size = rectSize, style = Stroke(2f))
                    // Openings only on the facade facing the editor, so
                    // far-side windows do not ghost through the house.
                    val facade = if (front) {
                        abs(wall.b.y - wall.a.y) < 0.01 &&
                            min(wall.a.y, wall.b.y) <=
                            (project.walls.minOfOrNull { min(it.a.y, it.b.y) } ?: 0.0) + 0.01
                    } else {
                        abs(wall.b.x - wall.a.x) < 0.01 &&
                            min(wall.a.x, wall.b.x) <=
                            (project.walls.minOfOrNull { min(it.a.x, it.b.x) } ?: 0.0) + 0.01
                    }
                    if (widthM > 0.4 && facade) {
                        project.openings.filter { it.wallId == wall.id }.forEach { o ->
                            val len = hypot(wall.b.x - wall.a.x, wall.b.y - wall.a.y)
                            if (len == 0.0) return@forEach
                            val t1 = o.offsetM / len
                            val t2 = (o.offsetM + o.widthM) / len
                            val oh1 = h1 + (h2 - h1) * t1
                            val oh2 = h1 + (h2 - h1) * t2
                            val oLeft = min(oh1, oh2)
                            val oWidth = abs(oh2 - oh1)
                            val color = if (o.type == OpeningType.DOOR) pal.door else pal.window
                            val oTopLeft = toScreen(
                                Vec2(oLeft, floor.elevationM + o.sillM + o.heightM)
                            )
                            val oSize = Size(
                                (oWidth * scalePx).toFloat(),
                                (o.heightM * scalePx).toFloat()
                            )
                            drawRect(pal.panel, topLeft = oTopLeft, size = oSize)
                            drawRect(color, topLeft = oTopLeft, size = oSize, style = Stroke(3f))
                        }
                    }
                }
            }
            // Ground hatch under z = 0.
            var hatch = 0f
            while (hatch < size.width) {
                drawLine(
                    pal.dimension, Offset(hatch, origin.y),
                    Offset(hatch - 14f, origin.y + 16f), 1.4f
                )
                hatch += 34f
            }
        }

        drawContext.canvas.nativeCanvas.apply {
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.argb(
                    255, (pal.muted.red * 255).toInt(),
                    (pal.muted.green * 255).toInt(), (pal.muted.blue * 255).toInt()
                )
                textSize = 22f; isAntiAlias = true
            }
            var lx = Math.ceil(minH / 2) * 2
            while (lx <= maxH) {
                drawText(
                    "${lx.toInt()}m",
                    origin.x + (lx * scalePx).toFloat() + 4f, size.height - 10f, paint
                )
                lx += 2.0
            }
            if (editorView != EditorView.PLAN) {
                project.floors.sortedBy { it.level }.forEach { floor ->
                    val y = origin.y - (floor.elevationM * scalePx).toFloat()
                    drawText(
                        "${floor.name} +${fmt(floor.elevationM)}m",
                        18f, y - 10f, paint
                    )
                }
                drawText(
                    if (editorView == EditorView.FRONT) "length →" else "width →",
                    size.width - 130f, size.height - 36f, paint
                )
                drawText("height ↑", 18f, 34f, paint)
            }
        }

        fun drawStroke(points: List<Vec2>, color: Color, width: Float) {
            if (points.size < 2) {
                if (points.size == 1) drawCircle(color, width / 2, toScreen(points[0]))
                return
            }
            val path = Path().apply {
                val first = toScreen(points.first())
                moveTo(first.x, first.y)
                points.drop(1).forEach { val o = toScreen(it); lineTo(o.x, o.y) }
            }
            drawPath(
                path, color,
                style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        if (editorView == EditorView.PLAN) {
            strokes
                .filter { (it.floorId ?: project.activeFloorId) == project.activeFloorId }
                .forEach { drawStroke(it.points, pal.text, 4.5f) }
        }
        if (currentStroke.isNotEmpty()) drawStroke(currentStroke, pal.accent, penWidth + 2f)
        hover?.let {
            drawCircle(pal.accent.copy(alpha = 0.5f), 10f, it, style = Stroke(2f))
        }
        eraserCursor?.let { at ->
            if (eraserRadiusPx > 0f) {
                drawCircle(pal.danger.copy(alpha = 0.10f), eraserRadiusPx, at)
                drawCircle(
                    pal.danger.copy(alpha = 0.85f), eraserRadiusPx, at,
                    style = Stroke(2.5f)
                )
                drawCircle(pal.danger, 3.5f, at)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Clean plan of the active floor
// ---------------------------------------------------------------------------

@Composable
fun CleanPlanCanvas(project: Project, pal: Palette, modifier: Modifier = Modifier) {
    Canvas(modifier.background(pal.bg)) {
        val walls = project.walls.filter { it.floorId == project.activeFloorId }
        if (walls.isEmpty()) return@Canvas
        val minX = walls.minOf { min(it.a.x, it.b.x) }
        val maxX = walls.maxOf { max(it.a.x, it.b.x) }
        val minY = walls.minOf { min(it.a.y, it.b.y) }
        val maxY = walls.maxOf { max(it.a.y, it.b.y) }
        val padM = 1.1
        val scale = min(
            size.width / ((maxX - minX + padM * 2).toFloat()),
            size.height / ((maxY - minY + padM * 2).toFloat())
        )
        val originX = (size.width - ((maxX - minX) * scale).toFloat()) / 2f
        val originY = (size.height + ((maxY - minY) * scale).toFloat()) / 2f
        fun sx(x: Double) = originX + ((x - minX) * scale).toFloat()
        fun sy(y: Double) = originY - ((y - minY) * scale).toFloat()
        fun pt(p: Vec2) = Offset(sx(p.x), sy(p.y))

        project.rooms.filter { it.floorId == project.activeFloorId }.forEach { room ->
            if (room.polygon.size < 3) return@forEach
            val path = Path().apply {
                val first = pt(room.polygon.first()); moveTo(first.x, first.y)
                room.polygon.drop(1).forEach { val o = pt(it); lineTo(o.x, o.y) }
                close()
            }
            drawPath(path, pal.accentSoft)
        }
        walls.forEach { wall ->
            drawLine(
                pal.wall, pt(wall.a), pt(wall.b),
                strokeWidth = max(3f, (wall.thicknessM * scale).toFloat()),
                cap = StrokeCap.Square
            )
        }
        project.openings.forEach { opening ->
            val wall = walls.firstOrNull { it.id == opening.wallId } ?: return@forEach
            val len = hypot(wall.b.x - wall.a.x, wall.b.y - wall.a.y)
            if (len == 0.0) return@forEach
            val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
            val a = Vec2(wall.a.x + ux * opening.offsetM, wall.a.y + uy * opening.offsetM)
            val b = Vec2(
                wall.a.x + ux * (opening.offsetM + opening.widthM),
                wall.a.y + uy * (opening.offsetM + opening.widthM)
            )
            val color = if (opening.type == OpeningType.DOOR) pal.door else pal.window
            drawLine(
                pal.bg, pt(a), pt(b),
                strokeWidth = max(5f, (wall.thicknessM * scale).toFloat() + 2f)
            )
            drawLine(color, pt(a), pt(b), strokeWidth = 4f, cap = StrokeCap.Round)
            if (opening.type == OpeningType.DOOR) {
                drawArc(
                    color.copy(alpha = 0.6f),
                    startAngle = -Math.toDegrees(kotlin.math.atan2(uy, ux)).toFloat(),
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(
                        pt(a).x - opening.widthM.toFloat() * scale,
                        pt(a).y - opening.widthM.toFloat() * scale
                    ),
                    size = Size(
                        opening.widthM.toFloat() * scale * 2,
                        opening.widthM.toFloat() * scale * 2
                    ),
                    style = Stroke(2f)
                )
            }
        }
        drawContext.canvas.nativeCanvas.apply {
            fun paint(color: Color, textSize: Float, bold: Boolean = false) =
                android.graphics.Paint().apply {
                    this.color = android.graphics.Color.argb(
                        255, (color.red * 255).toInt(),
                        (color.green * 255).toInt(), (color.blue * 255).toInt()
                    )
                    this.textSize = textSize; isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
            project.rooms.filter { it.floorId == project.activeFloorId }.forEach { room ->
                val cx = room.polygon.map { it.x }.average()
                val cy = room.polygon.map { it.y }.average()
                drawText(room.name, sx(cx), sy(cy) - 4f, paint(pal.text, 30f, bold = true))
                drawText("${fmt(roomArea(room))} m²", sx(cx), sy(cy) + 30f, paint(pal.muted, 25f))
            }
            val dimPaint = paint(pal.dimension, 25f)
            val dimY = sy(minY) + 44f
            drawLine(pal.dimension, Offset(sx(minX), dimY), Offset(sx(maxX), dimY), 2f)
            drawLine(pal.dimension, Offset(sx(minX), dimY - 8f), Offset(sx(minX), dimY + 8f), 2f)
            drawLine(pal.dimension, Offset(sx(maxX), dimY - 8f), Offset(sx(maxX), dimY + 8f), 2f)
            drawText("${fmt(maxX - minX)} m", (sx(minX) + sx(maxX)) / 2, dimY + 32f, dimPaint)
            val dimX = sx(minX) - 44f
            drawLine(pal.dimension, Offset(dimX, sy(minY)), Offset(dimX, sy(maxY)), 2f)
            drawLine(pal.dimension, Offset(dimX - 8f, sy(minY)), Offset(dimX + 8f, sy(minY)), 2f)
            drawLine(pal.dimension, Offset(dimX - 8f, sy(maxY)), Offset(dimX + 8f, sy(maxY)), 2f)
            save()
            rotate(-90f, dimX + 20f, (sy(minY) + sy(maxY)) / 2)
            drawText("${fmt(maxY - minY)} m", dimX + 20f, (sy(minY) + sy(maxY)) / 2, dimPaint)
            restore()
            val nx = size.width - 42f; val ny = 52f
            drawLine(pal.text, Offset(nx, ny + 22f), Offset(nx, ny - 22f), 3f)
            val arrow = Path().apply {
                moveTo(nx, ny - 34f); lineTo(nx - 9f, ny - 14f); lineTo(nx + 9f, ny - 14f); close()
            }
            drawPath(arrow, pal.text)
            drawText("N", nx, ny + 48f, paint(pal.text, 26f, bold = true))
        }
    }
}

// ---------------------------------------------------------------------------
// Stroke persistence, per floor. Format v2: floorId|points per line;
// older files without the prefix still load as the active floor.
// ---------------------------------------------------------------------------

private fun strokesFile(context: android.content.Context) =
    File(context.filesDir, "sketch-strokes.txt")

private fun saveStrokes(context: android.content.Context, strokes: List<SketchStroke>) {
    runCatching {
        strokesFile(context).writeText(
            strokes.joinToString("\n") { stroke ->
                val points = stroke.points.joinToString(";") { "${it.x},${it.y}" }
                if (stroke.floorId != null) "${stroke.floorId}|$points" else points
            }
        )
    }
}

private fun loadStrokes(context: android.content.Context): List<SketchStroke> =
    runCatching {
        val file = strokesFile(context)
        if (!file.exists()) emptyList()
        else file.readText().lines().filter { it.isNotBlank() }.map { line ->
            val floorId = line.substringBefore('|', "").ifBlank { null }
            val body = if (floorId != null) line.substringAfter('|') else line
            SketchStroke(
                body.split(";").mapNotNull { pair ->
                    val parts = pair.split(",")
                    if (parts.size == 2) Vec2(parts[0].toDouble(), parts[1].toDouble()) else null
                },
                floorId
            )
        }.filter { it.points.size > 1 }
    }.getOrDefault(emptyList())

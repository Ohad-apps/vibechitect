package com.ohadapps.vibechitect.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.ohadapps.vibechitect.BuildConfig
import com.ohadapps.vibechitect.ai.AiAction
import com.ohadapps.vibechitect.ai.NvidiaClient
import com.ohadapps.vibechitect.ai.RENDER_DISCLAIMER
import com.ohadapps.vibechitect.ai.RENDER_MODELS
import com.ohadapps.vibechitect.ai.RenderLight
import com.ohadapps.vibechitect.ai.RenderStyle
import com.ohadapps.vibechitect.ai.RenderView
import com.ohadapps.vibechitect.ai.applyAiActions
import com.ohadapps.vibechitect.ai.askImprove
import com.ohadapps.vibechitect.ai.buildSpatialDescription
import com.ohadapps.vibechitect.ai.isVerifiedVisionModel
import com.ohadapps.vibechitect.ai.buildRenderPrompt
import com.ohadapps.vibechitect.ai.describeActions
import com.ohadapps.vibechitect.ai.parseAiJson
import com.ohadapps.vibechitect.ai.renderImage
import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.EraserSize
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.SketchResult
import com.ohadapps.vibechitect.core.SketchStroke
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.demoStrokes
import com.ohadapps.vibechitect.core.eraseFromStrokes
import com.ohadapps.vibechitect.core.interpretSketch
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.strokesFromProject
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
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The one-tool Vibechitect.
 *
 * Centre: one freehand sketch canvas on a grid — S Pen or finger, no tool
 * rail, nothing to select. Side: a smaller live panel where the app builds
 * what you mean, as a clean plan and in 3D, updating while you draw. The
 * local engine does that instantly with no key; the NVIDIA model only
 * improves interpretation on demand (preview + approve), and Render paints
 * an AI illustration from the parametric model. Everything else — merge,
 * dimensions, quantities, sheets, export — stays under the hood.
 */

private data class Snapshot(val strokes: List<SketchStroke>, val project: Project)
private data class PendingExport(val fileName: String, val bytes: () -> ByteArray)

@Composable
fun SketchScreen(startDemo: Boolean, startDark: Boolean?, startScreen: String? = null) {
    val context = LocalContext.current
    val store = remember { ProjectStore(context) }
    val settings = remember { SecureSettings(context) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var dark by remember { mutableStateOf(startDark ?: settings.darkTheme) }
    val pal = palette(dark)

    val initial = remember {
        when {
            startScreen == "empty" -> Snapshot(emptyList(), newProject("My plan"))
            startScreen == "eraser" -> {
                // Demo with a real partial cut: medium eraser across the
                // south wall of the living room, room opened, pieces kept.
                val cut = eraseFromStrokes(
                    demoStrokes(),
                    listOf(Vec2(2.5, -0.8), Vec2(2.5, 0.8)),
                    EraserSize.MEDIUM.radiusM
                ).strokes
                Snapshot(cut, interpretSketch(newProject("Demo plan"), cut).project)
            }
            startDemo || startScreen?.startsWith("camera-") == true -> {
                val strokes = demoStrokes()
                Snapshot(strokes, interpretSketch(newProject("Demo plan"), strokes).project)
            }
            else -> {
                val saved = store.lastProject()
                val savedStrokes = loadStrokes(context)
                when {
                    saved != null && savedStrokes.isNotEmpty() ->
                        Snapshot(savedStrokes, interpretSketch(saved, savedStrokes).project)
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
    var summary by remember {
        mutableStateOf(interpretSketch(initial.project, initial.strokes))
    }
    var status by remember {
        mutableStateOf(
            if (initial.strokes.isEmpty()) "Sketch a room outline — the plan builds itself"
            else "Live: ${summary.roomCount} room(s) · ${summary.wallCount} walls"
        )
    }
    val history = remember { mutableStateListOf<Snapshot>() }

    // Canvas transform: pixels per metre + where plan (0,0) sits on screen.
    val scalePx = remember { mutableFloatStateOf(64f) }
    val origin = remember { mutableStateOf(Offset(140f, 560f)) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }
    var hover by remember { mutableStateOf<Offset?>(null) }
    var penWidth by remember { mutableFloatStateOf(4f) }
    // Eraser is a mode of the one sketch tool, with a chosen thickness.
    // The physical pen eraser always uses this same thickness.
    var eraserMode by remember { mutableStateOf(startScreen == "eraser") }
    var eraserSize by remember {
        mutableStateOf(
            if (startScreen == "eraser") EraserSize.MEDIUM else EraserSize.FINE
        )
    }
    var eraserCursor by remember { mutableStateOf<Offset?>(null) }
    // Live 3D camera, hoisted so Improve can describe the current view
    // (position, angle, visible facades) in the spatial description.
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
    var showModels by remember { mutableStateOf(startScreen == "models") }
    var showExport by remember { mutableStateOf(startScreen == "export") }
    var showRender by remember { mutableStateOf(startScreen == "render") }
    var showImprove by remember { mutableStateOf(false) }
    var improveHint by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    var aiPreview by remember {
        mutableStateOf<Triple<List<AiAction>, Project, String?>?>(
            if (startScreen == "ai") {
                val actions = listOf(
                    AiAction("add_window", mapOf("wall_index" to 4.0, "width" to 1.8)),
                    AiAction("add_window", mapOf("wall_index" to 6.0, "width" to 1.2))
                )
                applyAiActions(initial.project, actions).getOrNull()
                    ?.let { Triple(actions, it, null) }
            } else null
        )
    }
    var modelName by remember { mutableStateOf(settings.model) }
    var hasKey by remember { mutableStateOf(settings.apiKey().isNotBlank()) }
    var pendingExport by remember { mutableStateOf<PendingExport?>(null) }

    fun pushHistory() {
        history.add(Snapshot(strokes.toList(), project))
        if (history.size > 80) history.removeAt(0)
    }

    fun reinterpret(extra: SketchStroke? = null, announce: Boolean = false) {
        val all = if (extra != null && extra.points.size > 1) strokes + extra else strokes.toList()
        val result = interpretSketch(project, all)
        project = result.project
        summary = result
        if (announce) {
            status = when {
                result.roomCount > 0 ->
                    "${result.roomCount} room(s) · ${fmt(result.totalAreaM2)} m² · ${result.wallCount} walls"
                result.wallCount > 0 -> "Walls drawn — close a loop to make a room"
                else -> "Sketch a room outline — the plan builds itself"
            }
        }
    }

    // Autosave project + strokes (debounced).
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

    fun runImprove() {
        val key = settings.apiKey()
        if (key.isBlank()) {
            showImprove = false; showSettings = true
            status = "Add your NVIDIA key to use Improve — sketching works without it"
            return
        }
        if (strokes.isEmpty()) { status = "Sketch something first"; return }
        showImprove = false
        aiBusy = true
        // Structured text by default: any model picked in Settings works,
        // vision or not. The sketch image is attached only for a verified
        // vision model, and a rejection retries text-only, visibly.
        val visionModel = isVerifiedVisionModel(modelName)
        status = if (visionModel) {
            "Asking ${modelName.substringAfterLast('/')} to improve the plan " +
                "(structured description + sketch image)…"
        } else {
            "Asking ${modelName.substringAfterLast('/')} to improve the plan " +
                "(structured text description, no image needed)…"
        }
        val strokesAtSend = strokes.toList()
        val projectAtSend = project
        val summaryAtSend = summary
        val hint = improveHint.trim()
        scope.launch {
            val cameraAtSend = camera
            val cameraPresetAtSend = cameraPreset
            val spatial = withContext(Dispatchers.IO) {
                buildSpatialDescription(
                    projectAtSend, strokesAtSend, summaryAtSend,
                    cameraAtSend, cameraPresetAtSend
                )
            }
            val png64 = if (visionModel) {
                withContext(Dispatchers.IO) { sketchPngBase64(strokesAtSend) }
            } else null
            val instruction = buildString {
                append(
                    "Improve this freehand architectural sketch on a 0.5 m grid " +
                        "(x east, y north). The local engine already interpreted it as: " +
                        "${summaryAtSend.roomCount} room(s), ${summaryAtSend.wallCount} walls, " +
                        "${fmt(summaryAtSend.totalAreaM2)} m². The structured spatial " +
                        "description below gives exact coordinates, walls, rooms, " +
                        "openings, dimensions and compass directions — trust it over " +
                        "any image. Add doors and windows where a person would expect " +
                        "them, complete any wall the sketch clearly intends but the " +
                        "local engine missed, and keep every size realistic. Do not " +
                        "delete rooms. Prefer add_door/add_window with room+direction."
                )
                if (hint.isNotBlank()) append(" The user adds: \"$hint\"")
            }
            NvidiaClient.askImprove(
                key, modelName, projectAtSend, instruction, spatial, png64
            )
                .onSuccess { outcome ->
                    aiBusy = false
                    if (strokes.toList() != strokesAtSend) {
                        status = "Sketch changed while the model was thinking — run Improve again"
                        return@onSuccess
                    }
                    parseAiJson(outcome.reply)
                        .onSuccess { actions ->
                            applyAiActions(project, actions)
                                .onSuccess { preview ->
                                    aiPreview = Triple(actions, preview, outcome.notice)
                                    status = "AI preview ready — approve or reject"
                                }
                                .onFailure { status = "⚠ AI edit did not fit the plan: ${it.message}" }
                        }
                        .onFailure { status = "⚠ Model reply was not valid action JSON: ${it.message}" }
                }
                .onFailure {
                    aiBusy = false
                    status = "⚠ ${it.message}"
                }
        }
    }

    Row(Modifier.fillMaxSize().background(pal.bg)) {
        // ---- Sketch side (the one tool) -----------------------------------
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
                    if (hasKey) "Local engine live · ${modelName.substringAfterLast('/')}"
                    else "Local engine live · no key needed",
                    color = pal.muted, fontSize = 12.5.sp, maxLines = 1
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(status, color = pal.muted, fontSize = 13.5.sp, maxLines = 1)
            Spacer(Modifier.height(10.dp))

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
                    scalePx = scalePx.floatValue,
                    origin = origin.value,
                    hover = hover,
                    penWidth = penWidth,
                    eraserCursor = eraserCursor,
                    eraserRadiusPx = (eraserSize.radiusM * scalePx.floatValue).toFloat(),
                    eraserActive = eraserMode,
                    modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                        var drawingId: Long? = null
                        var erasing = false
                        var stylusDown = false
                        var snapshotTaken = false
                        var lastLiveMs = 0L
                        val pointers = mutableMapOf<Long, Offset>()
                        var lastCentroid: Offset? = null
                        var lastSpread = 0f
                        var lastErasePoint: Vec2? = null

                        fun toPlan(pos: Offset): Vec2 = Vec2(
                            ((pos.x - origin.value.x) / scalePx.floatValue).toDouble(),
                            ((origin.value.y - pos.y) / scalePx.floatValue).toDouble()
                        )

                        // Partial erase: cut only the ink under the disc of
                        // the chosen thickness; the model rebuilds live.
                        fun applyErase(from: Vec2, to: Vec2) {
                            val result = eraseFromStrokes(
                                strokes.toList(), listOf(from, to), eraserSize.radiusM
                            )
                            if (result.changed) {
                                if (!snapshotTaken) {
                                    pushHistory(); snapshotTaken = true
                                }
                                strokes.clear(); strokes.addAll(result.strokes)
                                reinterpret()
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
                                            if (stylusDown && !isStylus) {
                                                // Palm rejection: pen is down, ignore touch.
                                                continue
                                            }
                                            pointers[id] = change.position
                                            if (pointers.size == 2 && drawingId != null) {
                                                // Second finger: pan/zoom, cancel the stroke.
                                                currentStroke.clear()
                                                drawingId = null
                                                reinterpret()
                                                lastCentroid = null
                                                continue
                                            }
                                            if (pointers.size == 1) {
                                                if (isStylus) stylusDown = true
                                                // Physical pen eraser and Erase mode
                                                // share the chosen thickness.
                                                erasing = change.type == PointerType.Eraser ||
                                                    eraserMode
                                                drawingId = id
                                                snapshotTaken = false
                                                if (erasing) {
                                                    eraserCursor = change.position
                                                    val at = toPlan(change.position)
                                                    lastErasePoint = at
                                                    applyErase(at, at)
                                                } else {
                                                    pushHistory(); snapshotTaken = true
                                                    currentStroke.clear()
                                                    currentStroke.add(toPlan(change.position))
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
                                                    val at = toPlan(change.position)
                                                    applyErase(lastErasePoint ?: at, at)
                                                    lastErasePoint = at
                                                }
                                                id == drawingId -> {
                                                    penWidth =
                                                        2.5f + (change.pressure.coerceIn(0f, 1f) * 4f)
                                                    val pt = toPlan(change.position)
                                                    val lastPt = currentStroke.lastOrNull()
                                                    if (lastPt == null ||
                                                        hypot(pt.x - lastPt.x, pt.y - lastPt.y) > 0.04
                                                    ) {
                                                        currentStroke.add(pt)
                                                        val now = System.currentTimeMillis()
                                                        if (now - lastLiveMs > 40) {
                                                            lastLiveMs = now
                                                            reinterpret(
                                                                SketchStroke(currentStroke.toList())
                                                            )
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
                                                if (!erasing && currentStroke.size > 1) {
                                                    val stroke = SketchStroke(currentStroke.toList())
                                                    val pathLen = stroke.points.zipWithNext()
                                                        .sumOf { (a, b) -> a.distanceToM(b) }
                                                    if (pathLen > 0.25) {
                                                        strokes.add(stroke)
                                                        reinterpret(announce = true)
                                                    } else {
                                                        if (snapshotTaken && history.isNotEmpty()) {
                                                            history.removeAt(history.lastIndex)
                                                        }
                                                        reinterpret()
                                                    }
                                                }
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
                                            // Hover (S Pen above the glass).
                                            if (event.type == PointerEventType.Move) {
                                                when {
                                                    change.type == PointerType.Eraser ||
                                                        (eraserMode &&
                                                            change.type == PointerType.Stylus) ->
                                                        eraserCursor = change.position
                                                    change.type == PointerType.Stylus ->
                                                        hover = change.position
                                                }
                                            }
                                        }
                                    }
                                }
                                if (event.type == PointerEventType.Exit) { hover = null; eraserCursor = null }
                            }
                        }
                    }
                )
                EraserControls(
                    pal = pal,
                    eraserMode = eraserMode,
                    eraserSize = eraserSize,
                    onToggle = {
                        eraserMode = it
                        status = if (it) {
                            "Eraser ${eraserSize.label} · ${fmt(eraserSize.diameterM)} m — " +
                                "drag over ink to cut only that part"
                        } else {
                            "Sketching — close a loop for a room"
                        }
                    },
                    onSize = {
                        eraserSize = it
                        eraserMode = true
                        status = "Eraser ${it.label} · ${fmt(it.diameterM)} m — " +
                            "drag over ink to cut only that part"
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
                    summary = interpretSketch(snap.project, snap.strokes)
                    status = "Undo"
                }
                MinimalButton(pal, "Clear", enabled = strokes.isNotEmpty()) {
                    pushHistory()
                    strokes.clear()
                    reinterpret(announce = true)
                }
                Spacer(Modifier.weight(1f))
                if (aiBusy) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp), color = pal.accent, strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(6.dp))
                }
                MinimalButton(pal, "✦ Improve", accent = true, enabled = !aiBusy) {
                    if (strokes.isEmpty()) status = "Sketch something first"
                    else showImprove = true
                }
                MinimalButton(pal, "Render", accent = true) { showRender = true }
                MinimalButton(pal, "Export") { showExport = true }
                MinimalButton(pal, "⚙ Settings") { showSettings = true }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "One tool: sketch walls on the grid. Close a loop for a room, " +
                    "tick across a wall for a door. Erase (top-right) cuts only where " +
                    "it passes, at the chosen thickness — the pen eraser uses the same. " +
                    "Two fingers pan/zoom.",
                color = pal.muted, fontSize = 11.5.sp
            )
        }

        // ---- Live build panel (smaller) ------------------------------------
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(top = 14.dp, end = 14.dp, bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Live build", color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(
                    "${summary.roomCount} room(s) · ${fmt(summary.totalAreaM2)} m² · " +
                        "${summary.wallCount} walls",
                    color = pal.muted, fontSize = 12.5.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            LiveCard(pal, "Clean plan", Modifier.weight(1f)) {
                Box(Modifier.fillMaxSize()) {
                    CleanPlanCanvas(project, pal, Modifier.fillMaxSize())
                    if (project.walls.isEmpty()) EmptyHint(pal, "Your clean plan appears here as you sketch")
                }
            }
            Spacer(Modifier.height(10.dp))
            LiveCard(pal, "3D · camera presets, drag to orbit", Modifier.weight(1.05f)) {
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
                    if (project.walls.isEmpty()) EmptyHint(pal, "…and the 3D model rises here, live")
                }
            }
        }
    }

    // ---- Dialogs ------------------------------------------------------------
    if (showSettings) {
        SettingsDialog(
            pal, settings, dark,
            onTheme = { dark = it; settings.darkTheme = it },
            onClose = {
                showSettings = false
                modelName = settings.model
                hasKey = settings.apiKey().isNotBlank()
            },
            onPickModel = { showSettings = false; showModels = true }
        )
    }
    if (showModels) {
        ModelPickerDialog(pal, settings) {
            showModels = false
            modelName = settings.model
            hasKey = settings.apiKey().isNotBlank()
        }
    }
    if (showExport) {
        ExportDialog(pal, project, onClose = { showExport = false }) { kind ->
            showExport = false
            startExport(kind)
        }
    }
    if (showImprove) {
        AlertDialog(
            onDismissRequest = { showImprove = false },
            title = { Text("Improve with AI") },
            text = {
                Column {
                    Text(
                        "Sends a structured description of your sketch and the " +
                            "local model (coordinates, walls, rooms, openings, " +
                            "dimensions, compass directions and the current 3D " +
                            "camera view) to ${modelName} " +
                            "(NVIDIA) — no image reading needed, so any model " +
                            "you pick in Settings works. A sketch image is " +
                            "attached only for verified vision models. It " +
                            "suggests doors, windows and missing walls; you " +
                            "preview and approve before anything changes. " +
                            "Sketching itself never waits for the model.",
                        fontSize = 13.sp, color = pal.muted
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        improveHint, { improveHint = it },
                        label = { Text("Optional hint, e.g. kitchen on the left") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!hasKey) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No NVIDIA key yet — add one in Settings. The local " +
                                "engine keeps building your plan either way.",
                            fontSize = 12.5.sp, color = pal.danger
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { runImprove() }) {
                    Text(if (hasKey) "Send sketch" else "Open Settings")
                }
            },
            dismissButton = { TextButton(onClick = { showImprove = false }) { Text("Cancel") } }
        )
    }
    aiPreview?.let { (actions, preview, improveNotice) ->
        AlertDialog(
            onDismissRequest = { aiPreview = null; status = "AI preview rejected — plan unchanged" },
            title = { Text("AI preview — approve?") },
            text = {
                Column {
                    Text(describeActions(actions), fontSize = 13.5.sp, color = pal.text)
                    improveNotice?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, fontSize = 12.sp, color = pal.muted)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().height(240.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, pal.panelBorder, RoundedCornerShape(12.dp))
                    ) {
                        CleanPlanCanvas(preview, pal, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Approved changes become the new sketch baseline. Undo still works.",
                        fontSize = 11.5.sp, color = pal.muted
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    pushHistory()
                    project = preview
                    strokes.clear(); strokes.addAll(strokesFromProject(preview))
                    summary = interpretSketch(preview, strokes.toList())
                    aiPreview = null
                    status = "AI improvements applied ✓"
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = {
                    aiPreview = null
                    status = "AI preview rejected — plan unchanged"
                }) { Text("Reject") }
            }
        )
    }
    if (showRender) {
        RenderDialog(
            pal = pal,
            project = project,
            hasKey = hasKey,
            onClose = { showRender = false },
            onOpenSettings = { showRender = false; showSettings = true },
            onCopyPrompt = { prompt ->
                clipboard.setText(AnnotatedString(prompt))
                status = "Render prompt copied"
            },
            onSaveImage = { bytes ->
                pendingExport = PendingExport("vibechitect-render.jpg") { bytes }
                exportLauncher.launch("vibechitect-render.jpg")
            },
            onShareImage = { bytes ->
                runCatching {
                    val file = File(context.cacheDir, "vibechitect-render.jpg")
                    file.writeBytes(bytes)
                    val uri = FileProvider.getUriForFile(
                        context, "com.ohadapps.vibechitect.fileprovider", file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Vibechitect AI render (illustration, not a physical render)"
                        )
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share render"))
                }.onFailure { status = "⚠ Share failed: ${it.message}" }
            },
            settings = settings
        )
    }
}

private fun Vec2.distanceToM(other: Vec2): Double = hypot(x - other.x, y - other.y)

/**
 * Eraser thickness picker, overlaid on the sketch canvas so it is always
 * one tap away. Tapping a thickness also turns Erase on; the Sketch
 * chip returns to drawing. The physical pen eraser uses the same size.
 */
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
                // Circle grows with the real thickness.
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
            Text(label, fontSize = 14.sp, maxLines = 1,
                color = if (enabled) pal.text else pal.muted)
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
// Sketch canvas
// ---------------------------------------------------------------------------

@Composable
private fun SketchCanvas(
    pal: Palette,
    project: Project,
    strokes: List<SketchStroke>,
    currentStroke: List<Vec2>,
    scalePx: Float,
    origin: Offset,
    hover: Offset?,
    penWidth: Float,
    eraserCursor: Offset? = null,
    eraserRadiusPx: Float = 0f,
    eraserActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        fun toScreen(p: Vec2) = Offset(
            origin.x + (p.x * scalePx).toFloat(),
            origin.y - (p.y * scalePx).toFloat()
        )
        val minX = floor(((0f - origin.x) / scalePx).toDouble() * 2) / 2
        val maxX = ((size.width - origin.x) / scalePx).toDouble()
        val minY = floor(((origin.y - size.height) / scalePx).toDouble() * 2) / 2
        val maxY = (origin.y / scalePx).toDouble()

        // Grid: minor 0.5 m, major 1 m.
        var gx = minX
        while (gx <= maxX) {
            val major = abs(gx - Math.round(gx)) < 0.01
            val x = origin.x + (gx * scalePx).toFloat()
            drawLine(
                if (major) pal.gridMajor else pal.gridMinor,
                Offset(x, 0f), Offset(x, size.height), if (major) 1.4f else 1f
            )
            gx += 0.5
        }
        var gy = minY
        while (gy <= maxY) {
            val major = abs(gy - Math.round(gy)) < 0.01
            val y = origin.y - (gy * scalePx).toFloat()
            drawLine(
                if (major) pal.gridMajor else pal.gridMinor,
                Offset(0f, y), Offset(size.width, y), if (major) 1.4f else 1f
            )
            gy += 0.5
        }
        // Origin axes + metre labels along the bottom.
        drawLine(pal.accent.copy(alpha = 0.35f), Offset(origin.x, 0f), Offset(origin.x, size.height), 1.6f)
        drawLine(pal.accent.copy(alpha = 0.35f), Offset(0f, origin.y), Offset(size.width, origin.y), 1.6f)
        drawContext.canvas.nativeCanvas.apply {
            val paint = AndroidPaint().apply {
                color = android.graphics.Color.argb(
                    255, (pal.muted.red * 255).toInt(),
                    (pal.muted.green * 255).toInt(), (pal.muted.blue * 255).toInt()
                )
                textSize = 22f; isAntiAlias = true
            }
            var lx = Math.ceil(minX / 2) * 2
            while (lx <= maxX) {
                drawText("${lx.toInt()}m", origin.x + (lx * scalePx).toFloat() + 4f, size.height - 10f, paint)
                lx += 2.0
            }
        }

        // Ghost of the interpreted walls under the ink: you see the
        // straightening happen while you draw.
        project.walls.filter { it.floorId == project.activeFloorId }.forEach { wall ->
            drawLine(
                pal.accent.copy(alpha = 0.28f), toScreen(wall.a), toScreen(wall.b),
                strokeWidth = max(6f, (wall.thicknessM * scalePx).toFloat()),
                cap = StrokeCap.Round
            )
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
        strokes.forEach { drawStroke(it.points, pal.text, 4.5f) }
        if (currentStroke.isNotEmpty()) drawStroke(currentStroke, pal.accent, penWidth + 2f)
        hover?.let {
            drawCircle(pal.accent.copy(alpha = 0.5f), 10f, it, style = Stroke(2f))
        }
        // Eraser disc at the chosen thickness: exactly what will be cut.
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
// Clean plan (live panel + AI preview)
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

        // Rooms
        project.rooms.filter { it.floorId == project.activeFloorId }.forEach { room ->
            if (room.polygon.size < 3) return@forEach
            val path = Path().apply {
                val first = pt(room.polygon.first()); moveTo(first.x, first.y)
                room.polygon.drop(1).forEach { val o = pt(it); lineTo(o.x, o.y) }
                close()
            }
            drawPath(path, pal.accentSoft)
        }
        // Walls with real thickness
        walls.forEach { wall ->
            drawLine(
                pal.wall, pt(wall.a), pt(wall.b),
                strokeWidth = max(3f, (wall.thicknessM * scale).toFloat()),
                cap = StrokeCap.Square
            )
        }
        // Openings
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
            drawLine(pal.bg, pt(a), pt(b), strokeWidth = max(5f, (wall.thicknessM * scale).toFloat() + 2f))
            drawLine(color, pt(a), pt(b), strokeWidth = 4f, cap = StrokeCap.Round)
            if (opening.type == OpeningType.DOOR) {
                // Swing arc hint
                drawArc(
                    color.copy(alpha = 0.6f),
                    startAngle = -Math.toDegrees(kotlin.math.atan2(uy, ux)).toFloat(),
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(pt(a).x - opening.widthM.toFloat() * scale, pt(a).y - opening.widthM.toFloat() * scale),
                    size = androidx.compose.ui.geometry.Size(
                        opening.widthM.toFloat() * scale * 2,
                        opening.widthM.toFloat() * scale * 2
                    ),
                    style = Stroke(2f)
                )
            }
        }
        // Labels, dimensions, north
        drawContext.canvas.nativeCanvas.apply {
            fun paint(color: Color, textSize: Float, bold: Boolean = false) =
                AndroidPaint().apply {
                    this.color = android.graphics.Color.argb(
                        255, (color.red * 255).toInt(),
                        (color.green * 255).toInt(), (color.blue * 255).toInt()
                    )
                    this.textSize = textSize; isAntiAlias = true
                    textAlign = AndroidPaint.Align.CENTER
                    if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
            project.rooms.filter { it.floorId == project.activeFloorId }.forEach { room ->
                val cx = room.polygon.map { it.x }.average()
                val cy = room.polygon.map { it.y }.average()
                drawText(room.name, sx(cx), sy(cy) - 4f, paint(pal.text, 30f, bold = true))
                drawText("${fmt(roomArea(room))} m²", sx(cx), sy(cy) + 30f, paint(pal.muted, 25f))
            }
            val dimPaint = paint(pal.dimension, 25f)
            // Overall width dimension below the plan
            val dimY = sy(minY) + 44f
            drawLine(pal.dimension, Offset(sx(minX), dimY), Offset(sx(maxX), dimY), 2f)
            drawLine(pal.dimension, Offset(sx(minX), dimY - 8f), Offset(sx(minX), dimY + 8f), 2f)
            drawLine(pal.dimension, Offset(sx(maxX), dimY - 8f), Offset(sx(maxX), dimY + 8f), 2f)
            drawText("${fmt(maxX - minX)} m", (sx(minX) + sx(maxX)) / 2, dimY + 32f, dimPaint)
            // Overall height dimension on the left
            val dimX = sx(minX) - 44f
            drawLine(pal.dimension, Offset(dimX, sy(minY)), Offset(dimX, sy(maxY)), 2f)
            drawLine(pal.dimension, Offset(dimX - 8f, sy(minY)), Offset(dimX + 8f, sy(minY)), 2f)
            drawLine(pal.dimension, Offset(dimX - 8f, sy(maxY)), Offset(dimX + 8f, sy(maxY)), 2f)
            save()
            rotate(-90f, dimX + 20f, (sy(minY) + sy(maxY)) / 2)
            drawText("${fmt(maxY - minY)} m", dimX + 20f, (sy(minY) + sy(maxY)) / 2, dimPaint)
            restore()
            // North arrow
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
// Render dialog (AI illustration from the CAD model)
// ---------------------------------------------------------------------------

@Composable
private fun RenderDialog(
    pal: Palette,
    project: Project,
    hasKey: Boolean,
    settings: SecureSettings,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyPrompt: (String) -> Unit,
    onSaveImage: (ByteArray) -> Unit,
    onShareImage: (ByteArray) -> Unit
) {
    val scope = rememberCoroutineScope()
    var style by remember { mutableStateOf(RenderStyle.MODERN_WARM) }
    var view by remember { mutableStateOf(RenderView.EXTERIOR) }
    var light by remember { mutableStateOf(RenderLight.GOLDEN) }
    var renderModel by remember { mutableStateOf(RENDER_MODELS.first()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var imageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val prompt = remember(project, style, view, light) {
        buildRenderPrompt(project, style, view, light)
    }
    val bitmap = remember(imageBytes) {
        imageBytes?.let {
            android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)
        }
    }

    fun generate() {
        val key = settings.apiKey()
        if (key.isBlank()) {
            error = "No NVIDIA key yet. Add one in Settings, or copy the prompt " +
                "below into any image model."
            return
        }
        busy = true; error = null; notice = null
        scope.launch {
            NvidiaClient.renderImage(key, renderModel, prompt)
                .onSuccess { outcome ->
                    busy = false
                    imageBytes = outcome.bytes
                    // Visible switch if the chosen model was retired
                    // (HTTP 410/404): say so and update the choice.
                    if (outcome.switchNotice != null) {
                        notice = outcome.switchNotice
                        renderModel = outcome.modelUsed
                    }
                }
                .onFailure { e ->
                    busy = false
                    error = "Render failed: ${e.message}. The prompt below is " +
                        "ready to copy into any image model."
                }
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Render · AI illustration") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(RENDER_DISCLAIMER, fontSize = 12.sp, color = pal.muted)
                Spacer(Modifier.height(10.dp))
                ChipRow(pal, "Style", RenderStyle.entries.map { it.label },
                    RenderStyle.entries.indexOf(style)) { style = RenderStyle.entries[it] }
                ChipRow(pal, "View", RenderView.entries.map { it.label },
                    RenderView.entries.indexOf(view)) { view = RenderView.entries[it] }
                ChipRow(pal, "Light", RenderLight.entries.map { it.label },
                    RenderLight.entries.indexOf(light)) { light = RenderLight.entries[it] }
                ChipRow(pal, "Model", RENDER_MODELS.map { it.label },
                    RENDER_MODELS.indexOf(renderModel)) { renderModel = RENDER_MODELS[it] }
                Text(
                    "Only image models verified live on NVIDIA are listed " +
                        "(FLUX.1 retired 2026-12-06, HTTP 410). If a model is " +
                        "retired later, Render switches to the other live model " +
                        "and tells you — never silently.",
                    fontSize = 11.5.sp, color = pal.muted
                )
                notice?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("⚠ $it", fontSize = 12.5.sp, color = pal.danger)
                }
                Spacer(Modifier.height(10.dp))

                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            Modifier.size(22.dp), color = pal.accent, strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "${renderModel.label} is painting your plan…",
                            color = pal.muted, fontSize = 13.5.sp
                        )
                    }
                    bitmap != null -> {
                        Image(
                            bitmap.asImageBitmap(), contentDescription = "AI render",
                            modifier = Modifier.fillMaxWidth().height(320.dp)
                                .clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { imageBytes?.let(onSaveImage) }) {
                                Text("Save image")
                            }
                            OutlinedButton(onClick = { imageBytes?.let(onShareImage) }) {
                                Text("Share")
                            }
                            OutlinedButton(onClick = { generate() }) {
                                Text("Another take")
                            }
                        }
                    }
                    else -> Text(
                        if (hasKey) "Tap Generate — the prompt is built from your " +
                            "plan's dimensions, rooms and materials."
                        else "No NVIDIA key yet, so no image can be generated here. " +
                            "Add a key in Settings, or copy the ready-made prompt " +
                            "below into any image model.",
                        color = if (hasKey) pal.muted else pal.danger, fontSize = 13.sp
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = pal.danger, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("Prompt sent to the image model", color = pal.text,
                    fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 150.dp)
                        .clip(RoundedCornerShape(10.dp)).background(pal.bg)
                        .border(1.dp, pal.panelBorder, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState()).padding(10.dp)
                ) {
                    Text(prompt, color = pal.muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onCopyPrompt(prompt) }) { Text("Copy prompt") }
            }
        },
        confirmButton = {
            if (hasKey) {
                Button(onClick = { generate() }, enabled = !busy) {
                    Text(if (bitmap == null) "Generate render" else "Regenerate")
                }
            } else {
                Button(onClick = onOpenSettings) { Text("Open Settings") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

@Composable
private fun ChipRow(
    pal: Palette,
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text(label, color = pal.muted, fontSize = 12.5.sp, modifier = Modifier.width(52.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { index, option ->
                val active = index == selected
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(if (active) pal.accent else pal.accentSoft)
                        .clickable { onSelect(index) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        option,
                        color = if (active) Color.White else pal.accent,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Persistence + sketch image for the vision model
// ---------------------------------------------------------------------------

private fun strokesFile(context: android.content.Context) =
    File(context.filesDir, "sketch-strokes.txt")

private fun saveStrokes(context: android.content.Context, strokes: List<SketchStroke>) {
    runCatching {
        strokesFile(context).writeText(
            strokes.joinToString("\n") { stroke ->
                stroke.points.joinToString(";") { "${it.x},${it.y}" }
            }
        )
    }
}

private fun loadStrokes(context: android.content.Context): List<SketchStroke> =
    runCatching {
        val file = strokesFile(context)
        if (!file.exists()) emptyList()
        else file.readText().lines().filter { it.isNotBlank() }.map { line ->
            SketchStroke(line.split(";").mapNotNull { pair ->
                val parts = pair.split(",")
                if (parts.size == 2) Vec2(parts[0].toDouble(), parts[1].toDouble()) else null
            })
        }.filter { it.points.size > 1 }
    }.getOrDefault(emptyList())

/** Renders the raw sketch (grid + ink) as a PNG for the vision model. */
private fun sketchPngBase64(strokes: List<SketchStroke>): String {
    val width = 1024; val height = 768
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    val points = strokes.flatMap { it.points }
    if (points.isEmpty()) return ""
    val minX = points.minOf { it.x } - 1.0; val maxX = points.maxOf { it.x } + 1.0
    val minY = points.minOf { it.y } - 1.0; val maxY = points.maxOf { it.y } + 1.0
    val scale = min(width / (maxX - minX), height / (maxY - minY)).toFloat()
    fun sx(x: Double) = ((x - minX) * scale).toFloat()
    fun sy(y: Double) = height - ((y - minY) * scale).toFloat()

    val gridPaint = AndroidPaint().apply {
        color = android.graphics.Color.rgb(220, 228, 238); strokeWidth = 1f
    }
    var gx = floor(minX * 2) / 2
    while (gx <= maxX) { canvas.drawLine(sx(gx), 0f, sx(gx), height.toFloat(), gridPaint); gx += 0.5 }
    var gy = floor(minY * 2) / 2
    while (gy <= maxY) { canvas.drawLine(0f, sy(gy), width.toFloat(), sy(gy), gridPaint); gy += 0.5 }

    val ink = AndroidPaint().apply {
        color = android.graphics.Color.rgb(15, 23, 42)
        strokeWidth = 7f; style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND; strokeJoin = AndroidPaint.Join.ROUND
        isAntiAlias = true
    }
    strokes.forEach { stroke ->
        val path = android.graphics.Path()
        stroke.points.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(sx(p.x), sy(p.y)) else path.lineTo(sx(p.x), sy(p.y))
        }
        canvas.drawPath(path, ink)
    }
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

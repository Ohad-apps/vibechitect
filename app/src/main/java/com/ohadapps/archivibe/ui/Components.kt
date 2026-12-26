
package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.BuildConfig
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.Wall
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.data.ProjectStore
import com.ohadapps.vibechitect.data.SecureSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TopBar(pal: Palette, project: Project, dark: Boolean, onToggleTheme: () -> Unit, onSettings: () -> Unit,
           ortho: Boolean = false, polar: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().background(pal.panel).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("V", color = pal.accent, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(8.dp))
        Text("Vibechitect", color = pal.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Chip(pal, "Kotlin Native · v${BuildConfig.VERSION_NAME}")
        Spacer(Modifier.width(10.dp))
        Text(project.name, color = pal.muted, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text("[Grid: ${fmt(project.gridM)}m · Snap: ${if (project.snap) "ON" else "OFF"}" +
            " · Ortho: ${if (ortho) "ON" else "OFF"} · Polar: ${if (polar) "15°" else "OFF"}" +
            " · N ${project.northDeg.toInt()}°]   Sheet 1:${project.sheetScale}",
            color = pal.muted, fontSize = 14.sp)
        Spacer(Modifier.width(14.dp))
        IconBtn(pal, if (dark) "☀" else "☾", onToggleTheme)
        Spacer(Modifier.width(6.dp))
        IconBtn(pal, "⚙", onSettings)
    }
    HorizontalDivider(color = pal.panelBorder)
}

@Composable
fun Chip(pal: Palette, text: String) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(pal.accentSoft)
        .border(1.dp, pal.panelBorder, RoundedCornerShape(8.dp))
        .padding(horizontal = 9.dp, vertical = 4.dp)) {
        Text(text, color = pal.text, fontSize = 12.sp)
    }
}

@Composable
fun IconBtn(pal: Palette, glyph: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).background(pal.accentSoft)
        .clickable { onClick() }, contentAlignment = Alignment.Center) {
        Text(glyph, color = pal.text, fontSize = 18.sp)
    }
}

@Composable
private fun MenuButton(pal: Palette, label: String, items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(label, color = pal.text, fontSize = 15.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { open = true }
                .padding(horizontal = 7.dp, vertical = 7.dp))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (text, action) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; action() })
            }
        }
    }
}

@Composable
fun MenuBar(
    pal: Palette, view: ViewMode, onView: (ViewMode) -> Unit,
    canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit,
    onNew: () -> Unit, onDemo: () -> Unit, onOpen: () -> Unit, onImport: () -> Unit,
    onSaveVersion: () -> Unit, onHistory: () -> Unit, onExport: (String) -> Unit,
    gridM: Double, snap: Boolean, onGrid: (Double) -> Unit, onSnap: (Boolean) -> Unit,
    onFit: () -> Unit, onAddFloor: () -> Unit, onAddRoof: (RoofType) -> Unit, onAddStairs: () -> Unit,
    autoMerge: Boolean = false, onCad: (String) -> Unit = {},
    ortho: Boolean = false, polar: Boolean = true
) {
    Row(
        Modifier.fillMaxWidth().background(pal.panel).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MenuButton(pal, "Files ▾", listOf(
            "New project" to onNew, "Open project…" to onOpen,
            "Import .vibechitect / JSON…" to onImport, "Load demo plan" to onDemo,
            "Save version" to onSaveVersion, "History & restore…" to onHistory
        ))
        MenuButton(pal, "Edit", listOf(
            (if (canUndo) "Undo" else "Undo (none)") to onUndo,
            (if (canRedo) "Redo" else "Redo (none)") to onRedo
        ))
        MenuButton(pal, "View", listOf(
            "Fit to plan" to onFit,
            "Grid 0.5m" to { onGrid(0.5) }, "Grid 1.0m" to { onGrid(1.0) },
            "Grid 2.0m" to { onGrid(2.0) },
            (if (snap) "Snap: ON → turn off" else "Snap: OFF → turn on") to { onSnap(!snap) }
        ))
        MenuButton(pal, "Tools", listOf(
            "Add floor (copy walls)" to onAddFloor,
            "Add flat roof" to { onAddRoof(RoofType.FLAT) },
            "Add pitched roof" to { onAddRoof(RoofType.PITCHED) },
            "Add stairs" to onAddStairs
        ))
        MenuButton(pal, "CAD", listOf(
            "Merge selected rooms (Pathfinder)" to { onCad("merge") },
            (if (autoMerge) "Auto Merge: ON → turn off" else "Auto Merge: OFF → turn on") to { onCad("automerge") },
            "Duplicate selected room" to { onCad("duplicate") },
            "Mirror selected room" to { onCad("mirror") },
            "Offset selected room +0.5 m" to { onCad("offset_out") },
            "Offset selected room -0.5 m" to { onCad("offset_in") },
            "Split selected room" to { onCad("split_room") },
            "Array selected room 2x2" to { onCad("array") },
            "Align selected: left" to { onCad("align_left") },
            "Align selected: top" to { onCad("align_top") },
            "Distribute selected horizontally" to { onCad("distribute") },
            "Group selected rooms" to { onCad("group") },
            "Ungroup selected rooms" to { onCad("ungroup") },
            "Trim selected wall" to { onCad("trim") },
            "Extend selected wall" to { onCad("extend") },
            "Split selected wall" to { onCad("split_wall") },
            "Layers: hide/show Rooms" to { onCad("layer_rooms") },
            "Layers: hide/show Walls" to { onCad("layer_walls") },
            "Layers: lock/unlock Rooms" to { onCad("lock_rooms") }
        ))
        MenuButton(pal, "Pro ▾", listOf(
            "Quantities & schedules…" to { onCad("quantities") },
            "Sheet preview (scaled)…" to { onCad("sheet") },
            "Wall types…" to { onCad("walltypes") },
            "Component library…" to { onCad("components") },
            "Auto grids A/B/C · 1/2/3" to { onCad("autogrids") },
            "North +15°" to { onCad("north_cw") },
            "North -15°" to { onCad("north_ccw") },
            (if (ortho) "Ortho lock: ON → off" else "Ortho lock: OFF → on") to { onCad("ortho") },
            (if (polar) "Polar 15°: ON → off" else "Polar 15°: OFF → on") to { onCad("polar") }
        ))
        MenuButton(pal, "⇪ Export", listOf(
            "PDF sheet 1:50" to { onExport("PDF50") },
            "PDF sheet 1:100" to { onExport("PDF100") },
            "Quantities CSV" to { onExport("CSV") },
            "PNG image" to { onExport("PNG") },
            "SVG" to { onExport("SVG") }, "DXF (layered)" to { onExport("DXF") },
            "IFC (BIM)" to { onExport("IFC") }, "glTF (3D)" to { onExport("glTF") },
            ".vibechitect project" to { onExport("archivibe") }
        ))
        Spacer(Modifier.weight(1f))
        Row(Modifier.clip(RoundedCornerShape(10.dp)).background(pal.accentSoft)
            .border(1.dp, pal.panelBorder, RoundedCornerShape(10.dp)).padding(3.dp)) {
            ViewMode.values().forEach { mode ->
                val selected = mode == view
                Box(Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (selected) pal.accent else Color.Transparent)
                    .clickable { onView(mode) }
                    .padding(horizontal = 9.dp, vertical = 7.dp)) {
                    Text(mode.label, color = if (selected) Color.White else pal.text,
                        fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF22C55E)))
            Spacer(Modifier.width(6.dp))
            Text("NVIDIA · BYOK", color = pal.muted, fontSize = 13.sp, maxLines = 1, softWrap = false)
        }
    }
    HorizontalDivider(color = pal.panelBorder)
}

@Composable
fun ToolRail(pal: Palette, tool: Tool, onTool: (Tool) -> Unit, onVibeSketch: () -> Unit) {
    Column(
        Modifier.width(126.dp).fillMaxHeight().background(pal.panel).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(14.dp)).border(1.dp, pal.panelBorder, RoundedCornerShape(14.dp))
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            listOf(Tool.SELECT, Tool.VIBE, Tool.ROOM, Tool.CIRCLE, Tool.WALL, Tool.DOOR, Tool.WINDOW, Tool.STAIR, Tool.DIMENSION, Tool.COMPONENT, Tool.MEASURE, Tool.ERASE)
                .forEach { t ->
                    val selected = t == tool
                    Column(
                        Modifier.width(62.dp).height(41.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (selected) pal.accentSoft else Color.Transparent)
                            .border(if (selected) 1.5.dp else 0.dp,
                                if (selected) pal.accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { onTool(t) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(t.glyph, color = if (selected) pal.accent else pal.text,
                            fontSize = 15.sp, lineHeight = 17.sp, maxLines = 1)
                        Text(t.label, color = pal.muted, fontSize = 9.sp,
                            lineHeight = 11.sp, maxLines = 1)
                    }
                }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .border(1.dp, pal.panelBorder, RoundedCornerShape(14.dp)).padding(10.dp)
        ) {
            Text("SPECIAL TOOLS", color = pal.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            listOf(Tool.SIZE, Tool.BEVEL).forEach { t ->
                val selected = t == tool
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                        .background(if (selected) pal.accentSoft else Color.Transparent)
                        .border(if (selected) 1.5.dp else 0.dp,
                            if (selected) pal.accent else Color.Transparent, RoundedCornerShape(9.dp))
                        .clickable { onTool(t) }.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(t.glyph, color = pal.accent, fontSize = 16.sp)
                    Spacer(Modifier.width(7.dp))
                    Text(t.label, color = pal.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(pal.accentSoft).border(1.5.dp, pal.accent, RoundedCornerShape(12.dp))
                .clickable { onVibeSketch() }.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("✦ VIBE SKETCH", color = pal.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text("Pen draws · Finger pans", color = pal.muted, fontSize = 9.sp, maxLines = 1)
    }
    Box(Modifier.width(1.dp).fillMaxHeight().background(pal.panelBorder))
}

@Composable
fun FloorChips(pal: Palette, project: Project, onSelectFloor: (String) -> Unit,
               onAddFloor: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(pal.panel.copy(alpha = 0.94f))
        .border(1.dp, pal.panelBorder, RoundedCornerShape(12.dp)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        project.floors.sortedBy { it.level }.forEach { floor ->
            val selected = floor.id == project.activeFloorId
            Box(Modifier.clip(RoundedCornerShape(9.dp))
                .background(if (selected) pal.accent else Color.Transparent)
                .clickable { onSelectFloor(floor.id) }
                .padding(horizontal = 12.dp, vertical = 7.dp)) {
                Text(floor.name, color = if (selected) Color.White else pal.text, fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            }
            Spacer(Modifier.width(4.dp))
        }
        Box(Modifier.clip(RoundedCornerShape(9.dp)).clickable { onAddFloor() }
            .padding(horizontal = 7.dp, vertical = 7.dp)) {
            Text("+ Floor", color = pal.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun WallCard(
    pal: Palette, wall: Wall, onDelete: () -> Unit, onClose: () -> Unit,
    modifier: Modifier = Modifier,
    typeName: String? = null,
    onCycleType: () -> Unit = {},
    onDimension: () -> Unit = {},
    onExactLength: () -> Unit = {},
    openingSummary: String = "",
    onOpeningMove: (Double) -> Unit = {},
    onOpeningFlip: () -> Unit = {}
) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(pal.panel)
            .border(1.dp, pal.panelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Wall · ${fmt(wallLength(wall))} m · h ${fmt(wall.heightM)} m" +
                    (typeName?.let { " · $it" } ?: " · untyped"),
                color = pal.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onExactLength) { Text("Exact…", maxLines = 1) }
            TextButton(onClick = onCycleType) { Text("Type ▸", maxLines = 1) }
            TextButton(onClick = onDimension) { Text("Dim.", maxLines = 1) }
            TextButton(onClick = onDelete) {
                Text("Delete", color = pal.danger, maxLines = 1)
            }
            TextButton(onClick = onClose) { Text("✗", maxLines = 1) }
        }
        if (openingSummary.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(openingSummary, color = pal.muted, fontSize = 12.sp, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { onOpeningMove(-0.1) }) {
                    Text("◀ 100", maxLines = 1)
                }
                TextButton(onClick = { onOpeningMove(0.1) }) {
                    Text("100 ▶", maxLines = 1)
                }
                TextButton(onClick = onOpeningFlip) {
                    Text("Flip swing", maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun StatusBar(pal: Palette, project: Project, cursor: Vec2, status: String, scale: Float) {
    HorizontalDivider(color = pal.panelBorder)
    Row(Modifier.fillMaxWidth().background(pal.panel).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("S-Pen pressure · 4096", color = pal.muted, fontSize = 12.sp,
            maxLines = 1, softWrap = false)
        Spacer(Modifier.width(16.dp))
        Text("X: ${fmt(cursor.x)}m  Y: ${fmt(cursor.y)}m", color = pal.muted, fontSize = 12.sp,
            maxLines = 1, softWrap = false)
        Spacer(Modifier.width(16.dp))
        val floorArea = project.rooms
            .filter { it.floorId == project.activeFloorId }
            .sumOf { roomArea(it) }
        Text("${project.rooms.size} rooms · ${project.walls.size} walls · " +
            "${project.floors.size} floor(s) · area ${fmt(floorArea)} m²",
            color = pal.muted, fontSize = 12.sp, maxLines = 1, softWrap = false)
        Spacer(Modifier.weight(1f))
        Text(status, color = if (status.startsWith("⚠")) pal.danger else pal.accent,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false)
        Spacer(Modifier.width(16.dp))
        Text("Autosave On · Zoom ${(scale / 72f * 100).toInt()}%", color = pal.muted,
            fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
}

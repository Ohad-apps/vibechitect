package com.ohadapps.vibechitect.ui

import androidx.compose.ui.graphics.Color

data class Palette(
    val dark: Boolean,
    val bg: Color, val panel: Color, val panelBorder: Color,
    val text: Color, val muted: Color, val accent: Color, val accentSoft: Color,
    val gridMinor: Color, val gridMajor: Color, val wall: Color, val wallFill: Color,
    val dimension: Color, val door: Color, val window: Color, val danger: Color
)

fun palette(dark: Boolean): Palette = if (!dark) Palette(
    dark = false,
    bg = Color(0xFFF7F9FB), panel = Color.White, panelBorder = Color(0xFFE2E8F0),
    text = Color(0xFF0F172A), muted = Color(0xFF64748B),
    accent = Color(0xFF1B6FD1), accentSoft = Color(0xFFE3F0FC),
    gridMinor = Color(0xFFE8EEF4), gridMajor = Color(0xFFD5DFEA),
    wall = Color(0xFF475569), wallFill = Color(0xFFE8EDF3),
    dimension = Color(0xFF64748B), door = Color(0xFF1B6FD1),
    window = Color(0xFF37B6E8), danger = Color(0xFFDC2626)
) else Palette(
    dark = true,
    bg = Color(0xFF0D1420), panel = Color(0xFF16202F), panelBorder = Color(0xFF263449),
    text = Color(0xFFF1F5F9), muted = Color(0xFF94A3B8),
    accent = Color(0xFF38BDF8), accentSoft = Color(0xFF12314D),
    gridMinor = Color(0xFF1B2839), gridMajor = Color(0xFF273A52),
    wall = Color(0xFFDCE6F2), wallFill = Color(0xFF2A3A50),
    dimension = Color(0xFF94A3B8), door = Color(0xFF38BDF8),
    window = Color(0xFF67E8F9), danger = Color(0xFFF87171)
)

enum class Tool(val label: String, val glyph: String) {
    SELECT("Select", "➤"), ROOM("Room", "▭"), WALL("Wall", "╱"), CIRCLE("Circle", "○"),
    DOOR("Door", "⌐"), WINDOW("Window", "▦"), STAIR("Stairs", "≡"),
    SIZE("SIZE", "↔"), BEVEL("BEVEL", "⌒"), ERASE("Erase", "⌫"),
    VIBE("Vibe", "✦"), MEASURE("Measure", "📏"),
    DIMENSION("Dim", "↦"), COMPONENT("Block", "▦")
}

enum class ViewMode(val label: String) {
    TOP("Top (2D)"), FRONT("Front (2D)"), SIDE("Side (2D)"), SECTION("Section"), THREE_D("3D View")
}

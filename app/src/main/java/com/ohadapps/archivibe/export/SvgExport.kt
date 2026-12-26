package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import kotlin.math.max

/**
 * Top-plan SVG: every floor stacked vertically (lowest at top), walls as
 * thick segments, openings as gaps (door swing arc, window double line),
 * room names + areas, and a length dimension on every wall.
 * Scale: 50 px per metre.
 */
fun exportSvg(p: Project): String {
    val scale = 50.0
    val margin = 60.0
    val titleH = 44.0
    val floorGap = 70.0

    val floors = sortedFloors(p)
    val boundsList = floors.map { floorBounds(p, it) }
    val contentW = boundsList.filterNotNull().maxOfOrNull { it.width } ?: 4.0
    val width = margin * 2 + max(contentW, 1.0) * scale

    var cursorY = titleH
    val body = StringBuilder()
    floors.forEachIndexed { fi, floor ->
        val b = boundsList[fi]
        val planH = max(b?.height ?: 1.0, 1.0) * scale
        body.appendLine(
            """<text x="${fmt(margin)}" y="${fmt(cursorY + 18)}" class="floor">""" +
                """${xmlEscape(floor.name)} (level ${floor.level})</text>"""
        )
        val top = cursorY + 28.0
        if (b != null) {
            // Plan -> SVG: x right, y flipped (north up).
            fun sx(x: Double) = margin + (x - b.minX) * scale
            fun sy(y: Double) = top + (b.maxY - y) * scale

            // Room fills + labels.
            for (room in p.rooms.filter { it.floorId == floor.id }) {
                if (room.polygon.size >= 3) {
                    val pts = room.polygon.joinToString(" ") {
                        "${fmt(sx(it.x))},${fmt(sy(it.y))}"
                    }
                    body.appendLine("""<polygon points="$pts" class="room"/>""")
                    val cx = room.polygon.map { it.x }.average()
                    val cy = room.polygon.map { it.y }.average()
                    body.appendLine(
                        """<text x="${fmt(sx(cx))}" y="${fmt(sy(cy) - 4)}" class="roomName">""" +
                            """${xmlEscape(room.name)}</text>"""
                    )
                    body.appendLine(
                        """<text x="${fmt(sx(cx))}" y="${fmt(sy(cy) + 14)}" class="roomArea">""" +
                            """${fmt(roomArea(room))} m²</text>"""
                    )
                }
            }

            // Walls.
            val walls = wallsOn(p, floor)
            for (w in walls) {
                val sw = max(w.thicknessM * scale, 2.0)
                body.appendLine(
                    """<line x1="${fmt(sx(w.a.x))}" y1="${fmt(sy(w.a.y))}" """ +
                        """x2="${fmt(sx(w.b.x))}" y2="${fmt(sy(w.b.y))}" """ +
                        """class="wall" stroke-width="${fmt(sw)}"/>"""
                )
            }

            // Openings: white gap over the wall, then door/window symbol.
            for (o in p.openings) {
                val w = walls.firstOrNull { it.id == o.wallId } ?: continue
                val p1 = wallPoint(w, o.offsetM)
                val p2 = wallPoint(w, o.offsetM + o.widthM)
                val gapW = max(w.thicknessM * scale + 2.0, 4.0)
                body.appendLine(
                    """<line x1="${fmt(sx(p1.x))}" y1="${fmt(sy(p1.y))}" """ +
                        """x2="${fmt(sx(p2.x))}" y2="${fmt(sy(p2.y))}" """ +
                        """class="gap" stroke-width="${fmt(gapW)}"/>"""
                )
                if (o.type == OpeningType.DOOR) {
                    // Leaf + swing arc from the hinge at p1.
                    val (_, n) = wallDir(w)
                    val leafEnd = com.ohadapps.vibechitect.core.Vec2(
                        p1.x + n.x * o.widthM, p1.y + n.y * o.widthM
                    )
                    body.appendLine(
                        """<line x1="${fmt(sx(p1.x))}" y1="${fmt(sy(p1.y))}" """ +
                            """x2="${fmt(sx(leafEnd.x))}" y2="${fmt(sy(leafEnd.y))}" class="opening"/>"""
                    )
                    body.appendLine(
                        """<path d="M ${fmt(sx(leafEnd.x))} ${fmt(sy(leafEnd.y))} """ +
                            """A ${fmt(o.widthM * scale)} ${fmt(o.widthM * scale)} 0 0 1 """ +
                            """${fmt(sx(p2.x))} ${fmt(sy(p2.y))}" class="opening" fill="none"/>"""
                    )
                } else {
                    // Window: two thin lines offset to either side of centreline.
                    val half = w.thicknessM / 2.0
                    for (side in listOf(-half, half)) {
                        val q1 = wallPoint(w, o.offsetM, side)
                        val q2 = wallPoint(w, o.offsetM + o.widthM, side)
                        body.appendLine(
                            """<line x1="${fmt(sx(q1.x))}" y1="${fmt(sy(q1.y))}" """ +
                                """x2="${fmt(sx(q2.x))}" y2="${fmt(sy(q2.y))}" class="opening"/>"""
                        )
                    }
                }
            }

            // Stairs: footprint with step lines.
            for (st in p.stairs.filter { it.floorId == floor.id }) {
                val rad = Math.toRadians(st.directionDeg)
                val ux = kotlin.math.cos(rad)
                val uy = kotlin.math.sin(rad)
                val nx = -uy
                val ny = ux
                fun sp(along: Double, side: Double) =
                    (st.origin.x + ux * along + nx * side) to
                        (st.origin.y + uy * along + ny * side)
                val corners = listOf(
                    sp(0.0, 0.0), sp(st.lengthM, 0.0),
                    sp(st.lengthM, st.widthM), sp(0.0, st.widthM)
                )
                val pts = corners.joinToString(" ") { "${fmt(sx(it.first))},${fmt(sy(it.second))}" }
                body.appendLine("""<polygon points="$pts" class="stair"/>""")
                val steps = max(st.risers, 1)
                for (i in 1 until steps) {
                    val along = st.lengthM * i / steps
                    val a = sp(along, 0.0)
                    val c = sp(along, st.widthM)
                    body.appendLine(
                        """<line x1="${fmt(sx(a.first))}" y1="${fmt(sy(a.second))}" """ +
                            """x2="${fmt(sx(c.first))}" y2="${fmt(sy(c.second))}" class="opening"/>"""
                    )
                }
            }

            // Wall length dimensions at midpoints, offset to the left side.
            for (w in walls) {
                val len = wallLength(w)
                if (len < 0.3) continue
                val mid = wallPoint(w, len / 2.0, w.thicknessM / 2.0 + 0.25)
                body.appendLine(
                    """<text x="${fmt(sx(mid.x))}" y="${fmt(sy(mid.y))}" class="dim">""" +
                        """${fmt(len)} m</text>"""
                )
            }
        } else {
            body.appendLine(
                """<text x="${fmt(margin)}" y="${fmt(top + 20)}" class="dim">(empty floor)</text>"""
            )
        }
        cursorY = top + planH + floorGap
    }

    val height = max(cursorY, titleH + 100.0)
    return buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine(
            """<svg xmlns="http://www.w3.org/2000/svg" width="${fmt(width, 0)}" """ +
                """height="${fmt(height, 0)}" viewBox="0 0 ${fmt(width)} ${fmt(height)}">"""
        )
        appendLine(
            """<style>
            .wall{stroke:#111;stroke-linecap:square}
            .gap{stroke:#fff;stroke-linecap:butt}
            .opening{stroke:#555;stroke-width:1.2}
            .room{fill:#f2efe6;stroke:none}
            .stair{fill:none;stroke:#555;stroke-width:1.2}
            text{font-family:sans-serif;fill:#111}
            .title{font-size:20px;font-weight:bold}
            .floor{font-size:15px;font-weight:bold}
            .roomName{font-size:14px;text-anchor:middle}
            .roomArea{font-size:11px;text-anchor:middle;fill:#555}
            .dim{font-size:10px;text-anchor:middle;fill:#555}
            </style>"""
        )
        appendLine("""<rect width="100%" height="100%" fill="#fff"/>""")
        appendLine(
            """<text x="${fmt(margin)}" y="30" class="title">${xmlEscape(p.name)}</text>"""
        )
        // North arrow, top right.
        val nx = width - margin / 2.0
        appendLine(
            """<g stroke="#111" fill="#111"><line x1="${fmt(nx)}" y1="38" x2="${fmt(nx)}" y2="14"/>""" +
                """<polygon points="${fmt(nx - 4)},18 ${fmt(nx + 4)},18 ${fmt(nx)},8" stroke="none"/>""" +
                """<text x="${fmt(nx)}" y="52" font-size="11" text-anchor="middle" stroke="none">N</text></g>"""
        )
        append(body)
        appendLine("</svg>")
    }
}

# Vibechitect

**One tool. Sketch, and watch it build.**

Vibechitect is a sketch-first architecture app for an Android tablet in
landscape. Kotlin + Jetpack Compose, S Pen or finger, MIT licence.

There is no tool rail and nothing to select. In the centre of the screen
you sketch freehand on a grid, simply. In a smaller panel beside it, the
app builds what you mean — a clean plan and a 3D model — updating live
while the pen is still moving.

## How it works

- **Sketch** — draw walls freehand. Close a loop and it becomes a room
  with typed walls, area and dimensions. Tick a short line across a wall
  and it becomes a door. Two fingers pan/zoom; palm touches are ignored
  while the pen is down.
- **Erase, partially** — the Erase control (top-right of the canvas)
  has thickness levels: **S 0.5 m · M 1.0 m · L 1.5 m · XL 2.5 m**.
  The eraser cuts only the ink it passes over — cross a wall and just
  that piece is gone, both sides stay; rub along a wall and only the
  rubbed length is removed. The plan and 3D update to match the cut.
  The physical pen eraser uses the same chosen thickness, and the red
  disc shows exactly what will be cut before you touch.
- **Live build** — the side panel shows the clean plan (rooms, areas,
  openings, overall dimensions, north) and the extruded 3D model,
  rebuilt on every stroke.
- **3D camera** — preset chips above the model: **Top, Front, Side,
  Isometric, Corner, Eye-level**. Tapping one flies the camera there
  smoothly; dragging orbits freely, pinch zooms, double-tap returns
  to Isometric.
- **Local engine first** — a hand-drawn stroke is simplified,
  orthogonalised, snapped to the 0.5 m grid, clustered at corners, split
  at T-junctions, and rooms are found as faces of the wall graph
  (L-shapes and shared walls included). All on-device, instantly, with
  **no key, no internet and no waiting**.
- **Camera directions in the editor** — **Plan** draws walls along the
  length and width of the house; **Front** draws along the length with
  height vertical; **Side** draws along the width with height vertical.
  In Front/Side the height band you draw in is the floor, so drawing
  higher builds the next storey, and the top edge you draw sets that
  storey's height. Floor chips switch storeys, **+ Floor** adds one,
  **Copy up** duplicates the current floor as the next storey. The plan
  ghosts the floor below so storeys align.
- **Starter houses** — **⌂ House** loads a designed house from zero
  (Studio, Family house, or Two floors with stairs), generated locally
  with named rooms, doors, windows, furniture and a pitched roof, then
  edited with the same one tool.
- **Local 3D engine** — sun lighting by face normal, cast ground
  shadows, real opening cut-outs with glass, frames and door panels,
  floor slabs with thickness, solid stairs, furniture blocks, roof
  fascia and ridge, backface culling and gentle perspective in the low
  camera presets. All on-device.
- **No external AI** — there is no account, no key, no model picker and
  no internet permission. Everything above runs on the tablet.
- **Export** — PDF sheet (scaled 1:50/1:100, title block, quantities),
  PNG, SVG, DXF (layered), IFC4 (walls, spaces, openings), glTF, and a
  `.vibechitect` project file.

Minimal buttons only: **Undo · Clear floor · ⌂ House · Export ·
⚙ Settings**, plus the Plan/Front/Side and floor chips above the
canvas, the Sketch/Erase thickness control on the canvas, and the
camera preset chips on the 3D panel. Settings is just the theme.

## Under the hood

The previous professional CAD core is still there, just not in your face:
semantic wall graph, wall types with composite layers, Merge/Auto Merge,
associative dimensions, datum grids, quantities and schedules, component
library, hosted door/window openings, floors, roofs and stairs. The
sketch engine rebuilds walls/rooms into that same model, preserving room
names, openings and dimension anchors when geometry still matches, so
exports keep working on a real parametric building.

Out of scope by design: photo import, camera capture, external AI.
An AI connection may return later; today the app is fully local.

## User guide

**[What's new: editor views, floors, starter houses, local 3D](docs/user-guide.md)**
covers the latest additions in text form. The illustrated PDF guide
predates the removal of the external AI connection.

## Build

GitHub Actions builds the APK on every push to `main`, runs the unit
tests (core model, sketch engine, editor views and floors, starter
houses, 3D lighting/shadows/openings, camera presets, partial eraser,
snap/inference, unit parser, dimensions, quantities, sheets, DXF/IFC),
publishes a Release asset + Actions artifact, and captures landscape
emulator screenshots (sketch + live build, dark, empty, Front editor,
Side editor, starter houses, settings, export, camera
Top/Front/Eye-level, eraser).

## Licence

MIT — see [LICENSE](LICENSE).

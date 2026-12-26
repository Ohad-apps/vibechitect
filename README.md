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
  **no API key and no waiting**.
- **✦ Improve (NVIDIA)** — with your own NVIDIA key, Improve sends a
  **structured spatial description** of the sketch and local model:
  an XY coordinate graph (origin, +x east, +y north), every wall, room
  and opening positioned in XY with dimensions and compass sides, plus
  the current 3D camera (eye position, bearing, elevation, projection,
  visible facades, screen left/right in XY) so view-relative commands
  work from any angle. No image reading is required, so **any model
  you pick in Settings works** (default Nemotron 3.5 Super VL). The
  sketch image is attached only for verified vision models; if such a
  model rejects it, Improve retries text-only and tells you. It
  suggests doors, windows and missing walls; you see a preview and
  approve or reject. Nothing applies silently, and sketching never
  blocks on the model.
- **Render (AI illustration)** — a detailed prompt is built from the
  parametric model (footprint, room sizes, materials, openings, roof,
  style, view, light) and sent to an NVIDIA **FLUX** image model with
  your key: **FLUX.2-klein-4b** (default, fast) or
  **FLUX.3-image-klein** (quality) — the only image models verified
  live on the account. FLUX.1-dev/schnell reached end of life on
  2026-12-06 (HTTP 410) and are no longer offered; if a chosen model
  is retired later, Render switches to the other live model and tells
  you, never silently. Save or share the image. It is labelled in the
  app for what it is: an AI illustration from a prompt, **not a
  physically accurate render**. No key or model down? You get an
  honest message and the ready-made prompt to copy anywhere.
  Note: since 2026-12-19 NVIDIA's safety filter on both klein models
  has been false-flagging harmless prompts (`CONTENT_FILTERED` black
  placeholder, a known NVIDIA-side issue). The app detects that,
  tries the other model visibly, and explains instead of showing a
  black image. Re-check availability anytime with the
  *Render model probe* workflow (`scripts/probe_render_models.py`).
- **Export** — PDF sheet (scaled 1:50/1:100, title block, quantities),
  PNG, SVG, DXF (layered), IFC4 (walls, spaces, openings), glTF, and a
  `.vibechitect` project file.

Minimal buttons only: **Undo · Clear · ✦ Improve · Render · Export ·
⚙ Settings**, plus the Sketch/Erase thickness control on the canvas
and the camera preset chips on the 3D panel. Model choice with life checks and speed test lives in
Settings, exactly as before — no silent fallback, a failed model shows
its reason.

## Under the hood

The previous professional CAD core is still there, just not in your face:
semantic wall graph, wall types with composite layers, Merge/Auto Merge,
associative dimensions, datum grids, quantities and schedules, component
library, hosted door/window openings, floors, roofs and stairs. The
sketch engine rebuilds walls/rooms into that same model, preserving room
names, openings and dimension anchors when geometry still matches, so
exports and AI actions keep working on a real parametric building.

Out of scope by design: photo import, camera capture, extra AI models
beyond the BYOK NVIDIA picker.

## User guide

**[Read the User Guide (PDF)](docs/vibechitect-user-guide.pdf)** —
sketching, the live panel, Improve, Render, models and life checks,
export, and troubleshooting, with real screenshots.
**[What's new: camera presets, partial eraser, Render fix](docs/user-guide.md)**
covers the latest additions in text form.

## Build

GitHub Actions builds the APK on every push to `main`, runs the unit
tests (core model, sketch engine, camera presets, partial eraser,
render prompt/models, snap/inference, unit parser, dimensions,
quantities, sheets, DXF/IFC), publishes a Release asset + Actions
artifact, and captures landscape emulator screenshots (sketch + live
build, dark, empty, models, settings, export, render, AI preview,
camera Top/Front/Eye-level, eraser).

## Licence

MIT — see [LICENSE](LICENSE).

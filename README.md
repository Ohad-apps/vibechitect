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
  and it becomes a door. Two fingers pan/zoom; the pen eraser erases;
  palm touches are ignored while the pen is down.
- **Live build** — the side panel shows the clean plan (rooms, areas,
  openings, overall dimensions, north) and the extruded 3D model
  (drag to orbit), rebuilt on every stroke.
- **Local engine first** — a hand-drawn stroke is simplified,
  orthogonalised, snapped to the 0.5 m grid, clustered at corners, split
  at T-junctions, and rooms are found as faces of the wall graph
  (L-shapes and shared walls included). All on-device, instantly, with
  **no API key and no waiting**.
- **✦ Improve (NVIDIA)** — with your own NVIDIA key, the sketch image
  plus the local interpretation go to **Nemotron 3.5 Super VL** (default)
  or another model you pick. It suggests doors, windows and missing
  walls; you see a preview and approve or reject. Nothing applies
  silently, and sketching never blocks on the model.
- **Render (AI illustration)** — a detailed prompt is built from the
  parametric model (footprint, room sizes, materials, openings, roof,
  style, view, light) and sent to an NVIDIA **FLUX** image model
  (FLUX.1-dev or FLUX.1-schnell) with your key. Save or share the image.
  It is labelled in the app for what it is: an AI illustration from a
  prompt, **not a physically accurate render**. No key or model down?
  You get an honest message and the ready-made prompt to copy anywhere.
- **Export** — PDF sheet (scaled 1:50/1:100, title block, quantities),
  PNG, SVG, DXF (layered), IFC4 (walls, spaces, openings), glTF, and a
  `.vibechitect` project file.

Minimal buttons only: **Undo · Clear · ✦ Improve · Render · Export ·
⚙ Settings**. Model choice with life checks and speed test lives in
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

## Build

GitHub Actions builds the APK on every push to `main`, runs the unit
tests (core model, sketch engine, render prompt, snap/inference, unit
parser, dimensions, quantities, sheets, DXF/IFC), publishes a Release
asset + Actions artifact, and captures landscape emulator screenshots
(sketch + live build, dark, empty, models, settings, export, render,
AI preview).

## Licence

MIT — see [LICENSE](LICENSE).

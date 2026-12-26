# Vibechitect user guide — camera, eraser, Render

This page covers the newest additions. The full illustrated guide is
[vibechitect-user-guide.pdf](vibechitect-user-guide.pdf): sketching,
the live panel, Improve, Render, models and life checks, export and
troubleshooting, with real screenshots. Everything below keeps the
one-tool idea: one sketch canvas in the centre, the Live build panel
(clean plan + 3D) beside it, Render and full export underneath.

## 3D camera presets

Chips above the live 3D model: **Top · Front · Side · Isometric ·
Corner · Eye-level**.

- **Top** — straight down, like the clean plan: north up, east right.
- **Front** — from the south at a slight height, the main facade.
- **Side** — from the east, the side facade.
- **Isometric** — the classic 45° / 35° architectural view (default).
- **Corner** — closer and lower, standing at the street corner.
- **Eye-level** — almost horizontal, as a person in the street sees it.

Tapping a chip flies the camera there smoothly (about two-thirds of a
second, shortest turn). **Drag** on the model to orbit freely in any
direction, **pinch** to zoom in and out, **double-tap** to return to
Isometric. The current view name is shown at the bottom of the panel;
free orbiting shows "Free orbit" and clears the chip selection. Doors
and windows are drawn on both faces of a wall, so openings read from
Front, Side and Corner alike. Sketching keeps updating the model live
whatever the camera is doing.

## Partial eraser with thickness levels

Top-right of the sketch canvas: **✏ Sketch / ⌫ Erase** plus four
thicknesses — **S 0.5 m · M 1.0 m · L 1.5 m · XL 2.5 m** (the circles
grow with the real size). Tapping a thickness turns Erase on.

The eraser removes **only the ink it passes over**:

- Cross a wall and just that piece is cut out; both remaining pieces
  stay, and the live plan/3D show the gap. If the cut opens a room,
  the room honestly stops being a room until you close it again.
- Rub along a wall and only the rubbed length disappears.
- Nothing is deleted whole unless the eraser covers the whole stroke.
- The red disc under the pen/finger is exactly the area that will be
  cut, at the chosen thickness, before and while you erase.
- The **physical pen eraser** (flip the S Pen) erases at the same
  chosen thickness.
- One erase drag is one Undo step.

The finest thickness, 0.5 m, is one grid cell — still wide enough
that a cut is never silently healed back into a closed wall.

## Render: live image models only (HTTP 410 fix)

Render paints an AI illustration from a detailed prompt built from
your parametric model. It is labelled in the app as an illustration,
not a physically accurate render.

- Offered models, verified live on NVIDIA: **FLUX.2-klein-4b**
  (default, fast) and **FLUX.3-image-klein** (quality).
- **FLUX.1-dev and FLUX.1-schnell reached end of life on 2026-12-06**
  and answer HTTP 410 Gone; they are no longer offered. If a chosen
  model is retired later (410/404), Render switches to the other live
  model, shows a notice in the dialog and updates the model choice —
  never a silent fallback.
- The prompt is trimmed to each model's limit (FLUX.2-klein-4b caps
  prompts at 800 characters), and no `seed` is sent (the klein
  endpoints reject it).
- Known NVIDIA-side issue: since 2026-12-19 the safety filter on
  both klein models has been false-flagging harmless prompts,
  returning HTTP 200 with `CONTENT_FILTERED` and a black placeholder
  image. The app detects this, tries the other model visibly, and if
  both are blocked explains the situation and leaves the ready-made
  prompt to copy into any image model. A black placeholder is never
  shown as your render.
- Availability can be re-checked anytime: run the **Render model
  probe** GitHub Actions workflow (it prints only model, HTTP status
  and finish reason; the key is never printed).

## Improve: structured spatial description (no image needed)

Improve used to send the sketch image, which broke whenever the
selected model could not read images. Now it sends text by default: a
structured JSON description of the sketch and the local model —

- the **XY coordinate graph**: origin `[0, 0]`, +x east, +y north,
  +z up, compass mapping, 0.5 m grid;
- every **room** (name, polygon, centroid, size, area, boundary walls
  grouped by compass side), every **wall** (from/to/midpoint XY,
  length, direction it runs, thickness, type) and every **opening**
  (centre XY, offset, width, height, sill), overall dimensions, and
  the raw sketch strokes;
- the **current 3D camera**: preset or free orbit, eye position XY and
  height, looking direction and compass bearing, elevation angle,
  zoom, orthographic projection, screen-right/left as XY vectors,
  visible facades, walls on the camera side, and rooms ordered
  left-to-right and near-to-far on screen — so "the wall on the left"
  or "towards me" resolves correctly from any angle.

Any chat model picked in Settings can Improve; the sketch image is
attached only for verified vision models (Nemotron 3.5 Super VL), and
if that model rejects the image, Improve retries with the text
description only and shows a notice in the preview. Nothing applies
without your approval.

## Still there

Improve with Nemotron 3.5 Super VL (preview + approve), model picker
with life checks in Settings, and full export: PDF sheet (1:50/1:100,
title block, quantities), PNG, SVG, DXF, IFC4, glTF and the
`.vibechitect` project file.

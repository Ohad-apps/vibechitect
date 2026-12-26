# Vibechitect

Professional architecture CAD for an Android tablet — with a sketchbook's
manners. Kotlin + Jetpack Compose, S Pen first, BYOK NVIDIA AI agent,
MIT licence.

Draw walls with the pen and every wall is already a typed, layered,
dimensionable, schedulable building element: the plan you sketch is the
same semantic wall-graph model that prints as a scaled sheet, exports to
DXF/IFC, and answers "how much wall?" in the quantities dialog.

The engineering specification (professional CAD, phases 0–4) is in
`docs/vibechitect-spec.pdf`. This release implements phases 0–2 depth:
foundations, friendly sketch-to-plan, and professional documentation.

## User guide

**[Read the User Guide (PDF)](docs/vibechitect-user-guide.pdf)** — installation, drawing, SIZE/BEVEL, Merge/Auto Merge, Vibe Sketch bubble and compass commands, model life checks, CAD tools, snap/inference, dimensions and sheets, quantities, export, history and troubleshooting, with real screenshots.

## Professional foundations

- **Semantic wall graph** — shared junction nodes, typed wall edges,
  rooms as faces; moving a node moves every incident wall and room.
- **Wall types** — composite build-ups (EXT-300 external masonry,
  P-100 partition, C-200 concrete, G-50 glazed) with layers, materials,
  thickness, colour, external/load-bearing/fire flags. Editing a type
  updates every instance; layer lines draw inside the wall.
- **Datum grids & north** — auto-generated A/B/C · 1/2/3 axes with
  bubbles (Pro menu), project north rotation, north arrow on canvas,
  sheets and DXF.
- **Hosted openings** — doors/windows bound to their wall with marks
  (D-01, W-01), move/resize/flip-swing with fit validation that explains
  itself ("nearest valid offset is …") instead of stranding a door.
- **Levels** — floors with elevations, ghost walls from other floors.

## Precision stack

- **Snap & inference that explains itself** — endpoint (square),
  midpoint (triangle), centre (circle), intersection (X), perpendicular
  (right-angle), grid axis / nearest (diamond), alignment and polar
  guides, each with a reason chip: *"Aligned with Room 1 north wall"*,
  *"On grid B"*, *"Perpendicular to wall"*. Ranked by type, then
  distance; snap radius is screen-based.
- **Ortho & polar locks** — visible in the top bar, toggled in Pro menu;
  polar snaps angles to 15° increments with a live degree pill.
- **Numeric pill + tap-to-type** — every wall/room drag shows a live
  length/angle pill; on release the pill stays: tap the value and type
  an exact size. The parser accepts `3.2m`, `320cm`, `3200mm`, `3200`
  (bare ≥ 100 = mm), `10'6"`, `10-6`, `1/2"`, arithmetic
  (`2*450+100`, `3600/3`) and relatives (`+200`, `-150mm`).
- **Radial menu** — long-press a wall (pen or finger) for the 8-item
  marking menu: Move, Split, Door, Window, Type, Dim., Copy, Delete.
  Tap an item or flick in its direction; centre tap cancels.
- **Associative dimensions** — Dim tool: tap two points (wall ends,
  midpoints, opening centres, grid axes) and the dimension stays bound
  to the geometry, updating when walls move. Witness lines, arrowheads,
  paper-true labels. Orphaned dimensions never silently lie.

## Documentation & quantities

- **Scaled PDF sheets** — A3 landscape at true 1:50 or 1:100 (1 m =
  20 mm / 10 mm on paper), frame, title block (project, sheet A-101,
  floor, scale, date, north), north point, true-length scale bar,
  datum grids, dimensions, room schedule and quantities. If the plan
  exceeds the sheet at the chosen scale the sheet says so and stays
  true scale instead of silently rescaling. Preview in Pro → Sheet.
- **Quantities & schedules** — room areas/perimeters, wall length /
  net area / volume by type with opening deductions, door/window
  counts, component counts — with the calculation rules printed in the
  dialog and at the top of the exported CSV.
- **Component library** — column, stair flight, table, sofa, bed, WC,
  basin, desk, shelf: place instances with the Block tool, duplicate /
  rotate / delete, edit the type size and every instance follows.
  (Doors/windows stay hosted openings on walls.)
- **DXF** — layered (WALLS centrelines, WALL-EXT-300 / WALL-P-100 typed
  outlines with layer lines, DOORS, WINDOWS, DIMENSIONS, GRIDS,
  COMPONENTS, ROOMS, NORTH), metres, floors stacked.
- **IFC4 subset** — IfcWall + IfcWallType + IfcMaterialLayerSet,
  Pset_WallCommon, Qto_WallBaseQuantities, IfcSpace with
  Qto_SpaceBaseQuantities, IfcDoor/IfcWindow filling opening voids,
  IfcColumn / IfcFurnishingElement, stable deterministic GlobalIds.
- Also: PNG, SVG, glTF, and `.vibechitect` project files (JSON model +
  SVG + quantities CSV). Project JSON is versioned (v2) and v1 files
  still load.

## Sketching & AI (unchanged core)

- **Vibe Sketch** — draw freehand around an area; a command bubble
  anchors to the marked region. Write intent ("add a window on the
  north wall of Room 1", Hebrew works too), preview, approve. Nothing
  applies without approval; undo stays available.
- **Merge / Auto Merge** — Pathfinder-style union of touching rooms;
  Auto Merge unites touching rooms live while they stay individually
  movable.
- **AI world model** — the agent receives a compass-aware summary
  (rooms, north/south/east/west walls, grids, wall types, quantities,
  components) plus an internal action log. BYOK NVIDIA key in Android
  Keystore, model picker with life checks and speed test, **no silent
  fallback** — a failed model shows its reason.
- Rooms (rect/circle), walls, SIZE drag, BEVEL, stairs, roofs, floors,
  multi-select, duplicate/mirror/offset/split/array/align/distribute,
  layers, measure, history & versions, Light Blueprint / Dark Drafting.

Out of scope by design: photo import, camera capture, extra AI models
beyond the BYOK NVIDIA picker.

## Build

GitHub Actions builds the APK on every push to `main`, runs the unit
tests (core model, snap/inference, unit parser, dimensions, quantities,
sheets, DXF/IFC), publishes a Release asset + Actions artifact, and
captures landscape emulator screenshots (light/dark, 3D, elevations,
Vibe Sketch, models, snap inference, numeric pill, radial menu, sheet
preview, quantities).

## Licence

MIT — see [LICENSE](LICENSE).

# Vibechitect user guide — editor views, floors, 3D, eraser

Everything keeps the one-tool idea: one sketch canvas in the centre,
the Live build panel (clean plan + 3D) beside it, full export
underneath. The app is fully local: no account, no key, no internet
permission. (The illustrated PDF guide predates the removal of the
external AI connection.)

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

## Camera directions in the editor: Plan, Front, Side

Chips above the sketch canvas switch what the canvas means:

- **Plan** — top view. Draw walls along the **length** and **width**
  of the house. Close a loop for a room, tick across a wall for a door.
- **Front** — elevation. Horizontal is the length of the house,
  vertical is **height**. Draw a facade and it becomes a wall on the
  south face. The height band you draw in decides the **floor**:
  draw in the next band up and you are building the next storey (a new
  floor is added automatically). The top edge you draw sets that
  storey's height.
- **Side** — same, along the width, on the west face.

Floor chips beside them switch storeys; **+ Floor** adds an empty
storey and **Copy up** duplicates the current floor as the next one.
In Plan, the floor below ghosts faintly under your ink so storeys
align. Erase works in Plan view.

## Starter houses

**⌂ House** loads a designed house from zero, generated on the
tablet: **Studio** (7 × 5 m), **Family house** (10 × 7 m, living /
kitchen / bedroom) or **Two floors** (full upper floor with stairs).
Named rooms, doors, windows, furniture and a pitched roof included —
then keep editing with the same tool.

## Local 3D engine

The 3D panel is rendered on-device with sun lighting by face normal,
cast ground shadows, real opening cut-outs (glass with frames and
mullions, door panels), floor slabs with thickness, solid stairs,
furniture blocks, roof fascia and ridge, backface culling, and gentle
perspective in the Corner and Eye-level presets.

## Still there

Full export: PDF sheet (1:50/1:100, title block, quantities), PNG,
SVG, DXF, IFC4, glTF and the `.vibechitect` project file.

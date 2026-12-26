# Vibechitect

Pen-first parametric architectural drafting for Android tablets.
Kotlin + Jetpack Compose. BYOK NVIDIA Build AI terminal (Hebrew/English),
live wall-graph model, Top/Front/Side/Section/3D views, floors, roofs,
stairs, history, and export to PDF/PNG/SVG/DXF/IFC/glTF/.vibechitect.

The full engineering specification is in `docs/vibechitect-spec.pdf`
and the approved UI mockup in `docs/ui-mockup.png`.

Out of scope by design: photo import, AI design critique, walkthrough,
furniture/cost, code checks, real-time collaboration, client presentation.

## Build
GitHub Actions builds the APK on every push to `main`, runs unit tests,
publishes a Release asset and an Actions artifact, and captures emulator
screenshots in light and dark themes.

## Vibe Sketch

Draw freehand around an area of the plan with the Vibe tool; a bubble
appears next to the marked region. Write a command there (Hebrew or
English) and the agent acts on that area, with a preview you approve
before anything changes. You can speak in compass terms, for example
"add a window on the north wall of Room 1" or "חלון בקיר הצפוני".
Behind the scenes the agent keeps an internal action log of everything
you and it did, and receives a current world summary (rooms, compass
walls with stable ids, dimensions, openings, floors, recent actions)
before every call.

## CAD tools

Pathfinder-style Merge (Boolean union) for touching rooms of any sizes,
Auto Merge (touching rooms unite automatically and can still be moved
apart individually), multi-select, duplicate, mirror, offset, split
room/wall, array, align, distribute, group/ungroup, trim, extend,
layers with hide/lock, object snap (endpoint/intersection/midpoint/
centre/grid) and a measure tool. Known limits: offset is exact for
rectangles and approximate for other convex rooms; split works on
rectangular rooms; fillet is the BEVEL tool (chamfer).

## License

MIT — see [LICENSE](LICENSE).

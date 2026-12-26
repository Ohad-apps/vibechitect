# ArchiVibe AI — vibedesign

Pen-first parametric architectural drafting for Android tablets.
Kotlin + Jetpack Compose. BYOK NVIDIA Build AI terminal (Hebrew/English),
live wall-graph model, Top/Front/Side/Section/3D views, floors, roofs,
stairs, history, and export to PDF/PNG/SVG/DXF/IFC/glTF/.archivibe.

The full engineering specification is in `docs/archivibe-ai-spec.pdf`
and the approved UI mockup in `docs/ui-mockup.png`.

Out of scope by design: photo import, AI design critique, walkthrough,
furniture/cost, code checks, real-time collaboration, client presentation.

## Build
GitHub Actions builds the APK on every push to `main`, runs unit tests,
publishes a Release asset and an Actions artifact, and captures emulator
screenshots in light and dark themes.

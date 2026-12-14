# MugiVerse • Visual handoff for Claude

Claude, please treat this as a visual reference. Keep the app and repositories unchanged until I approve implementation. Review the supplied PDF alongside this prototype. Use the PDF's written requirements whenever an illustration or sample behavior differs. Tell me how the existing Android components map to these screens and flag any missing dependencies or device checks.

## Open the design

Extract the whole folder and open index.html in a modern browser. No install, server, account or network is needed. The separate MugiVerse.html download bundles the same demo into one file. The two large-screen previews are independent. The left index starts a new navigation example in the first preview. Narrow windows show just the phone. Use the round side buttons inside a preview for a state-preserving round trip.

## What to inspect

- Pages 2–5 and 12–14 • Scroll both modes. The dock keeps its hit areas as the rim shrinks and the labels fade. Only the round side button switches modes on Home. The Library grip controls the three-cover preview. Release to jump. Hold the compass for 540 ms to change libraries. Hold a public book and choose Private, then Undo.
- Pages 6–11 • Open the gold icon. AniChan shows a loaded shelf. Anime source shows the recovery state. Home exits either. Open Title page from the index and use Read the story. The first book demonstrates an existing match and the second simulates a lookup. Use Back to return. Toggle Follow and check Calendar → Following in the same preview.
- Pages 15–21 • Open Profile, then Sources & Extensions → Content & Discovery or Library & Tracking → Trackers. The Library More menu also opens Trackers. Appearance & Layout → Settings demonstrates the startup choices and aligned switches. This example route is for preview access only. Preserve existing app routes.
- Pages 22–23 • Keep device checks, actual data retention, release configuration and performance verification separate. No builds or repository review were performed here.

## Code map

- design.css contains the palette, spacing, responsive sizes, glass layers, cover proportions and safe-area padding. At 390 px the side button is 58.5 px, the grid gutter is about 10 px and the side inset is about 15 px. The rim animation lasts 220 ms. Map these to dp and use scalable sp text and at least 48 dp interactive bounds on Android.
- demo.js contains screen builders, sample data, a per-preview navigation stack for each mode and pointer handlers. All changes reset on reload. The artwork in art/ is from the provided PDF, displayed through CSS background regions. Use real app image providers in production.
- FoldVisuals.kt is an optional uncompiled Jetpack Compose example for the shared dock, cover tile and settings row. Match the project's actual toolkit and versions before adapting it. Supply icons, artwork, stable item IDs, state and action callbacks from the host. Do not import the web demo or board images into the app.

This is a visual prototype. Sample titles, statuses, filters, counts, provider responses and lookup delays are illustrative. Some controls only show a placeholder. Private mode illustrates presentation and movement only. It provides no authentication or storage security. Playback, downloads, backups, notifications, matching, tracker login, classification and network services are outside this demo. No credentials or real library data are included.

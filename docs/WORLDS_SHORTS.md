# Worlds and Shorts (Dec 22, 2026)

Owner-approved mockups: Design "MugiVerse phone: Short Dramas" and the page "MugiVerse Cards walkthrough".

- **Worlds**: `mugi/MugiWorlds.kt` (which world, the cards' maths), `mugi/MugiWorldsDeck.kt` (the cards). The Modern
  dock's round button says "Worlds" and opens them; Home is always the home of the world you're in. Voyage is unchanged.
- **Adding a world** (e.g. Pet): one more `MugiWorld` entry, its card in `worldCards`, and its page in
  `MainTabsDestination` (like `shortsShown`). The dock doesn't change.
- **Library side** (tsundoku `friends-reading`): `EmbeddedHost.openWorlds` / `worldsOn` / `leaveToHost`. The Library tab's
  round button is "Worlds"; other Library tabs keep "Home" (owner, Dec 17).
- **Read's card** uses `VoyageData.readSnapshot`: empty while the Library is locked, never private books, and hidden by
  "keep reading private".
- **Shorts**: `features/shorts/` (rules + tests, store per profile through `VoyageBridge`, page), androidMain
  `ShortsWatchActivity` (WebView). Stops new windows, app / store links, downloads and untapped jumps to other sites. The
  site's own ads are left alone on purpose. Off for Kids profiles.
- **Limits**: carry on reopens the last page (the exact second is up to the site); some sites refuse to play inside an
  app; a site's picture is whatever it gives as og:image.
- **Not built**: holding Worlds to jump to the last world; the Pet world (idea only).

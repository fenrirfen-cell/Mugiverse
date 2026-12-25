# Worlds and Shorts (Dec 22, 2026)

Owner-approved mockups: Design "MugiVerse phone: Short Dramas" and the page "MugiVerse Cards walkthrough".

- **Worlds**: `mugi/MugiWorlds.kt` (which world, the cards' maths), `mugi/MugiWorldsDeck.kt` (the cards). The Modern
  dock's round button says "Worlds" and opens them; Home is always the home of the world you're in. Voyage is unchanged.
- **Card transitions (r868 feedback)**: while the cards are open, `MainTabsDestination` records the live page into a
  `GraphicsLayer` and the front card draws it, so the page really shrinks into its card and grows back out. The card's
  edges move; its text is never stretched. Every opening has its own `Deck.id`: Cinema doesn't redraw while the Library is
  in front, so close + open there looked like "no change" and the old, fully open Read card came back frozen. Opening Read
  uses a fade (`mugi_fade_in` / `mugi_hold`) and the cards are cleared only once the Library covers them.
- **Adding a world** (e.g. Pet): one more `MugiWorld` entry, its card in `worldCards`, and its page in
  `MainTabsDestination` (like `shortsShown`). The dock doesn't change.
- **Library side** (tsundoku `friends-reading`): `EmbeddedHost.openWorlds` / `worldsOn` / `leaveToHost`. The Library tab's
  round button is "Worlds"; other Library tabs keep "Home" (owner, Dec 17).
- **Read's card** uses `VoyageData.readSnapshot`: empty while the Library is locked, never private books, and hidden by
  "keep reading private".
- **Shorts**: `features/shorts/` (rules + tests, store per profile through `VoyageBridge`, page), androidMain
  `ShortsWatchActivity` (WebView). Stops new windows, app / store links, downloads and untapped jumps to other sites. The
  site's own ads are left alone on purpose. Off for Kids profiles.
- **Card pictures**: what you'd carry on with, else your last-read book / a saved drama, else the world's own picture
  (`drawable/worlds_*.webp`, the owner's art of Dec 22 with its text cleared; the app draws title and button). A locked Library only ever shows the drawn one.
- **Fake boxes inside a page** (`ShortsGuard`): pop-up ad companies are never loaded (list + their name pattern), and a
  small script hides scam dialogs and foreign ad frames that sit on top. It leaves video, cookie, sign-in and captcha boxes
  alone. New and changed parts are checked before the screen is drawn (r874 let the box
  flash for a moment), and the note shows once per visit. It runs in the main page only; when a new kind gets through, add its wording to `bait` or its host to `networks`.
- **Ad and scam lists** (`ShortsLists`, `DomainList`): HaGeZi's pop-up ads and fake-site lists (GPL-3.0, like this app), loaded
  from jsDelivr when Shorts opens, renewed every 3 days. General ads aren't on them, so a site's own video ads still play.
- **Block all ads** (owner, Dec 22): `ShortsData.blockAds`, on by default, switch at the bottom of Shorts; off = only pop-ups, scams
  and fake boxes. On adds HaGeZi's Multi PRO mini list and hides empty ad frames. `adsOkOn` = sites where ads are let through
  (three dots on the site), for players that won't start without them. Ads from the site's own address can't be blocked.
- **Quiet notes** (owner, Dec 22): the "stopped" note shows once ever (`knowsShield`); after that the shield counts and shows the last one,
  with "Open it", when tapped.
- **Stronger blocker** (owner, Dec 22; ideas from uBlock Origin / Brave, code our own): the scripts run at document start in every frame
  (`androidx.webkit`, older WebViews: main page only). `ShortsStandIns`: answers for blocked files (Google's video-ad player says "ad done",
  empty VAST, banner slots) and a pretend window for `window.open` to other sites. `HidingRules`: EasyList's plain hiding rules as CSS, main
  page only. Not done: EasyList's address rules with paths, scriptlets, or Brave's engine (a native library).
- **Leaving a site**: even a tapped link to another website only gives the note with "Open it" (owner, Dec 22). Forwards are
  followed only while a page you opened yourself is still arriving.
- **Pinned sites** (owner-approved mockup, page "Pinned sites"): `ShortSite.pinnedAt` (0 = not pinned; pins sort by it), shown
  at the top of Shorts once there is a site. "Pin a site" or holding a site pins it; it stays in Your sites. Icons come from
  the site itself (`/apple-touch-icon.png`, then `/favicon.ico`), otherwise its letter.
- **Limits**: carry on reopens the last page (the exact second is up to the site); some sites refuse to play inside an
  app; a site's picture is whatever it gives as og:image.
- **Not built**: holding Worlds to jump to the last world; the Pet world (idea only).
- **Shorts update button** (owner-approved mockup, Dec 22): `ShortsUpdate.kt`, top right of the page. Same shared updater as Cinema's bell.
- **Clear browsing data** (owner, Dec 22): `ShortsBrowsing.kt`. Shorts uses its own WebView profile (`shorts-<person>`), so clearing it never
  signs anyone out of a Library source. WebView usage statistics are off in the manifest; Safe Browsing stays on.
- **Profile picker** (owner-approved animation "F2", Dec 22): `mugi/MugiSlantedPicker.kt` (strips; maths in `MugiSlant`, tested),
  `mugi/MugiProfilePictures.kt` (12 own-drawn faces `drawable/face_*.webp`, or a photo), androidMain `MugiProfilePhotoHost.kt`. Pictures are kept
  for all profiles together. PIN, Add and Manage rules are unchanged in `MugiProfileChooser`.
- **Timer** (owner-approved mockups, Dec 22): `mugi/timer/`. `MugiTimer` (state, whole phone, clock time), `MugiTimerSky` (morning, day, sunset,
  night), `MugiTimerScreen` (page), `MugiTimerFloat` (button in the reader and player, quick menu, "Time is up" line). androidMain
  `MugiTimerAndroid`: exact alarm, quiet counting notification, ringing one at the end. In the app with a host on screen it only buzzes once
  (owner: must not distract while reading or watching). The reader shows it through tsundoku's `EmbeddedHost.readerTimer`. The button
  comes and goes with the menu; while a timer is on it stays at `seeThrough` (owner picked level 2). One place for reading, one for watching.
- **Library cover** (owner's picture, approved Dec 23): tsundoku `presentation/vault/MugiLibraryCover.kt`; rules in `Vault` (`LibraryDoor` Off / Cover /
  Lock, `LibraryCoverRule`). Not a lock: one tap opens it. Closes on a fresh start and after more than a minute away from MugiVerse (not when going to
  Cinema or Shorts, not in the middle of a chapter). `Vault.readHidden()` keeps reading off Worlds and Cinema while it's closed. Drawn under
  the opening animation and the profile picker. The picture is two files: `mugi_library_cover_sky` and `mugi_library_cover_book`.
  Dec 23 (owner): `ClearWaterReadBar(cover = true)` is the only button (bubble glass, `coverBubbleGlass`: Worlds bubble + "Open Library" centered on the screen); no header title, no second button.

## The fast-forward slider in Shorts (owner-approved mockup, Dec 24; before that a strip at the side, "B+")

- `ShortsSpeed.kt` (common): speeds, the page script and the words it uses. The script runs in every frame at document start and finds the real
  `<video>` (not live, not a small preview; open shadow roots too). It talks through a WebMessageListener under a random name.
- `ShortsPlayStrip.kt` (android): `ShortsSpeedControl` (state) and `ShortsSpeedLayer`, over the page and over full screen. Bottom bar: the slider
  (`time:at/of` from the page, `seek:s` when you let go; nothing moves before that), under it Speed, Back 10, Play, Forward 10, Full.
- It leaves right after you press play, 2.5 s after another touch while playing, stays while paused (see "one bar" at the end, beta 65).
- Forward/back: tap 10 s, hold = `scan` (about 12 s per second, muted, one seek at a time). Hold either side of the video: 2x.
- A player that puts the speed back 4 times, or doesn't move on a skip, is "locked": those buttons go away there and the slider only shows the time.
- Over a full screen video the bars at the top (site, tabs) leave 4 s after a tap, also while paused; touching them keeps them.
- Refresh sits in the top bar (owner, Dec 23), an X while loading; it was "Reload" under the three dots.

## Shorts has its own bottom bar (owner-approved mockup, Dec 24)

- `ShortsNav` (Home, History, Saved, Sites) + Worlds. No Search (sites search themselves), no My List or Profile (those are Watch's).
- Home: Resume card and Recently watched. History: `ShortsData.history`, by day, last 100 (`RECENT`). Your sites and Saved are pages of their own.

## Home button and background listening (owner, Dec 23)

- **Home** in the top bar goes to the top of the Shorts page, not to the site's front page (owner, Dec 23, after r898). The arrow goes back to
  Shorts too, where you left the page. Bar buttons are 43 dp wide now, so the name keeps some room.
- **Background listening** (`ShortsListening.kt`, `ShortsData.listenAway`, on by default; switch at the bottom of Shorts and under the three dots).
  Only a video that is playing when you leave goes on. `ShortsWebView` doesn't tell the page that its window is gone; `ShortsListenService` (media
  playback, runs only while you're away) shows the player: back 10, play/pause, forward 10, stop. Paused for 10 minutes = it ends.
- Full screen is left when you go away (that view would stop). Older WebViews without the play strip pause as before. Not in the Play Store flavour.
- Not verified on a phone yet: sites that pause on their own when the window loses focus.

## Recently watched (owner, Dec 23)

- `ShortsData.recent`: the last 100 dramas (20 before Dec 24), one entry each at the newest episode, per profile and on this phone only. The row sits under Carry on and leaves
  out the drama on that card (`recentRow`). Hold = remove one, "Clear" = the whole row; Saved and Carry on stay. Taking a drama off Carry on keeps it here.

## Organized Shorts (owner-approved mockup, Design page "Organized Shorts", Dec 23)

- Page order: Carry on, Your sites, Recently watched, Saved. This replaces the separate Pinned row and the Your sites list: `ShortsData.shelf()` is
  one row of icons, pinned first (small pin on the corner), "Add" at the end.
- **Settings** (`ShortsSettings.kt`) opens from the button beside the update button: Playback (Background listening, Block all ads), Your sites
  (drag, or "Move up / down" for screen readers; pinned sites stay in front, `withOrder`), Privacy. Back or the bar's Home closes it.
- **Hold a site** (or tap it in Settings): pin, rename, clear its data, remove. Clearing asks first.
- **Rename** is `ShortSite.nick`. `name` never changes: dramas are filed under it and `cleanTitle` needs it. Show `label` / `labelOn(url, own)`.
- **Clear this site's data**: `ShortsBrowsing.clearSite`; older WebViews clear its cookies and storage one by one.
- Ad blocking is unchanged on purpose (owner, Dec 23): one switch for every site. The shield mockup is parked.
- **Site tiles** (r901 feedback): 92 dp wide so names fit (two lines at most) and the corners no longer cut the text; an icon under half the tile's
  size sits at 66 % on a dark tile instead of small on a bright color.

## Tabs in Shorts (owner's mockup, Dec 23)

- `ShortsData.tabs` / `front` (common, tested): up to `TABS` = 5. The same drama, or a site's front page, is only open once; a sixth one replaces
  the tab not used for the longest time. Every drama opened from the Shorts page gets its own tab too.
- `ShortsPage` = one tab: its WebView, player, shield and notes. `ShortsWatchActivity` = the screen with one page in front. `ShortsTabs` keeps the
  pages: all 5 on a phone with 5.5 GB memory or more, else 3 or 2; the others keep their address and history and load again when tapped.
  Pages wait 5 minutes after Shorts closes. Clearing browsing data closes their pages first.
- Only the page in front plays. `rest()` lets the page pause its own video before the WebView sleeps; `wake()` plays on if it was playing.
- `ShortsTabStrip.kt`: the strip under the top bar and the + sheet.

## Tube (owner-approved mockup "Tube", Dec 23)

- `features/tube/` (common): `TubeRules` and the data classes are tested; `TubeStore` (channels, My List, where you stopped; per profile, this phone only),
  `TubeFeed` (new videos per channel, kept, renewed after 15 minutes), `TubeScreen` (Home, Search, My List). `MugiWorld.TUBE`; not for Kids profiles.
- In Tube the bar's Home, Search and My List are Tube's own (`TubeNav`); Profile stays the app's.
- `TubeWiring` (androidApp, because the library is there): search and channel pages through NewPipeExtractor, already bundled for CloudStream. No account, no key.
- `TubePlayer` (androidMain): YouTube's own IFrame player in a WebView, with YouTube's buttons and ads. Nothing is blocked or taken out of it. The page's address
  is `https://<package>`: without it YouTube answers error 153. We ask it once a second where it is.
- "Just listen" uses Shorts' background listening (`ShortsListenService`, `ShortsListener.opens` = which screen the notification opens). Off by default.
- Different from the mockup: the back arrow is above the video and the play buttons are YouTube's. `drawable/worlds_tube.webp` is our own drawing.
- Not verified on a phone yet: playing, small window, listening with the screen off.

### Tube, much fuller (owner-approved mockup screens 1 to 6, plus Skip sponsors, Dislike count, True black; Dec 24)

- `TubeNext` (tested; also run over 60 saved YouTube answers from NewPipeExtractor's tests) reads YouTube's own `youtubei/v1/next` answer: numbers, description,
  chapters and about 20 related videos. Each part is looked up on its own. When all of it is gone, the video page falls back to the channel's own videos.
- `TubeForYou` = Home: what goes with the last videos you watched and saved, your channels, and charts while Tube doesn't know you. Scrolling asks about videos already shown.
- `TubePages` = channel page, playlist, comments (reading only), chapters, Tube's switches. Channel and playlist open in `TubePageActivity`; a video from there goes back to the open player.
- Comments, channel tabs and playlists come from NewPipeExtractor; `TubeWiring.Rest` keeps the "what comes after" of a list. It can't sort comments by newest.
- SponsorBlock (first four letters of a hash; only "sponsor", each part jumped once) and Return YouTube Dislike (gets the video id). Both can be turned off with the gear.
- YouTube's own ads are not blocked. Left for later (screens 7 to 12): better search, history, likes, own playlists, mini player, alerts, own feeds, bringing channels over.

### When YouTube changes something (owner's OK, Dec 24)

- `SiteButton` ("Use YouTube's website") shows only where a list or video didn't load. It opens the same page in `TubeSiteActivity`: YouTube's mobile website in a WebView, untouched (with its ads). `TubeRules.onSite` says which addresses may open there.
- `.github/workflows/tube-check.yml` asks YouTube every day what Tube asks (`.github/tube-check`, with the app's own `TubeNext` and the same NewPipeExtractor version). Broken = an issue with the label `tube-check`, assigned to the owner; it closes itself when all works. No answer isn't called broken.
  Daily runs start from the copy on the default branch (`read-mode`), so a change to the workflow file has to go there too.

### Tube, premium look (owner-approved mockup "Premium look", Dec 24)

- `TubeHome`: large cards (Resume first), For you, "Because you watched" (`TubeForYou.rows`, tested), Music, More for you. Channels are only under Following (owner: most people don't follow any).
- `TubeWash` = the colors behind the page: the video's picture loaded about 24 px wide and blurred. The picture on top of the screen decides. True black turns it off.
- `SharpPicture`: `hq720.jpg`, else the ordinary picture. `VideoPicture` draws the orange line from `TubeStore.parts`.
- History = `TubeData.watched` (300, with a time). Holding the Resume card only takes it off the card (`put`); it stays in History. `listen` is on from the start.
- Numbers in the Music row only when YouTube gave a real chart (`TubeBridge.charts`).

### Signing in to YouTube: a test (owner's OK, Dec 24)

- Goal: what you watch in Tube goes into your YouTube history without a pop-up. `TubeSiteActivity.signIn` shows Google's own page; `TubeAccount` keeps the sign-in in a web view store of Tube's own, per person, and lets YouTube's player in `TubePlayer` see it (third-party cookies, only when signed in).
- The web views don't hide what they are. Google often refuses sign-ins inside apps; then a note says so. Don't disguise them. If Google refuses, take the sign-in out again (agreed with the owner).
- Backup: History, "Send today's list to YouTube" (`watch_videos?video_ids=`, at most 50), opened in the phone's browser, or in Tube when signed in.
- Not built: pop-up window, TV code, page for the computer, Google Takeout file.

### Shorts full screen, and the name MugiTube (owner, Dec 24)

- `ShortsSpeed` script: "full:1" lays the smallest box around the playing video that still holds the site's own buttons over the whole page (styles only, all put back; z-index just under what `ShortsGuard` calls an ad). Works through frames. Videos that fill the page already are left alone. It ends when the video is gone or 3 s after it ended.
- `ShortsData.big` (on from the start) remembers the choice; the last button of the play strip changes it. While `ShortsSpeedControl.big`, the page lies under everything, the phone's bars hide, and our bars come with the strip. The site's own full screen works as before. The button follows what you see (`control.big`), and sends `full:2`: fill now, paused or not (`full:1` waits until it plays).
- People see "MugiTube"; the code keeps the short name Tube. The update button there uses `FenrirAppUpdates.controller`, the same as "Check for updates" in Settings.

### MugiTube: your own picks and history, dates, its own bar (owner's OK, Dec 24, after a warning about the small account risk)

- `TubeReader` opens your own Home or History page (m.youtube.com) in a web view nobody sees, with the sign-in from `TubeAccount`. Only the page itself and its "next part" question (`youtubei/v1/browse`) load, so nothing plays or counts as watched. `TubeMine.SCRIPT` picks out videos and headings, without ads and Shorts; `TubeNext.mine` (tested) reads them. It asks only when you open, refresh or scroll, and never changes anything on YouTube.
- Not verified on a signed-in phone yet. When it fails: Home uses `TubeTaste`, History shows what MugiTube knows and a button to try again.
- `TubeTaste` = the phone's own idea of what you like (watched, left at once, saved, searched, followed). YouTube fills lists for strangers with popular music and holiday mixes; those go unless you play music here. `TubeForYou.more` goes on through your own videos and searches, never through what's on the screen (that made one odd video bring many).
- Dates: YouTube writes "3d ago" now, `TubeRules.whenWas` reads both ways. Its history has no dates.
- `TubeBar`: Home, Search, History, Saved, Worlds. Profile isn't in it (owner). A friend's invitation still shows the usual island. The player wasn't touched (owner sees few ads and wants to keep that).
- Speed (beta 56): Home used to wait for everything. Now the last Home is kept (`mugi_tube_home`), YouTube's picks show as soon as they arrive, and an empty page gets the phone's own picks after 4 s. Newer picks only replace the list at the top; while you scroll they wait. `TubeReader` has a page each for Home and History and reads as soon as `ytInitialData` is there.

### One bar in every world (owner-approved mockups, Dec 24)

- `MugiWorldBar` draws Watch (violet), Shorts (pink) and MugiTube (the video's colors); no glow around it (owner). The old island (`MugiFoldCinemaDock`) only shows for a friend's invitation.
- Library (`ReadFoldDock` in the tsundoku part): the wheel on top, then Library, Browse, Updates, History and Worlds. The row with those three at the top of the page is gone; Friends moved to the page's ⋮ menu. Tapping Library while you're there, or near the star, puts the wheel away; `MugiReadWheelRow` remembers it. Holding the wheel still opens the Private Library. The closed cover keeps its sky glass.

### Shorts, more like a browser (owner, Dec 24)

- Pull down at the top to refresh (`ShortsWebView`): starts only when the page itself has nothing left to scroll, never while a video fills the screen.
- `ShortsData.withTabAt(keep)`: a drama whose video played keeps a tab of its own when you go on to another drama or the site's own page. The same drama is never in two tabs. 8 tabs, of which at most 5 stay loaded.
- Holding a link: open in a new tab, or copy its address. Tapping the site's name in the top bar: copy, paste or type an address (checked like a new site; another site opens in a new tab).
- The + sheet has Add a site, with the same form as the Shorts page (`AddSiteForm`).

## MugiTube: following from your YouTube (beta 61)

`TubeSubs` reads `feed/channels` and `feed/subscriptions` with the sign-in, through the same hidden page as Home and History (`TubeReader`, `TubeMine.SCRIPT`). The mobile site writes the channels as `channelListItemRenderer`; the desktop kinds are read too. Following = `TubeStore.channels` + `TubeSubs.channels`. It never follows or unfollows on YouTube. Signing out deletes it from the phone. The player isn't involved.

## MugiTube: notifications (beta 64, owner-approved mockup, Dec 24)

- `TubeNotices` (WorkManager, about every 15 minutes) asks for the list behind the bell on YouTube with the sign-in: `TubeAlerts.SCRIPT` in a hidden page of `TubeReader` (three ways in a row; usually on a tiny page with the context kept for a day). `TubeNext.alerts` reads it, `TubeAlerts.fresh` decides (both tested). The first look only remembers.
- Backup when signed out, or when the list hasn't come for 2 hours: the channels followed in MugiTube, one by one.
- "Right away" = `TubeHearing`, a notification listener that is disabled in the manifest until the switch is on. It only reads notifications of `com.google.android.youtube`, then asks for the same list (at once, after 20 s and 60 s more) to find the video. "Hide" only removes YouTube's when MugiTube has shown the same video.
- Not verified on a signed-in phone yet. The Notifications page says when it last looked and what went wrong. Asking for this list may reset the red number on YouTube's bell. The player isn't involved.

## Shorts: one bar in full screen (beta 65, owner-approved mockup, Dec 24)

- `ShortsSpeed.script`: when the video fills the screen (ours or the site's own full screen), it looks for the site's line (`role=slider`, range) and the row of buttons under it (a small Play/Pause and a Full screen, Settings or Mute button, by their labels). The row gets a box of ours: time, Back 10, Play, Forward 10, Speed. The site's own buttons only go out of sight; leaving full screen puts everything back. Speed opens a small menu with Previous/Next episode, which press the site's own buttons.
- Pressing play hides the site's bar and ours at once (`data-mugiaway`) until you touch the screen or it stops.
- "bar:2" tells the app that it worked. Otherwise `ShortsSpeedLayer` shows the same buttons in plain white under the site's bar and moves the picture up meanwhile; "bar:0" also asks for the slider, because the site has none.
- Outside full screen the site's bar isn't touched; ours sits at the bottom of the page, with Full.
- The phone's back button leaves full screen (`leaveBig`): small until the next video.
- A player only counts as locked when nothing else was touched for 0.9 s after a skip (Forward then Back quickly looked like a refusal).
- Tried on a copy of dramaexpress.net's player (labels read from the real page), not on the site in the app yet.
- Between two episodes the video is gone for a moment ("here:0"). Beta 65 took that for leaving full screen while the page stayed full: bars stuck at the top and no Full button (owner's report). Since beta 66 only "full:0" ends it, the page repeats "full:1" when asked again, and our bar always shows outside full screen.

## MugiTube: pull down to refresh (beta 67, owner, Dec 25)

- `TubePull` / `TubeRefresh` around the lists of Home (all four tabs), History (signed in only: otherwise the list is your own) and a channel's page. Tapping Home in the bar at the top of the page does the same, now with the circle.
- What's on the screen stays until something newer is in; when YouTube doesn't answer a short message says so. The player isn't involved.

## Shorts: the episode button (beta 68, owner-approved mockup, Dec 25)

- `epList` in `ShortsSpeed.script` finds the site's own list in the page ("Episode 7", or numbers that link to an episode), only one list, and `epNow` reads where you are from the address or title. Then the row in full screen has "EP 3" at the left; the time moves above the line, and Speed only has speeds. A folded rest ("Show all 71 episodes") is unfolded when the list opens.
- Picking one presses the site's own entry. The new video is started if the site waits for a tap; touching the screen first cancels that.
- No list found (or the player is in a frame of another site): the row stays as in beta 65, with Next and Previous under Speed.

## Shorts: Next episode again (beta 70)

- Beta 68 had put "Next" only in the episode list. The row in full screen now has its own Next button beside "EP 3" (owner's report, Dec 25), and Next is in the Speed list again where it was.
- **Leaving full screen (Dec 25):** a round button sits above our row in full screen (`ShortsSpeedLayer`, `leaveForGood`), also in the site's own full screen (`[data-out]`). After it the page stays small, also for the next episodes, until Full is tapped ("small:1").

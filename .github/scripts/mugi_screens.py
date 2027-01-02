#!/usr/bin/env python3
"""Opens MugiVerse on an emulator and saves screenshots of the main screens (for comparing with the
design references). Run inside the emulator runner. Writes PNGs + UI dumps to ./screens/<size>/."""
import html, os, re, subprocess, sys, time

def find_pkg():
    out = subprocess.run("adb shell pm list packages -3", shell=True, capture_output=True, text=True).stdout
    pk = [l.split(":", 1)[1].strip() for l in out.splitlines() if ":" in l]
    for p in pk:
        if any(k in p for k in ("nuvio", "fenrir", "mugi")):
            return p
    return pk[0] if pk else ""


PKG = sys.argv[1] if len(sys.argv) > 1 and sys.argv[1] else find_pkg()
print("package", PKG)
OUT = "screens"

# ---- which part of a check this phone does -------------------------------------------------------
# MUGI_ONLY is the check ("home88"), or some of its sections only ("home88:downloads,pages").
# MUGI_PARTS phones can share one check: each takes every so-many-th section (MUGI_PART = 1, 2, 3).
os.environ["MUGI_ONLY"], _, _wanted = os.environ.get("MUGI_ONLY", "").partition(":")
WANTED = [x.strip() for x in _wanted.split(",") if x.strip()]
PARTS = max(1, int(os.environ.get("MUGI_PARTS") or 1))
PART = int(os.environ.get("MUGI_PART") or 1)
_sections = []
_order = []


def share(*names):
    """The order in which a check's sections are dealt out, longest first, so the phones finish at about the same time."""
    _order[:] = [n for n in names if not WANTED or n in WANTED]


def section(name):
    """Whether this phone does this section. A section has to work on its own: open the page it needs first, because the
    section before it may be on another phone."""
    if WANTED and name not in WANTED:
        return False
    _sections.append(name)
    mine = (_order.index(name) if name in _order else len(_sections) - 1) % PARTS == PART - 1
    print(f"section {name}: {'here' if mine else 'on another phone'}", flush=True)
    return mine


# ---- the saved phone -----------------------------------------------------------------------------
# These checks all begin the same way (welcome, profile, add-on, the reading side's setup, test books): about 15 minutes.
# The workflow saves a phone that has done all that, and they start from it (MUGI_PHONE=ready). "phone" makes that phone.
# Changed something in that beginning? Raise PHONE_VERSION, so the next run makes a new one.
PHONE_VERSION = 1
FROM_SAVED = ("new81", "tab83", "top84", "set86", "glass87", "set87", "style87", "plug87", "last87", "fin87", "sort87", "home88", "home89", "home90", "home91", "home93", "open94", "speed95", "rows95", "new96", "watch96")
READY = os.environ.get("MUGI_PHONE") == "ready" and os.environ["MUGI_ONLY"] in FROM_SAVED


def sh(cmd, check=False, timeout=60):
    # every emulator command has a time limit: one stuck call (e.g. a layout dump on an odd
    # screen size) used to freeze the whole run with no output
    try:
        r = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        print(f"timed out after {timeout}s: {cmd}", flush=True)
        return ""
    if check and r.returncode:
        print(r.stdout, r.stderr)
    return r.stdout


def adb(cmd):
    return sh("adb " + cmd)


def size():
    m = []
    for _ in range(10):
        m = re.findall(r"(\d+)x(\d+)", adb("shell wm size"))
        if m:
            break
        adb("wait-for-device"); time.sleep(5)
    w, h = map(int, m[-1])
    return w, h


def read_screen():
    """The words on screen into /sdcard/ui.xml; the old file goes first, so an old reading never counts."""
    for _ in range(3):
        adb("shell rm -f /sdcard/ui.xml")
        said = adb("shell uiautomator dump /sdcard/ui.xml 2>&1") or ""
        if "dumped" in said:
            adb("pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1")
            return
        print("no picture of the words:", said.strip()[:90], flush=True); time.sleep(1)


def shot(folder, name):
    os.makedirs(folder, exist_ok=True)
    time.sleep(1.5)
    sh(f"adb exec-out screencap -p > {folder}/{name}.png")
    read_screen()
    adb(f"pull /sdcard/ui.xml {folder}/{name}.xml >/dev/null 2>&1")
    print("shot", folder, name)


def nodes(folder="/tmp"):
    read_screen()
    adb("pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1")
    try:
        xml = open("/tmp/ui.xml", encoding="utf-8").read()
    except Exception:
        return []
    out = []
    for m in re.finditer(r'<node [^>]*>', xml):
        n = m.group(0)
        mt = re.search(r' text="([^"]*)"', n)
        md = re.search(r' content-desc="([^"]*)"', n)
        if not mt and not md:
            continue  # a node without text attributes (seen on some dumps): skip, don't stop the flow
        t = html.unescape(mt.group(1)) if mt else ""
        d = html.unescape(md.group(1)) if md else ""
        b = re.search(r' bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            out.append((t, d, (x1 + x2) // 2, (y1 + y2) // 2))
    return out


def tap_text(*labels, exact=False):
    ns = nodes()
    w, h = size()
    # visible text first; descriptions only as a fallback, never the system's own Back/Home keys
    for use_desc in (False, True):
        for t, d, x, y in ns:
            if y > h - 60:
                continue
            v = " ".join((d if use_desc else t).split())  # "Voyage\nRecap" -> "Voyage Recap"
            if not v:
                continue
            for l in labels:
                hit = (v == l) if exact else (l.lower() in v.lower())
                if hit:
                    adb(f"shell input tap {x} {y}")
                    time.sleep(2.5)
                    return True
    return False


def swipe_bar(direction):
    w, h = size()
    # the island bar: the row holding the Home / Library tab labels (clear of the system gesture area)
    ys = [y for t, d, x, y in nodes() if (t or d) in ("Home", "Library", "Search", "Updates", "Settings", "History", "Browse", "My List") and y > h * 0.75]
    y = min(ys) if ys else h - int(h * 0.12)
    if direction == "left":
        adb(f"shell input swipe {int(w*0.8)} {y} {int(w*0.2)} {y} 350")
    else:
        adb(f"shell input swipe {int(w*0.2)} {y} {int(w*0.8)} {y} 350")
    time.sleep(3.5)


def go_mode(title):
    """Aether: Cinema categories / Library from the Cinema bar; else swipe, then the old compass menu."""
    cat = {"Watch": "Movies", "Ani-Drama": "Anime", "Read": "Library"}.get(title)
    if cat and tap_text(cat, exact=True):
        time.sleep(6)
        return
    if cat and title != "Read":
        # in the Library the island swipes RIGHT to Cinema (its own label: "swipe the island right for Cinema");
        # the old flow swiped left and stayed in the Library, so "Cinema" checks ran on an empty Library
        for direction in ("right", "left"):
            swipe_bar(direction); time.sleep(5)
            if tap_text(cat, exact=True) or tap_text("Home", exact=True):
                time.sleep(6)
                return
    if title == "Read":
        # wide layouts (tablet) have no "Library" tab on the Cinema bar, and the compass now opens Atlas (no menu):
        # swipe the island toward the Library and check that it landed
        for direction in ("left", "right"):
            comp = [(x, y) for t, d, x, y in nodes() if d.startswith("Compass")]
            if comp:
                # the swipe starts on the compass itself (on the tablet the island is narrow and centred)
                cx, cy = comp[0]
                dx = -420 if direction == "left" else 420
                adb(f"shell input swipe {cx} {cy} {cx + dx} {cy} 350"); time.sleep(5)
            else:
                swipe_bar(direction); time.sleep(5)
            tx = [t for t, d, _, _ in nodes()]
            if any(t in ("Browse", "Updates", "History") for t in tx) or any("Library" == t for t in tx):
                return
            if any("Mode: Library" in d or "Compass, Library" in d for _, d, _, _ in nodes()):
                return
    _go_mode_old(title)


def _go_mode_old(title):
    """Swipe the bar toward the next world; if that didn't land, tap the compass and pick it."""
    swipe_bar("left")
    want = title.upper()
    if any(want in (t + " " + d).upper() for t, d, _, _ in nodes()[:80]):
        return
    for t, d, x, y in nodes():
        if "compass" in d.lower():
            adb(f"shell input tap {x} {y}"); time.sleep(2.5)
            tap_text(title, exact=True) or tap_text(title)
            time.sleep(5)
            return


def scroll(px):
    w, h = size()
    adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.7)-px} 600")
    time.sleep(2)


def make_profile(folder):
    # no account and no profile yet: Manage Profiles -> Add Profile -> name -> Create Profile -> pick it
    if not tap_text("Manage Profiles", exact=True):
        return
    shot(folder, "00c_manage")
    if not tap_text("Add Profile", exact=True):
        return
    shot(folder, "00d_add")
    # type a name into the first text field
    read_screen()
    xml = open("/tmp/ui.xml", encoding="utf-8").read()
    m = re.search(r'<node [^>]*class="android.widget.EditText"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m:
        x1, y1, x2, y2 = map(int, m.groups())
        adb(f"shell input tap {(x1+x2)//2} {(y1+y2)//2}"); time.sleep(1)
        adb("shell input text Captain"); time.sleep(1)
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1)
    for _ in range(4):
        if tap_text("Create Profile", exact=True):
            break
        scroll(900)
    time.sleep(4)
    shot(folder, "00e_created")
    tap_text("Done", exact=True)
    time.sleep(2)
    tap_text("Captain", exact=True)
    time.sleep(6)


def type_into_first_field(text):
    read_screen()
    xml = open("/tmp/ui.xml", encoding="utf-8").read()
    m = re.search(r'<node [^>]*class="android.widget.EditText"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m:
        x1, y1, x2, y2 = map(int, m.groups())
        adb(f"shell input tap {(x1+x2)//2} {(y1+y2)//2}"); time.sleep(1)
        for attempt in range(3):
            if attempt == 0:
                adb(f"shell input text {text.replace(' ', '%s')}"); time.sleep(2)
            else:
                # slower: one character at a time (bulk injection lost characters: "Friere", "Avata")
                for ch in text:
                    adb("shell input keyevent KEYCODE_SPACE" if ch == " " else f"shell input text {ch}"); time.sleep(0.25)
                time.sleep(1.5)
            typed = [t for t in texts() if text.split()[0][:3].lower() in t.lower()]
            if any(t.strip() == text for t in typed):
                break
            # a character was lost (seen on the Fold inner emulator: "Friere"): clear and type again, slower
            print(f"typing check: wanted {text!r}, field shows {typed[:2]}", flush=True)
            adb("shell input keyevent KEYCODE_MOVE_END")
            for _ in range(len(text) + 4):
                adb("shell input keyevent KEYCODE_DEL")
            time.sleep(1)
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1)


def mugi_welcome_and_chooser(folder):
    # MugiVerse first install: Welcome -> Get started -> name -> Continue; then "Who's exploring?"
    texts = " ".join((t + " " + d) for t, d, _, _ in nodes())
    if "Welcome aboard" in texts:
        shot(folder, "00a_welcome")
        tap_text("Get started", exact=True)
        time.sleep(2)
        shot(folder, "00a2_welcome_profile")
        type_into_first_field("Jose")
        tap_text("Continue", exact=True)
        time.sleep(3)
    texts = " ".join((t + " " + d) for t, d, _, _ in nodes())
    if "exploring" in texts:
        shot(folder, "00a3_chooser")
        tap_text("Jose", exact=True) or tap_text("You", exact=True)
        time.sleep(8)


def tap_settings_tab():
    # the bottom-right tab is "Profile" in MugiVerse (Settings in older builds)
    return tap_text("Profile", exact=True) or tap_text("Settings", exact=True)


def get_past_setup():
    # first launch: permission prompts, intro, profile pick… tap whatever moves us forward
    for _ in range(12):
        moved = False
        for label in ["Wait", "Continue Without Account", "Allow", "Skip", "Continue", "Get started", "Not now", "Later", "OK", "Got it", "Close", "Done", "Let's go", "Start"]:
            if tap_text(label, exact=True):
                moved = True
                break
        if not moved:
            # the sign-in page may hide "Continue Without Account" below the fold: scroll and retry once
            if any("Sign In" in (t + d) for t, d, _, _ in nodes()):
                # wide screens (unfolded Fold, tablets) put it lower: scroll a few times
                found = False
                for _ in range(3):
                    scroll(700)
                    if tap_text("Continue Without Account", exact=True):
                        found = True
                        break
                if found:
                    continue
            break


def ensure_app():
    focus = adb("shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'")
    if PKG not in focus:
        print("app not in front, relaunching:", focus.strip()[:160])
        adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
        time.sleep(10)


def back_to_home():
    # back out of whatever page we're on (the add-on page has no tab bar) until the tab bar shows
    for _ in range(5):
        ensure_app()
        if any((t or d) == "Home" for t, d, _, _ in nodes()):
            return
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
    ensure_app()


def pick_storage_folder(f):
    """System folder picker (DocumentsUI, API 34): Downloads can't be used as a tree, so open the device root →
    Documents → MugiRead (made beforehand with adb) → Use this folder → Allow."""
    adb("shell mkdir -p /sdcard/Documents/MugiRead")
    for i in range(10):
        time.sleep(2)
        tx = [(t or d) for t, d, _, _ in nodes()]
        shot(f, f"29p_picker_{i}")
        if any(t.upper() == "ALLOW" for t in tx):
            tap_text("ALLOW", exact=True) or tap_text("Allow", exact=True); time.sleep(2); return True
        if "MugiRead" in tx and not any("Files in" in t for t in tx):
            tap_text("MugiRead", exact=True); continue
        if any(t.upper() == "USE THIS FOLDER" for t in tx) and any("MugiRead" in t for t in tx):
            tap_text("USE THIS FOLDER", exact=True) or tap_text("Use this folder", exact=True); continue
        if "Documents" in tx:
            tap_text("Documents", exact=True); continue
        # open the roots drawer and pick the device storage
        if not (tap_text("Show roots") or any(d == "Show roots" and adb(f"shell input tap {x} {y}") is not None for t, d, x, y in nodes())):
            pass
        time.sleep(1.5)
        for t, d, x, y in nodes():
            if (t or d) and any(k in (t or d) for k in ("sdk_gphone", "Android SDK", "Internal storage", "SDK built")):
                adb(f"shell input tap {x} {y}"); break
    return False


def past_read_setup(f):
    # the reader's first-run setup (theme, storage folder, permissions): tap through it once
    folder_done = False
    # beta 80: the new setup; everything in it can be skipped, the test only wants the folder
    if "Set up reading" in texts():
        shot(f, "29_read_setup")
        if tap_text("Pick a folder", exact=True):
            pick_storage_folder(f); time.sleep(3)
        tap_text("Skip", exact=True); time.sleep(3)
        return
    for i in range(24):
        ns = nodes()
        seen_now = " ".join((t + " " + d) for t, d, _, _ in ns)
        if "Welcome" not in seen_now and "storage" not in seen_now.lower() and "Next" not in seen_now and "Get started" not in seen_now and "USE THIS FOLDER" not in seen_now.upper() and "ALLOW" not in seen_now.upper() and "Files in" not in seen_now:
            return
        if i == 0:
            shot(f, "29_read_setup")
        # the folder picker won't use its top level: make a folder, then use it
        if "Can't use this folder" in seen_now or "CREATE NEW FOLDER" in seen_now.upper():
            if tap_text("CREATE NEW FOLDER", exact=True) or tap_text("Create new folder", exact=True):
                time.sleep(2)
                adb("shell input text MugiRead"); time.sleep(1)
                tap_text("OK", exact=True) or tap_text("Ok", exact=True)
                time.sleep(3)
                continue
        # once the folder is granted, never pick it again (the storage step keeps its button)
        if not folder_done and os.environ.get("MUGI_ONLY") in ("fold", "foldread", "libglass", "bookglass", "new79", "ext80") and tap_text("Select a folder", exact=True):
            folder_done = pick_storage_folder(f) or True
            continue
        labels = ["ALLOW", "Allow", "USE THIS FOLDER", "Use this folder"] + ([] if folder_done else ["Select a folder"]) + ["Get started", "Next"]
        for label in labels:
            if tap_text(label, exact=True):
                if label.upper() in ("ALLOW", "USE THIS FOLDER"):
                    folder_done = True
                break
        else:
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
        time.sleep(2)


# ---- real books for the Continue Reading checks (Local source) --------------------------------

def _png(w, h, rgb, band):
    """A plain-colour PNG page with a lighter band (no imaging library needed)."""
    import zlib, struct
    rows = []
    for y in range(h):
        c = band if (h // 3) <= y < (h // 3 + h // 8) else rgb
        rows.append(b"\x00" + bytes(c) * w)
    raw = zlib.compress(b"".join(rows), 9)
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", raw) + chunk(b"IEND", b"")


BOOKS = [("Alpha Voyage", (40, 90, 140), (230, 200, 120)), ("Beta Harbor", (120, 40, 60), (240, 220, 200)), ("Gamma Tide", (30, 110, 80), (200, 240, 220))]
if os.environ.get("MUGI_ONLY") == "sort87":  # real titles, so the shelf sorter has something to look up
    BOOKS += [("Solo Leveling", (40, 60, 160), (220, 220, 250)), ("Berserk", (60, 60, 60), (230, 200, 200)), ("Zxqv Plomber", (90, 60, 30), (250, 230, 200))]
SEEDED = "/tmp/mugi_seeded"


def seed_books():
    """Three books with three chapters each, pushed into the app's Local source folder (once)."""
    import zipfile
    if os.path.exists(SEEDED):
        return
    for title, rgb, band in BOOKS:
        d = f"/tmp/local/{title}"
        os.makedirs(d, exist_ok=True)
        # the book-page review needs a long chapter list (Alpha Voyage: 40 chapters there)
        chapters = range(1, 41) if (os.environ.get("MUGI_ONLY") == "bookglass" and title == "Alpha Voyage") else (1, 2, 3)
        for ch in chapters:
            with zipfile.ZipFile(f"{d}/Chapter {ch}.cbz", "w") as z:
                for pg in range(1, 4):
                    z.writestr(f"{pg:03d}.png", _png(360, 540, rgb, band))
        # Alpha and Beta are tagged Manhwa (the smart sorter is sure: Webtoon folder); Gamma has no tags
        if title in ("Alpha Voyage", "Beta Harbor"):
            open(f"{d}/ComicInfo.xml", "w").write(
                '<?xml version="1.0"?><ComicInfo><Series>%s</Series><Genre>Manhwa</Genre></ComicInfo>' % title)
    for root in ("/sdcard/MugiRead/local", "/sdcard/Tsundoku/local", "/sdcard/Documents/local", "/sdcard/Documents/MugiRead/local"):
        adb(f'shell mkdir -p "{root}"')
        for title, _, _ in BOOKS:
            adb(f'push "/tmp/local/{title}" "{root}/"')
    open(SEEDED, "w").write("1")
    print("seeded local books", flush=True)


def texts():
    return [t for t, d, _, _ in nodes()]


def back():
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)


def scroll_to(label, tries=8):
    for _ in range(tries):
        if any(label in t for t in texts()):
            return True
        scroll(700)
    return any(label in t for t in texts())


def home():
    back_to_home(); scroll(-3000); scroll(-3000); time.sleep(1.5)


NOVEL = "Ember Road"
NOVEL_TEXT = [
    "Kael Ardyn reached Ember City at dusk. The Ash Guild had closed the north gate, so Kael Ardyn waited by the river. "
    "Seris Vale found him there. \"You're late,\" Seris Vale said. Kael Ardyn only smiled and followed her into Ember City.",
    "In the morning the Ash Guild summoned them. Master Orin Thale spoke for the Ash Guild. \"The Lantern is gone,\" "
    "Orin Thale said. Seris Vale looked at Kael Ardyn. Ember City had never lost the Lantern before.",
    "They left Ember City by the south road. Seris Vale knew the way to the Glass Marsh. Kael Ardyn carried the map "
    "Orin Thale had given them. At night Seris Vale told him about the Glass Marsh and the people who vanished there.",
    "The Glass Marsh was silent. A girl named Mira Coll waited at the old bridge. \"The Ash Guild lied to you,\" Mira Coll said. "
    "Kael Ardyn did not answer. Seris Vale drew her blade.",
    "Mira Coll led them to the drowned tower. Inside, the Lantern burned. Orin Thale stood beside it. Kael Ardyn understood "
    "at last why the Ash Guild had sent them.",
]


def seed_novel():
    """An isolated test novel (5 text chapters with recurring names) in the Local novels folder (once)."""
    if os.path.exists(SEEDED + "_novel"):
        return
    d = f"/tmp/localnovels/{NOVEL}"
    os.makedirs(d, exist_ok=True)
    for i, t in enumerate(NOVEL_TEXT, 1):
        open(f"{d}/Chapter {i}.txt", "w").write((t + "\n\n") * 3)
    for root in ("/sdcard/MugiRead/localnovels", "/sdcard/Tsundoku/localnovels", "/sdcard/Documents/localnovels", "/sdcard/Documents/MugiRead/localnovels"):
        adb(f'shell mkdir -p "{root}"')
        adb(f'push "{d}" "{root}/"')
    open(SEEDED + "_novel", "w").write("1")
    print("seeded local novel", flush=True)


def open_search_result(tab, query, pick=None):
    """Search in one tab and open the first result (or the one whose title contains [pick]) by its poster."""
    if not tap_text("Search", exact=True):
        return False
    time.sleep(3)
    tap_text(tab, exact=True); time.sleep(2)
    type_into_first_field(query); adb("shell input keyevent KEYCODE_ENTER"); time.sleep(8)
    # a search that came back empty on a slow network: search once more
    if any("found" in t.lower() and t.lower().startswith("no ") for t in texts()):
        adb("shell input keyevent KEYCODE_ENTER"); time.sleep(10)
    w, h = size()
    first = (pick or query.split()[0]).lower()
    for t, d, x, y in nodes():
        if first in t.lower() and y > h * 0.3 and "Search" not in t:
            adb(f"shell input tap {x} {max(int(h * 0.3), y - int(h * 0.09))}"); time.sleep(8)
            return any("Story tools" in t2 or "Mark watched" in t2 or "Watched" in t2 for t2 in texts())
    return False


def seeded_watch_history(f):
    """Isolated test watch history: an anime and a Western-animation show marked watched on this test device only."""
    for tab, query, pick, tag in [("Anime", "Frieren", None, "anime"), ("TV Shows", "Avatar", "the last a", "tv")]:
        ensure_app(); go_mode("Watch"); time.sleep(4); home()
        opened = open_search_result(tab, query, pick)
        flog(opened, f"populated: details page for {query} opened")
        if not opened:
            shot(f, f"p0_no_details_{tag}"); continue
        marked = tap_text("Mark watched", exact=True)
        if not marked:
            # wide layouts (tablet, Fold inner) keep it in the "…" menu next to Play
            for t, d, x, y in nodes():
                if t == "…" or t == "⋯" or "more" in d.lower() or "options" in d.lower():
                    adb(f"shell input tap {x} {y}"); time.sleep(2); break
            marked = tap_text("Mark watched", exact=True) or tap_text("Mark as watched")
        flog(marked, f"populated: {query} marked watched (test history)")
        if marked:
            time.sleep(4)
            tap_text("Mark all watched", exact=True) or tap_text("Confirm", exact=True) or tap_text("OK", exact=True)
            time.sleep(4)
        shot(f, f"p1_marked_{tag}")
        w, h = size()
        for chip, name in [("Story Memory", "p2_memory"), ("Universe", "p3_universe"), ("Franchise", "p4_franchise")]:
            if scroll_to("Story tools", 6):
                scroll(int(h * 0.35)); time.sleep(1)
            if tap_text(chip, exact=True):
                time.sleep(12); shot(f, f"{name}_{tag}")
                tx = texts()
                if chip == "Story Memory":
                    flog(any("Your story so far" in t for t in tx) and not any("Nothing watched yet" in t for t in tx),
                         f"populated: Story Memory shows watched progress for {query}")
                    if tap_text("See all ›", exact=True) or tap_text("See all"):
                        # "See all" expands the gallery in place (no new page), so no Back here
                        time.sleep(8); shot(f, f"p2b_characters_{tag}")
                if chip == "Universe" and tap_text("Open", exact=True):
                    # "Open" on the main entry = the page you're on: Universe closes onto that page (no second copy)
                    time.sleep(6); shot(f, f"p3b_same_title_{tag}")
                    tx2 = texts()
                    flog(not any("Universe Explorer" in t for t in tx2) and any("Story tools" in t or "Watched" in t for t in tx2),
                         f"populated: Open on the same title closes Universe onto its page ({query})")
                    shot(f, f"{name}_back_{tag}")
                    flog(True if any("Story tools" in t or "Watched" in t for t in tx2) else scroll_to("Story tools", 3),
                         f"populated: Back from {chip} returns to the {query} details page")
                    continue
                back(); time.sleep(3)
                shot(f, f"{name}_back_{tag}")
                # nested: Back must return to the same details page
                flog(any("Story tools" in t or "Mark watched" in t or "Watched" in t for t in texts()) or scroll_to("Story tools", 3),
                     f"populated: Back from {chip} returns to the {query} details page")
        back(); time.sleep(2)


def nested_universe(f):
    """A different title opened from Universe, then Back: Universe comes back (owner's Dec 11 report)."""
    ensure_app(); go_mode("Watch"); time.sleep(4); home()
    if not open_search_result("Movies", "Dune", "dune"):
        flog(False, "populated: Dune details page opened"); return
    if scroll_to("Story tools", 6):
        scroll(int(size()[1] * 0.35)); time.sleep(1)
    if not tap_text("Universe", exact=True):
        flog(False, "populated: Universe opened for Dune"); return
    time.sleep(12); shot(f, "p3d_universe_dune")
    other = None
    for t, d, x, y in nodes():
        if "Part Two" in d or "Part Three" in d or "Messiah" in d:
            other = (x, y); break
    if not other:
        flog(False, "populated: Universe lists another Dune film"); return
    adb(f"shell input tap {other[0]} {other[1]}"); time.sleep(4)
    # the map re-centres on the film tapped ("‹ Back to Dune"); its "Open" can sit below the fold on small screens
    opened = False
    for attempt in range(4):
        for t, d, x, y in nodes():
            if t == "Open" and y < size()[1] * 0.85:
                adb(f"shell input tap {x} {y}"); opened = True; break
        if opened:
            break
        scroll(400); time.sleep(1.5)
    time.sleep(8); shot(f, "p3e_other_title")
    tx = texts()
    flog(opened and not any("Universe Explorer" in t for t in tx), "populated: a different title opens from Universe (its own page)")
    back(); time.sleep(5); shot(f, "p3f_back_to_universe")
    flog(any("Universe Explorer" in t for t in texts()), "populated: Back from a different title opened in Universe returns to Universe")
    back(); time.sleep(3)
    flog(any("Story tools" in t or "Watched" in t for t in texts()) or scroll_to("Story tools", 3),
         "populated: Back from Universe then returns to the Dune page")


def seeded_library(f):
    """Isolated test library: the test novel added, chapters 1-3 marked read, then Reading Atlas and Companion."""
    ensure_app(); go_mode("Read"); time.sleep(5)
    scroll(-3000); tap_text("Library", exact=True); time.sleep(4)
    past_read_setup(f); tap_text("GOT IT", exact=True)
    seed_novel()
    tap_text("Browse", exact=True); time.sleep(3)
    tap_text("Novels", exact=True); time.sleep(3)  # novel sources are listed under the Novels toggle
    if not (tap_text("Local novels", exact=True) or tap_scrolling("Local novels")):
        flog(False, "populated: Local novels source found"); shot(f, "p5_no_local_novels"); return
    time.sleep(5)
    if not tap_text(NOVEL):
        flog(False, "populated: test novel listed"); shot(f, "p5_no_novel"); return
    time.sleep(5)
    # into the Library: the bookmark button ("Collections") next to Start / Continue
    added = tap_text("Add to library", exact=True) or tap_text("Add to Library", exact=True)
    if not added:
        for t, d, x, y in nodes():
            if d == "Collections":
                adb(f"shell input tap {x} {y}"); added = True; break
    time.sleep(3)
    # the Collections cover opens: My Library / Secret Library — the test novel goes to My Library
    added = tap_text("My Library", exact=True) and added
    time.sleep(2)
    tap_text("Close cover", exact=True); time.sleep(1.5)
    shot(f, "p5a_added_to_library")
    flog(added, "populated: test novel added to My Library (not the Secret Library)")
    scroll_to("Chapter 1", 6)
    # chapters 1-3 marked read (an explicit history; 4 and 5 stay unread)
    for attempt in range(2):
        for t, d, x, y in nodes():
            if t.strip() == "Chapter 1":
                adb(f"shell input swipe {x} {y} {x} {y} 1500"); time.sleep(2); break
        # a long-press read as a tap opens the reader (its full-screen notice): back out and press again
        tx = texts()
        if any("Viewing full screen" in t or t == "GOT IT" for t in tx):
            tap_text("GOT IT", exact=True); time.sleep(1); back(); time.sleep(2); scroll_to("Chapter 1", 4)
            continue
        break
    tap_text("Chapter 2", exact=True); tap_text("Chapter 3", exact=True); time.sleep(1)
    marked = False
    for t, d, x, y in nodes():
        if d == "Mark as read" or t == "Mark as read":
            adb(f"shell input tap {x} {y}"); marked = True; break
    time.sleep(2); shot(f, "p5_novel_read_marks")
    flog(marked, "populated: chapters 1-3 marked read")
    back(); back(); time.sleep(2)
    tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2.5)
    if not tap_scrolling("Reading Atlas"):
        flog(False, "populated: Reading Atlas opened"); return
    time.sleep(6)
    for tab, tag in [("Discovery", "p6_discovery"), ("Story Paths", "p7_story_paths"), ("Expedition", "p8_expedition")]:
        if tap_text(tab, exact=True):
            time.sleep(6); shot(f, tag)
    if tap_text("Companion", exact=True):
        time.sleep(4)
        if any("Change book" in t for t in texts()):
            tap_text("Change book", exact=True); time.sleep(2); tap_text(NOVEL); time.sleep(3)
        shot(f, "p9_companion_before")
        for t, d, x, y in nodes():
            if t == "Companion for this book":
                adb(f"shell input tap {x} {y}"); break
        time.sleep(25)  # the offline backfill of the read chapters
        shot(f, "p9b_companion_backfill")
        scroll(-3000); time.sleep(2); shot(f, "p9c_companion_directory")
        # the names are further down ("Recently encountered characters"): read the page while scrolling
        tx = texts()
        for k in range(5):
            scroll(700); time.sleep(1.2); tx += texts()
            if k == 1: shot(f, "p9d_companion_characters")
        flog(any("Kael Ardyn" in t or "Seris Vale" in t for t in tx), "populated: Companion found characters in the chapters already read")
        flog(not any("Mira Coll" in t for t in tx), "populated: Companion shows nothing from unread chapters (Mira Coll appears in chapter 4)")


def _cover_png(w, h, i):
    """A colourful test cover (vivid two-hue sky, a glowing moon, a dark hill), no imaging library needed."""
    import zlib, struct, colorsys, math
    h1 = (i * 0.137) % 1.0
    h2 = (h1 + 0.33 + (i % 3) * 0.12) % 1.0
    top = [int(c * 255) for c in colorsys.hsv_to_rgb(h1, 0.85, 0.95)]
    bot = [int(c * 255) for c in colorsys.hsv_to_rgb(h2, 0.90, 0.75)]
    mx, my, mr = w * (0.3 + 0.4 * ((i * 7) % 5) / 4), h * 0.30, w * 0.17
    rows = []
    for y in range(h):
        t = y / (h - 1)
        base = [int(top[k] * (1 - t) + bot[k] * t) for k in range(3)]
        hill = h * (0.72 + 0.06 * math.sin(i))
        row = bytearray()
        for x in range(w):
            d = math.hypot(x - mx, y - my)
            if y > hill + 18 * math.sin(x / 37.0 + i):
                c = (18, 16, 34)
            elif d < mr:
                c = (250, 244, 225)
            else:
                g = max(0.0, 1.0 - (d - mr) / (mr * 1.6))
                c = tuple(min(255, int(base[k] + (255 - base[k]) * 0.55 * g)) for k in range(3))
            row += bytes(c)
        rows.append(b"\x00" + bytes(row))
    raw = zlib.compress(b"".join(rows), 6)
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", raw) + chunk(b"IEND", b"")


def seed_more_books():
    """One-chapter books with colourful covers (visual capture only), so the Library page scrolls under the dock."""
    import zipfile
    if os.path.exists(SEEDED + "_more"):
        return
    count = 18 if os.environ.get("MUGI_ONLY") == "libglass" else 9
    for i in range(1, count + 1):
        title = f"Delta Shelf {i:02d}"
        d = f"/tmp/local/{title}"
        os.makedirs(d, exist_ok=True)
        rgb = ((i * 37) % 200 + 30, (i * 71) % 200 + 30, (i * 113) % 200 + 30)
        cover = _cover_png(240, 360, i)
        with zipfile.ZipFile(f"{d}/Chapter 1.cbz", "w") as z:
            z.writestr("001.png", cover)
        open(f"{d}/cover.png", "wb").write(cover)
        if i % 2:
            open(f"{d}/ComicInfo.xml", "w").write('<?xml version="1.0"?><ComicInfo><Series>%s</Series><Genre>Manhwa</Genre></ComicInfo>' % title)
        for root in ("/sdcard/MugiRead/local", "/sdcard/Tsundoku/local", "/sdcard/Documents/local", "/sdcard/Documents/MugiRead/local"):
            adb(f'shell mkdir -p "{root}"')
            adb(f'push "{d}" "{root}/"')
    open(SEEDED + "_more", "w").write("1")


def leave_reader():
    """Out of the reader and back to a screen with the island (dismiss the full-screen tip first)."""
    tap_text("GOT IT", exact=True) or tap_text("Got it", exact=True)
    for _ in range(4):
        if any((t or d) in ("Library", "Updates", "Browse") for t, d, _, _ in nodes()):
            return
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.8)
        tap_text("GOT IT", exact=True)


def shelf_save(f, where, tag):
    """Save through the cover bookmark (the real path): open, pick My/Secret Library, folder if asked."""
    bm = node_with("Collections")
    if not bm:
        shot(f, f"61x_no_bookmark_{tag}")
        return False
    adb(f"shell input tap {bm[0]} {bm[1]}"); time.sleep(0.25)
    shot(f, f"61a_shelf_opening_{tag}")
    time.sleep(1.2)
    shot(f, f"61b_shelf_open_{tag}")
    if not tap_text(where, exact=True):
        return False
    time.sleep(0.25)
    # a folder picker appears when smart sorting is off/unsure: take the first folder
    ns = nodes()
    texts = [t for t, d, _, _ in ns if t]
    if any("folder" in t.lower() for t in texts):
        shot(f, f"61c_folder_picker_{tag}")
        for t, d, x, y in ns:
            if t and t not in ("Cancel",) and "folder" not in t.lower() and len(t) < 30 and y > 300:
                adb(f"shell input tap {x} {y}"); break
        time.sleep(0.3)
    shot(f, f"61d_saved_check_{tag}")
    time.sleep(2)
    shot(f, f"61e_after_save_{tag}")
    # reopen: the check must be on the destination that was really committed
    bm = node_with("Collections")
    if bm:
        adb(f"shell input tap {bm[0]} {bm[1]}"); time.sleep(1.5)
        shot(f, f"61f_reopen_{tag}")
        tap_text("Close cover", exact=True) or adb("shell input keyevent KEYCODE_BACK")
        time.sleep(1.2)
    return True


def open_local_book(f, title, where, chapter, tag):
    """Browse → Local source → book → (save via the cover bookmark) → read a chapter → back."""
    if not (tap_text("Browse", exact=True) or tap_text("Add a book", exact=True)):
        # since the Aether nav, Library is entered from Cinema Home's "Cinema | Library" switch
        tap_text("Home", exact=True); time.sleep(3)
        tap_text("Library", exact=True); time.sleep(4)
        tap_text("GOT IT", exact=True)
        if not tap_text("Browse", exact=True):
            shot(f, f"60w_no_browse_{tag}")
            return False
    time.sleep(3)
    if not (tap_text("Local source", exact=True) or tap_text("Local source") or tap_text("Local")):
        shot(f, f"60x_no_local_{tag}")
        return False
    time.sleep(4)
    # Popular lists the Local source alphabetically (Latest put the nine "Delta Shelf" books first)
    tap_text("Popular", exact=True); time.sleep(3)
    if tag == "a":
        shot(f, "60_local_source")
    if not tap_text(title):
        shot(f, f"60y_no_title_{tag}")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        return False
    time.sleep(4)
    shot(f, f"61_book_details_{tag}")
    if where:
        print("save", title, where, shelf_save(f, where, tag), flush=True)
    scroll(700)
    if tap_text(f"Chapter {chapter}", exact=True) or tap_text(f"Chapter {chapter}"):
        time.sleep(6)
        if tag == "a":
            shot(f, "62_reader")
        leave_reader()
    else:
        shot(f, f"62x_no_chapter_{tag}")
    for _ in range(3):
        if any((t or d) == "Library" for t, d, _, _ in nodes()):
            break
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    return True


def node_with(sub, desc=True):
    for t, d, x, y in nodes():
        v = d if desc else t
        if sub.lower() in v.lower():
            return x, y
    return None


def card_checks(f):
    """Continue Reading with real books: card, swipe, scroll, chapter and source pickers, cover shelf, details, sort, speed."""
    tap_text("Library", exact=True); time.sleep(4)
    shot(f, "63_library_card")
    w, h = size()
    pkg = PKG
    adb(f"shell dumpsys gfxinfo {pkg} reset >/dev/null")
    cover = node_with(", resume")
    if cover:
        cy = cover[1]
        # a sideways swipe that starts on the text side of the card
        adb(f"shell input swipe {int(w*0.85)} {cy} {int(w*0.15)} {cy} 450"); time.sleep(1.5)
        shot(f, "64_card_swiped")
        adb(f"shell input swipe {int(w*0.15)} {cy} {int(w*0.85)} {cy} 450"); time.sleep(1.5)
        shot(f, "64b_card_swiped_back")
        # a vertical drag over the card scrolls the page (does not move the card)
        adb(f"shell input swipe {int(w*0.6)} {cy} {int(w*0.6)} {max(cy-500, 200)} 500"); time.sleep(1.5)
        shot(f, "65_card_vertical_scroll")
        scroll(-3000)
    else:
        shot(f, "63x_no_card")
    ch = node_with("Choose chapter")
    if ch:
        adb(f"shell input tap {ch[0]} {ch[1]}"); time.sleep(2.5)
        shot(f, "66_chapter_picker")
        if tap_text("Chapter 1", exact=True):
            time.sleep(1.5); shot(f, "67_read_ch_selected")
        else:
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    src = node_with("Change source")
    if src:
        adb(f"shell input tap {src[0]} {src[1]}"); time.sleep(2.5)
        shot(f, "68_source_picker")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    bm = node_with("Collections")
    if bm:
        adb(f"shell input tap {bm[0]} {bm[1]}"); time.sleep(0.25)
        shot(f, "69a_cover_opening")
        time.sleep(1.0); shot(f, "69_cover_open")
        tap_text("Close cover", exact=True); time.sleep(1.2)
        shot(f, "70_cover_closed")
    # the unsaved book on the card: save it to My Library from the card's own cover
    if tap_text("Gamma Tide"):
        time.sleep(1)
    gm = node_with("Collections")
    if gm:
        adb(f"shell input tap {gm[0]} {gm[1]}"); time.sleep(1.3)
        if tap_text("My Library", exact=True):
            time.sleep(0.3); shot(f, "70b_card_saved_check")
            time.sleep(2); shot(f, "70c_card_after_save")
    info = node_with("Book details")
    if info:
        adb(f"shell input tap {info[0]} {info[1]}"); time.sleep(4)
        shot(f, "71_details_from_card")
        bm2 = node_with("Collections")
        if bm2:
            adb(f"shell input tap {bm2[0]} {bm2[1]}"); time.sleep(1.5)
            shot(f, "72_details_shelf")
            tap_text("Close cover", exact=True) or adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.2)
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
        shot(f, "72b_back_to_library")
    if tap_text("Sort", exact=True):
        time.sleep(2); shot(f, "73_sort_sheet")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    # frame timing for everything above (swipes, cover, pickers)
    os.makedirs(f, exist_ok=True)
    open(f"{f}/perf_gfxinfo.txt", "w").write(adb(f"shell dumpsys gfxinfo {pkg}"))
    # a few category swipes on the top part of the library, timed separately
    adb(f"shell dumpsys gfxinfo {pkg} reset >/dev/null")
    for _ in range(3):
        adb(f"shell input swipe {int(w*0.85)} {int(h*0.2)} {int(w*0.15)} {int(h*0.2)} 400"); time.sleep(1)
        adb(f"shell input swipe {int(w*0.15)} {int(h*0.2)} {int(w*0.85)} {int(h*0.2)} 400"); time.sleep(1)
    open(f"{f}/perf_shelf_gfxinfo.txt", "w").write(adb(f"shell dumpsys gfxinfo {pkg}"))
    shot(f, "74_after_shelf_swipes")


MOVE_LOG = []


def mlog(ok, what):
    line = ("PASS " if ok else "FAIL ") + what
    MOVE_LOG.append(line); print("move:", line, flush=True)


def library_titles():
    """Book titles visible in the library grid (and on the reading card) right now."""
    tap_text("Library", exact=True); time.sleep(3)
    scroll(-3000)
    seen = set()
    for _ in range(3):
        for t, d, _, _ in nodes():
            for title, _, _ in BOOKS:
                if title in t or title in d:
                    seen.add(title)
        scroll(700)
    scroll(-3000)
    return seen


TABS = ("Default", "Webtoon")


def _collect(seen):
    scroll(-3000)
    for _ in range(3):
        for t, d, _, _ in nodes():
            for title, _, _ in BOOKS:
                if t == title:
                    seen.add(title)
        scroll(600)
    scroll(-3000)


def grid_titles():
    """Titles in the library grid, across every category tab (Default, Webtoon)."""
    tap_text("Library", exact=True); time.sleep(3)
    seen = set()
    _collect(seen)
    for tab in TABS:
        if tap_text(tab, exact=True):
            time.sleep(1.5)
            _collect(seen)
    return seen


def handle_auth():
    """The phone's own PIN prompt (the emulator gets PIN 1234 for these checks): type it in."""
    for _ in range(2):
        time.sleep(1.5)
        read_screen()
        try:
            xml = open("/tmp/ui.xml", encoding="utf-8").read()
        except Exception:
            return False
        if "com.android.systemui" in xml and ("PIN" in xml or "password" in xml.lower()):
            adb("shell input text 1234"); time.sleep(0.5)
            adb("shell input keyevent 66"); time.sleep(2.5)
            return True
    return False


def tap_scrolling(label, exact=True):
    """Scrolls until the label is above the floating bottom bar (a tap under the bar hits the bar), then taps it."""
    scroll(-3000)
    w, h = size()
    for _ in range(8):
        for t, d, x, y in nodes():
            if (t == label if exact else label in t) and h * 0.12 < y < h * 0.72:
                adb(f"shell input tap {x} {y}")
                return True
        scroll(500)
    return False


def compass_hold():
    for t, d, x, y in nodes():
        if "compass" in d.lower():
            adb(f"shell input swipe {x} {y} {x} {y} 1300"); time.sleep(2.0)
            handle_auth()
            return True
    return False


def shelf_move(f, title, where, tag, pick="Webtoon"):
    """Open the book's details from the grid, use the cover bookmark to move it. Returns (moved_ui, picker_shown)."""
    tap_text("Library", exact=True); time.sleep(2)
    # a cover left open by an earlier step must not be the one that gets moved
    tap_text("Close cover", exact=True)
    scroll(-3000)
    w, h = size()
    found = False
    for tab in (None,) + TABS:
        scroll(-3000)  # the folder tabs are at the top
        if tab and not tap_text(tab, exact=True):
            continue
        time.sleep(1.2)
        scroll(-3000)
        for _ in range(4):
            hit = [(x, y) for t, d, x, y in nodes() if t == title]
            # only tap a title that's clear of the floating bottom bar (it would swallow the tap)
            safe = [(x, y) for x, y in hit if y < h * 0.78]
            if safe:
                adb(f"shell input tap {safe[0][0]} {safe[0][1]}"); time.sleep(2.5)
                found = True; break
            scroll(500 if hit else 600)
        if found:
            break
    if not found:
        shot(f, f"8{tag}_no_{title.split()[0].lower()}"); return False, False
    time.sleep(4)
    # the book that opened must be the one asked for: the top card the bookmark acts on names it
    # right after its source line ("Local source", <title>, "Chapter n / m"); a details page starts with it
    texts = [t for t, d, _, _ in nodes() if t]
    # (a details page instead starts with the book's own title)
    card = next((texts[i + 1] for i in range(len(texts) - 1) if texts[i] == "Local source"), None)
    opened = texts[0] if texts and texts[0] == title else card
    if opened != title:
        shot(f, f"8{tag}_wrong_book")
        print("shelf_move opened", opened, "instead of", title, flush=True)
        tap_text("Close cover", exact=True)
        return False, False
    bm = node_with("Collections")
    if not bm:
        shot(f, f"8{tag}_no_bookmark"); adb("shell input keyevent KEYCODE_BACK"); return False, False
    adb(f"shell input tap {bm[0]} {bm[1]}"); time.sleep(1.4)
    shot(f, f"8{tag}a_shelf")
    tap_text(where, exact=True); time.sleep(0.5)
    handle_auth()
    texts = [t for t, d, _, _ in nodes() if t]
    if any(t.startswith("Move to") for t in texts):
        shot(f, f"8{tag}b_confirm")
        tap_text("Move", exact=True); time.sleep(2)
    texts = [t for t, d, _, _ in nodes() if t]
    picker = any(t.startswith("Folder in") or t.startswith("Folder for") for t in texts)
    if picker:
        shot(f, f"8{tag}c_picker")
        tap_text(pick, exact=True); time.sleep(0.6)
        tap_text("Move", exact=True); time.sleep(2)
    shot(f, f"8{tag}d_after")
    for _ in range(3):
        if any((t or d) == "Library" for t, d, _, _ in nodes()):
            break
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    return True, picker


def restart_app(f, tag):
    adb(f"shell am force-stop {PKG}"); time.sleep(2)
    adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1 >/dev/null"); time.sleep(10)
    if any(t == "Who's exploring?" for t, d, _, _ in nodes()):
        for t, d, x, y in nodes():
            if t and t not in ("Add", "Who's exploring?", "Manage profiles", "Choose a profile to continue") and len(t) < 20 and y > 500:
                adb(f"shell input tap {x} {y}"); time.sleep(8); break
    handle_auth()
    if not any((t or d) == "Library" for t, d, _, _ in nodes()):
        go_mode("Read"); time.sleep(6)
    tap_text("Library", exact=True); time.sleep(4)
    shot(f, f"8{tag}_restarted")


def set_smart(on):
    """Profile -> Smart Categories switch to [on]; returns the state read back (None if not found)."""
    # the Library's collections sheet is also titled "Smart Categories": close it first
    if any(t == "Edit order" for t, d, _, _ in nodes()):
        tap_text("✕", exact=True) or adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2.5)
    scroll(-3000)
    state = None
    for _ in range(6):
        state = smart_state()
        if state is not None:
            break
        scroll(600)
    if state is not None and state != on:
        tap_text("Smart Categories", exact=True); time.sleep(1.5)
        state = smart_state()
    scroll(-3000)
    tap_text("Library", exact=True); time.sleep(2)
    return state


def smart_state():
    read_screen()
    xml = open("/tmp/ui.xml", encoding="utf-8").read()
    i = xml.find('text="Smart Categories"')
    if i < 0:
        return None
    best = None
    for m in re.finditer(r'checkable="true" checked="(true|false)"', xml):
        dist = abs(m.start() - i)
        if dist < 3000 and (best is None or dist < best[0]):
            best = (dist, m.group(1) == "true")
    return None if best is None else best[1]


def tap_fab():
    """The floating Add button (its label isn't exposed as text): the clickable bottom-right node."""
    read_screen()
    xml = open("/tmp/ui.xml", encoding="utf-8").read()
    w, h = size()
    for m in re.finditer(r'clickable="true"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        x1, y1, x2, y2 = map(int, m.groups())
        if x1 > w * 0.55 and y1 > h * 0.75 and y2 < h - 60:
            adb(f"shell input tap {(x1 + x2) // 2} {(y1 + y2) // 2}"); time.sleep(2)
            return True
    return False


def add_category(f, name):
    # the Library side (its own Profile tab), not Cinema's
    if not any((t or d) in ("Updates", "Browse") for t, d, _, _ in nodes()):
        tap_text("Home", exact=True); time.sleep(3)
        tap_text("Library", exact=True); time.sleep(4)
    tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2.5)
    scroll(-3000)
    ok = False
    if tap_scrolling("Library & Reader") and tap_text("Categories", exact=True):
        time.sleep(2)
        if tap_text("Add", exact=True) or tap_fab():
            time.sleep(1.5)
            type_into_first_field(name)
            time.sleep(1)
            for t, d, x, y in nodes():
                if t == "Add":
                    adb(f"shell input tap {x} {y}"); time.sleep(2); break
            ok = any(t == name for t, d, _, _ in nodes())
        shot(f, "80_categories")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    tap_text("Library", exact=True); time.sleep(3)
    return ok


def move_checks(f):
    """Moves between My Library and Secret Library in both directions, smart sort on and off, with restarts."""
    # Secret Library needs a phone lock to verify: give the emulator PIN 1234 for these checks
    adb("shell locksettings set-pin 1234"); adb("shell svc power stayon true"); adb("shell settings put system screen_off_timeout 1800000"); time.sleep(1)
    mlog(add_category(f, "Webtoon"), "created a Webtoon folder")
    before = grid_titles()
    shot(f, "81_before_moves")
    mlog({"Alpha Voyage", "Gamma Tide"} <= before and "Beta Harbor" not in before, f"start: My Library shows {sorted(before)}")
    mlog(smart_state_from_settings(True), "Smart Categories on")
    # 1. sorter sure (Manhwa -> Webtoon), into Secret: no picker
    moved, picker = shelf_move(f, "Alpha Voyage", "Secret Library", "2")
    after = grid_titles(); shot(f, "82e_library")
    mlog(moved and not picker, "Alpha to Secret with smart sort on and sure: no folder picker")
    mlog("Alpha Voyage" not in after and "Gamma Tide" in after, f"after Alpha moved: My Library shows {sorted(after)} (Gamma untouched)")
    # 2. sorter unsure (no tags), into Secret: picker, pick Webtoon
    moved, picker = shelf_move(f, "Gamma Tide", "Secret Library", "3")
    after = grid_titles(); shot(f, "83e_library_empty")
    mlog(moved and picker, "Gamma to Secret with sorter unsure: folder picker shown")
    mlog(not ({"Alpha Voyage", "Gamma Tide", "Beta Harbor"} & after), f"My Library now empty of moved books: {sorted(after)}")
    # restart: both stay private
    restart_app(f, "4")
    after = grid_titles()
    mlog(not ({"Alpha Voyage", "Gamma Tide", "Beta Harbor"} & after), f"after restart, My Library: {sorted(after)}")
    # Secret Library holds all three, in the Webtoon folder tab
    compass_hold()
    secret = grid_titles()
    tabs = [t for t, d, _, _ in nodes() if t == "Webtoon"]
    mlog({"Alpha Voyage", "Gamma Tide", "Beta Harbor"} <= secret, f"Secret Library shows {sorted(secret)}")
    mlog(bool(tabs), "Secret Library shows the Webtoon folder")
    try:
        diag = [l for l in adb("logcat -d -s MugiDiag:I").splitlines() if "MugiDiag" in l]
        open(f"{f}/diag_secret.txt", "w").write("\n".join(diag[-30:]))
        for l in diag[-8:]:
            print("diag:", l[l.find("MugiDiag"):][:1500], flush=True)
    except Exception as e:
        print("diag failed", e, flush=True)
    compass_hold()
    # 3. smart sorting off, back to My Library: picker even though the sorter would be sure
    mlog(smart_state_from_settings(False) is False, "Smart Categories turned off")
    compass_hold()
    moved, picker = shelf_move(f, "Alpha Voyage", "My Library", "5")
    compass_hold()
    after = grid_titles(); shot(f, "85e_library")
    mlog(moved and picker, "Alpha back to My Library with smart sort off: folder picker shown")
    mlog("Alpha Voyage" in after and "Gamma Tide" not in after and "Beta Harbor" not in after, f"My Library: {sorted(after)}")
    # 4. smart sorting on again, Gamma back (unsure: picker)
    mlog(smart_state_from_settings(True) is True, "Smart Categories back on")
    compass_hold()
    moved, picker = shelf_move(f, "Gamma Tide", "My Library", "6")
    compass_hold()
    after = grid_titles(); shot(f, "86e_library")
    mlog(moved and picker, "Gamma back to My Library, sorter unsure: folder picker shown")
    mlog({"Alpha Voyage", "Gamma Tide"} <= after and "Beta Harbor" not in after, f"My Library: {sorted(after)}")
    restart_app(f, "7")
    after = grid_titles()
    mlog({"Alpha Voyage", "Gamma Tide"} <= after and "Beta Harbor" not in after, f"after second restart, My Library: {sorted(after)}")
    # reading progress kept: Alpha was read to chapter 2 before the moves
    # open Alpha from the grid, tapping only where the bottom bar can't swallow the tap
    if any(t == "Edit order" for t, d, _, _ in nodes()):
        tap_text("✕", exact=True); time.sleep(1.2)
    scroll(-3000)
    w, h = size()
    for _ in range(4):
        safe = [(x, y) for t, d, x, y in nodes() if t == "Alpha Voyage" and y < h * 0.78]
        if safe:
            adb(f"shell input tap {safe[0][0]} {safe[0][1]}"); break
        scroll(500)
    time.sleep(4)
    shot(f, "87_alpha_details_after_moves")
    txt = " ".join(t for t, d, _, _ in nodes())
    mlog("Ch. 2" in txt or "Chapter 2" in txt or "Resume" in txt, f"Alpha details after moves keep reading progress (next: {'Ch. 2' if 'Ch. 2' in txt else '?'})")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
    os.makedirs(f, exist_ok=True)
    open(f"{f}/move_results.txt", "w").write("\n".join(MOVE_LOG) + "\n")


def smart_state_from_settings(on):
    return set_smart(on)


FEATURE_LOG = []


def flog(ok, what):
    FEATURE_LOG.append(("PASS " if ok else "FAIL ") + what)
    print("feature:", FEATURE_LOG[-1], flush=True)


def upper_node(label, frac=0.5):
    """The first node with this exact text in the upper part of the screen (not the bottom bar)."""
    w, h = size()
    for t, d, x, y in nodes():
        if t == label and y < h * frac:
            return x, y
    return None


def feature_checks(f):
    """New Cinema features exercised on screen (Modern, Movies): Browse menu, Genres sheet, Services
    pick/clear, details availability card, four-category Search. Each check reads the screen."""
    back_to_home(); scroll(-3000); scroll(-3000); time.sleep(1.5)
    w, h = size()
    # Browse menu (the bar's Home part)
    hn = upper_node("Home")
    if hn:
        adb(f"shell input tap {hn[0]} {hn[1]}"); time.sleep(1.5)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "50_browse_menu")
    flog(all(x in texts for x in ["Trending", "Popular", "In theaters", "Coming soon", "Top rated"]), "Browse menu lists Trending / Popular / In theaters / Coming soon / Top rated")
    tap_text("Trending", exact=True); time.sleep(5)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "50b_trending")
    flog(any(t.startswith("Trending") for t in texts) and any(t.startswith("Show all") for t in texts), "Trending grid shows on top of the page")
    # Genres sheet
    tap_text("All genres", exact=True); time.sleep(2)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "51_genres_sheet")
    flog("Genres" in texts and "Done" in texts and len(texts) > 8, "Genres sheet opens with genre chips and Done")
    pick = next((t for t in ["Action", "Comedy", "Drama"] if t in texts), None)
    if pick:
        tap_text(pick, exact=True); time.sleep(0.8); tap_text("Done", exact=True); time.sleep(5)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "51b_genre_applied")
    flog(pick is not None and any(pick in t for t in texts if t.startswith("Trending")), f"Genre {pick} applied with Trending")
    # Services sheet: pick the first service, then clear all
    for t, d, x, y in nodes():
        if d == "Streaming services" and y < h * 0.5:
            adb(f"shell input tap {x} {y}"); break
    time.sleep(5)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "52_services_sheet")
    has_sheet = "Streaming services" in texts and "Powered by JustWatch" in texts
    flog(has_sheet, "Services sheet opens (country, services, JustWatch credit)")
    service = next((t for t in ["Netflix", "Amazon Prime Video", "Disney Plus", "Hulu", "Max"] if t in texts), None)
    if service:
        tap_text(service, exact=True); time.sleep(0.8)
        tap_text("Done", exact=True); time.sleep(5)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "52b_service_on")
    flog(service is not None and service in texts and any("on your services" in t for t in texts), f"Service {service} picked: chip shown, grid says on your services")
    for t, d, x, y in nodes():
        if d == "Streaming services" and y < h * 0.5:
            adb(f"shell input tap {x} {y}"); break
    time.sleep(3)
    cleared = tap_text("Clear all", exact=True)
    tap_text("Done", exact=True); time.sleep(3)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "52c_services_cleared")
    flog(cleared and not any("on your services" in t for t in texts), "Clear all removes the service filter")
    # In theaters ignores services: say so when a service is on
    # (checked with a service picked again, then cleared)
    # Details: open the first poster of the grid and look for the availability card
    # a poster title in the grid: below the grid's own heading ("Trending ..."), above "Show all"
    time.sleep(5)  # the grid reloads after the filter change
    opened = False
    ns = nodes()
    # the grid's heading is the lowest "Trending…" text (the bar's own "Trending" sits above it)
    heads = [y for t, d, x, y in ns if t.startswith("Trending")]
    head = max(heads) if heads else None
    foot = next((y for t, d, x, y in ns if t.startswith("Show all")), h * 0.85)
    if head is not None:
        for t, d, x, y in ns:
            if t and head + 80 < y < foot and t not in ("TMDB", "JustWatch · TMDB") and not t.startswith("Show") and not t.startswith("Trending"):
                adb(f"shell input tap {x} {y}"); opened = True; break
    time.sleep(6)
    for _ in range(4):
        if any(t == "Official streaming availability" for t, d, _, _ in nodes()):
            break
        scroll(600)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "53_details_availability")
    flog(opened and "Official streaming availability" in texts and any("Powered by JustWatch" in t for t in texts), "Details page shows Official streaming availability (JustWatch)")
    # leave the details page only if it opened (a Back on Home asks to exit the app)
    if not any(t == "Catalogs" for t in texts):
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
    tap_text("No", exact=True)
    # back to Home in the Browse menu
    hn = upper_node("Trending")
    if hn:
        adb(f"shell input tap {hn[0]} {hn[1]}"); time.sleep(1.5); tap_text("Home", exact=True); time.sleep(2)
    # Search: four categories
    tap_text("Search", exact=True); time.sleep(3)
    texts = [t for t, d, _, _ in nodes()]
    flog(all(x in texts for x in ["Movies", "TV Shows", "Anime", "Asian Drama"]), "Search has Movies / TV Shows / Anime / Asian Drama")
    tap_text("Anime", exact=True); time.sleep(5)
    shot(f, "54_search_anime")
    type_into_first_field("Frieren"); adb("shell input keyevent KEYCODE_ENTER"); time.sleep(8)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "54b_search_anime_results")
    flog(any("Frieren" in t for t in texts), "Search in Anime finds an anime (Frieren)")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    back_to_home()
    open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")


def reading_atlas_check(f):
    """Reading Atlas opens from Library settings and explains which books it uses."""
    tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2.5)
    scroll(-3000)
    ok = tap_scrolling("Reading Atlas")
    time.sleep(6)
    texts = [t for t, d, _, _ in nodes()]
    shot(f, "56_reading_atlas")
    flog(ok and "Reading Atlas" in texts and any("linked through Tracking" in t or "aren't linked to AniList" in t for t in texts),
         "Reading Atlas opens (regular Library, AniList-linked books only)")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    tap_text("No", exact=True)
    tap_text("Library", exact=True); time.sleep(2)
    open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")


def real_books(f):
    seed_books()
    if not os.path.exists("/tmp/mugi_books_added"):
        a = open_local_book(f, "Alpha Voyage", "My Library", 2, "a")
        b = open_local_book(f, "Beta Harbor", "Secret Library", 1, "b")
        c = open_local_book(f, "Gamma Tide", None, 1, "c")
        print("books", a, b, c, flush=True)
        open("/tmp/mugi_books_added", "w").write("1")
    card_checks(f)
    if f.endswith("phone"):
        try:
            move_checks(f)
        except Exception as e:
            print("move checks failed", e, flush=True)
            os.makedirs(f, exist_ok=True)
            open(f"{f}/move_results.txt", "w").write("\n".join(MOVE_LOG) + f"\nERROR {e}\n")


def voyage_shots(f, prefix):
    for name in ["Voyage Recap", "Voyage Map", "Log Pose"]:
        if not tap_text("Log", exact=True):
            continue
        if tap_text(name):
            time.sleep(3)
            shot(f, prefix + name.replace(" ", "_").lower())
            if name != "Log Pose":
                scroll(900); shot(f, prefix + name.replace(" ", "_").lower() + "_more")
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        back_to_home()


def top_return_check(f, tag):
    """Scroll back to the top in small steps; log Spotlight's position each step (no jumps expected)."""
    import re as _re
    ys = []
    for i in range(8):
        scroll(-260); time.sleep(0.6)
        y = None
        for t, d, x, yy in nodes():
            if t == "Spotlight":
                y = yy
        ys.append(y)
    shot(f, f"10_top_return_{tag}")
    print(f"toprun {tag}: spotlight y per step {ys}", flush=True)


def catalog_checks(f):
    """Aether catalog organizer: slim bar, sheet, order mode, jump, quick-return header."""
    try:
        top_return_check(f, "movies")
        scroll(700); scroll(900)
        shot(f, "06a_slim_bar")
        if not tap_text("Catalogs", exact=True):
            print("catalogs: FAILED no Catalogs button", flush=True); return
        time.sleep(2); shot(f, "06b_catalogs_sheet")
        labels = [t for t, d, _, _ in nodes() if t]
        print("catalogs: rows", labels[:30], flush=True)
        if tap_text("Manage catalog order", exact=True):
            time.sleep(1.5); shot(f, "06c_catalog_order")
            tap_text("Done", exact=True); time.sleep(1)
        if tap_text("Pinned", exact=False):
            time.sleep(1); shot(f, "06d_pinned_tab")
            tap_text("All", exact=False); time.sleep(1)
        # jump to each catalog in turn; log where its heading lands (should sit just under the slim bar)
        skip = ("Catalogs", "All", "Pinned", "Hidden", "Search catalogs…", "Manage catalog order", "Done", "Repeats")
        names = [t for t, d, x, y in nodes() if t and t not in skip and not t.isdigit() and not t.startswith("Pinned") and not t.startswith("Hidden")]
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        for k, name in enumerate(names[:4]):
            if not tap_text("Catalogs", exact=True):
                print("catalogs: FAILED reopen", flush=True); break
            time.sleep(1.5)
            if not tap_text(name, exact=True):
                print("catalogs: FAILED tap", name, flush=True); continue
            time.sleep(2.5)
            ys = [y for t, d, x, y in nodes() if t == name]
            print(f"catalogs: jump {name} -> heading y={ys}", flush=True)
            shot(f, f"06e_jump_{k}")
        scroll(-250); time.sleep(1); scroll(-250); time.sleep(1.5)
        shot(f, "06f_quick_return")
        scroll(-3000); scroll(-3000); time.sleep(1.5)
        shot(f, "06g_back_at_top")
        if tap_text("Sources", exact=True):
            time.sleep(2); shot(f, "07a_sources_sheet")
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        if tap_text("Calendar", exact=True):
            time.sleep(5); shot(f, "07b_cinema_calendar")
            if tap_text("Asian Drama", exact=True):
                time.sleep(5); shot(f, "07c_calendar_drama")
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
            shot(f, "07d_after_calendar")
        # Atlas: the compass tap in Cinema opens it
        for t, d, x, y in nodes():
            if "compass" in d.lower():
                adb(f"shell input tap {x} {y}"); time.sleep(4)
                shot(f, "08_atlas")
                print("atlas: opened", any(t2 == "Atlas" for t2, d2, x2, y2 in nodes()), flush=True)
                adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
                shot(f, "08b_after_atlas")
                break
        # header collapse in another category (shared container): Asian Drama
        scroll(-3000); time.sleep(1)
        if tap_text("Asian Drama", exact=True):
            time.sleep(6); shot(f, "09a_drama_top")
            scroll(500); shot(f, "09b_drama_scrolled")
            scroll(900); shot(f, "09c_drama_more")
            scroll(-200); shot(f, "09d_drama_up_a_bit")
            scroll(900)
            top_return_check(f, "drama")
            scroll(-3000); scroll(-3000); time.sleep(1.5); shot(f, "09e_drama_back_top")
            tap_text("Movies", exact=True); time.sleep(2)
    except Exception as e:
        print("catalogs: FAILED", e, flush=True)


def boxes():
    """Every node with text or a description, with its full bounds (x1, y1, x2, y2)."""
    read_screen()
    adb("pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1")
    try:
        xml = open("/tmp/ui.xml", encoding="utf-8").read()
    except Exception:
        return []
    out = []
    for m in re.finditer(r'<node [^>]*>', xml):
        n = m.group(0)
        mt = re.search(r' text="([^"]*)"', n)
        md = re.search(r' content-desc="([^"]*)"', n)
        b = re.search(r' bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if not b or (not mt and not md):
            continue
        out.append((html.unescape(mt.group(1)) if mt else "", html.unescape(md.group(1)) if md else "", *map(int, b.groups())))
    return out


def fold_checks(f):
    """Owner's Fold checks (emulator stand-in, MUGI_ONLY=fold):
    1) at the top of Movies, TV Shows, Anime and Asian Drama, with the full header open, the Spotlight title,
       rating and Play / Add / Info sit above the dock (bounds from the accessibility tree);
    2) the return-to-top gesture (owner video 38704 @ 8.3-8.5 s): scroll down, then a fast fling back to the top;
       the slim bar and the full header must never show together (one "Catalogs" / one category label in the top
       band) and the page must come to rest exactly where it started (no jump)."""
    w, h = size()
    for cat in ["Movies", "TV Shows", "Anime", "Asian Drama"]:
        tag = cat.replace(" ", "_").lower()
        scroll(-3000); time.sleep(1)
        if not tap_text(cat, exact=True):
            flog(False, f"fold {cat}: category tab not found"); continue
        time.sleep(8)
        scroll(-3000); scroll(-3000); time.sleep(2.5)
        shot(f, f"f01_{tag}_top")
        bs = boxes()
        dock = [y1 for t, d, x1, y1, x2, y2 in bs if (t or d) in ("Home", "Search", "My List", "Profile", "Library") and y1 > h * 0.6]
        dock_top = min(dock) - int(h * 0.02) if dock else None
        play = [y2 for t, d, x1, y1, x2, y2 in bs if t == "Play" or d.startswith("Play ")]
        add = [y2 for t, d, x1, y1, x2, y2 in bs if d in ("Add to My list", "Remove from My list")]
        info = [y2 for t, d, x1, y1, x2, y2 in bs if d == "Details"]
        stars = [y2 for t, d, x1, y1, x2, y2 in bs if t.startswith("★")]
        if dock_top is None or not play:
            flog(False, f"fold {cat}: dock or Spotlight not found (dock={dock_top}, play={play})")
        else:
            low = max(play[:1] + add[:1] + info[:1] + stars[:1])
            flog(low <= dock_top, f"fold {cat}: Spotlight footer bottom {low}px vs dock top {dock_top}px (screen {w}x{h}); rating {'shown' if stars else 'not in this title'}")
        # return-to-top gesture: down 2 screens, then a quick fling to the top (as in the recording)
        # anchors that don't change with the Spotlight autoplay: the category tab, Calendar and the "Spotlight" tab
        anchors = lambda bb: sorted((t, y1) for t, d, x1, y1, x2, y2 in bb if t in (cat, "Calendar", "Spotlight") and y1 < h * 0.6)
        before = anchors(bs)
        adb(f"shell input swipe {w//2} {int(h*0.75)} {w//2} {int(h*0.25)} 400"); time.sleep(0.8)
        adb(f"shell input swipe {w//2} {int(h*0.75)} {w//2} {int(h*0.25)} 400"); time.sleep(1.5)
        shot(f, f"f02_{tag}_scrolled")
        adb(f"shell input swipe {w//2} {int(h*0.3)} {w//2} {int(h*0.85)} 160"); time.sleep(0.25)
        adb(f"shell input swipe {w//2} {int(h*0.3)} {w//2} {int(h*0.85)} 160")
        dupes = 0
        for k in range(6):
            time.sleep(0.15)
            sh(f"adb exec-out screencap -p > {f}/f03_{tag}_return_{k}.png")
            # (a fully-away header keeps its nodes under the status bar, clipped: those aren't on screen)
            top = [t for t, d, x1, y1, x2, y2 in boxes() if h * 0.045 <= y1 < h * 0.28 and t in ("Catalogs", cat)]
            if top.count("Catalogs") > 1 or top.count(cat) > 1:
                dupes += 1
        time.sleep(2.5)
        # a swipe that landed as a tap opens a title page: back out (harness artifact, r726 inner Movies)
        if not node_with("Library"):
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(3)
            adb(f"shell input swipe {w//2} {int(h*0.45)} {w//2} {int(h*0.9)} 150"); time.sleep(2.5)
        shot(f, f"f04_{tag}_back_top")
        # a fling that ended short of the top: one more fast fling (a real thumb keeps going), then compare
        if anchors(boxes()) != before:
            adb(f"shell input swipe {w//2} {int(h*0.3)} {w//2} {int(h*0.85)} 120"); time.sleep(2.5)
            shot(f, f"f04b_{tag}_back_top_second_fling")
        after = anchors(boxes())
        flog(dupes == 0, f"fold {cat}: return to top, duplicate header seen in {dupes}/6 frames")
        same = bool(before) and before == after
        flog(same, f"fold {cat}: page at rest after return-to-top {'matches' if same else 'differs from'} the start" + ("" if same else f" ({before[:3]} vs {after[:3]})"))
        # slow return: down two screens, then up in small slow drags, a frame per step
        adb(f"shell input swipe {w//2} {int(h*0.75)} {w//2} {int(h*0.25)} 400"); time.sleep(0.8)
        adb(f"shell input swipe {w//2} {int(h*0.75)} {w//2} {int(h*0.25)} 400"); time.sleep(1.5)
        slow_dupes = 0
        for k in range(14):
            adb(f"shell input swipe {w//2} {int(h*0.45)} {w//2} {int(h*0.6)} 900"); time.sleep(0.6)
            top = [t for t, d, x1, y1, x2, y2 in boxes() if h * 0.045 <= y1 < h * 0.28 and t in ("Catalogs", cat)]
            if top.count("Catalogs") > 1 or top.count(cat) > 1:
                slow_dupes += 1
            if k in (3, 7, 13):
                shot(f, f"f05_{tag}_slow_return_{k:02d}")
        flog(slow_dupes == 0, f"fold {cat}: slow return to top, duplicate header in {slow_dupes}/14 steps")
        flog(anchors(boxes()) == before, f"fold {cat}: slow return ends exactly at the start")
    open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")


DOCK_LABELS = ("Home", "Search", "My List", "Profile", "Library", "Switch to Watch", "Previous book", "Next book", "Compass, Library")


def dock_boxes():
    """Bounds of the Fold dock tap targets (accessibility tree), keyed by label."""
    w, h = size()
    out = {}
    for t, d, x1, y1, x2, y2 in boxes():
        # the tap cell carries the label as its description; a visible label text inside it is not the target
        if d in DOCK_LABELS and y1 > h * 0.75:
            out[d] = (x1, y1, x2, y2)
        if d.startswith("Thumbwheel"):
            out["Thumbwheel"] = (x1, y1, x2, y2)
    return out


def steady_targets(f, side, tag):
    """Owner decision (Dec 14 17:56 ET): only the drawn dock compacts; every tap target keeps its full-size bounds."""
    w, h = size()
    scroll(-3000); scroll(-3000); time.sleep(2)
    full = dock_boxes(); shot(f, f"g01_{tag}_dock_expanded")
    adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.45)} 500"); time.sleep(1.2)
    compact = dock_boxes(); shot(f, f"g02_{tag}_dock_compact")
    moved = [k for k in full if k in compact and full[k] != compact[k]]
    flog(bool(full) and not moved, f"{side}: dock tap targets steady expanded→compact ({len(full)} found{'; moved: ' + ', '.join(f'{k} {full[k]}→{compact[k]}' for k in moved) if moved else ''})")
    # final rows: the bottom of the page must scroll fully above the dock
    for _ in range(12):
        adb(f"shell input swipe {w//2} {int(h*0.8)} {w//2} {int(h*0.2)} 150"); time.sleep(0.4)
    time.sleep(2); shot(f, f"g03_{tag}_page_end")
    adb(f"shell input swipe {w//2} {int(h*0.3)} {w//2} {int(h*0.5)} 500"); time.sleep(1.5)
    shot(f, f"g04_{tag}_page_end_expanded")
    return full


def fold_read_checks(f):
    """Read side on the Fold sizes: Watch circle anchored, slim Category · count | Sort bar, wheel drag with three covers +
    title/index, release jumps + highlights and never opens a book."""
    w, h = size()
    seed_books()
    ensure_app(); scroll(-3000)
    if not tap_text("Library", exact=True):
        flog(False, "read: Library circle not found"); return
    time.sleep(6); past_read_setup(f); tap_text("GOT IT", exact=True)
    ensure_app()
    if not node_with("Switch to Watch"):
        back_to_home(); tap_text("Library", exact=True); time.sleep(4)
    # the storage folder is the one picked during setup: push the books into its local/ (wherever it is)
    roots = {"/sdcard/Documents/MugiRead"}
    for marker in ("autobackup", "downloads", "local", "localnovels"):
        for line in sh(f"adb shell find /sdcard -maxdepth 4 -type d -name {marker} 2>/dev/null", timeout=30).split():
            if line.startswith("/sdcard") and "/Android/" not in line:
                roots.add(line.rsplit("/", 1)[0])
    print("storage roots", sorted(roots), flush=True)
    seed_more_books()
    more = [f"Delta Shelf {i:02d}" for i in range(1, (19 if os.environ.get("MUGI_ONLY") == "libglass" else 10))]
    for root in roots:
        adb(f'shell mkdir -p "{root}/local"')
        for title in [b[0] for b in BOOKS] + more:
            adb(f'push "/tmp/local/{title}" "{root}/local/"')
    shot(f, "r00_library_first")
    for i, (title, _, _) in enumerate(BOOKS):
        try:
            ensure_app()
            if not node_with("Switch to Watch"):
                back_to_home(); tap_text("Library", exact=True); time.sleep(4)
            print("library texts", [t for t, d, *_ in boxes()][:30], flush=True)
            open_local_book(f, title, "My Library", 1, "abc"[i])
        except Exception as e:
            print("book", title, e, flush=True)
    # nine more books so the grid scrolls under the dock: long-press in the Local source adds to the library
    try:
        ensure_app()
        if not node_with("Switch to Watch"):
            back_to_home(); tap_text("Library", exact=True); time.sleep(4)
        if tap_text("Browse", exact=True) or tap_text("Add a book", exact=True):
            time.sleep(3)
            if tap_text("Local source", exact=True) or tap_text("Local source"):
                time.sleep(4)
                for title in more:
                    for _ in range(3):
                        hit = [(x, y) for t, d, x, y in nodes() if t == title and y < h * 0.8]
                        if hit:
                            break
                        scroll(500)
                    if not hit:
                        continue
                    adb(f"shell input swipe {hit[0][0]} {hit[0][1]} {hit[0][0]} {hit[0][1]} 1200"); time.sleep(1.5)
                    for label in ("My Library", "Add", "OK", "Ok"):
                        if tap_text(label, exact=True):
                            time.sleep(1); break
                shot(f, "r00b_more_books_added")
    except Exception as e:
        print("more books", e, flush=True)
    def on_library():
        tx = [t for t, d, *_ in boxes()]
        return node_with("Switch to Watch") is not None and "Updates" in tx and "Installed sources" not in tx
    for _ in range(5):
        if on_library():
            break
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
        ensure_app()
    print("on library", on_library(), [t for t, d, *_ in boxes() if t][:20], flush=True)
    shot(f, "r01_library_top")
    if os.environ.get("MUGI_ONLY") == "libglass":
        glass_shots(f)
        return
    if os.environ.get("MUGI_ONLY") == "bookglass":
        book_shots(f)
        return
    steady_targets(f, "read", "read")
    scroll(-3000); scroll(-3000); time.sleep(1.5)
    full = dock_boxes()
    wheel = full.get("Thumbwheel")
    if not wheel:
        flog(False, "read: thumbwheel grip not found (no books in the Library?)"); return
    x1, y1, x2, y2 = wheel
    cy = (y1 + y2) // 2
    def cat_label():
        # the Library category in view (slim bar "Category · n" or the tab row)
        return [t for t, d, *_ in boxes() if "·" in t and y1 > 0][:1]
    def in_reader():
        return node_with("Switch to Watch") is None and any(("Page" in t or "/" in t or t == "GOT IT") for t, d, *_ in boxes())
    def back_to_library():
        for _ in range(4):
            if node_with("Switch to Watch"):
                return True
            tap_text("GOT IT", exact=True)
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
        return node_with("Switch to Watch") is not None
    # 1) grip tap: stays in the Library
    adb(f"shell input tap {(x1 + x2) // 2} {cy}"); time.sleep(2)
    flog(node_with("Switch to Watch") is not None, "read: grip tap stays in the Library")
    # 2) drag two books, frames while moving (one cover + info card, focused cover lifted), hold 1.2 s (page), release
    #    → reader opens at the book's position; Back → same Library
    # a short recording of the first wheel drag + hold + release (owner: show the real cover highlight in motion)
    sh("adb shell rm -f /sdcard/wheel.mp4", timeout=10)
    sh("adb shell screenrecord --time-limit 14 --bit-rate 4000000 /sdcard/wheel.mp4 >/dev/null 2>&1 &", timeout=5)
    time.sleep(1.5)
    recording = True
    for tag, books_to_move in (("unread", 4), ("started", 0)):
        wb = dock_boxes().get("Thumbwheel") or wheel
        x1, y1, x2, y2 = wb; cy = (y1 + y2) // 2
        sx = x1 + 10
        # motionevent: down, a few moves (ticks of ~22 dp), stay still, then up
        dp = h / 2316 * 2.625 if h else 2.6
        adb(f"shell input motionevent DOWN {sx} {cy}")
        x = sx
        for k in range(max(books_to_move, 0) * 2 + 2):
            x += int(12 * dp); adb(f"shell input motionevent MOVE {x} {cy}"); time.sleep(0.05)
        # no UI dump while the finger is down (a uiautomator dump mid-gesture broke the r728 runs): screenshots only
        time.sleep(0.3)
        sh(f"adb exec-out screencap -p > {f}/r10_{tag}_browse.png")
        time.sleep(1.4)
        sh(f"adb exec-out screencap -p > {f}/r11_{tag}_hold_page.png")
        adb(f"shell input motionevent UP {x} {cy}"); time.sleep(6)
        focus = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'")
        print(f"after release ({tag}):", focus.strip()[:200], flush=True)
        shot(f, f"r12_{tag}_released")
        card = held = True  # judged from the r10 / r11 frames
        opened = "ReaderActivity" in focus or "reader" in focus.lower() or "ImmersiveModeConfirmation" in focus
        flog(opened, f"read ({tag}): release opens the reader ({focus.strip()[-80:]})")
        if recording:
            time.sleep(4); sh(f"adb pull /sdcard/wheel.mp4 {f}/r14_wheel_recording.mp4", timeout=40); recording = False
        ok = back_to_library(); time.sleep(2)
        shot(f, f"r13_{tag}_back")
        flog(ok, f"read ({tag}): Back returns to the Library")
    # 3) slow, fast and diagonal vertical scrolls keep the category; one deliberate sideways swipe changes it
    before = [t for t, d, *_ in boxes() if t.endswith(tuple("0123456789")) and "·" in t]
    tabs0 = [t for t, d, *_ in boxes()]
    adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2 + int(w*0.18)} {int(h*0.35)} 700"); time.sleep(1.5)   # diagonal slow
    adb(f"shell input swipe {w//2} {int(h*0.35)} {w//2 - int(w*0.2)} {int(h*0.7)} 180"); time.sleep(1.5)   # diagonal fast back
    shot(f, "r20_after_diagonal_scrolls")
    after = [t for t, d, *_ in boxes() if t.endswith(tuple("0123456789")) and "·" in t]
    flog(before == after, f"read: diagonal vertical scrolls stay in the category ({before[:1]} → {after[:1]})")
    adb(f"shell input swipe {int(w*0.85)} {int(h*0.5)} {int(w*0.15)} {int(h*0.52)} 250"); time.sleep(2)
    shot(f, "r21_after_sideways_swipe")
    switched = [t for t, d, *_ in boxes() if t.endswith(tuple("0123456789")) and "·" in t]
    print("category labels", before, after, switched, flush=True)
    try:
        novel_wheel(f)
    except Exception as e:
        flog(False, f"read (novel): stopped: {e}")
    try:
        wheel_release_and_travel(f)
    except Exception as e:
        flog(False, f"read (release/travel): stopped: {e}")


def wheel_release_and_travel(f):
    """r736 handoff: an early release keeps the preview (Open chapter) and never opens the reader; Open chapter opens it;
    holding near the end of the track travels to the real last book."""
    w, h = size()
    for _ in range(4):
        if node_with("Switch to Watch"):
            break
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2); ensure_app()
    wb = dock_boxes().get("Thumbwheel")
    if not wb:
        flog(False, "read (release): wheel found"); return
    x1, y1, x2, y2 = wb; cy = (y1 + y2) // 2
    dp = h / 2316 * 2.625 if h else 2.6
    sx = (x1 + x2) // 2
    # early release: a quick drag (two books) and let go at once
    adb(f"shell input motionevent DOWN {sx} {cy}")
    x = sx
    for k in range(4):
        x += int(12 * dp); adb(f"shell input motionevent MOVE {x} {cy}"); time.sleep(0.04)
    adb(f"shell input motionevent UP {x} {cy}"); time.sleep(3)
    focus = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'")
    shot(f, "e01_early_release_preview")
    tx = [t for t, d, *_ in boxes()]
    stayed = "ReaderActivity" not in focus
    flog(stayed and any("Open chapter" in t for t in tx), f"read (early release): preview stays with Open chapter, reader not opened ({focus.strip()[-60:]})")
    if tap_text("Open chapter", exact=True):
        time.sleep(6)
        focus = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'")
        shot(f, "e02_open_chapter_reader")
        flog("ReaderActivity" in focus or "ImmersiveModeConfirmation" in focus, "read (early release): Open chapter opens the reader")
        for _ in range(4):
            if node_with("Switch to Watch"):
                break
            tap_text("GOT IT", exact=True); adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
        time.sleep(0.8); shot(f, "e03_back_same_book")
    # travel: hold near the right end of the track for a while, the marker reaches the last book
    wb = dock_boxes().get("Thumbwheel") or wb
    x1, y1, x2, y2 = wb; cy = (y1 + y2) // 2
    adb(f"shell input motionevent DOWN {x1 + int((x2 - x1) * 0.5)} {cy}")
    x = x1 + int((x2 - x1) * 0.5)
    for k in range(6):
        x += int((x2 - x1) * 0.07); adb(f"shell input motionevent MOVE {min(x, x2 - 4)} {cy}"); time.sleep(0.04)
    time.sleep(5)
    sh(f"adb exec-out screencap -p > {f}/e04_travel_end.png")
    adb(f"shell input motionevent MOVE {min(x, x2 - 4) - int(30 * dp)} {cy}"); time.sleep(0.2)
    adb(f"shell input motionevent UP {min(x, x2 - 4) - int(30 * dp)} {cy}"); time.sleep(2)
    shot(f, "e05_travel_released")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    ensure_app()


def book_shots(f):
    """Book page review (owner, r743): Continue glass over the page while scrolling Chapters, and the end of the list
    with the last chapter row and its download button fully above Continue; Bookmark and More open."""
    w, h = size()
    scroll(-3000); time.sleep(1.5)
    if not tap_text("Alpha Voyage", exact=True):
        for _ in range(3):
            scroll(600); time.sleep(1)
            if tap_text("Alpha Voyage", exact=True):
                break
    time.sleep(5); shot(f, "b01_book_page")
    tap_text("Chapters", exact=True); time.sleep(2)
    scroll(900); time.sleep(0.6); sh(f"adb exec-out screencap -p > {f}/b02_chapters_scrolling.png")
    for _ in range(10):
        scroll(1500); time.sleep(0.4)
    time.sleep(2); shot(f, "b03_chapters_end")
    tx = [t for t, d, *_ in boxes()]
    print("end of chapters", [t for t in tx if t.startswith("Chapter")][-4:], flush=True)
    # Bookmark and More on the Continue tray
    low = [(t, d, x, y) for t, d, x, y in nodes() if y > h * 0.85]
    print("tray nodes", [(t or d) for t, d, _, _ in low], flush=True)
    for want, tag in (("ookmark", "b04_bookmark_opened"), ("ore", "b05_more_opened")):
        hit = [(x, y) for t, d, x, y in low if want in (d or "") or want in (t or "")]
        if hit:
            adb(f"shell input tap {hit[0][0]} {hit[0][1]}"); time.sleep(2); shot(f, tag)
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        else:
            flog(False, f"book: tray control *{want}* found")


def glass_shots(f):
    """Library look review (owner, r739): screenshots only — top, scrolled, wheel browsing, arrows, held preview,
    early release, back. No assertions beyond finding the wheel."""
    w, h = size()
    dp = h / 2316 * 2.625 if h else 2.6
    scroll(-3000); time.sleep(1.5); shot(f, "g01_library_top")
    scroll(700); time.sleep(1.5); shot(f, "g02_library_scrolled")
    wb = dock_boxes().get("Thumbwheel")
    if not wb:
        flog(False, "glass: wheel found"); return
    x1, y1, x2, y2 = wb; cy = (y1 + y2) // 2; sx = (x1 + x2) // 2
    # browsing: drag a few books and keep moving (card + pearl cover), screenshots mid-gesture
    adb(f"shell input motionevent DOWN {sx} {cy}")
    x = sx
    for k in range(6):
        x += int(11 * dp); adb(f"shell input motionevent MOVE {x} {cy}"); time.sleep(0.05)
    time.sleep(0.25); sh(f"adb exec-out screencap -p > {f}/g03_wheel_browsing.png")
    for k in range(5):
        x += int(11 * dp); adb(f"shell input motionevent MOVE {x} {cy}"); time.sleep(0.05)
    time.sleep(0.25); sh(f"adb exec-out screencap -p > {f}/g04_wheel_browsing_lower_row.png")
    # still: the page preview, then release before it is ready? (held long enough -> Release to read)
    time.sleep(2.2); sh(f"adb exec-out screencap -p > {f}/g05_held_preview.png")
    # move again and let go immediately: early release keeps the preview with Open chapter
    x += int(14 * dp); adb(f"shell input motionevent MOVE {x} {cy}"); time.sleep(0.05)
    adb(f"shell input motionevent UP {x} {cy}"); time.sleep(2.5)
    shot(f, "g06_early_release_preview")
    tx = [t for t, d, *_ in boxes()]
    flog(any("Open chapter" in t for t in tx), "glass: early release keeps the preview with Open chapter")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    # arrows: three steps, the card shows and the cover stays between header and card
    nb = node_with("Next book")
    for _ in range(3):
        if nb:
            adb(f"shell input tap {nb[0]} {nb[1]}"); time.sleep(0.6)
    time.sleep(0.4); sh(f"adb exec-out screencap -p > {f}/g07_arrows.png")
    for _ in range(3):
        if nb:
            adb(f"shell input tap {nb[0]} {nb[1]}"); time.sleep(0.6)
    time.sleep(0.4); sh(f"adb exec-out screencap -p > {f}/g08_arrows_more.png")
    time.sleep(3.5); shot(f, "g09_after_arrows")
    try:
        locked_shot(f)
    except Exception as e:
        flog(False, f"glass: locked shot stopped: {e}")


def locked_shot(f):
    """Turns on Lock Read (turning it on needs no verification), restarts the app into the Library and saves the locked
    screen. Best effort: logs what it sees when a step isn't found."""
    def seen(tag):
        print(tag, [t or d for t, d, *_ in nodes()][:40], flush=True)
    ensure_app()
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1); ensure_app()
    scroll(-3000); scroll(-3000); time.sleep(1.5)
    # Library header: ⋮ (Library menu) → More & settings → Privacy & Security → Read privacy → Lock Read
    m = node_with("Library menu")
    if m:
        adb(f"shell input tap {m[0]} {m[1]}"); time.sleep(1.5)
    if not (tap_text("More & settings", exact=True) or tap_text("More & settings")):
        tap_text("More options", exact=True); time.sleep(1); tap_text("More & settings")
    time.sleep(2.5); seen("locked: menu")
    if not (tap_text("Privacy & Security", exact=True) or tap_scrolling("Privacy & Security")):
        flog(False, "glass: Privacy & Security found"); shot(f, "g10x_no_privacy"); return
    time.sleep(2)
    if not tap_text("Read privacy", exact=True):
        flog(False, "glass: Read privacy found"); shot(f, "g10x_no_read_privacy"); return
    time.sleep(2.5)
    if not (tap_text("Lock Read", exact=True) or tap_scrolling("Lock Read")):
        seen("locked: privacy"); flog(False, "glass: Lock Read switch found"); shot(f, "g10x_no_lock_switch"); return
    time.sleep(1.5); shot(f, "g10_lock_switch_on")
    pkg = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'")
    print("focus before restart", pkg.strip()[-120:], flush=True)
    adb(f"shell am force-stop {PKG}"); time.sleep(2)
    adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1"); time.sleep(9)
    tap_text("Library", exact=True); time.sleep(4)
    shot(f, "g11_locked_library")
    tx = [t for t, d, *_ in boxes()]
    flog(any("Unlock Library" in t for t in tx), "glass: locked Library shows Unlock Library")


def novel_wheel(f):
    """r734 handoff: the novel wheel — add the test novel, open its shelf, drag + hold (the saved text shows), release
    opens the reader, Back returns to the Library."""
    w, h = size()
    seed_novel()
    ensure_app()
    if not node_with("Switch to Watch"):
        back_to_home(); tap_text("Library", exact=True); time.sleep(4)
    scroll(-3000); time.sleep(1)
    already = NOVEL in [t for t, d, *_ in boxes()] or bool(scroll_to(NOVEL, 3))
    scroll(-3000); time.sleep(1)
    if not already:
        if not (tap_text("Browse", exact=True) or tap_text("Add a book", exact=True)):
            flog(False, "read (novel): Browse not found"); shot(f, "n00_no_browse"); return
        time.sleep(3); tap_text("Novels", exact=True); time.sleep(3)
        if not (tap_text("Local novels", exact=True) or tap_scrolling("Local novels")):
            flog(False, "read (novel): Local novels source found"); shot(f, "n00_no_local_novels"); return
        time.sleep(5)
        if not tap_text(NOVEL):
            flog(False, "read (novel): test novel listed"); shot(f, "n00_no_novel"); return
        time.sleep(5)
        added = tap_text("Add to library", exact=True) or tap_text("Add to Library", exact=True)
        if not added:
            for t, d, x, y in nodes():
                if d == "Collections":
                    adb(f"shell input tap {x} {y}"); added = True; break
        time.sleep(3); tap_text("My Library", exact=True); time.sleep(2); tap_text("Close cover", exact=True); time.sleep(1.5)
    for _ in range(5):
        if node_with("Switch to Watch") and "Updates" in [t for t, d, *_ in boxes()]:
            break
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2); ensure_app()
    shot(f, "n01_novel_shelf")
    wb = dock_boxes().get("Thumbwheel")
    if not wb:
        flog(False, "read (novel): wheel found"); return
    # the test novel sorts first on the seeded shelf: ‹ to the first book, then the wheel nudged left (clamps there)
    prev = node_with("Previous book")
    for _ in range(12):
        if prev:
            adb(f"shell input tap {prev[0]} {prev[1]}"); time.sleep(0.25)
    time.sleep(2)
    x1, y1, x2, y2 = wb; cy = (y1 + y2) // 2
    sx = (x1 + x2) // 2
    dp = h / 2316 * 2.625 if h else 2.6
    adb(f"shell input motionevent DOWN {sx} {cy}")
    x = sx
    for k in range(4):
        x -= int(10 * dp); adb(f"shell input motionevent MOVE {x} {cy}"); time.sleep(0.05)
    time.sleep(0.3); sh(f"adb exec-out screencap -p > {f}/n02_novel_card.png")
    time.sleep(2.5); sh(f"adb exec-out screencap -p > {f}/n03_novel_hold_text.png")
    adb(f"shell input motionevent UP {x} {cy}"); time.sleep(1.0)
    sh(f"adb exec-out screencap -p > {f}/n04_novel_release_preview.png")
    time.sleep(6)
    focus = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'")
    shot(f, "n05_novel_reader")
    flog("ReaderActivity" in focus or "reader" in focus.lower() or "ImmersiveModeConfirmation" in focus, f"read (novel): release opens the reader ({focus.strip()[-80:]})")
    for _ in range(4):
        if node_with("Switch to Watch"):
            break
        tap_text("GOT IT", exact=True); adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
    time.sleep(0.8); shot(f, "n06_novel_back_highlight")
    flog(node_with("Switch to Watch") is not None, "read (novel): Back returns to the Library")


def fold_all(f):
    try:
        fold_checks(f)
    except Exception as e:
        flog(False, f"fold checks stopped: {e}")
    def watch_dock(f):
        ensure_app(); scroll(-3000); scroll(-3000)
        if not any(t == "Movies" for t, d, *_ in boxes()):
            back_to_home(); scroll(-3000)
        tap_text("Movies", exact=True); time.sleep(6)
        steady_targets(f, "watch", "watch")
    for name, fn in [("watch dock", watch_dock),
                     ("read", fold_read_checks), ("pages", fold_pages)]:
        try:
            fn(f)
        except Exception as e:
            flog(False, f"{name} stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")


def visual_states(f):
    """Short visual capture (no assertions): the Modern Glass states to compare with the references."""
    scroll(-3000); time.sleep(1); shot(f, "v01_cinema_top")
    scroll(500); time.sleep(0.3); shot(f, "v02_cinema_scrolling")
    scroll(900); time.sleep(1); shot(f, "v03_cinema_compact")
    scroll(-4000); time.sleep(1.5); shot(f, "v04_cinema_back_top")
    tap_text("Library", exact=True); time.sleep(6)
    past_read_setup(f)
    tap_text("GOT IT", exact=True)
    seed_books()
    seed_more_books()
    if not os.path.exists("/tmp/mugi_books_added"):
        open_local_book(f, "Alpha Voyage", "My Library", 2, "a")
        open_local_book(f, "Gamma Tide", None, 1, "c")
        for i in range(1, 10):
            open_local_book(f, f"Delta Shelf {i:02d}", "My Library", 0, f"d{i}")
        open("/tmp/mugi_books_added", "w").write("1")
        # two folders, so the category horizon, filters and counts show
        add_category(f, "Webtoon")
        add_category(f, "Manga")
    adb("shell cmd statusbar collapse")
    tap_text("Library", exact=True); time.sleep(4)
    scroll(-3000); time.sleep(1); adb("shell cmd statusbar collapse"); time.sleep(0.5); shot(f, "v10_library_top")
    bm = node_with("Collections")
    if bm:
        adb(f"shell input tap {bm[0]} {bm[1]}"); time.sleep(0.18); shot(f, "v11_cover_opening")
        time.sleep(1.2); shot(f, "v12_cover_open")
        tap_text("Close cover", exact=True); time.sleep(1.2)
    if bm is None:
        shot(f, "v12x_no_bookmark")
    scroll(250); time.sleep(0.3); shot(f, "v13_library_scrolling")
    scroll(700); time.sleep(1); shot(f, "v14_library_compact")
    w, h = size()
    top = [(x, y) for tt, d, x, y in nodes() if "books" in tt and y < h * 0.12]
    if top:
        adb(f"shell input tap {max(top[0][0] - 60, 40)} {top[0][1]}"); time.sleep(1.2); shot(f, "v15_category_popover")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1)
    scroll(-4000); time.sleep(1.5); shot(f, "v16_library_back_top")

    visual_screens(f)


def visual_screens(f):
    """Short capture of the redesigned Modern screens (owner's r615 review): Library Updates, Browse,
    Sources, Library settings, Reading Atlas tabs and match review; then Cinema My List, Search,
    Settings, Cinema Atlas tabs and the profile pages. Each step on its own; no assertions."""
    def step(name, fn):
        try:
            fn()
        except Exception as e:
            shot(f, f"verr_{name}")
            print(f"visual step {name} stopped: {e}")

    def back(n=1):
        for _ in range(n):
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)

    def lib_updates():
        tap_text("Updates", exact=True); time.sleep(3); shot(f, "v20_updates")
        tap_text("Calendar", exact=True) and (time.sleep(2), shot(f, "v20b_calendar"))
        tap_text("New chapters", exact=True); time.sleep(1)

    def lib_browse():
        tap_text("Browse", exact=True); time.sleep(3); shot(f, "v21_browse_discover")
        scroll(600); time.sleep(0.6); shot(f, "v21b_browse_sources_list"); scroll(-3000)
        tap_text("Sources", exact=True); time.sleep(3); shot(f, "v22_browse_sources_tab")
        tap_text("Discover", exact=True); time.sleep(1.5)

    def lib_settings():
        tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(3)
        scroll(-3000); shot(f, "v23_library_settings")
        scroll(900); time.sleep(0.6); shot(f, "v23b_library_settings_more")
        scroll(-3000)

    def reading_atlas():
        tap_scrolling("Reading Atlas"); time.sleep(6); shot(f, "v24_reading_atlas_discovery")
        tap_text("Story Paths", exact=True); time.sleep(1.5); shot(f, "v24b_reading_atlas_paths")
        tap_text("Following", exact=True); time.sleep(1.5); shot(f, "v24c_reading_atlas_following")
        tap_text("Discovery", exact=True); time.sleep(1)
        if tap_text("Fix a match (optional) ›", exact=True) or tap_text("Fix a match"):
            time.sleep(4); shot(f, "v25_match_review")
            back()
        back()

    def cinema():
        tap_text("Library", exact=True); time.sleep(2)
        swipe_bar("right"); time.sleep(4)
        tap_text("Home", exact=True); time.sleep(2); scroll(-3000); shot(f, "v30_cinema_island")

    def my_list():
        tap_text("My List", exact=True); time.sleep(3); shot(f, "v31_my_list")

    def search():
        tap_text("Search", exact=True); time.sleep(3); shot(f, "v32_search")
        scroll(700); time.sleep(0.6); shot(f, "v32b_search_genres"); scroll(-3000)

    def cinema_settings():
        tap_text("Profile", exact=True) or tap_text("Settings", exact=True); time.sleep(3)
        scroll(-3000); shot(f, "v33_cinema_settings")
        scroll(900); time.sleep(0.6); shot(f, "v33b_cinema_settings_more"); scroll(-3000)

    def cinema_atlas():
        tap_text("Home", exact=True); time.sleep(2)
        for t, d, x, y in nodes():
            if "compass" in d.lower():
                adb(f"shell input tap {x} {y}"); break
        time.sleep(6); shot(f, "v34_cinema_atlas")
        # Atlas kit screens (only where the expansion offers them for the first franchise shown)
        for label, tag in (("Universe", "v38_universe"), ("Story Memory", "v39_story_memory"), ("Story Bridge", "v40_story_bridge"), ("Planner", "v41_planner")):
            if tap_scrolling(label):
                time.sleep(5); shot(f, tag)
                scroll(900); time.sleep(0.8); shot(f, tag + "b")
                back(); time.sleep(1.5); scroll(-3000)
        tap_text("Story Paths", exact=True); time.sleep(3); shot(f, "v34b_cinema_atlas_paths")
        tap_text("Following", exact=True); time.sleep(2); shot(f, "v34c_cinema_atlas_following")
        back()

    def profiles():
        tap_text("Profile", exact=True) or tap_text("Settings", exact=True); time.sleep(3)
        scroll(-3000)
        if tap_text("Switch") or tap_text("Switch profile"):
            time.sleep(3); shot(f, "v35_profiles_choose")
            if tap_text("Manage profiles"):
                time.sleep(3); shot(f, "v36_profiles_manage")
                ns = [(x, y) for t, d, x, y in nodes() if t and t not in ("Manage profiles", "Add profile") and y > size()[1] * 0.12]
                if tap_text("Add profile", exact=True):
                    time.sleep(2); shot(f, "v37_profile_add"); back()
                if ns:
                    adb(f"shell input tap {ns[0][0]} {ns[0][1]}"); time.sleep(2); shot(f, "v38_profile_edit"); back()
                back()
            back()

    for name, fn in [("updates", lib_updates), ("browse", lib_browse), ("library_settings", lib_settings),
                     ("reading_atlas", reading_atlas), ("cinema", cinema), ("my_list", my_list), ("search", search),
                     ("cinema_settings", cinema_settings), ("cinema_atlas", cinema_atlas), ("profiles", profiles)]:
        step(name, fn)


def atlasx_checks(f):
    """Atlas expansion (feature/atlas-expansion): every new screen opened from its intended place and
    photographed; texts read back. Each step runs on its own (one failing step doesn't stop the rest).
    The emulator has no watch history, so Rediscovery / planner / radar show their honest empty states."""
    w, h = size()

    def texts():
        return [t for t, d, _, _ in nodes()]

    def back():
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)

    def scroll_to(label, tries=8):
        for _ in range(tries):
            if any(label in t for t in texts()):
                return True
            scroll(700)
        return any(label in t for t in texts())

    def home():
        back_to_home(); scroll(-3000); scroll(-3000); time.sleep(1.5)

    def step(name, fn):
        try:
            fn()
        except Exception as e:
            flog(False, f"{name} stopped: {e}")
            shot(f, f"xerr_{name}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")

    def details_tools():
        home()
        tap_text("Search", exact=True); time.sleep(3)
        tap_text("Anime", exact=True); time.sleep(3)
        type_into_first_field("Frieren"); adb("shell input keyevent KEYCODE_ENTER"); time.sleep(8)
        shot(f, "x06a_search")
        opened = False
        # tap the first result's poster (above its title), not the search field
        for t, d, x, y in nodes():
            if "Frieren" in t and y > h * 0.4:
                adb(f"shell input tap {x} {max(int(h * 0.3), y - int(h * 0.09))}"); opened = True; break
        time.sleep(8)
        ok = scroll_to("Story tools")
        # bring the chips to mid-screen (at the bottom they sit under the system navigation buttons)
        scroll(int(h * 0.35)); time.sleep(1)
        shot(f, "x06_details_story_tools")
        flog(opened and ok, "Details page has Story tools (Universe · Story Memory · Story Bridge · Plan)")
        for chip, name, extra in [("Universe", "x07_universe", "x07b_universe_list"), ("Franchise", "x07c_franchise", None), ("Story Bridge", "x08_bridge", None), ("Story Memory", "x09_memory", None), ("Plan", "x10_planner", None)]:
            if tap_text(chip, exact=True):
                time.sleep(9); shot(f, name)
                page_title = {"Universe": "Universe Explorer", "Franchise": "Complete Franchise", "Story Bridge": "Story Bridge", "Story Memory": "Story Memory", "Plan": "Catch-Up"}[chip]
                flog(any(page_title in t for t in texts()) and not any("Story tools" == t for t in texts()), f"{chip} opens from details")
                if extra and tap_text("List", exact=True):
                    time.sleep(2); shot(f, extra)
                if chip == "Franchise":
                    # every ordering of the redesigned Complete Franchise
                    for view, tag in [("Release order", "x07d_franchise_release"), ("Watch guide", "x07e_franchise_guide"), ("Generations", "x07f_franchise_generations"), ("Related", "x07g_franchise_related")]:
                        if tap_text(view, exact=True):
                            time.sleep(2); shot(f, tag)
                    flog(any("Story order" in t or "Release order" in t for t in texts()), "Complete Franchise shows its orderings")
                if chip == "Story Bridge" and tap_text("Sources checked", exact=True):
                    time.sleep(1); scroll(600); shot(f, "x08b_bridge_sources")
                back()
                scroll_to("Story tools", 3); scroll(int(h * 0.35)); time.sleep(1)
        back(); back()

    def captains_log():
        home()
        if tap_text("Log", exact=True):
            ok = scroll_to("Media DNA")
            scroll(500); shot(f, "x01_media_dna")
            flog(ok, "Captain's Log has Media DNA")
            back()

    def alerts():
        home()
        if tap_text("Alerts", exact=True):
            shot(f, "x02_alerts_menu")
            flog("Release Radar" in texts(), "Alerts menu lists Release Radar")
            if tap_text("Release Radar", exact=True):
                time.sleep(5); shot(f, "x03_radar_from_alerts")
                flog(any("Release Radar" in t for t in texts()), "Release Radar opens from Alerts")
            back()

    def calendar():
        home()
        if tap_text("Calendar", exact=True):
            time.sleep(4); shot(f, "x04_calendar")
            if tap_text("Release Radar", exact=True):
                time.sleep(5); shot(f, "x05_radar_from_calendar")
                flog(any("Release Radar" in t for t in texts()), "Release Radar opens from Calendar")
                back()
            back()

    def atlas():
        home()
        for t, d, x, y in nodes():
            if "compass" in d.lower():
                adb(f"shell input tap {x} {y}"); time.sleep(6)
                shot(f, "x11_atlas")
                flog("Atlas" in texts(), "Compass opens Atlas")
                back()
                break

    def settings():
        home()
        tap_settings_tab(); time.sleep(2)
        # the switches live in Appearance & Layout (a group that opens on tap)
        if scroll_to("Appearance & Layout", 6):
            tap_text("Appearance & Layout", exact=True); time.sleep(2)
        elif tap_text("Look", exact=True):  # wide layouts: Settings categories (You · Look · Media …)
            time.sleep(2)
        ok = scroll_to("Rediscover shelf on Home", 12)
        shot(f, "x12_settings_switches")
        seen = texts()
        for _ in range(2):  # the last switch can sit below the fold on small screens
            scroll(500); time.sleep(1); seen += texts()
        flog(ok and any("Media DNA in Captain" in t for t in seen) and any("On-device AI recaps" in t for t in seen),
             "Settings has Rediscover shelf, Media DNA and On-device AI switches")
        tap_text("Home", exact=True); time.sleep(2)

    def library():
        go_mode("Read"); time.sleep(8)
        past_read_setup(f)
        tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2.5)
        scroll(-3000)
        if tap_scrolling("Reading Atlas"):
            time.sleep(6); shot(f, "x13_reading_atlas")
            # all four Reading Atlas tabs
            for tab, tag in [("Story Paths", "x13b_story_paths"), ("Expedition", "x13c_expedition"), ("Companion", "x13d_companion"), ("Discovery", "x13a_discovery")]:
                if tap_text(tab, exact=True):
                    time.sleep(5); shot(f, tag)
                    flog(True, f"Reading Atlas tab {tab} opened")
            if tap_text("Radar", exact=True):
                time.sleep(3); shot(f, "x14_reading_radar")
                flog(any("Announced and releasing" in t or "Nothing announced" in t or "linked through Tracking" in t for t in texts()), "Reading Atlas has a Radar tab")
            back()
        tap_text("Library", exact=True); time.sleep(2)
        shot(f, "x15_library_heading")
        go_mode("Watch"); time.sleep(5)

    def voyage():
        home(); tap_settings_tab(); time.sleep(2)
        if tap_text("Appearance & Layout") and tap_text("Voyage", exact=True):
            time.sleep(3); back(); back_to_home(); tap_text("Home", exact=True); time.sleep(6)
            if tap_text("Log", exact=True):
                ok = scroll_to("Media DNA"); scroll(500); shot(f, "x16_voyage_media_dna")
                flog(ok, "Voyage: Captain's Log has Media DNA")
                back()
            home()
            if tap_text("Alerts", exact=True):
                shot(f, "x17_voyage_alerts")
                flog("Release Radar" in texts(), "Voyage: Alerts menu lists Release Radar")
                back()
            tap_settings_tab(); time.sleep(2)
            if tap_text("Appearance & Layout") and tap_text("Modern", exact=True):
                time.sleep(3); back()

    def navigation():
        """Scrolling at the top, rotation, Back and the compass together (owner: verify them together)."""
        go_mode("Watch"); time.sleep(5); home()
        in_cinema = any(t in ("Movies", "TV Shows", "Anime") for t in texts())
        flog(in_cinema, "scroll test runs on the Cinema home (not the Library)")
        # 1. a fast fling that reaches the top: the hero should settle at once (no big stretch)
        scroll(2500); time.sleep(1)
        adb(f"shell input swipe {w // 2} {int(h * 0.3)} {w // 2} {int(h * 0.9)} 60"); time.sleep(0.25)
        shot(f, "x20_fling_top_250ms")
        time.sleep(0.8); shot(f, "x21_fling_top_1s")
        # 2. details → Universe → Back returns to the same details page (Story tools still there)
        ensure_app()
        details_ok = False
        tap_text("Search", exact=True); time.sleep(3)
        type_into_first_field("Frieren"); adb("shell input keyevent KEYCODE_ENTER"); time.sleep(8)
        for t, d, x, y in nodes():
            if "Frieren" in t and y > h * 0.4:
                adb(f"shell input tap {x} {max(int(h * 0.3), y - int(h * 0.09))}"); break
        time.sleep(8)
        if scroll_to("Story tools") and (scroll(int(h * 0.35)) or True) and tap_text("Universe", exact=True):
            time.sleep(8); back()
            details_ok = any("Story tools" in t for t in texts())
        flog(details_ok, "Back from Universe returns to the same details page")
        shot(f, "x22_back_from_universe")
        back(); back()
        # 3. rotation: Reading Atlas keeps its tab
        ensure_app(); go_mode("Read"); time.sleep(6)
        tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2.5)
        scroll(-3000)
        if tap_scrolling("Reading Atlas"):
            time.sleep(5)
            tap_text("Companion", exact=True); time.sleep(3)
            adb("shell settings put system accelerometer_rotation 0"); adb("shell settings put system user_rotation 1"); time.sleep(4)
            shot(f, "x23_rotated_companion")
            kept = any("Companion" in t for t in texts())
            adb("shell settings put system user_rotation 0"); time.sleep(4)
            flog(kept, "Reading Atlas keeps its tab through rotation")
            back()
        # 4. compass from the Library never switches mode by a tap (a hold opens Reading Atlas)
        ensure_app(); go_mode("Read"); time.sleep(5)
        tap_text("Library", exact=True); time.sleep(2)
        in_library = any("Library" in t for t in texts())
        for t, d, x, y in nodes():
            if "compass" in d.lower():
                adb(f"shell input tap {x} {y}"); break
        time.sleep(2.5)
        shot(f, "x24_compass_tap_library")
        after = texts()
        # a tap opens the Atlas of the mode you're in (Reading Atlas here), never Cinema
        flog(in_library and any("Reading Atlas" in t for t in after) and not any(t == "Unexplored" for t in after), "Compass tap in the Library opens Reading Atlas (not Cinema)")
        go_mode("Watch"); time.sleep(5)

    for name, fn in [("details", details_tools), ("log", captains_log), ("alerts", alerts), ("calendar", calendar),
                     ("atlas", atlas), ("settings", settings), ("library", library), ("navigation", navigation), ("voyage", voyage)]:
        step(name, fn)


# ---- reader navigation + chapter ending (MUGI_ONLY=reader) ----------------------------------------
READER_MODES = [("Right → left", "rtl"), ("Left → right", "ltr"), ("Vertical", "vpager"), ("Webtoon", "webtoon")]


def _texts():
    return [" ".join((t or d).split()) for t, d, _, _ in nodes() if (t or d)]


def _page_indicator():
    for t in _texts():
        m = re.match(r"^\s*(\d+)\s*/\s*(\d+)", t)
        if m:
            return int(m.group(1)), int(m.group(2))
    return None


def _tap_next(mode):
    """One page on with the reader's own tap zones (default layout): RTL left edge, LTR right edge, vertical bottom."""
    w, h = size()
    x, y = {"rtl": (int(w * 0.08), h // 2), "ltr": (int(w * 0.92), h // 2)}.get(mode, (w // 2, int(h * 0.9)))
    adb(f"shell input tap {x} {y}")
    time.sleep(2.2)


def _turn(mode, forward=True):
    """One page on, the reader's own swipe for the layout (RTL: finger moves right)."""
    w, h = size()
    y = int(h * 0.5)
    if mode == "rtl":
        a, b = (int(w * 0.2), int(w * 0.8)) if forward else (int(w * 0.8), int(w * 0.2))
        adb(f"shell input swipe {a} {y} {b} {y} 250")
    elif mode == "ltr":
        a, b = (int(w * 0.8), int(w * 0.2)) if forward else (int(w * 0.2), int(w * 0.8))
        adb(f"shell input swipe {a} {y} {b} {y} 250")
    else:
        a, b = (int(h * 0.8), int(h * 0.25)) if forward else (int(h * 0.25), int(h * 0.8))
        adb(f"shell input swipe {w // 2} {a} {w // 2} {b} 300")
    time.sleep(1.8)


def _set_mode(f, label, tag):
    """Reader menu → "How to read" sheet → [label] (the reader's own setting), then close the sheet."""
    w, h = size()
    adb(f"shell input tap {w // 2} {h // 2}"); time.sleep(2)  # centre = menu
    shot(f, f"r0_menu_{tag}")
    # the book may reopen where the previous mode's run stopped (chapter 3: "No next chapter" is then correct);
    # every mode must start in chapter 2, so step back with the reader's own Previous chapter button
    if any(t.strip() == "Chapter 3" for t in _texts()):
        for t, d, x, y in nodes():
            if d == "Previous chapter":
                adb(f"shell input tap {x} {y}"); time.sleep(4); break
        print(f"feature: INFO reader {tag}: reopened in chapter 3, went back to chapter 2", flush=True)
        if not any(t == "Reading mode" for t in _texts()):
            adb(f"shell input tap {w // 2} {h // 2}"); time.sleep(2)
    if not (tap_text("Reading mode", exact=True) or tap_text("Reading mode") or tap_text("How to read")):
        return False
    time.sleep(1.5)
    shot(f, f"r1_modes_{tag}")
    if not any("How to read" in t for t in _texts()):
        return False
    ok = tap_text(label)  # the card reads "Right → left / Manga style" etc.
    time.sleep(1.5)
    for _ in range(3):  # close the sheet (never tap inside it: its rows are switches)
        if not any("How to read" in t for t in _texts()):
            break
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    # the reader menu may still be open: a centre tap hides it (Back could leave the reader)
    if any(t in ("Reading mode", "Crop borders") for t in _texts()):
        adb(f"shell input tap {w // 2} {h // 2}"); time.sleep(1.5)
    shot(f, f"r1b_after_mode_{tag}")
    return ok


def reader_checks(f):
    """Reading directions, tap zones and continuous scroll still work, and the chapter ending shows in each."""
    # into the Library the way the other flows do (its first-run setup creates the storage folder). On the Fold inner
    # emulator the long upward scroll started on the Spotlight row and opened the "Show on home" sheet, which hid
    # the Library tab ("Local source not found" in run 105): close any sheet, then switch with the tab itself.
    for _ in range(2):
        if any(t in ("Show on home", "SHOW ON HOME", "Manage sources") for t in _texts()):
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    if not tap_text("Library", exact=True):
        go_mode("Read")
    time.sleep(6)
    past_read_setup(f)
    tap_text("GOT IT", exact=True)
    seed_books()
    shot(f, "r_library")
    title = "Gamma Tide"  # unsaved, no tags: the add-to-library row is offered from chapter 2
    for i, (label, tag) in enumerate(READER_MODES):
        for _ in range(3):
            if any(t in ("Browse", "Library", "Updates") for t in _texts()):
                break
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        if not tap_text("Browse", exact=True):
            tap_text("Home", exact=True); time.sleep(3)
            tap_text("Library", exact=True); time.sleep(4)
            tap_text("GOT IT", exact=True)
            tap_text("Browse", exact=True)
        time.sleep(3)
        if not (tap_text("Local source", exact=True) or tap_text("Local")):
            flog(False, f"reader {tag}: Local source not found"); shot(f, f"rx_no_local_{tag}"); continue
        time.sleep(4)
        if not tap_text(title):
            flog(False, f"reader {tag}: book not found"); shot(f, f"rx_no_book_{tag}"); continue
        time.sleep(4)
        scroll(700)
        if not (tap_text("Chapter 2", exact=True) or tap_text("Chapter 2")):
            flog(False, f"reader {tag}: chapter 2 not found"); shot(f, f"rx_no_ch2_{tag}"); continue
        time.sleep(6)
        tap_text("GOT IT", exact=True) or tap_text("Got it", exact=True)
        flog(_set_mode(f, label, tag), f"reader {tag}: reading mode set to {label} from the reader menu")
        shot(f, f"r2_start_{tag}")
        # pages turn with the layout's own swipe
        before = _page_indicator()
        _turn(tag)
        after = _page_indicator()
        if tag != "webtoon":
            # emulator-injected swipes don't turn ViewPager pages (same on the pre-change baseline APK): info only
            print(f"feature: INFO reader {tag}: injected swipe {before} -> {after}", flush=True)
        # to the chapter end: tap zones for pages, swipes for the continuous strip
        seen = False
        for _ in range(8):
            if any(t.endswith("Complete") or t == "Complete" for t in _texts()):
                seen = True
                break
            _turn(tag) if tag == "webtoon" else _tap_next(tag)
        shot(f, f"r3_ending_{tag}")
        tx = _texts()
        flog(seen, f"reader {tag}: chapter ending shown")
        flog(any(t.startswith("Next · Chapter 3") for t in tx), f"reader {tag}: 'Next · Chapter 3' shown")
        cue = {"rtl": "Swipe right to continue", "ltr": "Swipe left to continue",
               "vpager": "Swipe up to continue", "webtoon": "Scroll down to continue"}[tag]
        flog(any(cue in t for t in tx), f"reader {tag}: cue '{cue}'")
        if i == 0:
            flog(any("Add to library" in t or "Choose folder" in t for t in tx) and any(t == "Not now" for t in tx),
                 f"reader {tag}: add-to-library row offered at the end of chapter 2 (unsaved book)")
            # a tap on a button must not also turn the page (tap zones see every touch)
            if tap_text("Not now", exact=True):
                time.sleep(2)
                tx2 = _texts()
                shot(f, f"r4_not_now_{tag}")
                flog(any(t == "Complete" for t in tx2) and any("any time from the book page" in t for t in tx2),
                     f"reader {tag}: 'Not now' keeps the page (no tap-zone page turn) and keeps the row height")
        # on to chapter 3 with the reader's own navigation
        _turn(tag) if tag == "webtoon" else _tap_next(tag)
        time.sleep(3)
        shot(f, f"r5_next_chapter_{tag}")
        w, h = size()
        adb(f"shell input tap {w // 2} {h // 2}"); time.sleep(2)
        reached = any("Chapter 3" in t for t in _texts())
        shot(f, f"r6_menu_ch3_{tag}")
        flog(reached, f"reader {tag}: continues to chapter 3")
        adb(f"shell input tap {w // 2} {h // 2}"); time.sleep(1.5)
        # tap zones still work on ordinary pages (the edge tap, default layout)
        if tag in ("rtl", "ltr"):
            p0 = _page_indicator()
            forward_x = int(w * 0.08) if tag == "rtl" else int(w * 0.92)
            back_x = int(w * 0.92) if tag == "rtl" else int(w * 0.08)
            # on a chapter's last page (wide screens show 2 pages at once, so a 3-page chapter can open at 3/3)
            # the forward edge correctly goes to the ending page, which has no number: test the backward edge there
            last = p0 is not None and p0[0] >= p0[1]
            adb(f"shell input tap {back_x if last else forward_x} {h // 2}"); time.sleep(2)
            p1 = _page_indicator()
            shot(f, f"r7_edge_tap_{tag}")
            flog(p0 != p1 and p1 is not None,
                 f"reader {tag}: edge tap zone moves the page ({p0} -> {p1}{', backward edge on the last page' if last else ''})")
        elif tag == "webtoon":
            sh(f"adb exec-out screencap -p > /tmp/r7a.png")
            adb(f"shell input tap {w // 2} {int(h * 0.92)}"); time.sleep(2)
            sh(f"adb exec-out screencap -p > /tmp/r7b.png")
            moved = open("/tmp/r7a.png", "rb").read() != open("/tmp/r7b.png", "rb").read()
            shot(f, f"r7_tap_zone_{tag}")
            flog(moved, f"reader {tag}: bottom tap zone scrolls the strip (screen changed)")
        leave_reader()
    open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")


# ---- beta 79: the new reading side (MUGI_ONLY=new79) ----------------------------------------------

def hold_desc(label, ms=900, low=False):
    """Long-press the node whose text or description is [label] (low = the one in the island)."""
    w, h = size()
    for t, d, x, y in nodes():
        if (d == label or t == label) and (not low or y > h * 0.75):
            adb(f"shell input swipe {x} {y} {x} {y} {ms}"); time.sleep(2)
            return True
    return False


def island(label):
    """Tap a button of the island (never the same word higher up on the page)."""
    w, h = size()
    for t, d, x, y in nodes():
        if ((t == label) or (d or "").split(",")[0] == label) and y > h * 0.75:
            adb(f"shell input tap {x} {y}"); time.sleep(4)
            return True
    flog(False, f"new79: island button {label} found")
    return False


def more_menu(f, name):
    ok = False
    for t, d, x, y in nodes():
        if (d or "").startswith("More") and y < size()[1] * 0.25:
            adb(f"shell input tap {x} {y}"); ok = True; break
    time.sleep(2); shot(f, name)
    flog(ok, f"new79: {name} opened")
    back()


def on_island():
    h = size()[1]
    return any((t == "Updates" or (d or "").startswith("Updates")) and y > h * 0.75 for t, d, _, y in nodes())


def to_reading():
    adb(f"shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity"); time.sleep(8)


def to_island():
    for _ in range(4):
        if on_island():
            return True
        if PKG not in adb("shell dumpsys window | grep mCurrentFocus"):
            to_reading()  # the app went to the background: bring it back instead of pressing Back again
        else:
            back()
    if not on_island():
        to_reading()
    return on_island()


def enter_saved():
    """The saved phone, just switched on: test files again (a check can need more of them). new81_checks opens the app."""
    print(adb("root"), flush=True); time.sleep(4); adb("wait-for-device")
    seed_books(); seed_more_books(); seed_novel()


class SavedPhoneFailed(Exception):
    pass


def new79_checks(f, enter_only=False):
    if enter_only and READY:
        return True  # run() already went in
    # the Library is a card behind Worlds
    # earlier steps can leave "Exit app?" or the profile page open
    for _ in range(6):
        tx = texts()
        if "Exit app" in tx:
            tap_text("No", exact=True)
        elif "Worlds" in tx:
            break
        elif "Who's watching?" in tx:
            # the button isn't in the layout dump: the profile's own card, then the button's place
            w, h = size()
            if not tap_text("Jose", exact=True):
                adb(f"shell input tap {w//2} {int(h*0.86)}")
            time.sleep(8)
            if "Who's watching?" in texts():
                adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(8)
        else:
            time.sleep(5)
    island("Worlds"); time.sleep(3); shot(f, "n00_worlds")
    def inside():
        h = size()[1]
        return any((t == "Updates" or (d or "").startswith("Updates")) and y > h * 0.75 for t, d, _, y in nodes()) or any(k in " ".join(texts()) for k in ("Get started", "Welcome", "Next", "Select a folder", "Set up reading")) or "storage" in " ".join(texts()).lower()
    # straight into the reading side: the emulator lets root start it
    print(adb("root"), flush=True); time.sleep(5); adb("wait-for-device")
    for k in range(3):
        print(sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"), flush=True)
        time.sleep(12); shot(f, f"n00b_enter_{k}")
        print("on screen:", [t or d for t, d, _, _ in nodes() if t or d][:30], flush=True)
        if inside():
            break
    if not inside():
        flog(False, "new79: got into the Library"); shot(f, "n00x_not_library"); return
    past_read_setup(f)
    for k in range(4):
        if to_island():
            break
        shot(f, f"n00c_setup_{k}"); print("on screen:", [t or d for t, d, _, _ in nodes() if t or d][:30], flush=True)
        past_read_setup(f)
    tap_text("GOT IT", exact=True)
    seed_books(); seed_more_books(); seed_novel()
    if not on_island():
        flog(False, "new79: past the first setup"); shot(f, "n00x_setup"); return
    if enter_only:
        return True
    time.sleep(3); shot(f, "n01_library_empty")
    more_menu(f, "n02_library_more")
    island("Home"); time.sleep(6); shot(f, "n03_home")
    more_menu(f, "n04_home_more")
    if tap_text("Local source"):
        time.sleep(8); shot(f, "n05_source_tab")
        if tap_text("Popular", exact=True):
            time.sleep(3); shot(f, "n06_source_popular")
    flog(tap_text("Alpha Voyage"), "new79: book opened from the source tab")
    time.sleep(4); shot(f, "n07_book")
    tap_text("Library", exact=True); time.sleep(5); shot(f, "n08_book_saved")
    scroll(700); time.sleep(1); shot(f, "n08b_book_chapters"); scroll(1500); shot(f, "n08c_book_pinned")
    scroll(-6000); hold_desc("Backup sources", 200); time.sleep(3); shot(f, "n08d_book_backups"); back()
    if tap_text("Start Ch. 1"):
        time.sleep(7); tap_text("GOT IT", exact=True); w, h = size()
        adb(f"shell input swipe {int(w*0.85)} {h//2} {int(w*0.2)} {h//2} 200"); time.sleep(2); leave_reader(); time.sleep(2); shot(f, "n08e_book_continue")
    back(); time.sleep(2)
    # save privately: hold the library button, stay on the page, read
    if tap_text("Beta Harbor"):
        time.sleep(4); hold_desc("Library"); shot(f, "n09_hold_menu")
        flog(tap_text("Save privately", exact=True), "new79: Save privately is in the hold menu")
        time.sleep(5); shot(f, "n10_saved_privately")
        tx = " ".join(t + " " + d for t, d, _, _ in nodes())
        flog("Local source" in tx and "Beta Harbor" in tx and "Vault" not in tx, "new79: stays on the book page after saving privately")
        if tap_text("Start Ch. 1"):
            time.sleep(7); shot(f, "n11_reading_private")
            tx = " ".join(t for t, _, _, _ in nodes())
            flog("Unlock" not in tx, "new79: the private book opens without unlocking")
            print("private reader:", tx[:300], flush=True)
            w, h = size(); adb(f"shell input swipe {int(w*0.2)} {h//2} {int(w*0.85)} {h//2} 200"); time.sleep(2)
            leave_reader(); time.sleep(2); shot(f, "n11b_after_reading")
    to_island()
    island("Library"); time.sleep(4); shot(f, "n12_library_after")
    tx = texts()
    flog(not any("Beta Harbor" in t for t in tx), "new79: the private book is not in the regular Library")
    flog(any("Alpha Voyage" in t for t in tx), "new79: the regular book is in the Library")
    # met again on the regular side it looks never saved
    island("Home"); time.sleep(4)
    if tap_text("Beta Harbor"):
        time.sleep(4); shot(f, "n13_private_book_looks_unsaved")
        tx = " ".join(t + " " + d for t, d, _, _ in nodes())
        flog("Saved privately" not in tx, "new79: a closed private book looks never saved")
    to_island()
    print(adb("shell locksettings set-pin 1234"), flush=True)
    island("Library"); hold_desc("Library", 1300, low=True); time.sleep(4); shot(f, "n14_hold_library_asks")
    adb("shell input text 1234"); adb("shell input keyevent 66"); time.sleep(4); shot(f, "n14_hold_library")
    tx = " ".join(texts())
    flog("Just for you" in tx and "Beta Harbor" in tx, "new79: holding Library shows the last private books")
    back(); to_island()
    island("Updates"); shot(f, "n15_updates"); more_menu(f, "n16_updates_more")
    if tap_text("History", exact=True):
        time.sleep(3); shot(f, "n17_history")
        flog(not any("Beta Harbor" in t for t in texts()), "new79: the private book is not in History")
    if tap_text("Calendar", exact=True):
        time.sleep(3); shot(f, "n18_calendar")
    island("Settings"); shot(f, "n19_settings"); scroll(900); shot(f, "n20_settings_more"); scroll(-3000); time.sleep(1)
    for row, name in (("Library & Reader", "n20b_settings_library"), ("Data & App", "n20c_settings_data")):
        if tap_text(row, exact=True):
            time.sleep(3); shot(f, name); back(); time.sleep(2)
        else:
            flog(False, f"new79: {row} is in Settings")
    island("Home"); time.sleep(3); island("Home"); time.sleep(3); shot(f, "n21_home_search_or_front")
    back(); to_island(); island("Home")
    if tap_text("Manga", exact=True):
        time.sleep(5); shot(f, "n22_home_novels")
    for row, name in (("Edit Home", "n23_edit_home"), ("Sources", "n24_sources"), ("Extensions", "n25_extensions"), ("Migrate", "n26_migrate")):
        # Home while on Home opens the search, so come from another page
        to_island(); island("Updates"); time.sleep(1); island("Home")
        time.sleep(3)
        for t, d, x, y in nodes():
            if d in ("More", "More options") and y < size()[1] * 0.25:
                adb(f"shell input tap {x} {y}"); time.sleep(2); break
        if tap_text(row, exact=True):
            time.sleep(4); shot(f, name); back()
        else:
            flog(False, f"new79: {row} is in Home's menu")
    # a book with a backup source, and the closed Library: both set from outside, the app stopped
    print(adb("shell locksettings clear --old 1234"), flush=True)
    adb(f"shell am force-stop {PKG}")
    open("/tmp/seed79.sh", "w").write(r"""
D=/data/data/$1
ls $D/databases $D/shared_prefs
for m in $D/databases/*.db; do
  id=$(sqlite3 "$m" "select _id from mangas where title='Alpha Voyage' limit 1" 2>/dev/null)
  [ -n "$id" ] || continue
  echo "book $id in $m"
  sqlite3 "$m" "update mangas set favorite=1, date_added=1700000000000 where title like 'Delta Shelf%'; insert into categories(_id,name,sort,flags,content_type) values(101,'Webtoon',1,0,0),(102,'Manga',2,0,0),(103,'Novels',3,0,0),(104,'Finished',4,0,0); insert into mangas_categories(manga_id,category_id) select _id,101 from mangas where favorite=1;"
  for a in $D/databases/*; do
    sqlite3 "$a" "insert or replace into alt(manga_id,source_id,url,title,added_at,checked_at) values($id,1,'Ember Road','Alpha Voyage',1,9999999999999)" 2>/dev/null && echo "backup in $a"
  done
done
for x in $D/shared_prefs/mugi_vault*.xml; do
  sed -i -e '/"KEY"/d' -e '/"allow_private_recording"/d' -e '/"verify_method"/d' -e '/"app_pin_/d' -e 's#</map>#<boolean name="KEY" value="true" /><boolean name="allow_private_recording" value="true" /><string name="verify_method">APP_PIN</string><string name="app_pin_salt">PINSALT</string><string name="app_pin_hash">PINHASH</string><int name="app_pin_len" value="4" /></map>#' "$x"; echo "cover on in $x"
done
""".replace("KEY", "library_cover").replace("PINSALT", __import__("base64").b64encode(b"0123456789abcdef").decode())
        .replace("PINHASH", __import__("base64").b64encode(__import__("hashlib").pbkdf2_hmac("sha256", b"1234", b"0123456789abcdef", 120000)).decode()))
    adb("push /tmp/seed79.sh /data/local/tmp/seed79.sh")
    print(adb(f"shell sh /data/local/tmp/seed79.sh {PKG}"), flush=True)
    sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(14)
    if "Who's watching?" in texts():
        w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(14)
        sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
    shot(f, "n29_closed_library")
    tx = " ".join(texts())
    flog("Welcome back" in tx and "Alpha" not in tx, "new79: the closed Library shows only words")
    w, h = size(); adb(f"shell input tap {w//2} {h//3}"); time.sleep(4); shot(f, "n29b_library_opened"); scroll(500); shot(f, "n29c_library_scrolled"); scroll(-3000); time.sleep(3)
    if tap_text("Alpha Voyage"):
        time.sleep(5); shot(f, "n30_book_backup"); scroll(500)
        tx = " ".join(t for t, _, _, _ in nodes()); flog("Auto" in tx, "new79: a book with a backup shows Auto"); shot(f, "n31_backup_row")
        tap_text("Local novels"); time.sleep(1); shot(f, "n32_backup_picked"); tap_text("Auto", exact=True); time.sleep(3)
        tap_text("Start Ch. 1") or tap_text("Continue Ch. 1"); time.sleep(7)
        w, h = size(); adb(f"shell input swipe {int(w*0.2)} {h//2} {int(w*0.85)} {h//2} 200"); time.sleep(2); leave_reader()
    to_island(); island("Library"); time.sleep(4); shot(f, "n27_library_end")
    scroll(700); shot(f, "n28_library_scrolled"); scroll(-3000); time.sleep(1)
    # the Private Library, seen: its own PIN, and "Allow screen recording" on for these pictures
    hold_desc("Library", 1300, low=True); time.sleep(3); shot(f, "n33_pin_page")
    flog("Enter your PIN" in texts(), "new79: the PIN page only says Enter your PIN")
    for k in "1234":
        tap_text(k, exact=True)
    time.sleep(4); shot(f, "n34_just_for_you")
    if tap_text("Open the whole Private Library"):
        time.sleep(6); shot(f, "n35_private_library")
        flog(any("Beta Harbor" in t for t in texts()) and not any("Delta Shelf" in t for t in texts()), "new79: the Private Library shows only private books")
        if tap_text("Beta Harbor"):
            time.sleep(5); shot(f, "n36_private_book"); back(); time.sleep(2)
        to_island(); island("Home"); time.sleep(5); shot(f, "n37_private_home")
        island("Updates"); time.sleep(3); shot(f, "n38_private_updates")
        island("Settings"); time.sleep(3); shot(f, "n39_private_settings")
        tap_text("Close the Private Library"); time.sleep(3); shot(f, "n40_private_closed")
        island("Library"); time.sleep(3)
        flog(not any("Beta Harbor" in t for t in texts()), "new79: closing hides the private books again")


def new81_checks(f):
    """Beta 81: your own Home, the sliding list, moving tabs, broken ones last, the check, the book menu, dropping."""
    import mugi_fake_sites as sites
    if not new79_checks(f, enter_only=True):
        return
    def words():
        return " | ".join(t for t in texts() if t)
    def ok(cond, what):
        flog(cond, f"new81: {what}")
        if not cond:
            print("on screen:", words()[:700], flush=True)
    def restart():
        adb(f"shell am force-stop {PKG}"); time.sleep(1)
        for _ in range(2):
            sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
            if "Who's watching?" in texts():
                w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(12)
            if on_island():
                return
    def top_menu():
        for t, d, x, y in nodes():
            if (d or "").startswith("More") and y < size()[1] * 0.25:
                adb(f"shell input tap {x} {y}"); time.sleep(2); return True
        return False
    NAMES = ("AniList", "Harbor Novels", "Quill House", "Lantern Reads")
    def tabs():
        w, h = size()
        seen = {}
        for t, d, x, y in nodes():
            n = (t or d or "").split(",")[0]
            if n in NAMES and y < h * 0.3:
                seen.setdefault(n, (x, y))
        return sorted(seen.items(), key=lambda kv: kv[1][0])
    def left():
        w, h = size()
        for _ in range(3):
            adb(f"shell input swipe {int(w*0.45)} {int(h*0.145)} {int(w*0.97)} {int(h*0.145)} 250"); time.sleep(0.6)
        time.sleep(1)
    def home_tab():
        for t, d, x, y in nodes():
            if d == "Home" and y < size()[1] * 0.3:
                adb(f"shell input tap {x} {y}"); time.sleep(3); return
    if not hasattr(sites, "running"):  # once: after a failed saved phone this comes here again
        sites.start(); sites.running = True
    os.makedirs("/tmp/plug", exist_ok=True)
    for n, text in sites.files().items():
        open(f"/tmp/plug/{n}", "w").write(text)
    if os.environ.get("MUGI_ONLY") in ("speed95", "rows95", "new96"):
        for n in os.listdir("/tmp/plug"): os.remove(f"/tmp/plug/{n}")
        import json, urllib.request
        def web(u): return urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"}), timeout=40).read().decode()
        every = []
        for u in ("https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json", "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v2.0.0/.dist/plugins.min.json"):
            try: every = json.loads(web(u)); break
            except Exception as e: print("list", u, e, flush=True)
        print("plugins", len(every), flush=True); sites.real = []
        eng = [q for q in every if str(q.get("lang", "")).startswith("English")]; print("IDS", [q["id"] for q in eng], flush=True)
        for want in ("novelfire", "freewebnovel", "allnovel", "readnovelfull", "royalroad", "novelbin"):
            q = next((q for q in eng if want in re.sub(r"[^a-z]", "", (q["id"] + q["name"] + q["site"]).lower())), None)
            if not q or any(q["id"] == r[0] for r in sites.real): continue
            try:
                open(f"/tmp/plug/{q['id']}.js", "w").write(web(q["url"])); open(f"/tmp/plug/{q['id']}.json", "w").write(json.dumps({k: q.get(k, "") for k in ("id", "name", "site", "lang", "version", "url", "iconUrl")})); sites.real.append((q["id"], q["name"]))
            except Exception as e: print(want, e, flush=True)
        print("REAL", sites.real, flush=True)
    for root in ("/sdcard/MugiRead", "/sdcard/Tsundoku", "/sdcard/Documents", "/sdcard/Documents/MugiRead"):
        adb(f"shell mkdir -p {root}/lnreader_plugins"); adb(f"push /tmp/plug/. {root}/lnreader_plugins/")
    adb("push /tmp/plug /data/local/tmp/")
    print(adb(f"shell 'D=/data/data/{PKG}/files; mkdir -p $D/lnreader_plugins; cp /data/local/tmp/plug/* $D/lnreader_plugins/; chown -R $(stat -c %U:%G $D) $D/lnreader_plugins; restorecon -R $D/lnreader_plugins'"), flush=True)
    restart()
    if READY and not on_island():
        for _ in range(3):  # something is in front of it?
            print("on screen:", words()[:300], flush=True)
            any(tap_text(l, exact=True) for l in ("Got it", "GOT IT", "Close", "Not now", "Wait")); time.sleep(3)
            if on_island(): break
        else:
            shot(f, "n00s_saved_failed"); raise SavedPhoneFailed()
    island("Home"); time.sleep(4)
    if "Harbor Novels" not in words():
        tap_text("Manga", exact=True); time.sleep(4)
    shot(f, "e01_home_empty")
    if os.environ.get("MUGI_ONLY") == "set86":
        w, h = size()
        def go(*names):
            for n in names:
                for _ in range(4):
                    if tap_text(n, exact=True): break
                    adb(f"shell input swipe {w//2} {int(h*0.72)} {w//2} {int(h*0.40)} 700"); time.sleep(2)
                time.sleep(3)
        def down(n=1):
            for _ in range(n): adb(f"shell input swipe {w//2} {int(h*0.75)} {w//2} {int(h*0.27)} 900"); time.sleep(2.5)
        # a source's books on the phone first, then a few weeks of made-up reading
        # "Together" puts books of every source on Home, which also puts them in the phone's own list
        top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Together", exact=True); time.sleep(1); tap_text("Done", exact=True)
        def count(): return (adb(f"shell sqlite3 /data/data/{PKG}/databases/tachiyomi.db 'select count(*) from mangas'") or "").strip()
        for k in range(10):
            time.sleep(6); n = count(); print("books on the phone:", n, flush=True)
            if n.isdigit() and int(n) >= 9: break
            if k == 4: left(); tap_text("Lantern Reads", exact=True)
        shot(f, "e02_together")
        adb(f"shell am force-stop {PKG}")
        def here(page):
            """Never lost: back to a page of the island, whatever went wrong before."""
            for _ in range(4):
                if on_island(): break
                if PKG not in (adb("shell dumpsys activity activities | grep -m1 -i resumedactivity") or ""): break
                back(); time.sleep(2)
            if not on_island(): restart()
            island(page); time.sleep(4); adb(f"shell input swipe {w//2} {int(h*0.35)} {w//2} {int(h*0.8)} 300"); time.sleep(2)
        now = int(time.time() * 1000); day = 86400000
        q = "update mangas set favorite=1, date_added=1700000000000 where _id in (select _id from mangas limit 9);"
        q += ("insert into chapters(manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_fetch,date_upload) "
              "with recursive c(n) as (select 1 union all select n+1 from c where n<12) select m._id,'/m86/'||m._id||'/'||c.n,'Chapter '||c.n,c.n<=8,0,0,c.n,c.n,1700000000000,1700000000000 from mangas m, c where m.favorite=1;")
        q += (f"insert into history(chapter_id,last_read,time_read) select _id, {now} - 3600000 - (abs(random()) % 26) * {day}/2 - (abs(random()) % 5) * 1500000, (6 + abs(random()) % 40) * 60000 from chapters where url like '/m86/%' and read=1;")
        open("/tmp/m86.sh", "w").write(f'sqlite3 /data/data/$1/databases/tachiyomi.db "{q}"\n')
        adb("push /tmp/m86.sh /data/local/tmp/m86.sh"); print("seed", adb(f"shell sh /data/local/tmp/m86.sh {PKG}"), adb(f"shell sqlite3 /data/data/{PKG}/databases/tachiyomi.db 'select count(*) from history'"), flush=True); restart()
        island("Home"); time.sleep(10); shot(f, "s01_home_keep"); ok("Keep reading" in words() and "Continue" in words(), "Home has the book you're in"); print("home", words()[:400], flush=True)
        ok(top_menu() and tap_text("Edit Home", exact=True), "Edit Home opens"); time.sleep(3); shot(f, "s02_edit_home"); ok(tap_text("Your week", exact=True), "you can choose the card"); time.sleep(1); tap_text("Done", exact=True); time.sleep(5); shot(f, "s03_home_week"); ok("Keep reading" not in words(), "the other card is there")
        top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Keep reading", exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(3)
        island("Settings"); time.sleep(5); shot(f, "s04_settings"); ok("See all your statistics" in words(), "your reading is on top of Settings")
        ok(tap_text("See all your statistics", exact=True), "it opens Statistics"); time.sleep(6); shot(f, "s05_stats"); ok("read this week" in words(), "Statistics starts with the week")
        tap_text("Month", exact=True); time.sleep(2); shot(f, "s05b_month"); tap_text("Year", exact=True); time.sleep(2); shot(f, "s05c_year"); tap_text("Week", exact=True); time.sleep(1)
        for k in range(5): down(); shot(f, f"s06_stats_{k}"); print("stats", k, words()[:300], flush=True)
        here("Settings")
        go("Library & Reader"); shot(f, "s07_group"); go("Manga reader"); time.sleep(2); shot(f, "s08_manga"); ok("How you read" in words() and "Every way of reading" in words() or "For this way of reading" in words(), "the manga reader's page")
        ok(tap_text("Vertical", exact=True), "another way can be picked"); time.sleep(2); shot(f, "s09_manga_vertical"); adb(f"shell input swipe {int(w*0.8)} {int(h*0.5)} {int(w*0.2)} {int(h*0.5)} 500"); time.sleep(1)
        ok(tap_text("Long strip", exact=True), "long strip"); time.sleep(3); shot(f, "s10_manga_strip"); ok("Side padding" in words() or "All long strip settings" in words(), "the settings go with it")
        down(2); shot(f, "s11_manga_down"); go("Screen"); shot(f, "s12_manga_screen"); ok("Fullscreen" in words(), "a page of its own"); back(); time.sleep(2)
        here("Settings"); go("Library & Reader", "Novel reader"); time.sleep(2); shot(f, "s13_novel"); ok("The lantern swayed once" in words(), "novels have a sample"); tap_text("Sepia", exact=True); time.sleep(2); shot(f, "s14_novel_sepia"); down(); shot(f, "s15_novel_down"); down(); shot(f, "s15b_novel_down")
        go("Read aloud"); shot(f, "s16_aloud"); here("Settings")
        go("Library & Reader", "Appearance & layout"); time.sleep(2); shot(f, "s17_colors"); ok("Your color" in words() and "Light" not in texts(), "colors, without buttons that do nothing")
        ok(tap_text("Green Apple", exact=True) or tap_text("Catppuccin", exact=True), "a color can be picked"); time.sleep(3); shot(f, "s18_color_picked"); down(); shot(f, "s19_colors_down"); go("Date format"); shot(f, "s20_dialog"); back(); here("Settings")
        go("Library & Reader", "Library"); time.sleep(2); shot(f, "s21_library"); down(); shot(f, "s22_library_down")
        for group, page, pic in (("Privacy & Security", "App lock & security", "s23_security"), ("Sources & Tracking", "Browse & extensions", "s24_browse"), ("Data & App", "Manga downloads", "s25_downloads"), ("Data & App", "Storage & backup", "s26_data"), ("Data & App", "Advanced", "s27_advanced")):
            here("Settings"); go(group, page); time.sleep(2); shot(f, pic); down(); shot(f, pic + "_down")
        here("Home"); time.sleep(6); shot(f, "s28_home_color"); island("Library"); time.sleep(5); tap_text("No thanks", exact=True); time.sleep(1); shot(f, "s29_library_color"); return
    if os.environ.get("MUGI_ONLY") in ("glass87", "set87", "new96"):
        w, h = size()
        if os.environ.get("MUGI_ONLY") == "new96":
            tap_text("Novels", exact=True); time.sleep(25)
            for _, name in sites.real[:3]:
                for _ in range(5):
                    at = [(x, y) for t, d, x, y in nodes() if name in (t, d) and y < h * 0.3]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(22); break
                    adb(f"shell input swipe {int(w*0.85)} {int(h*0.145)} {int(w*0.35)} {int(h*0.145)} 300"); time.sleep(1)
        else:
            top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Together", exact=True); time.sleep(1); tap_text("Done", exact=True)
        n = ""
        for k in range(10):
            time.sleep(6); before, n = n, (adb(f"shell \"sqlite3 /data/data/{PKG}/databases/tachiyomi.db 'select count(*) from mangas'\"") or "").strip(); print("books on the phone:", n, flush=True)
            if n.isdigit() and int(n) >= 14 and n == before: break  # enough, and no more coming in
            if k == 4: left(); tap_text("Lantern Reads", exact=True)
        adb(f"shell am force-stop {PKG}")
        now = int(time.time() * 1000); day = 86400000
        q = "update mangas set favorite=1, date_added=1700000000000+_id, genre='Fantasy, Drama' where _id in (select _id from mangas limit 14); update mangas set genre='Action, Martial Arts, Comedy' where _id % 3 = 0;"
        q += "insert into categories(name,sort,flags) values ('Novels',0,0),('Manga',1,0),('Webtoon',2,0),('Light Novel',3,0);"
        q += "insert into mangas_categories(manga_id,category_id) select _id, (select _id from categories where name='Manga') from mangas where favorite=1 limit 9;"
        q += "insert into mangas_categories(manga_id,category_id) select _id, (select _id from categories where name='Novels') from mangas where favorite=1 and _id not in (select manga_id from mangas_categories) limit 3;"
        q += "insert into mangas_categories(manga_id,category_id) select _id, (select _id from categories where name='Webtoon') from mangas where favorite=1 and _id not in (select manga_id from mangas_categories);"
        q += (f"insert into chapters(manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_fetch,date_upload) "
              f"with recursive c(n) as (select 1 union all select n+1 from c where n<41) select m._id,'/m87/'||m._id||'/'||c.n,'Chapter '||c.n,c.n<=(m._id * 7) % 42,0,0,c.n,c.n,case when m._id % 2=0 and c.n>38 then {now} else 1700000000000 end,case when m._id % 2=0 and c.n>38 then {now} else 1700000000000 end from mangas m, c where m.favorite=1;")
        q += f"insert into history(chapter_id,last_read,time_read) select _id, {now} - {day} - (manga_id % 9) * {day}, 900000 from chapters where url like '/m87/%' and read=1 and chapter_number=(manga_id * 7) % 42;"
        open("/tmp/m87.sh", "w").write(f'sqlite3 /data/data/$1/databases/tachiyomi.db "{q}"\n')
        open("/tmp/look.sh", "w").write('F=/data/data/$1/shared_prefs/mugi_read_bar.xml\nif [ ! -f $F ]; then echo "<?xml version=\'1.0\' encoding=\'utf-8\' standalone=\'yes\' ?><map></map>" > $F; fi\nsed -i -e "s#<map */>#<map></map>#" -e "s#<string name=.look.>[A-Z]*</string>##" -e "s#</map>#<string name=\\"look\\">$2</string></map>#" $F\nchown $(stat -c %u:%g /data/data/$1/shared_prefs) $F\nchmod 660 $F\ncat $F\n')
        for n in ("m87", "look"): adb(f"push /tmp/{n}.sh /data/local/tmp/{n}.sh")
        print("seed", adb(f"shell sh /data/local/tmp/m87.sh {PKG}"), flush=True); restart()
        def lib(wait=8):
            island("Library"); time.sleep(wait)
            for t in ("No thanks", "Not now"): tap_text(t, exact=True)
            time.sleep(1); tap_text("Manga", exact=True); time.sleep(3)
        lib(10); shot(f, "a01_library"); print("library", words()[:600], flush=True)
        if os.environ.get("MUGI_ONLY") == "set87": set87_checks(f, ok, words, lib, restart); return
        if os.environ.get("MUGI_ONLY") == "new96":
            # the owner's phone: short and wide
            adb("shell wm size 1080x1708"); adb("shell wm density 416"); time.sleep(4); w, h = size()
            open("/tmp/sty96.sh", "w").write('F=/data/data/$1/shared_prefs/mugi_read_bar.xml\nsed -i -e "s#<string name=.continue_style.>[A-Z]*</string>##" -e "s#</map>#<string name=\\"continue_style\\">$2</string></map>#" $F\n')
            adb("push /tmp/sty96.sh /data/local/tmp/sty96.sh")
            adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} PAPER")
            # Jan 2, second part: nothing black any more (Library search, Preview, a page big, Reviews)
            restart(); lib(6)
            at = [(x, y) for t, d, x, y in nodes() if d == "Search your library"]; ok(bool(at), "search in the Library")
            if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(4); shot(f, "u1_search"); adb("shell input text ma"); time.sleep(4); shot(f, "u2_found"); back(); time.sleep(2); shot(f, "u3_found_no_keys")
            def tap_at(name, wait=5, low=1.0):
                at = [(x, y) for t, d, x, y in nodes() if name in (t, d) and y < h * low]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(wait)
                return bool(at)
            ok(tap_at("Supreme Magus", 14) or tap_at("Martial God Asura", 14) or tap_at("Shadow Slave", 14), "a book opens"); shot(f, "u4_book")
            for _ in range(3):
                if tap_at("Reviews", 16, 0.85): break
                adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.35)} 700"); time.sleep(2)
            adb(f"shell input swipe {w//2} {int(h*0.6)} {w//2} {int(h*0.2)} 700"); time.sleep(3); shot(f, "u5_reviews"); print("reviews", words()[:400], flush=True)
            tap_at("AniList", 4); shot(f, "u5b_reviews_other"); ok(tap_at("Preview", 9, 0.85), "the novel's preview"); shot(f, "u6_novel_preview")
            restart(); time.sleep(4); island("Home"); time.sleep(5); tap_text("Manga", exact=True); time.sleep(5); tap_at("Local source", 9, 0.3)
            ok(tap_at("Alpha Voyage", 10), "a manga with pages"); shot(f, "u7_manga")
            for _ in range(3):
                if tap_at("Preview", 12, 0.85): break
                adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.35)} 700"); time.sleep(2)
            shot(f, "u8_preview"); adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.2)} 800"); adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.25)} 800"); time.sleep(3); shot(f, "u8b_preview")
            ok("Next chapter" in words() or any(d == "Next chapter" for t, d, x, y in nodes()), "arrows")
            adb(f"shell input swipe {w//2} {int(h*0.5)} {w//2} {int(h*0.5)} 1200"); time.sleep(5); shot(f, "u9_big"); ok("Read from page" in words(), "a page big"); back(); time.sleep(2)
            at = [(x, y) for t, d, x, y in nodes() if (t or "").startswith("Chapter 1") or (t or "") == "Chapter 2" or (t or "") == "Chapter 3"]
            if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(3); shot(f, "u10_chapters")
            return
            for st in ("COVERS", "CARD"):
                adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/sty96.sh {PKG} {st}"); restart(); lib(7); shot(f, f"n_{st.lower()}")
                got = {t: y for t, d, x, y in nodes() if t in ("Continue", "Library", "Updates")}
                ok("Continue" in got and got["Continue"] < got.get("Updates", h) - h * 0.05, f"{st}: Continue is above the island {got}")
                if st in ("TABLE", "SPINES", "COVERS"):
                    adb(f"shell input swipe {int(w*0.7)} {int(h*0.45)} {int(w*0.35)} {int(h*0.45)} 500"); time.sleep(3); shot(f, f"n_{st.lower()}_next")
            b = [(x, y) for t, d, x, y in nodes() if d == "Continue Reading style"]; ok(bool(b), "the style button")
            if b: adb(f"shell input tap {b[0][0]} {b[0][1]}"); time.sleep(3); shot(f, "n_styles"); back(); time.sleep(2)
            island("Home"); time.sleep(12); shot(f, "h1_home")
            def slide(x0, y0, x1, y1, n=10):
                adb(f"shell input motionevent DOWN {int(w*x0)} {int(h*y0)}")
                for k in range(1, n + 1): adb(f"shell input motionevent MOVE {int(w*(x0+(x1-x0)*k/n))} {int(h*(y0+(y1-y0)*k/n))}")
                adb(f"shell input motionevent UP {int(w*x1)} {int(h*y1)}"); time.sleep(3)
            
            restart(); 
            time.sleep(8)
            for n in [q for _, q in sites.real]:
                at = [(x, y) for t, d, x, y in nodes() if n in (t, d) and y < h * 0.23]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); print("ONE", n, flush=True); break
            time.sleep(22); shot(f, "p1_plugin"); print("plugin", words()[:500], flush=True); ok("Genres" in words(), "the genres are in the island"); ok("Surprise me" in words(), "Surprise me is there")
            ok(tap_text("Genres", exact=True), "the island grows"); time.sleep(3); shot(f, "p2_tags")
            tag = next((t for t, d, x, y in nodes() if y > h * 0.7 and t and t not in ("All", "Home", "Top", "Updates", "Library", "Settings", "Worlds", "Genres", "Watch", "Show genres", "Top", "Read", "Another") and len(t) < 20 and h * 0.76 < y < h * 0.81), None); print("tag", tag, flush=True)
            if tag:
                at = [(x, y) for t, d, x, y in nodes() if t == tag and h * 0.76 < y < h * 0.81]; adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(16); shot(f, "p3_picked"); adb(f"shell input swipe {w//2} {int(h*0.6)} {w//2} {int(h*0.25)} 900"); time.sleep(4); shot(f, "p3b_picked_down"); adb(f"shell input swipe {w//2} {int(h*0.3)} {w//2} {int(h*0.65)} 900"); time.sleep(3); ok(f"Genres: {tag}" in words() or tag in words(), "every row follows")
            tap_text("All tags", exact=True); time.sleep(3); shot(f, "p4_all_tags"); tap_text("Show books", exact=True); time.sleep(3)
            slide(0.5, 0.65, 0.5, 0.25); shot(f, "p5_down"); slide(0.5, 0.65, 0.5, 0.25); shot(f, "p5b_down"); slide(0.5, 0.4, 0.5, 0.52); shot(f, "p6_up")
            adb(f"shell input swipe {int(w*0.3)} {int(h*0.5)} {int(w*0.3)} {int(h*0.5)} 1200"); time.sleep(5); shot(f, "p7_hold"); ok("Book info" in words(), "holding shows a preview"); back(); time.sleep(2)
            tap_text("All", exact=True); time.sleep(6); shot(f, "p8_all"); back(); time.sleep(3)
            def press(name, wait=4, low=1.0):
                at = [(x, y) for t, d, x, y in nodes() if name in (t, d) and y < h * low]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(wait)
                return bool(at)
            if not on_island(): restart()
            # Change this page
            restart(); island("Home"); time.sleep(8); top_menu(); time.sleep(2); ok(press("Change this page", 5), "Change this page"); shot(f, "q1_rows")
            for k, t in enumerate(("Looks", "Top", "Theme")): ok(press(t, 4), f"tab {t}"); shot(f, f"q{k+2}_{t.lower()}")
            ok(press("Done", 4), "one Done"); shot(f, "q5_done"); restart(); island("Home"); time.sleep(6)
            # search
            at = [(x, y) for t, d, x, y in nodes() if (d or "").startswith("Search") and y < h * 0.3]; ok(bool(at), "search")
            if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(8)
            shot(f, "r0_search_all")
            for n in [q for _, q in sites.real]:
                if press(n, 12, 0.5): break
            shot(f, "r1_search"); ok("Popular here" in words() and "All tags" in words(), "genres and popular")
            ok(press("All tags", 4), "all tags"); shot(f, "r2_all_tags"); press("Comedy", 2); press("Adventure", 2); press("Adventure", 2); shot(f, "r3_tags_picked"); press("Show books", 14); shot(f, "r4_tag_books")
            def look(pic):
                at = [(x, y) for t, d, x, y in nodes() if (d or "").endswith("instead")]; ok(bool(at), "the look button")
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(6)
                shot(f, pic)
            look("r5_posters"); look("r6_stories"); look("r7_best")
            adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.3)} 700"); time.sleep(3); shot(f, "r8_down"); restart(); time.sleep(8)
            at = [(x, y) for t, d, x, y in nodes() if (d or "").startswith("Search") and y < h * 0.3]
            if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(8)
            for n in [q for _, q in sites.real]:
                if press(n, 6, 0.5): break
            press("Name or tag", 2); adb("shell input text heaven"); adb("shell input keyevent 66"); time.sleep(16); shot(f, "r9_words"); ok("Search all plugins" in words(), "the small button"); look("r9b_words"); look("r9c_words")
            slide(0.5, 0.75, 0.5, 0.3); shot(f, "r9d_down"); back(); time.sleep(2)
            if not on_island(): restart()
            island("Settings"); time.sleep(4)
            for n in ("Library & Reader", "Appearance & layout"):
                for _ in range(4):
                    if tap_text(n, exact=True): break
                    adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.4)} 700"); time.sleep(2)
                time.sleep(3)
            adb(f"shell input swipe {w//2} {int(h*0.7)} {w//2} {int(h*0.45)} 700"); time.sleep(2); shot(f, "t1_slider")
            s9 = [(x, y) for t, d, x, y in nodes() if d == "How light"]; ok(bool(s9), "the slider")
            if s9: adb(f"shell input swipe {int(w*0.1)} {s9[0][1]} {int(w*0.9)} {s9[0][1]} 900"); time.sleep(2); shot(f, "t2_darker"); restart(); lib(6); shot(f, "t3_library_darker")
            return
        ok("All manga" in words(), "the shelf has its name row"); ok("Continue Reading" in words() and "Continue" in texts(), "Continue Reading is there"); ok("catch up" in words() or "caught up" in words().lower(), "it says how long to catch up"); ok("new" in words(), "new chapters are on the covers")
        y = [y for t, d, x, y in nodes() if t == "Continue"]; y = (y[0] - int(h*0.05)) if y else int(h*0.32)
        adb(f"shell input swipe {int(w*0.8)} {y} {int(w*0.2)} {y} 500"); time.sleep(4); shot(f, "a02_next_book")
        adb(f"shell input swipe {w//2} {int(h*0.72)} {w//2} {int(h*0.45)} 900"); time.sleep(3); shot(f, "a03_scrolled")
        adb(f"shell input swipe {w//2} {int(h*0.72)} {w//2} {int(h*0.25)} 900"); time.sleep(3); shot(f, "a03b_far"); [(adb(f"shell input swipe {w//2} {int(h*0.32)} {w//2} {int(h*0.80)} 1300"), time.sleep(2)) for _ in range(3)]; time.sleep(4); shot(f, "a03c_back_up")
        ok(tap_text("All manga", exact=True), "the Show menu opens"); time.sleep(3); shot(f, "a04_show"); ok("Rediscover" in words() or "For You" in words(), "it has the filters"); ok(tap_text("More filters", exact=True), "more filters"); time.sleep(2); shot(f, "a05_show_more"); ok("Dropped" in words(), "the rest is there"); back(); time.sleep(2); 
        if "More filters" in words(): back(); time.sleep(2)
        ok(tap_text("Date added", exact=True) or tap_text("Title A–Z", exact=True) or tap_text("Last read", exact=True), "the Sort menu opens"); time.sleep(3); shot(f, "a06_sort"); ok("Sort books" in words() and "Genre" in words(), "four sorts, Genre and More")
        ok(tap_text("Genre", exact=True), "genres"); time.sleep(3); shot(f, "a07_genre"); ok("Fantasy" in words(), "your genres are there"); tap_text("Fantasy", exact=True); time.sleep(2); shot(f, "a08_genre_picked"); ok("Sort books" in words() and "Fantasy" in words(), "picking one goes back"); tap_text("Genre", exact=True); time.sleep(2); tap_text("All genres", exact=True); time.sleep(2)
        ok(tap_text("More", exact=True), "more sorts"); time.sleep(3); shot(f, "a09_more"); ok("Random" in words() and "Group by type" in words(), "all twelve and the switches"); back(); time.sleep(2); back(); time.sleep(2)
        # the dial
        if not any((d or "") == "Next book" for t, d, x, y in nodes()): island("Library"); time.sleep(3)
        shot(f, "a10_dial"); n = [(x, y) for t, d, x, y in nodes() if d == "Next book"]; ok(bool(n), "the dial is open")
        if n:
            for _ in range(2): adb(f"shell input tap {n[0][0]} {n[0][1]}"); time.sleep(1.2)
            time.sleep(4); shot(f, "a11_dial_card"); ok("Preview" in words() and "Continue" in words() or "Start reading" in words(), "the book's card has its buttons"); time.sleep(4); ok("Preview" in words(), "and stays")
            ok(tap_text("Preview", exact=True), "the preview opens"); time.sleep(5); shot(f, "a12_preview"); back(); time.sleep(3); shot(f, "a12b_after_preview")
        island("Library"); time.sleep(3); shot(f, "a13_dial_closed")
        island("Home"); time.sleep(6); shot(f, "a14_home"); island("Settings"); time.sleep(4); shot(f, "a15_settings")
        for name in ("COLOR", "PAPER", "MIST", "SAKURA", "SUNSET"):
            if not section(name.lower()): continue
            adb(f"shell am force-stop {PKG}"); print(adb(f"shell sh /data/local/tmp/look.sh {PKG} {name}"), flush=True); restart(); lib(9); shot(f, f"b_{name.lower()}")
            if name == "PAPER": tap_text("Title A–Z", exact=True) or tap_text("Date added", exact=True); time.sleep(3); shot(f, "b_paper_sort"); back(); time.sleep(2); lib(3); island("Library"); time.sleep(3); shot(f, "b_paper_dial"); island("Library")
        return
    if os.environ.get("MUGI_ONLY") in ("style87", "plug87", "last87", "fin87", "sort87", "home88", "home89", "home90", "home91", "home93", "open94", "speed95", "rows95"):
        w, h = size()
        def together(name="Together"):
            top_menu(); tap_text("Change this page", exact=True); time.sleep(3)
            for _ in range(10):  # the more you've read, the longer this page; behind the bottom bar doesn't count
                if any(t == "More for Home" and y < h * 0.82 for t, d, x, y in nodes()): break
                adb(f"shell input swipe {int(w*0.5)} {int(h*0.75)} {int(w*0.5)} {int(h*0.4)} 700"); time.sleep(2)
            ok(tap_text("More for Home", exact=True), "More for Home"); time.sleep(3); tap_text(name, exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(2); tap_text("Done", exact=True); time.sleep(2)
        together()
        n = ""
        for k in range(10):
            time.sleep(6); before, n = n, (adb(f"shell \"sqlite3 /data/data/{PKG}/databases/tachiyomi.db 'select count(*) from mangas'\"") or "").strip(); print("books on the phone:", n, flush=True)
            if n.isdigit() and int(n) >= 14 and n == before: break  # enough, and no more coming in
            if k == 4: left(); tap_text("Lantern Reads", exact=True)
        adb(f"shell am force-stop {PKG}")
        now = int(time.time() * 1000); day = 86400000
        q = "update mangas set favorite=1, date_added=1700000000000+_id, genre='Fantasy, Drama' where _id in (select _id from mangas limit 14); update mangas set genre='Action, Martial Arts, Comedy' where _id % 3 = 0;"
        q += "insert into categories(name,sort,flags) values ('Novels',0,0),('Manga',1,0),('Webtoon',2,0),('Light Novel',3,0);"
        q += "insert into mangas_categories(manga_id,category_id) select _id, (select _id from categories where name='Manga') from mangas where favorite=1 limit 9;"
        q += "insert into mangas_categories(manga_id,category_id) select _id, (select _id from categories where name='Novels') from mangas where favorite=1 and _id not in (select manga_id from mangas_categories) limit 3;"
        q += "insert into mangas_categories(manga_id,category_id) select _id, (select _id from categories where name='Webtoon') from mangas where favorite=1 and _id not in (select manga_id from mangas_categories);"
        q += (f"insert into chapters(manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_fetch,date_upload) "
              f"with recursive c(n) as (select 1 union all select n+1 from c where n<41) select m._id,'/m87/'||m._id||'/'||c.n,'Chapter '||c.n,c.n<=(m._id * 7) % 42,0,0,c.n,c.n,case when m._id % 2=0 and c.n>38 then {now} else 1700000000000 end,case when m._id % 2=0 and c.n>38 then {now} else 1700000000000 end from mangas m, c where m.favorite=1;")
        q += f"insert into history(chapter_id,last_read,time_read) select _id, {now} - {day} - (manga_id % 9) * {day}, 900000 from chapters where url like '/m87/%' and read=1 and chapter_number=(manga_id * 7) % 42;"
        open("/tmp/m87.sh", "w").write(f'sqlite3 /data/data/$1/databases/tachiyomi.db "{q}"\n')
        open("/tmp/look.sh", "w").write('F=/data/data/$1/shared_prefs/mugi_read_bar.xml\nif [ ! -f $F ]; then echo "<?xml version=\'1.0\' encoding=\'utf-8\' standalone=\'yes\' ?><map></map>" > $F; fi\nsed -i -e "s#<map */>#<map></map>#" -e "s#<string name=.look.>[A-Z]*</string>##" -e "s#</map>#<string name=\\"look\\">$2</string></map>#" $F\nchown $(stat -c %u:%g /data/data/$1/shared_prefs) $F\nchmod 660 $F\ncat $F\n')
        for n in ("m87", "look"): adb(f"push /tmp/{n}.sh /data/local/tmp/{n}.sh")
        print("seed", adb(f"shell sh /data/local/tmp/m87.sh {PKG}"), flush=True); restart()
        def lib(wait=8):
            island("Library"); time.sleep(wait)
            for t in ("No thanks", "Not now"): tap_text(t, exact=True)
            time.sleep(1); tap_text("Manga", exact=True); time.sleep(3)
        adb(f"shell settings put global stay_on_while_plugged_in 3"); lib(10); shot(f, "c01_card")
        def style(name, pic):
            ok(tap_text("Continue Reading style", exact=True) or any((d or "") == "Continue Reading style" and adb(f"shell input tap {x} {y}") is not None for t, d, x, y in nodes()), "the style button is there"); time.sleep(3)
            if name == "3D": shot(f, "c02_sheet"); ok("Spines" in words() and "Done" in words(), "five styles to pick from")
            at = [(x, y) for t, d, x, y in nodes() if t == name and y > h * 0.6]
            ok(bool(at), f"{name} can be picked")
            if at: adb(f"shell input tap {at[-1][0]} {at[-1][1] - int(h * 0.06)}")
            time.sleep(3)
            if name == "Poster": shot(f, "c02b_sheet_poster")
            tap_text("Done", exact=True); time.sleep(4); shot(f, pic); print(name, words()[:300], flush=True)
        def swipe(y, ms=600): adb(f"shell input swipe {int(w*0.75)} {int(h*y)} {int(w*0.25)} {int(h*y)} {ms}"); time.sleep(4)
        def plugins(lib):
            """3D by hand, a source's page, moving plugins, a row's whole list."""
            def top_tap(name):
                at = [(x, y) for t, d, x, y in nodes() if t == name and h * 0.12 < y < h * 0.22]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}")
                return bool(at)
            def row(): return [(d, x) for t, d, x, y in nodes() if h * 0.12 < y < h * 0.22 and d and 0 < x < w]
            def up(n=1):
                for _ in range(n): adb(f"shell input swipe {int(w*0.5)} {int(h*0.75)} {int(w*0.5)} {int(h*0.3)} 700"); time.sleep(3)
            def down(n=4):
                for _ in range(n): adb(f"shell input swipe {int(w*0.5)} {int(h*0.35)} {int(w*0.5)} {int(h*0.8)} 500"); time.sleep(1)
                time.sleep(2)
            def slide(x0, y0, x1, y1, n=10):
                """A slow finger: this phone loses fast ones."""
                adb(f"shell input motionevent DOWN {int(w*x0)} {int(h*y0)}")
                for k in range(1, n + 1): adb(f"shell input motionevent MOVE {int(w*(x0+(x1-x0)*k/n))} {int(h*(y0+(y1-y0)*k/n))}")
                adb(f"shell input motionevent UP {int(w*x1)} {int(h*y1)}"); time.sleep(3)
            def alive(what):
                pid = adb(f"shell pidof {PKG}").strip(); front = PKG in adb("shell dumpsys activity activities | grep -m1 ResumedActivity")
                ok(bool(pid) and front, f"the app is still open: {what}"); print("alive", what, pid, front, flush=True)
            if os.environ.get("MUGI_ONLY") == "sort87":
                sql = lambda q: (adb(f'shell "sqlite3 /data/data/{PKG}/databases/tachiyomi.db \\"{q}\\""') or "").strip()
                names = "('Solo Leveling','Berserk','Zxqv Plomber','Alpha Voyage')"
                adb(f"shell am force-stop {PKG}"); sql(f"delete from mangas_categories where manga_id in (select _id from mangas where title in {names}); update mangas set favorite=0 where title in {names};"); restart()
                def to_local():
                    island("Home"); time.sleep(6)
                    if not any(t == "Local source" or d == "Local source" for t, d, x, y in nodes()): tap_text("Novels", exact=True); time.sleep(8)
                    at = [(x, y) for t, d, x, y in nodes() if "Local source" in (t, d) and y < h * 0.22]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}")
                    time.sleep(8)
                for k, (name, want) in enumerate((("Solo Leveling", "Webtoon"), ("Zxqv Plomber", ""))):
                    to_local(); shot(f, f"k{k}0_local")
                    for _ in range(4):
                        at = [(x, y) for t, d, x, y in nodes() if t == name and h * 0.3 < y < h * 0.97]
                        if at: at = [(at[0][0], at[0][1] - int(h * 0.1))]; shot(f, f"k{k}0_found"); break
                        adb(f"shell input swipe {int(w*0.5)} {int(h*0.75)} {int(w*0.5)} {int(h*0.4)} 700"); time.sleep(3)
                    if not at: ok(False, f"{name} is listed"); continue
                    adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(14); shot(f, f"k{k}1_book")
                    tapped = tap_text("Library", exact=True) or tap_text("Add to library", exact=True) or tap_text("Add to Library", exact=True); time.sleep(1); shot(f, f"k{k}2_tapped"); time.sleep(9); shot(f, f"k{k}3_after")
                    asked = "Pick a shelf" in texts()
                    got = sql(f"select m.favorite, c.name from mangas m left join mangas_categories mc on mc.manga_id=m._id left join categories c on c._id=mc.category_id where m.title='{name}'")
                    print("SORT", name, "tapped", tapped, "asked", asked, "got", got, flush=True)
                    ok((got == f"1|{want}" and not asked) if want else asked, f"{name}: " + (f"saved itself to {want}" if want else "not known, so it asks"))
                    if asked: back()
                    for _ in range(3):
                        if on_island(): break
                        back()
                print("CRASH", adb("logcat -b crash -d")[-3000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "rows95":
                # every row in one card, the redone looks, the new picker, Top in the bar
                adb("logcat -b crash -c"); os.makedirs(f, exist_ok=True)
                def press(name, wait=5, top=0.0, low=0.9):
                    at = [(x, y) for t, d, x, y in nodes() if name in (t, d) and h * top < y < h * low]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(wait)
                    return bool(at)
                def plugin(name):
                    for _ in range(6):
                        if press(name, 1, low=0.3): return True
                        adb(f"shell input swipe {int(w*0.85)} {int(h*0.145)} {int(w*0.35)} {int(h*0.145)} 300"); time.sleep(1)
                def picker():
                    for _ in range(8): slide(0.5, 0.35, 0.5, 0.8)
                    press("More", 3, low=0.3); ok(press("Change this page", 4), "Change this page")
                    for _ in range(8):
                        if any(t == "How rows look" and y < h * 0.85 for t, d, x, y in nodes()): break
                        slide(0.5, 0.8, 0.5, 0.35)
                    shot(f, "p0_editor"); ok(press("How rows look", 5), "the picker opens")
                def strip(name):
                    for _ in range(4): adb(f"shell input swipe {int(w*0.15)} {int(h*0.72)} {int(w*0.95)} {int(h*0.72)} 120")
                    time.sleep(1)
                    for _ in range(9):
                        at = [(x, y) for t, d, x, y in nodes() if t == name and y > h * 0.55 and w * 0.08 < x < w * 0.95]
                        if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(4); return True
                        adb(f"shell input swipe {int(w*0.85)} {int(h*0.72)} {int(w*0.35)} {int(h*0.72)} 500"); time.sleep(1)
                    return False
                island("Home"); time.sleep(6); tap_text("Novels", exact=True); time.sleep(25); shot(f, "a0_home")
                names = [n for i, n in sites.real]; one = next((n for n in names if "ree" in n.lower()), names[0]); print("ONE", one, names, flush=True)
                plugin(one); time.sleep(30); shot(f, "a1_page")
                for k in range(12):
                    if any(d == "Add a row" and y < h * 0.8 for t, d, x, y in nodes()): break
                    slide(0.5, 0.8, 0.5, 0.25)
                shot(f, "b1_end"); ok(press("Add a row", 7), "the + is on a plugin's page"); shot(f, "b2_add"); ok(press("MyAnimeList", 5), "trackers"); shot(f, "b3_lists")
                ok(press("Most read", 10), "a list"); shot(f, "b4_added")
                slide(0.5, 0.5, 0.5, 0.55); time.sleep(2); ok(press("Top", 4, top=0.85, low=1), "Top"); shot(f, "a7_up"); ok(not any("Top" in (t, d) for t, d, x, y in nodes()), "and is Home again")
                adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} PAPER"); restart(); island("Home"); time.sleep(6); tap_text("Novels", exact=True); time.sleep(4); plugin(one); time.sleep(25)
                picker(); press("One look", 3, top=0.5)
                # swiping on the pictures themselves, nothing in between
                def snap(n): sh(f"adb exec-out screencap -p > {f}/{n}.png")
                for k in range(6): adb(f"shell input swipe {int(w*0.85)} {int(h*0.72)} {int(w*0.35)} {int(h*0.72)} 500"); time.sleep(1.2); snap(f"z{k}_swipe")
                ok(any(t == "Mirror" for t, d, x, y in nodes()), "swiping reaches the last look")
                for k in range(6): adb(f"shell input swipe {int(w*0.25)} {int(h*0.72)} {int(w*0.85)} {int(h*0.72)} 300"); time.sleep(0.7)
                snap("z9_back"); ok(strip("Real books"), "Real books"); shot(f, "w7_books"); press("Use this", 4); press("Done", 8); shot(f, "y1_shelf"); slide(0.5, 0.8, 0.5, 0.35); time.sleep(4); shot(f, "y2_shelf")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "speed95":
                def log(tag):
                    t = adb("logcat -d -v time -s MugiSpeed:I"); print(f"==== {tag}\n" + t, flush=True); adb("logcat -c")
                    open(f"{f}/speed.txt", "a").write(f"==== {tag}\n{t}\n")
                def ask(q):
                    open("/tmp/q.sh", "w").write(f'sqlite3 /data/data/$1/databases/tachiyomi.db "{q}"\n'); adb("push /tmp/q.sh /data/local/tmp/q.sh"); return (adb(f"shell sh /data/local/tmp/q.sh {PKG}") or "").strip()
                os.makedirs(f, exist_ok=True); island("Home"); time.sleep(5); tap_text("Novels", exact=True); time.sleep(35); shot(f, "s0_home"); log("home")
                for i, name in sites.real:
                    before = set(ask("select distinct source from mangas").split())
                    had = int(ask("select coalesce(max(_id),0) from mangas") or 0); got = False
                    for _ in range(6):
                        at = [(x, y) for t, d, x, y in nodes() if name in (t, d) and y < h * 0.3]
                        if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); got = True; break
                        adb(f"shell input swipe {int(w*0.85)} {int(h*0.145)} {int(w*0.35)} {int(h*0.145)} 300"); time.sleep(1)
                    print("OPEN", name, got, flush=True)
                    if not got: left(); continue
                    for s_ in (4, 10): time.sleep(2); shot(f, f"s1_{i}_{s_}s")
                    time.sleep(8); shot(f, f"s1_{i}_late"); log(f"{i} page")
                    new = ask(f"select _id from mangas where _id>{had} order by _id limit 3").split()
                    for b in new[:0]:
                        adb(f"shell am start -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity -a eu.kanade.tachiyomi.SHOW_MANGA --el manga {b}"); time.sleep(5); shot(f, f"s2_{i}_{b}_5s"); time.sleep(20); shot(f, f"s2_{i}_{b}_late"); print("chapters", b, ask(f"select count(*) from chapters where manga_id={b}"), flush=True); log(f"{i} book {b}")
                    at = [(x, y) for t, d, x, y in nodes() if False]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(5); shot(f, f"s3_{i}_5s"); time.sleep(15); shot(f, f"s3_{i}_late"); log(f"{i} chapter")
                    adb(f"shell am force-stop {PKG}"); restart(); island("Home"); time.sleep(6); tap_text("Novels", exact=True); time.sleep(4)
                print("CRASH", adb("logcat -b crash -d")[-3000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "open94":
                # the opening as you see it: from the phone's home screen, twice, and with motion turned off
                adb("logcat -b crash -c")
                def opening(name, secs=26):
                    adb(f"shell am force-stop {PKG}"); adb("shell input keyevent KEYCODE_HOME"); time.sleep(3)
                    sh(f"adb shell screenrecord --time-limit {secs} --bit-rate 12000000 /sdcard/{name}.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1.5)
                    adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1 >/dev/null"); time.sleep(secs + 3)
                    adb(f"pull /sdcard/{name}.mp4 {f}/{name}.mp4"); sh(f"ffmpeg -y -loglevel error -i {f}/{name}.mp4 -vf fps=12,scale=270:-1,tile=12x12 -frames:v 1 {f}/{name}_frames.png")
                    shot(f, name + "_after"); ok(bool(texts()), f"{name}: the app is open after it"); alive(name)
                os.makedirs(f, exist_ok=True)
                opening("open1"); opening("open2")
                adb("shell input keyevent KEYCODE_HOME"); time.sleep(3); adb("shell input swipe 540 1900 540 400 300"); time.sleep(4); shot(f, "launcher")
                adb("shell settings put global animator_duration_scale 0"); opening("open_still"); adb("shell settings put global animator_duration_scale 1")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "home93":
                adb("logcat -b crash -c")
                def tap_desc(name):
                    at = [(x, y) for t, d, x, y in nodes() if d == name and y < h * 0.88]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}")
                    return bool(at)
                def find(name, n=9):
                    for _ in range(n):
                        if any(name in (t, d) and h * 0.1 < y < h * 0.84 for t, d, x, y in nodes()): return True
                        slide(0.5, 0.75, 0.5, 0.4)
                    return False
                def clear(): return [t for t, d, x, y in nodes() if t and h * 0.1 < y < h * 0.85]
                own = 'for F in /data/data/$1/shared_prefs/mugi_home*.xml; do sed -i -e "s#<map */>#<map></map>#" -e "/name=.own./d" -e "s#</map>#<boolean name=\\"own\\" value=\\"true\\" /></map>#" $F; done; rm -f /data/data/$1/shared_prefs/mugi_last_place*.xml\n'
                open("/tmp/own.sh", "w").write(own); adb("push /tmp/own.sh /data/local/tmp/own.sh")
                # the new book page: one book gets a real name, so AniList knows its story and its anime
                def put(q):
                    open("/tmp/q.sh", "w").write(f'sqlite3 /data/data/$1/databases/tachiyomi.db "{q}"\n'); adb("push /tmp/q.sh /data/local/tmp/q.sh"); return (adb(f"shell sh /data/local/tmp/q.sh {PKG}") or "").strip()
                def watched(n):
                    item = '{\\"items\\":[{\\"id\\":\\"anilist:6702\\",\\"type\\":\\"anime\\",\\"name\\":\\"Fairy Tail\\",\\"season\\":1,\\"episode\\":%d,\\"markedAtEpochMs\\":1767200000000}]}' % n
                    item = item.replace('\\"', "&quot;")
                    rows = "".join(f'<string name="watched_payload_{i}">{item}</string>' for i in range(6))
                    open("/tmp/nuvio_watched.xml", "w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>" + rows + "</map>")
                    adb("push /tmp/nuvio_watched.xml /data/local/tmp/nuvio_watched.xml"); open("/tmp/w.sh", "w").write('D=/data/data/$1/shared_prefs\ncp /data/local/tmp/nuvio_watched.xml $D/\nchown $(stat -c %u:%g $D) $D/nuvio_watched.xml\nchmod 660 $D/nuvio_watched.xml\nrestorecon $D/nuvio_watched.xml\n'); adb("push /tmp/w.sh /data/local/tmp/w.sh"); adb(f"shell sh /data/local/tmp/w.sh {PKG}")
                def look(name): adb(f"shell sh /data/local/tmp/look.sh {PKG} {name}")
                def book(i, wait=16):
                    adb(f"shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity -a eu.kanade.tachiyomi.SHOW_MANGA --el manga {i}"); time.sleep(wait)
                def here(*n): return [x for x in n if any(x in (t or "") or x in (d or "") for t, d, _, _ in nodes())]
                adb(f"shell am force-stop {PKG}")
                ids = ["9002", "9001"]; B = ids[1]
                stamp = int(time.time() * 1000)
                def new(i, title, url, author, text, cover, status):
                    print(put(f"insert into mangas(_id,source,url,title,author,artist,description,genre,status,thumbnail_url,favorite,last_update,initialized,viewer,chapter_flags,cover_last_modified,date_added) values ({i},0,'{url}','{title}','{author}','{author}','{text}','Action, Adventure, Comedy, Drama, Ecchi, Fantasy',{status},'{cover}',1,{stamp},1,0,0,{stamp},{stamp});"), flush=True)
                open("/tmp/f.sh", "w").write('for R in /sdcard/MugiRead /sdcard/Tsundoku /sdcard/Documents /sdcard/Documents/MugiRead; do [ -d "$R/local/Alpha Voyage" ] && cp -r "$R/local/Alpha Voyage" "$R/local/Fairy Tail"; done\n'); adb("push /tmp/f.sh /data/local/tmp/f.sh"); adb("shell sh /data/local/tmp/f.sh")
                new(B, "Fairy Tail", "Fairy Tail", "Hiro Mashima", "Cute girl wizard Lucy wants to join the Fairy Tail, a club for the most powerful wizards. But instead, her ambitions land her in the clutches of a gang of unsavory pirates led by a devious magician.", "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/bx30598-KTPZoZpPLDyL.jpg", 2)
                new(ids[0], "Beta Harbor", "Beta Harbor", "Nobody", "A book that AniList does not know.", "", 1)
                for b, n, u in ((B, 545, "Fairy Tail/Chapter 1.cbz"), (ids[0], 3, "Beta Harbor/Chapter 1.cbz")):
                    put(f"insert into chapters(manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_fetch,date_upload) with recursive c(n) as (select 1 union all select n+1 from c where n<{n}) select {b},'{u}','Chapter '||c.n,0,0,0,c.n,{n}-c.n,1700000000000,1700000000000 from c;")
                print("rows", put("select count(*) from chapters; select _id, title from mangas;"), flush=True)
                watched(277); restart(); book(B, 26)
                # its real cover, from what AniList answered
                open("/tmp/c.sh", "w").write("grep -rhaoE 'https:[^ \"]*30598-[A-Za-z0-9]+[.](jpg|png)' /data/data/$1/cache /data/data/$1/files | grep cover | head -1\n"); adb("push /tmp/c.sh /data/local/tmp/c.sh")
                art = (adb(f"shell sh /data/local/tmp/c.sh {PKG}") or "").strip().replace("\\/", "/"); print("art", art, flush=True)
                if art:
                    adb(f"shell am force-stop {PKG}"); put(f"update mangas set thumbnail_url='{art}', cover_last_modified={stamp + 5} where _id={B};"); restart(); book(B, 24)
                # the cover file itself, so the page has a real picture
                print("cover", sh("""curl -s -m 30 -H 'Content-Type: application/json' -d '{"query":"{Media(id:30598){coverImage{extraLarge}}}"}' https://graphql.anilist.co -o /tmp/al.json; python3 -c 'import json;print(json.load(open("/tmp/al.json"))["data"]["Media"]["coverImage"]["extraLarge"])' > /tmp/al.url; curl -s -m 60 -o /tmp/al.jpg "$(cat /tmp/al.url)"; ls -l /tmp/al.jpg; cat /tmp/al.url"""), flush=True)
                if os.path.exists("/tmp/al.jpg") and os.path.getsize("/tmp/al.jpg") > 5000:
                    import hashlib
                    u = open("/tmp/al.url").read().strip(); key = hashlib.md5(u.encode()).hexdigest()
                    adb(f"shell am force-stop {PKG}"); adb("push /tmp/al.jpg /data/local/tmp/al.jpg")
                    open("/tmp/cv.sh", "w").write('D=/data/media/0/Android/data/$1/files/covers\nmkdir -p $D\ncp /data/local/tmp/al.jpg $D/$2\nchown $(stat -c %u:%g $D) $D/$2\nchmod 660 $D/$2\nrestorecon $D/$2\nls -l $D | head -4\n'); adb("push /tmp/cv.sh /data/local/tmp/cv.sh"); print(adb(f"shell sh /data/local/tmp/cv.sh {PKG} {key}"), flush=True)
                    put(f"update mangas set thumbnail_url='{u}', cover_last_modified={stamp + 9} where _id={B};"); restart(); book(B, 24)
                shot(f, "k1_book"); print("WORDS", texts(), flush=True); alive("the book page")
                ok(len(here("Chapters", "Preview", "Library", "More", "Start Ch.")) == 5, "tabs and the bar are there"); ok(bool(here("Whole story")), "the whole story"); ok(bool(here("277 of 328 watched")), "how far in the anime"); ok(bool(here("Ep. 278")), "the next episode")
                ok(tap_desc("All episodes"), "the arrow"); time.sleep(5); shot(f, "k2_episodes"); print("EP", texts(), flush=True); ok(bool(here("Season 3")), "the seasons"); back(); time.sleep(3)
                slide(0.5, 0.75, 0.5, 0.35); time.sleep(2); shot(f, "k3_chapters"); ok(bool(here("545 chapters")) , "how many chapters"); ok(bool(here("Go to 420")), "where to start after the anime")
                if tap_text("Go to 420", exact=True): time.sleep(5); shot(f, "k4_go"); ok(bool(here("The anime stopped here")), "the line where the anime stopped")
                put(f"update chapters set read=1 where manga_id={B} and chapter_number<=420; update chapters set last_page_read=7 where manga_id={B} and chapter_number=421;")
                adb(f"shell am force-stop {PKG}"); restart(); book(B, 20); shot(f, "k5_reading"); print("READ", texts(), flush=True); ok(bool(here("You are here")), "opens at your chapter"); ok(bool(here("Continue")), "Continue")
                adb(f"shell input tap {int(w * 0.9)} {int(h * 0.825)}"); time.sleep(5)  # the arrow back to the top
                time.sleep(2); ok(tap_desc("Show your reading"), "the switch is there"); time.sleep(3); shot(f, "k5_switch"); print("SWITCH", texts(), flush=True); ok(bool(here(" left")), "how far you read"); ok(tap_desc("Show the anime"), "switch back"); time.sleep(3); ok(bool(here("277 of 328 watched")), "the anime again")
                for t in ("Story", "Preview", "Reviews"):
                    tap_text(t, exact=True); time.sleep(8); shot(f, "k6_" + t.lower()); alive(t)
                tap_text("Chapters", exact=True); time.sleep(3); tap_text("More", exact=True); time.sleep(4); shot(f, "k7_more"); back(); time.sleep(2)
                if tap_text("Friends", exact=True): time.sleep(4); shot(f, "k8_friends"); back(); time.sleep(2)
                adb(f"shell am force-stop {PKG}"); put(f"update chapters set read=0, last_page_read=0 where manga_id={B};"); watched(119); restart(); book(B, 24); shot(f, "l1_half"); ok(bool(here("119 of 175 watched")), "in the middle of a season")
                slide(0.5, 0.75, 0.5, 0.35); time.sleep(2); ok(tap_text("Find my spot", exact=True), "Find my spot is offered"); time.sleep(14); shot(f, "l2_find"); print("FIND", texts(), flush=True); ok(bool(here("Did you see this in the anime?")), "it asks")
                for k in range(3):
                    tap_text("Yes, I saw it", exact=True); time.sleep(5)
                shot(f, "l3_next"); tap_text("Not yet", exact=True); time.sleep(5); shot(f, "l4_found"); ok(bool(here("Found it")), "it found the spot"); back(); time.sleep(3); shot(f, "l5_after"); alive("Find my spot")
                adb(f"shell am force-stop {PKG}"); watched(277); look("PAPER"); restart(); book(B, 24); shot(f, "m1_paper"); slide(0.5, 0.75, 0.5, 0.35); time.sleep(2); shot(f, "m2_paper_chapters"); ok(tap_desc("All episodes") or True, "x"); alive("Paper")
                adb(f"shell am force-stop {PKG}"); look("BOOK"); restart(); book(ids[0], 20); shot(f, "m3_unknown"); ok(bool(here("Not started")), "a book without an anime shows your reading"); ok(not here("Show your reading"), "nothing to switch to"); alive("a book nobody knows")
                # search: the whole story under the book
                adb(f"shell \"am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity -a eu.kanade.tachiyomi.SEARCH --es query 'Fairy Tail'\""); time.sleep(14); shot(f, "o1_search_all")
                tap_text("Local source", exact=True); time.sleep(16); shot(f, "o2_search_story"); print("SEARCH", texts(), flush=True); ok(any("books in this story" in t for t in texts()), "search shows the whole story"); alive("search")
                print("CRASH1", adb("logcat -b crash -d")[-6000:], flush=True)
                adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/own.sh {PKG}"); restart(); island("Home"); time.sleep(12)
                at = [(x, y) for t, d, x, y in nodes() if t == "Novels" and y < h * 0.2]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(10)
                shot(f, "n0_novels")
                top = [(x, y) for t, d, x, y in nodes() if (d or "") == "Lantern Reads" or t == "Lantern Reads"]
                if top:
                    adb(f"shell input tap {top[0][0]} {top[0][1]}"); time.sleep(25); find("Popular and new today"); time.sleep(3); shot(f, "n1_plugin_rows"); find("Popular this week, everywhere"); shot(f, "n2_plugin_rows"); print("ROWS", texts(), flush=True); ok(bool(here("Popular this week, everywhere", "Popular and new today")), "rows from everywhere on a plugin"); alive("plugin rows")
                    for _ in range(8): slide(0.5, 0.35, 0.5, 0.8)
                    at = [(x, y) for t, d, x, y in nodes() if (d or "") == "Home" and y < h * 0.3]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(8)
                def side(word):
                    at = [(x, y) for t, d, x, y in nodes() if (d or t or "").startswith(word) and h * 0.05 < y < h * 0.2]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(8)
                def add(tracker, name, pic):
                    find("Add a row"); tap_desc("Add a row"); time.sleep(14)
                    if pic: shot(f, pic + "_circles")
                    ok(tap_text(tracker, exact=True), f"{tracker} is there"); time.sleep(5)
                    if pic: shot(f, pic + "_lists")
                    at = [(x, y) for t, d, x, y in nodes() if t == name and y < h * 0.88]
                    if at: adb(f"shell input tap {at[-1][0]} {at[-1][1]}")
                    time.sleep(12); got = clear(); print("ROW", tracker, name, got, flush=True)
                    ok(bool(at) and "Nothing here right now" not in got and any(any(k in t for k in ("1st", "2nd", "3rd", "%")) for t in got), f"{tracker}, {name}: books came"); shot(f, f"{pic or 'x'}_{tracker.lower()}_{name.split()[0].lower()}"); alive(f"{tracker} {name}")
                add("MyAnimeList", "Top rated", "a"); add("MangaUpdates", "Popular this week", ""); add("Kitsu", "Most read", "")
                at = [(x, y) for t, d, x, y in nodes() if t == "1st" or (t or "").endswith(" 1st")]
                if at:
                    adb(f"shell input tap {at[0][0]} {at[0][1] - int(h * 0.06)}"); time.sleep(8); shot(f, "b_book"); ok(any("has no chapters" in t for t in texts()), "a book asks your sources"); back(); time.sleep(3)
                at = [(x, y) for t, d, x, y in nodes() if t == "All" and h * 0.1 < y < h * 0.8]
                if at:
                    adb(f"shell input tap {at[-1][0]} {at[-1][1]}"); time.sleep(8); slide(0.5, 0.75, 0.5, 0.2); slide(0.5, 0.75, 0.5, 0.2); time.sleep(5); shot(f, "c_all"); alive("the whole list"); back(); time.sleep(3)
                for _ in range(8): slide(0.5, 0.35, 0.5, 0.8)
                adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} SAKURA"); restart(); time.sleep(8); find("MangaUpdates"); time.sleep(6); shot(f, "e_light"); alive("after a restart")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "home91":
                adb("logcat -b crash -c")
                open("/tmp/head.sh", "w").write('for F in $(ls /data/data/$1/shared_prefs/mugi_head*.xml); do echo "<?xml version=\'1.0\' encoding=\'utf-8\' standalone=\'yes\' ?><map><string name=\\"look\\">$2</string></map>" > $F; chown $(stat -c %u:%g /data/data/$1/shared_prefs) $F; chmod 660 $F; done; ls /data/data/$1/shared_prefs | grep mugi_head\n'); adb("push /tmp/head.sh /data/local/tmp/head.sh")
                def there(name, top=0.05, low=0.3): return [(x, y) for t, d, x, y in nodes() if (d or t or "").startswith(name) and h * top < y < h * low]
                def press(name, wait=6, low=0.3):
                    at = there(name, low=low)
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(wait)
                    return bool(at)
                def head(look, theme="BOOK"): adb(f"shell am force-stop {PKG}"); print("head", adb(f"shell sh /data/local/tmp/head.sh {PKG} {look}"), adb(f"shell sh /data/local/tmp/look.sh {PKG} {theme}")[:0], flush=True); restart(); time.sleep(6)
                island("Home"); time.sleep(6); press("Novels", 10); shot(f, "a0_glass_home"); alive("Home"); ok(there("Manga") and there("Novels"), "both words are there")
                ok(press("Lantern Reads", 12), "a plugin opens"); shot(f, "a1_glass_plugin"); ok(there("Manga") and there("Novels"), "both words with a plugin open")
                ok(press("Manga", 10), "to Manga, with a plugin open"); shot(f, "a2_manga"); alive("the other side"); ok(press("Novels", 9), "back to Novels"); shot(f, "a3_back"); ok("Trending" in texts(), "the plugin that was open is open again")
                top_menu(); shot(f, "a4_menu"); ok(tap_text("Change this page", exact=True), "Change this page"); time.sleep(4)
                for _ in range(8):
                    if any(t == "Top of the page" and y < h * 0.4 for t, d, x, y in nodes()): break
                    slide(0.5, 0.75, 0.5, 0.5)
                time.sleep(3); shot(f, "b0_choose"); ok(tap_text("Plugins as circles", exact=True), "Round"); time.sleep(2); shot(f, "b1_round_picked"); tap_text("Done", exact=True); time.sleep(5); shot(f, "b2_round_plugin"); alive("Round")
                press("Home", 8); shot(f, "b3_round_home")
                at = there("Harbor Novels"); before = [d for t, d, x, y in sorted(nodes(), key=lambda n: n[2]) if h * 0.1 < y < h * 0.25 and d]
                if at:
                    X, Y = at[0]; adb(f"shell input motionevent DOWN {X} {Y}"); time.sleep(1.2)
                    for k in range(1, 9): adb(f"shell input motionevent MOVE {X + int(w * 0.26 * k / 8)} {Y}")
                    shot(f, "b4_dragging"); adb(f"shell input motionevent UP {X + int(w * 0.26)} {Y}"); time.sleep(3)
                    after = [d for t, d, x, y in sorted(nodes(), key=lambda n: n[2]) if h * 0.1 < y < h * 0.25 and d]; print("order", before, after, flush=True); ok(before != after, "a circle can be moved"); shot(f, "b5_moved")
                adb(f"shell input swipe {int(w*0.85)} {Y if at else int(h*0.17)} {int(w*0.3)} {Y if at else int(h*0.17)} 600"); time.sleep(3); shot(f, "b6_round_next")
                head("BOOK"); shot(f, "c0_book_home"); press("Lantern Reads", 10); shot(f, "c1_book_plugin"); alive("Book colors")
                for look, theme in (("ROUND", "SAKURA"), ("GLASS", "PAPER"), ("BOOK", "MIST"), ("GLASS", "COLOR")): head(look, theme); shot(f, f"d_{look.lower()}_{theme.lower()}"); alive(look + theme)
                slide(0.5, 0.7, 0.5, 0.3); shot(f, "e0_scrolled")
                for _ in range(4): slide(0.5, 0.35, 0.5, 0.75)
                shot(f, "e1_back_up"); ok(there("Manga") and there("Novels"), "the top is back"); press("AniList", 14); shot(f, "e2_anilist"); alive("AniList")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "home90":
                adb("logcat -b crash -c")
                def tap_desc(name):
                    at = [(x, y) for t, d, x, y in nodes() if d == name and y < h * 0.88]
                    if at: adb(f"shell input tap {at[0][0]} {at[0][1]}")
                    return bool(at)
                def find(name, n=7):
                    for _ in range(n):
                        if any(name in (t, d) and h * 0.1 < y < h * 0.84 for t, d, x, y in nodes()): return True
                        slide(0.5, 0.75, 0.5, 0.4)
                    return False
                # your own Home, set in its file: tapping Home twice opens the search
                own = 'for F in /data/data/$1/shared_prefs/mugi_home*.xml; do sed -i -e "s#<map */>#<map></map>#" -e "/name=.own./d" -e "s#</map>#<boolean name=\\"own\\" value=\\"true\\" /></map>#" $F; done; rm -f /data/data/$1/shared_prefs/mugi_last_place*.xml; ls /data/data/$1/shared_prefs | grep mugi_home; cat /data/data/$1/shared_prefs/mugi_home*.xml | head -c 900\n'
                open("/tmp/own.sh", "w").write(own); adb("push /tmp/own.sh /data/local/tmp/own.sh")
                # a novel plugin's page for the first time
                adb(f"shell am force-stop {PKG}"); adb(f"shell rm -f /data/data/{PKG}/shared_prefs/mugi_source_pages*.xml /data/data/{PKG}/shared_prefs/mugi_front_rows*.xml /data/data/{PKG}/shared_prefs/mugi_last_place*.xml"); restart(); island("Home"); time.sleep(20)
                print("ASK ---- open Lantern Reads", flush=True); ok(top_tap("Lantern Reads"), "a novel plugin"); time.sleep(3); shot(f, "a0_plugin_3s"); time.sleep(6); shot(f, "a1_plugin_9s"); alive("a novel plugin")
                adb(f"shell am force-stop {PKG}"); print("own", adb(f"shell sh /data/local/tmp/own.sh {PKG}"), flush=True); restart(); island("Home"); time.sleep(12); shot(f, "b0_own"); ok(find("Add a row"), "the line with the +"); shot(f, "b1_line")
                ok(tap_desc("Add a row"), "+ can be tapped"); time.sleep(9); shot(f, "b2_round"); ok("Top rated" in texts() and "Finished" in texts(), "six kinds")
                ok(tap_text("Popular", exact=True), "Popular"); time.sleep(8); shot(f, "b3_added"); ok("Add a row" in [d for t, d, x, y in nodes()] or find("Add a row"), "the line is under the new row"); alive("a row added")
                find("Add a row"); tap_desc("Add a row"); time.sleep(4); ok(tap_text("A genre", exact=True), "A genre"); time.sleep(5); shot(f, "b4_genres"); ok("Which genre?" in texts(), "which genre")
                g = [(x, y) for t, d, x, y in nodes() if t == "Fantasy" and y < h * 0.88]
                if g: adb(f"shell input tap {g[-1][0]} {g[-1][1]}")
                ok(bool(g), "Fantasy"); time.sleep(8); shot(f, "b5_genre_added"); alive("a genre added")
                for _ in range(8):
                    at = [(x, y) for t, d, x, y in nodes() if t == "Popular" and h * 0.1 < y < h * 0.75]
                    if at: break
                    slide(0.5, 0.4, 0.5, 0.6)
                if at:
                    adb(f"shell input swipe {at[0][0]} {at[0][1]} {at[0][0]} {at[0][1]} 900"); time.sleep(3); shot(f, "b6_hold"); ok(tap_text("Where it is from", exact=True), "Where it is from"); time.sleep(3); shot(f, "b7_places")
                    ok(tap_text("Harbor Novels", exact=True), "one plugin"); time.sleep(8); shot(f, "b8_from_one"); alive("from one plugin")
                find("Add a row"); tap_desc("Add a row"); time.sleep(3); back(); time.sleep(2); ok("Top rated" not in texts(), "back closes it"); shot(f, "b9_closed")
                adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} SAKURA"); restart(); time.sleep(8); find("Add a row"); tap_desc("Add a row"); time.sleep(6); shot(f, "c0_light"); alive("the end")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "home89":
                open("/tmp/sty.sh", "w").write('for F in /data/data/$1/shared_prefs/mugi_row_styles*.xml; do\necho "<?xml version=\'1.0\' encoding=\'utf-8\' standalone=\'yes\' ?><map><string name=\\"pick\\">$2</string></map>" > $F\nchown $(stat -c %u:%g /data/data/$1/shared_prefs) $F\nchmod 660 $F\ndone\n')
                adb("push /tmp/sty.sh /data/local/tmp/sty.sh"); adb("logcat -b crash -c")
                def pick(name, theme="BOOK"):
                    adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/sty.sh {PKG} {name}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} {theme}"); restart()
                def plugin():
                    for _ in range(4):
                        if "Trending" in texts(): return True
                        top_tap("Lantern Reads"); time.sleep(9)
                    return "Trending" in texts()
                island("Home"); time.sleep(15); ok(plugin(), "a plugin's page"); time.sleep(8); adb(f"shell am force-stop {PKG}"); restart(); time.sleep(10); shot(f, "t01_last_place"); ok("Trending" in texts(), "it opens with the plugin you had open"); alive("last place")
                top_menu(); tap_text("Change this page", exact=True); time.sleep(4)
                for _ in range(7):
                    if any(t == "Row style" and y < h * 0.4 for t, d, x, y in nodes()): break
                    slide(0.5, 0.75, 0.5, 0.5)
                time.sleep(6); shot(f, "t02_recommended"); at = [(x, y) for t, d, x, y in nodes() if t == "Collector + Manga panels"]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(3)
                shot(f, "t03_picked"); tap_text("Make your own", exact=True); time.sleep(4); shot(f, "t04_own"); tap_text("Done", exact=True); time.sleep(5); shot(f, "t05_pair_0")
                for k in (1, 2): slide(0.5, 0.75, 0.5, 0.33); time.sleep(3); shot(f, f"t05_pair_{k}")
                for name in ("CARDS", "DEPTH", "MIXED", "BOOKS", "TILES", "ARCHES+MIRROR", "POSTERS+TILES"):
                    pick(name); time.sleep(12); k = name.lower().replace("+", "_")
                    for n in range(3): shot(f, f"u_{k}_{n}"); slide(0.5, 0.75, 0.5, 0.33); time.sleep(3)
                    alive(name)
                pick("DEPTH"); time.sleep(10); slide(0.75, 0.3, 0.3, 0.3); shot(f, "w_depth_swiped"); alive("3D swiped")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "home88":
                # by place, not by name: the word reader of this phone gives up on some pages
                def at(x, y, wait=4): adb(f"shell input tap {int(w*x)} {int(h*y)}"); time.sleep(wait)
                def tab(n): at((0.14, 0.32, 0.5, 0.68, 0.86)[n], 0.905, 8)
                def look(pic): shot(f, pic); print(pic, words()[:200], flush=True)
                # each section opens its own pages, so phones can share them. Its names go after a colon: home88:downloads
                def fresh(where="Home"): adb(f"shell am force-stop {PKG}"); restart(); island(where); time.sleep(12)
                share("home", "pages", "light", "downloads", "plugins")
                adb("logcat -b crash -c")
                if section("downloads"):
                    tab(1)
                    for y in (0.29, 0.415, 0.54): at(0.9, y, 2)
                    tab(3); look("r01_settings")
                    for _ in range(3):
                        if "Data & App" in texts(): break
                        slide(0.5, 0.7, 0.5, 0.45)
                    tap_text("Data & App", exact=True); time.sleep(4); look("r01b_data")
                    ok(tap_text("Download queue", exact=True) or tap_text("Downloading now", exact=True) or tap_text("Queue", exact=True), "Download queue"); time.sleep(5); look("r02_downloads"); alive("Downloads")
                    grip = [(x, y) for t, d, x, y in nodes() if "move" in (d or "").lower() or "drag" in (d or "").lower()]; print("grips", grip, flush=True)
                    if len(grip) > 1: slide(grip[0][0] / w, grip[0][1] / h, grip[0][0] / w, grip[1][1] / h + 0.05); look("r03_dragged"); alive("dragging")
                    at(0.14, 0.905, 6); look("r04_home_from_downloads"); alive("the bar")
                if section("pages"):
                    fresh("Library")
                    tab(2); look("q01_library"); at(0.91, 0.108); look("q02_library_menu"); print("CPU", adb(f"shell top -b -n 1 -m 5")[-600:], flush=True)
                    t = [(x, y) for t, d, x, y in nodes() if t == "Change this page"]; at(*((t[0][0] / w, t[0][1] / h) if t else (0.7, 0.2)), 5); look("q03_library_change")
                    for k, n in enumerate(("Covers", "Theme")): tap_text(n, exact=True); time.sleep(3); look(f"q04_library_{k}")
                    back(); time.sleep(3); look("q05_library_after"); tab(1); look("q06_updates"); at(0.91, 0.108); look("q07_updates_menu")
                    if tap_text("Change this page", exact=True): time.sleep(4); look("q08_updates_change"); back(); time.sleep(3)
                    at(0.91, 0.108)
                    if tap_text("Downloads", exact=True) or tap_text("Download queue", exact=True): time.sleep(5); look("q09_downloads"); alive("Downloads"); at(0.14, 0.905, 6); look("q10_from_downloads")
                    tab(0); at(0.79, 0.108, 9); look("q11_friends"); alive("Friends"); back(); time.sleep(3); look("q12_back_home")
                if section("home"):
                    fresh(); time.sleep(13); shot(f, "m01_home"); print("home", words()[:600], flush=True); alive("Home")
                    ok("For you" in texts(), "picks for you on Home")
                    at = [(x, y) for t, d, x, y in nodes() if t == "For you" and y < h * 0.8]
                    if at:
                        adb(f"shell input swipe {at[0][0]} {at[0][1]} {at[0][0]} {at[0][1]} 900"); time.sleep(3); shot(f, "m03_row_menu"); ok("Hide this row" in texts() and "Move down" in texts(), "holding a name opens its menu")
                        tap_text("How it looks", exact=True); time.sleep(2); shot(f, "m03b_looks"); fresh(); at = [(x, y) for t, d, x, y in nodes() if t == "For you" and y < h * 0.8]
                        x, y = int(w * 0.3), at[0][1] + int(h * 0.09); adb(f"shell input swipe {x} {y} {x} {y} 900"); time.sleep(3); shot(f, "m04_hold_book"); ok("Not for me" in texts(), "holding a pick"); tap_text("Not for me", exact=True); time.sleep(3); shot(f, "m05_after_no")
                        adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(9); shot(f, "m06_all_picks")
                    fresh(); top_menu(); shot(f, "m07_menu"); ok(tap_text("Change this page", exact=True), "Change this page"); time.sleep(4); shot(f, "m08_change")
                    at = [(x, y) for t, d, x, y in nodes() if t == "Popular now"]
                    if at: adb(f"shell input tap {int(w*0.9)} {at[0][1]}"); time.sleep(2); shot(f, "m09_one_off"); tap_text("Just updated", exact=True); time.sleep(2); shot(f, "m09b_peek")
                    for _ in range(4): slide(0.5, 0.75, 0.5, 0.35)
                    shot(f, "m10_themes"); back(); time.sleep(3); shot(f, "m11_undone"); ok("Change this page" not in texts(), "back closes it"); alive("Change this page")
                if section("plugins"):
                    fresh(); ok(top_tap("Lantern Reads"), "a source's page"); time.sleep(14)
                    for _ in range(5): swipe(0.62)
                    shot(f, "n08_swiped"); top_menu(); tap_text("Change this page", exact=True); time.sleep(4); shot(f, "n09_change"); tap_text("Done", exact=True); time.sleep(2); alive("a source")
                    for name in ("Harbor Novels", "AniList"):
                        if top_tap(name): time.sleep(15); shot(f, f"n10_{name[:4]}"); slide(0.5, 0.75, 0.5, 0.3); shot(f, f"n11_{name[:4]}"); slide(0.5, 0.35, 0.5, 0.8)
                if section("light"):
                    for name in ("SAKURA", "PAPER"):  # paper last: falling petals hide the words from what follows
                        adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} {name}"); restart(); island("Home"); time.sleep(14); shot(f, f"o01_{name.lower()}"); slide(0.5, 0.75, 0.5, 0.3); shot(f, f"o02_{name.lower()}")
                    island("Updates"); time.sleep(5); shot(f, "o02b_updates_light"); island("Home"); time.sleep(4)
                    top_menu(); tap_text("Change this page", exact=True); time.sleep(4); shot(f, "o03_change_light"); tap_text("Done", exact=True); time.sleep(2)
                    together("By source"); time.sleep(12); shot(f, "o04_by_source"); together("Your own"); time.sleep(4); shot(f, "o05_own"); alive("the end")
                print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            if os.environ.get("MUGI_ONLY") == "fin87":
                adb("logcat -b crash -c"); island("Library"); time.sleep(6); style("3D", "j00_3d")
                slide(0.7, 0.33, 0.25, 0.33); shot(f, "j01_3d_slid"); ok("2 / " in words() or "3 / " in words(), "a slow slide turns the 3D covers")
                slide(0.7, 0.33, 0.25, 0.33); shot(f, "j02_3d_again"); adb(f"shell input tap {int(w*0.12)} {int(h*0.33)}"); time.sleep(4); shot(f, "j03_3d_tapped"); print(words()[:200], flush=True)
                island("Home"); time.sleep(8); top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Your own", exact=True); time.sleep(1); tap_text("Off", exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(5); alive("your own Home, no card")
                ok(tap_text("Popular", exact=True), "Popular"); time.sleep(9); shot(f, "j04_preview"); tap_text("Add to Home", exact=True); time.sleep(8); shot(f, "j05_one_row"); alive("one row")
                for k, name in enumerate(("Harbor Novels", "Quill House")):
                    for _ in range(3):
                        if "Add another row" in texts(): break
                        slide(0.5, 0.7, 0.5, 0.3)
                    if tap_text("Add another row", exact=True): time.sleep(4); tap_text("Just updated", exact=True); time.sleep(4); tap_text(name, exact=True); time.sleep(8); tap_text("Add to Home", exact=True); time.sleep(8)
                    shot(f, f"j06_rows_{k}"); alive(f"row {k + 2}")
                for r in range(3):
                    slide(0.5, 0.72, 0.5, 0.25); slide(0.5, 0.72, 0.5, 0.25); shot(f, f"j07_down_{r}")
                    for n in range(3): slide(0.5, 0.45, 0.5, 0.78); shot(f, f"j08_up_{r}{n}")
                    time.sleep(1); t = texts(); ok("Popular" in t and any(q == "Popular" and y < h * 0.45 for q, d, x, y in nodes()), "Home is there after going back to the top")
                alive("scrolling"); print("CRASH", adb("logcat -b crash -d")[-6000:], flush=True); return
            short = os.environ.get("MUGI_ONLY") == "last87"
            island("Library"); time.sleep(6); style("3D", "g00_3d"); swipe(0.33); shot(f, "g00b_3d_next"); swipe(0.33); shot(f, "g00c_3d_third"); ok("1 / " not in words(), "the 3D covers turn")
            island("Home"); time.sleep(10); print("row", row(), flush=True); ok(top_tap("Lantern Reads"), "the source is in the row"); time.sleep(14); shot(f, "g01_source"); ok("All" in texts(), "a source's page shows its rows")
            swipe(0.27); shot(f, "g02_next_card"); up(); shot(f, "g03_down"); up(2); shot(f, "g04_more"); down(6)
            if not short:
                shot(f, "g05_back_up"); ok("Trending" in texts(), "back at the top")
                adb(f"shell am force-stop {PKG}"); restart(); island("Home"); time.sleep(8); top_tap("Lantern Reads"); time.sleep(4); shot(f, "g05b_second_time"); ok("Latest updates" in texts(), "its rows are there again right away"); time.sleep(8)
                # hold a plugin at the right edge for four seconds, then at the left one
                y = int(h * 0.165)
                def me(n): adb(f"shell input motionevent {n}")
                def hold(name, stops, pics):
                    at = [x for d, x in row() if d.startswith(name)]
                    if not at: ok(False, f"{name} is in the row"); return
                    me(f"DOWN {at[0]} {y}"); time.sleep(1.2); was = at[0]
                    for (to, wait), pic in zip(stops, pics):
                        for k in range(1, 7): me(f"MOVE {was + (int(w*to) - was) * k // 6} {y}")
                        was = int(w * to); time.sleep(wait); shot(f, pic); print(pic, row(), flush=True)
                    me(f"UP {was} {y}"); time.sleep(3)
                adb(f"shell input swipe {int(w*0.85)} {y} {int(w*0.2)} {y} 900"); time.sleep(3); shot(f, "g06_row_next"); print("next", row(), flush=True)
                adb(f"shell input swipe {int(w*0.2)} {y} {int(w*0.9)} {y} 900"); time.sleep(3); first = row(); print("first", first, flush=True)
                hold("AniList", [(0.97, 4)], ["g07_hold_right"]); shot(f, "g07b_let_go"); now = row(); print("after", now, flush=True); ok(any(d.startswith("AniList") for d, x in now), "it's in sight after you let go")
                hold("AniList", [(0.02, 4)], ["g08_hold_left"]); shot(f, "g08b_let_go"); now = row(); print("after", now, flush=True); ok(any(d.startswith("AniList") for d, x in now) and any(d == first[1][0] for d, x in now), "and back at the start")
                if top_tap("AniList"): time.sleep(16); shot(f, "g09_anilist"); up(); shot(f, "g10_anilist_down"); down()
            else: adb(f"shell am force-stop {PKG}"); restart(); island("Home"); time.sleep(8)
            top_tap("Lantern Reads"); time.sleep(8); ok(tap_text("All", exact=True), "All opens the list"); time.sleep(12); shot(f, "g11_all_cards")
            def desc(start):
                at = [(x, y2) for t, d, x, y2 in nodes() if (d or "").startswith(start)]
                if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(5)
                return bool(at)
            ok(desc("Cards."), "the look button"); shot(f, "g12_all_covers"); desc("Covers."); shot(f, "g13_all_list"); up(); shot(f, "g13b_all_list_down"); desc("List."); down(2)
            ok(desc("Search this list"), "search"); shot(f, "g14_all_search"); tags = [t for t, d, x, y2 in nodes() if t and h * 0.15 < y2 < h * 0.5]; print("tags", tags, flush=True)
            adb("shell input text harb"); time.sleep(3); back(); time.sleep(1); shot(f, "g15_all_typed"); desc("Close search"); time.sleep(1); back(); time.sleep(3)
            # Search: one source, everywhere, filters
            back(); time.sleep(2); adb(f"shell am force-stop {PKG}"); restart(); island("Home"); time.sleep(8); top_tap("Lantern Reads"); time.sleep(8)
            ok(desc("Search Lantern Reads"), "Search opens from a source"); time.sleep(5); back(); time.sleep(2); shot(f, "h01_search_open")
            field = [(x, y2) for t, d, x, y2 in nodes() if t == "Name or tag"]
            if field: adb(f"shell input tap {field[0][0]} {field[0][1]}"); time.sleep(2)
            adb("shell input text har"); time.sleep(1); adb("shell input keyevent 66"); time.sleep(9); shot(f, "h02_search_cards"); ok("Read" in texts() and any("books" in t for t in texts()), "it finds books and offers Read")
            desc("Cards."); shot(f, "h03_search_covers"); desc("Covers."); shot(f, "h04_search_list"); desc("List.")
            ok(tap_text("Search all sources", exact=True), "Search all sources"); time.sleep(4); shot(f, "h05_no_pins"); ok(tap_text("Search all of them", exact=True), "no pins: a way on, not a blank page"); time.sleep(18); shot(f, "h05b_search_all"); ok("Looked in" not in words() and any(t == "Harbor Novels" for t in texts()), "the search over all sources finishes")
            ok(desc("Filters"), "filters"); shot(f, "h06_filters"); ok("Only plugins with results" in texts(), "the filter sheet"); back(); time.sleep(2)
            tap_text("All", exact=True); time.sleep(1); at = [(x, y2) for t, d, x, y2 in nodes() if t == "Lantern Reads" and h * 0.1 < y2 < h * 0.25]
            if at: adb(f"shell input tap {at[0][0]} {at[0][1]}"); time.sleep(6)
            ok(tap_text("Read", exact=True), "Read"); time.sleep(12); shot(f, "h07_read"); back(); time.sleep(2); back(); time.sleep(2)
            # your own Home, up and down: the page must not fall off the screen
            adb(f"shell am force-stop {PKG}"); restart(); island("Home"); time.sleep(6); top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Your own", exact=True); time.sleep(1); tap_text("Off", exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(5); shot(f, "h08_home_own")
            up()
            if tap_text("Popular", exact=True): time.sleep(8); tap_text("Add to Home", exact=True); time.sleep(6)
            for k in range(3):
                if tap_text("Add another row", exact=True): time.sleep(3); tap_text("Just updated", exact=True); time.sleep(3); tap_text(("Harbor Novels", "Quill House", "Lantern Reads")[k], exact=True); time.sleep(7); tap_text("Add to Home", exact=True); time.sleep(6); up()
            shot(f, "h09_home_rows"); sh("adb shell screenrecord --time-limit 40 --bit-rate 4000000 /sdcard/home87.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1)
            for _ in range(2): up(1); down(1); time.sleep(2)
            time.sleep(12); adb(f"pull /sdcard/home87.mp4 {f}/home87.mp4"); shot(f, "h10_home_top"); ok("Popular" in texts(), "the first row is there at the top")
            adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} PAPER"); restart(); island("Home"); time.sleep(8); top_tap("Lantern Reads"); time.sleep(12); shot(f, "g16_paper")
            tap_text("All", exact=True); time.sleep(8); shot(f, "g17_paper_all")
            back(); time.sleep(2); island("Settings"); time.sleep(5); shot(f, "i01_paper_settings"); island("Library"); time.sleep(6); shot(f, "i02_paper_library")
            adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} BOOK"); restart(); island("Settings"); time.sleep(7); shot(f, "i03_settings"); ok("Your books" in texts() or "Library & Reader" in texts(), "Settings opens")
            tap_text("Library & Reader", exact=True); time.sleep(4); tap_text("Appearance & layout", exact=True); time.sleep(5); shot(f, "i04_themes"); ok("Sakura" in texts(), "the themes are there"); back(); time.sleep(2); back(); time.sleep(2)
            island("Library"); time.sleep(6); shot(f, "i05_library"); island("Home"); time.sleep(8); top_tap("Lantern Reads"); time.sleep(8); shot(f, "i06_source_after")
        if os.environ.get("MUGI_ONLY") in ("plug87", "last87", "fin87", "sort87", "home88", "home89", "home90", "home91", "home93", "open94", "speed95", "rows95"): plugins(lib); return
        if section("3d"):
            style("3D", "c03_3d"); ok("You're on" in words() and "Preview" in words(), "the info card is under the covers"); swipe(0.33); shot(f, "c04_3d_next"); swipe(0.33); shot(f, "c04b_3d_third")
        if section("poster"):
            style("Poster", "c05_poster"); swipe(0.33); shot(f, "c06_poster_next")
        if section("list"):
            style("List", "c07_list"); ok("Continue Reading" in words(), "the list is there")
        if section("spines"):
            style("Spines", "c08_spines"); adb(f"shell input tap {int(w*0.88)} {int(h*0.35)}"); time.sleep(3); shot(f, "c09_spine_out"); swipe(0.33); shot(f, "c09b_spine_swiped")
        if section("card"):
            style("Card", "c10_card")
        for name, st in (("PAPER", "Spines"), ("SAKURA", "Poster"), ("MIST", "List")):
            if not section(name.lower()): continue
            style(st, "c11_x"); adb(f"shell am force-stop {PKG}"); adb(f"shell sh /data/local/tmp/look.sh {PKG} {name}"); restart(); lib(9); shot(f, f"c12_{name.lower()}_{st.lower()}")
        plugins(lib); return
    if os.environ.get("MUGI_ONLY") == "top84":
        # only: the header, with slow drags that stay on the screen (fast ones get lost on this phone)
        def drag(a, b, ms=1200):
            w, h = size(); adb(f"shell input swipe {int(w*0.5)} {int(h*a)} {int(w*0.5)} {int(h*b)} {ms}"); time.sleep(3)
        def has_top():
            return any((d or "").startswith("Search Lantern") for t, d, x, y in nodes())
        left(); tap_text("Lantern Reads", exact=True); time.sleep(10)
        sh("adb shell screenrecord --time-limit 60 --bit-rate 6000000 /sdcard/top84.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1)
        drag(0.75, 0.55); shot(f, "k1_down"); ok(not has_top(), "the header is away after a short drag")
        drag(0.40, 0.75); shot(f, "k2_back"); ok(has_top(), "back with a drag at the very top")
        for _ in range(4): drag(0.75, 0.25, 700)
        shot(f, "k3_far"); up = [(x, y) for t, d, x, y in nodes() if "top" in (d or "").lower() and y > size()[1] * 0.5]; print("up", up, flush=True)
        for _ in range(8): drag(0.35, 0.78, 500)
        shot(f, "k4_back_far"); ok(has_top(), "back by hand from far down")
        for _ in range(4): drag(0.75, 0.25, 700)
        drag(0.75, 0.70, 400); up = [(x, y) for t, d, x, y in nodes() if "top" in (d or "").lower() and y > size()[1] * 0.5]; ok(bool(up), "the up button is there")
        if up: adb(f"shell input tap {up[0][0]} {up[0][1]}"); time.sleep(5)
        shot(f, "k5_up_button"); ok(has_top(), "back with the up button")
        adb(f"pull /sdcard/top84.mp4 {f}/top84.mp4"); return
    if os.environ.get("MUGI_ONLY") == "tab83":
        # only: how far the tabs go when you slide them
        for n, ms in enumerate((300, 600, 900, 900, 1500)):
            w, h = size(); left(); print("before", tabs(), flush=True)
            sh(f"adb shell screenrecord --time-limit 7 --bit-rate 8000000 /sdcard/t{n}.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1.5)
            adb(f"shell input swipe {int(w*0.9)} {int(h*0.153)} {int(w*0.15)} {int(h*0.153)} {ms}"); time.sleep(8)
            adb(f"pull /sdcard/t{n}.mp4 {f}/t{n}.mp4"); shot(f, f"t{n}_{ms}"); print("after", ms, tabs(), flush=True)
        flog(True, "tab83: filmed")
        # the header goes away while you scroll down and comes back at the top (a source, then Home)
        def top_words():
            h = size()[1]; return [t for t, d, x, y in nodes() if t and y < h * 0.2]
        def up_button():
            for t, d, x, y in nodes():
                if "top" in (d or "").lower() and y > size()[1] * 0.5:
                    adb(f"shell input tap {x} {y}"); time.sleep(4); return True
            return False
        left()
        if tap_text("Lantern Reads", exact=True):
            time.sleep(10); shot(f, "h1_source_top"); scroll(700); time.sleep(2); shot(f, "h2_source_down"); print("top now", top_words(), flush=True)
            ok("Lantern Reads" not in top_words(), "in a source the header is away after scrolling down")
            scroll(1200); scroll(1200); scroll(1200); time.sleep(2); shot(f, "h3_source_far"); ok(up_button(), "the up button is there"); shot(f, "h4_source_back")
            ok("Lantern Reads" in top_words(), "it comes back with the up button")
            scroll(700); scroll(-2500); scroll(-2500); time.sleep(2); shot(f, "h5_source_by_hand"); ok("Lantern Reads" in top_words(), "and by hand at the top"); home_tab()
        top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Together", exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(14)
        shot(f, "h6_home_top"); scroll(700); time.sleep(2); shot(f, "h7_home_down"); ok("Novels" not in top_words(), "on Home the header is away after scrolling down")
        scroll(-2500); scroll(-2500); time.sleep(2); shot(f, "h8_home_back"); ok("Novels" in top_words(), "on Home it comes back at the top")
        # a long Library: its end, and the way up
        open("/tmp/m84.sh", "w").write('sqlite3 /data/data/$1/databases/tachiyomi.db "update mangas set favorite=1, date_added=1700000000000 where _id in (select _id from mangas limit 40);"\n')
        adb(f"shell am force-stop {PKG}"); adb("push /tmp/m84.sh /data/local/tmp/m84.sh"); print(adb(f"shell sh /data/local/tmp/m84.sh {PKG}"), flush=True); restart()
        island("Library"); time.sleep(6); tap_text("No thanks", exact=True); time.sleep(2); shot(f, "h9_library")
        for _ in range(9): scroll(1500)
        time.sleep(3); shot(f, "h9_library_end")
        sh(f"adb shell screenrecord --time-limit 9 --bit-rate 8000000 /sdcard/up.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1)
        ok(up_button(), "the up button in the Library"); time.sleep(8); adb(f"pull /sdcard/up.mp4 {f}/up.mp4"); shot(f, "h9_library_up")
        # pull down: a source, then Home
        w, h = size(); island("Home"); time.sleep(5); left()
        for name, where in (("h10_pull_home", None), ("h11_pull_source", "Lantern Reads")):
            if where: tap_text(where, exact=True); time.sleep(9)
            before = len(sites.ASKED) if hasattr(sites, "ASKED") else 0
            sh(f"adb shell screenrecord --time-limit 8 --bit-rate 8000000 /sdcard/{name}.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1)
            adb(f"shell input swipe {w//2} {int(h*0.35)} {w//2} {int(h*0.8)} 700"); time.sleep(9); adb(f"pull /sdcard/{name}.mp4 {f}/{name}.mp4"); shot(f, name)
            print(name, words()[:200], "asked", (len(sites.ASKED) - before) if hasattr(sites, "ASKED") else "?", flush=True)
        # tapping a tab further along: the row stays, and the picked tab is in view
        adb(f"shell input swipe {int(w*0.9)} {int(h*0.153)} {int(w*0.1)} {int(h*0.153)} 1200"); time.sleep(3); print("slid", tabs(), flush=True); shot(f, "h11b_slid")
        if tap_text("Quill House", exact=True):
            time.sleep(6); t9 = tabs(); print("after the tap", t9, flush=True); shot(f, "h11c_tapped"); ok(any(n == "Quill House" and y > h * 0.13 for n, (x, y) in t9), "the tab you tapped stays in view")
        left(); home_tab()
        # the glass slider
        island("Settings"); time.sleep(4); shot(f, "h12_settings"); tap_text("Library & Reader", exact=True); time.sleep(3)
        if not tap_text("Appearance & layout", exact=True): scroll(700); tap_text("Appearance & layout", exact=True)
        time.sleep(4); 
        if "Island glass" not in words(): scroll(900); time.sleep(1)
        shot(f, "h13_appearance"); ok(tap_text("Island glass", exact=True), "Island glass is in the settings"); time.sleep(4); shot(f, "h14_glass_clear"); ok("Clear" in words() and "Done" in words(), "the slider opens on Clear")
        ys = [y for t, d, x, y in nodes() if t == "Crystal clear"]
        y = (ys[-1] if ys else int(h*0.8)) - 60
        for part, pic in ((0.95, "crystal"), (0.42, "frosted"), (0.05, "dark")):
            adb(f"shell input tap {int(w*part)} {y}"); time.sleep(2); shot(f, f"h15_{pic}"); print(pic, words()[:200], flush=True)
        ok("Dark" in words(), "it moves"); return
    ok("Make it yours" in words(), "Home starts empty for new people")
    if tap_text("Popular", exact=True):
        time.sleep(9); shot(f, "e02_quick_row"); ok("This is your row" in words(), "one tap shows the row first")
        ok(tap_text("Add to Home", exact=True), "it can be added"); time.sleep(6)
    shot(f, "e03_home_one_row"); ok("Popular" in words() and "All my sources" in words(), "the row is on Home")
    ok("made-up book" in words(), "the card has its story without opening the book")
    if tap_text("Add another row", exact=True):
        time.sleep(3); shot(f, "e04_what"); tap_text("Just updated", exact=True); time.sleep(4); shot(f, "e05_where")
        tap_text("Harbor Novels", exact=True); time.sleep(8); shot(f, "e06_preview_list"); tap_text("Add to Home", exact=True); time.sleep(8)
    shot(f, "e07_home_two_rows"); ok("Just updated" in words(), "a second row")
    # the list slides
    w, h = size()
    at = [y for t, d, x, y in nodes() if t == "Just updated" and y > h * 0.2]
    if at:
        y = min(at[0] + int(h * 0.12), int(h * 0.72)); was = words()
        adb(f"shell input swipe {int(w*0.8)} {y} {int(w*0.2)} {y} 700"); time.sleep(2); shot(f, "e08_list_slid"); ok(words() != was, "the list slides to the next four")
        for _ in range(4):
            adb(f"shell input swipe {int(w*0.8)} {y} {int(w*0.2)} {y} 700"); time.sleep(1)
        time.sleep(1); shot(f, "e09_list_end"); ok("See everything" in words(), "the last page opens the whole list")
    if hold_desc("Just updated"):
        shot(f, "e10_change_row"); ok("Move up" in words(), "holding a row changes it"); tap_text("Move up", exact=True); time.sleep(1); back(); time.sleep(2); shot(f, "e11_row_moved")
    # a tab before AniList
    left(); t0 = tabs(); print("tabs:", t0, flush=True)
    if len(t0) > 1:
        (n1, (x1, y1)), (n0, (x0, y0)) = t0[1], t0[0]
        adb(f"shell input draganddrop {x1} {y1} {max(4, x0 - 60)} {y1} 2600"); time.sleep(3); shot(f, "e12_tab_before_anilist")
        t1 = tabs(); print("tabs after:", t1, flush=True); ok(t1 and t1[0][0] == n1 and t1[0][1][0] > w * 0.12, "a tab goes before AniList and is whole")
    # one stops answering
    sites.DOWN.add("a")
    ok(top_menu() and tap_text("Check again", exact=True), "Check again is in the menu"); time.sleep(4); shot(f, "e13_checking"); time.sleep(40); shot(f, "e14_checked")
    ok("Not working" in words(), "the broken one is said to be broken"); back(); time.sleep(2)
    left(); time.sleep(1); order = [n for n, _ in tabs()]
    adb(f"shell input swipe {int(w*0.9)} {int(h*0.145)} {int(w*0.1)} {int(h*0.145)} 800"); time.sleep(2); shot(f, "e15_broken_last"); last = tabs()
    print("tabs:", order, last, flush=True); ok(last and last[-1][0] == "Harbor Novels", "it waits at the end")
    sites.DOWN.clear(); top_menu(); tap_text("Check again", exact=True); time.sleep(20); shot(f, "e16_back_again"); ok("Not working" not in words(), "it works again"); back(); left(); time.sleep(1)
    shot(f, "e17_tabs_back"); print("tabs:", tabs(), flush=True); ok("Harbor Novels" in [n for n, _ in tabs()[:3]], "and goes back to its place")
    # Library: hold, drop, why
    adb(f"shell am force-stop {PKG}")
    open("/tmp/save81.sh", "w").write("""sqlite3 /data/data/$1/databases/tachiyomi.db "update mangas set favorite=1, date_added=1700000000000 where _id in (select _id from mangas where title not like 'Delta%' and title not like 'Alpha%' and title not like 'Beta%' and title not like 'Gamma%' limit 6);"\n""")
    adb("push /tmp/save81.sh /data/local/tmp/save81.sh"); print(adb(f"shell sh /data/local/tmp/save81.sh {PKG}"), flush=True)
    restart(); island("Home"); time.sleep(8); shot(f, "e17b_marks")
    # marks: one finished, one caught up, one only saved; and the same books in the other source
    rows = [("Hidden Kite", 2, 1), ("Copper Clock", 1, 1), ("Last Parade", 1, 0)]
    q = "".join(f"update mangas set favorite=1, status={st}, date_added=1700000000000 where _id=(select min(_id) from mangas where title='{t}');"
                f"insert into chapters(manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_fetch,date_upload) select min(_id),'/m83/'||_id,'Chapter 1',{r},0,0,1,0,1700000000000,1700000000000 from mangas where title='{t}';" for t, st, r in rows)
    # beta 85: books you're in the middle of (one of two chapters read)
    for n, r in ((1, 1), (2, 0)):
        q += (f"insert into chapters(manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_fetch,date_upload) select _id,'/m85/'||_id||'/{n}','Chapter {n}',{r},0,0,{n},{n},1700000000000,1700000000000 "
              f"from mangas where favorite=1 and _id%2=0 and title not in ('Hidden Kite','Copper Clock','Last Parade');")
    open("/tmp/m83.sh", "w").write(f'sqlite3 /data/data/$1/databases/tachiyomi.db "{q}"\n')
    adb(f"shell am force-stop {PKG}"); adb("push /tmp/m83.sh /data/local/tmp/m83.sh"); print(adb(f"shell sh /data/local/tmp/m83.sh {PKG}"), flush=True)
    restart(); island("Home"); time.sleep(9); shot(f, "e17c_marks_in_list")
    ok("Finished" in words() and "Caught up" in words() and "In Library" in words(), "the small books in a list say Finished and Caught up")
    for name, pic in (("Harbor Novels", "e17d_marks_in_source"), ("Lantern Reads", "e17e_marks_other_source")):
        if tap_text(name, exact=True):
            time.sleep(9); shot(f, pic); scroll(900); time.sleep(3); shot(f, pic + "_down"); print(pic, words()[:500], flush=True); scroll(-2500); time.sleep(1); home_tab()
    island("Library"); time.sleep(6); tap_text("No thanks", exact=True); time.sleep(2); w83 = words()
    scroll(1100); time.sleep(3); shot(f, "e17g_library_tags_down"); w83 += words(); print("library:", w83[:900], flush=True)
    island("Home"); time.sleep(4); tap_text("AniList", exact=True); time.sleep(5); left()
    for n in range(2):
        w, h = size(); adb(f"shell input swipe {int(w*0.9)} {int(h*0.153)} {int(w*0.15)} {int(h*0.153)} 900"); time.sleep(3); shot(f, f"e17h_slide_{n}"); print("slid", n, tabs(), flush=True)
    ok("Finished" in w83 and "Caught up" in w83 and "Chapter 1 of 1" in w83, "the Library has the tags on the covers")
    ok("Reading" in w83 and "Not started" in w83, "the Library says Reading and Not started")
    open("/tmp/m83b.sh", "w").write('sqlite3 /data/data/$1/databases/tachiyomi.db "update mangas set favorite=0 where title in (\'Hidden Kite\',\'Copper Clock\',\'Last Parade\');"\n')
    adb(f"shell am force-stop {PKG}"); adb("push /tmp/m83b.sh /data/local/tmp/m83b.sh"); adb(f"shell sh /data/local/tmp/m83b.sh {PKG}"); restart()
    island("Library"); time.sleep(5); shot(f, "e18_library")
    books = [(t, x, y) for t, d, x, y in nodes() if t and size()[1] * 0.35 < y < size()[1] * 0.72 and 5 < len(t) < 24 and t != "Set up folders" and "Library" not in t and "Novels" not in t and not re.search(r"\d+ of|Chapter|Resume|Continue|books?$", t)]
    print("books:", books[:8], flush=True)
    tap_text("No thanks", exact=True); time.sleep(2)
    if books:
        name, x, y = books[0]
        adb(f"shell input swipe {x} {y - 60} {x} {y - 60} 900"); time.sleep(3); shot(f, "e19_held")
        ok("Take a break" in words() and "Select" in words(), "holding brings the book forward")
        if tap_text("Drop", exact=True):
            time.sleep(3); shot(f, "e20_why"); ok("What made you stop?" in words(), "it asks why"); tap_text("Slow", exact=True); tap_text("All reasons and your own", exact=True); time.sleep(2); shot(f, "e21_all_reasons"); tap_text("Confusing", exact=True)
            if "Done" not in texts(): scroll(600)
            tap_text("Done", exact=True); time.sleep(3); shot(f, "e22_library_after")
        for t, d, x, y in nodes():
            if "Offline, Expected soon" in (d or ""):
                adb(f"shell input tap {x} {y}"); time.sleep(2); break
        ok(tap_text("Dropped", exact=True), "Dropped is in the Library's menu"); time.sleep(4); shot(f, "e23_dropped"); ok("1 book" in words() and "Slow 1" in words(), "the Dropped shelf has it, by reason")
        cards = [(x, y) for t, d, x, y in nodes() if t == name]
        if cards:
            adb(f"shell input tap {cards[0][0]} {cards[0][1] - 80}"); time.sleep(3); shot(f, "e24_why_card"); ok("Pick up again" in words() and "Slow" in words(), "tapping says why first")
            tap_text("Open book", exact=True); time.sleep(6); shot(f, "e25_book")
            top_menu(); time.sleep(3)
            ok("Jump to" in words(), "the new book menu"); shot(f, "e26_book_menu"); ok("Pick up again" in words(), "a dropped book can be picked up from its menu"); tap_text("Pick up again", exact=True); time.sleep(2); back(); time.sleep(2)
            shot(f, "e27_dropped_empty"); ok("Nothing dropped" in words(), "it leaves the Dropped shelf"); back()
    restart(); island("Home"); time.sleep(6); shot(f, "e28_home_after_restart"); ok("Just updated" in words() or "Popular" in words(), "your rows are kept")
    ok(top_menu() and tap_text("Edit Home", exact=True), "Edit Home opens"); time.sleep(3); shot(f, "e29_edit_home")


def set87_checks(f, ok, words, lib, restart):
    """Beta 87: Settings in the glass look, the pages in it, and the seven themes."""
    w, h = size()
    def down(n=1):
        for _ in range(n): adb(f"shell input swipe {w//2} {int(h*0.75)} {w//2} {int(h*0.30)} 900"); time.sleep(2.5)
    def go(*names):
        for n in names:
            for _ in range(5):
                if tap_text(n, exact=True): break
                down()
            time.sleep(4)
    def here():
        for _ in range(5):
            if on_island(): break
            back(); time.sleep(2)
        if not on_island(): restart()
        island("Settings"); time.sleep(3)
        for _ in range(2): adb(f"shell input swipe {w//2} {int(h*0.35)} {w//2} {int(h*0.8)} 300"); time.sleep(1.5)
    here(); shot(f, "t01_settings"); ok("Library & Reader" in words() and "Smart Categories" in words(), "Settings has its rows")
    tap_text("Smart Categories", exact=True); time.sleep(2); shot(f, "t02_tile"); tap_text("Smart Categories", exact=True); down(2); shot(f, "t03_settings_down")
    here(); go("Library & Reader"); shot(f, "t04_library_reader")
    go("Appearance & layout"); shot(f, "t05_themes"); ok(all(n in texts() for n in ("My book", "My picture", "One color", "Paper", "Mist", "Sakura", "Sunset")), "seven themes")
    down(); shot(f, "t06_appearance_down"); go("Date format"); shot(f, "t07_dialog"); back(); time.sleep(2)
    def themes(): here(); go("Library & Reader", "Appearance & layout")
    # a photo on the phone, picked the way you would
    open("/tmp/photo.png", "wb").write(_png(900, 1600, (40, 120, 170), (240, 170, 90)))
    adb("shell mkdir -p /sdcard/Pictures"); adb("push /tmp/photo.png /sdcard/Pictures/photo.png")
    adb("shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/photo.png"); time.sleep(3)
    themes(); tap_text("My picture", exact=True); time.sleep(6); shot(f, "t08_photo_picker"); print("picker", [n for n in nodes() if n[0] or n[1]][:40], flush=True)
    got = [(x, y) for t, d, x, y in nodes() if (d or "").startswith(("Photo taken", "Media taken", "Photo"))and y > h * 0.2]
    adb(f"shell input tap {got[0][0]} {got[0][1]}" if got else f"shell input tap {w//6} {int(h*0.62)}"); time.sleep(5)
    for t in ("Done", "Add", "Add (1)"): tap_text(t, exact=True)
    time.sleep(4); shot(f, "t09_my_picture"); ok("Choose another picture" in words(), "my own picture is on")
    if PKG not in (adb("shell dumpsys activity activities | grep -m1 -i resumedactivity") or ""): back(); time.sleep(3)
    here(); shot(f, "t10_my_picture_settings")
    themes(); ok(tap_text("One color", exact=True), "one color"); time.sleep(3); shot(f, "t11_one_color"); ok("Catppuccin" in words() or "Strawberry Daiquiri" in words(), "the colors are in it"); here(); shot(f, "t12_one_color_settings")
    for name in ("Paper", "Mist", "Sakura", "Sunset"):
        themes(); ok(tap_text(name, exact=True), f"{name} can be picked"); time.sleep(3); shot(f, f"u_{name.lower()}_themes"); here(); shot(f, f"u_{name.lower()}_settings")
        go("Library & Reader"); shot(f, f"u_{name.lower()}_group")
    pages = (("Library & Reader", "Manga reader"), ("Library & Reader", "Novel reader"), ("Library & Reader", "Library"), ("Library & Reader", "Categories"), ("Library & Reader", "Reading statistics"), ("Sources & Tracking", "Browse & extensions"), ("Notifications",), ("Data & App", "Storage & backup"), ("Data & App", "Storage cleanup"), ("Reading Atlas",))
    for look in ("sunset", "book"):
        if look == "book": themes(); tap_text("My book", exact=True); time.sleep(2)
        for path in pages:
            here(); go(*path); time.sleep(2); shot(f, f"v_{look}_" + path[-1].lower().replace(" & ", "_").replace(" ", "_"))
    here(); down(); lib(4); shot(f, "w_library_after"); ok("Continue Reading" in words(), "the Library is as it was")


def mixed_home():
    """New people start with an empty Home (beta 81); these older checks are about the mixed one."""
    for t, d, x, y in nodes():
        if (d or "").startswith("More") and y < size()[1] * 0.25:
            adb(f"shell input tap {x} {y}"); time.sleep(3); break
    if tap_text("Edit Home", exact=True):
        time.sleep(3); tap_text("Together", exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(12)


def logo82_checks(f):
    """Beta 82: Android closed the app in the background; coming back and switching worlds shows no logo."""
    if not new79_checks(f, enter_only=True):
        return
    island("Home"); time.sleep(3)
    def go_on():
        if "Who's watching?" in texts():
            w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(12)
    def away(kill=True):
        adb("shell input keyevent KEYCODE_HOME"); time.sleep(4)
        if kill:
            adb(f"shell am kill {PKG}"); time.sleep(3)
            flog(not adb(f"shell pidof {PKG}").strip(), "logo82: Android closed the app")
        sh(f"adb shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1 2>&1"); time.sleep(16)
        go_on(); shot(f, f"l_back_{len(FEATURE_LOG)}"); print("back at", [t for t in texts() if t][:14], flush=True)
    def world(name):
        if not tap_text(name, exact=True):
            return False
        time.sleep(2)
        if "Where to?" in texts():
            tap_text("Open", exact=True)
        return True
    def film(name, go):
        sh(f"adb shell screenrecord --time-limit 20 --bit-rate 6000000 /sdcard/{name}.mp4 >/dev/null 2>&1 &", timeout=5); time.sleep(1.5)
        ok = go(); time.sleep(19)
        print(adb(f"pull /sdcard/{name}.mp4 {f}/{name}.mp4"), flush=True)
        sh(f"ffmpeg -v error -y -i {f}/{name}.mp4 -vf fps=6,scale=216:-1,tile=9x6 -frames:v 1 {f}/{name}.png")
        flog(ok, f"logo82: {name}"); shot(f, name + "_end"); print(name, [t for t in texts() if t][:14], flush=True)
    away()
    film("l1_read_to_worlds", lambda: island("Worlds"))
    film("l2_open_a_world", lambda: world("Watch"))
    away()
    film("l3_after_cinema_worlds", lambda: island("Worlds"))
    film("l4_to_read", lambda: world("Read"))
    # Android throws a screen away the moment you leave it, like after a long time in the background
    adb("shell settings put global always_finish_activities 1")
    try:
        away(kill=False)
        film("l5_worlds_after_long", lambda: island("Worlds"))
        film("l6_other_world_after_long", lambda: world("Watch"))
        film("l7_worlds_again", lambda: island("Worlds"))
        film("l8_read_after_long", lambda: world("Read"))
    finally:
        adb("shell settings put global always_finish_activities 0")


def src80_checks(f):
    """Beta 80, part B: mixed Home, source pages from the sites' own rows, the page behind the arrow, Edit Home, moving tabs."""
    import mugi_fake_sites as sites
    if not new79_checks(f, enter_only=True):
        return
    def words():
        return " | ".join(t for t in texts() if t)
    def ok(cond, what):
        flog(cond, f"src80: {what}")
        if not cond:
            print("on screen:", words()[:700], flush=True)
    def restart():
        adb(f"shell am force-stop {PKG}"); time.sleep(1)
        for _ in range(2):
            sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
            if "Who's watching?" in texts():
                w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(12)
            if on_island():
                return
    def top_menu():
        for t, d, x, y in nodes():
            if (d or "").startswith("More") and y < size()[1] * 0.25:
                adb(f"shell input tap {x} {y}"); time.sleep(2); return True
        return False
    def up():
        for _ in range(3):
            scroll(-2500)
        time.sleep(1)
    def tab(name):
        """Tap a source's tab, sliding the tabs along when it isn't in view."""
        w, h = size()
        for _ in range(4):
            for t, d, x, y in nodes():
                if t == name and y < h * 0.3 and x < w * 0.97:
                    adb(f"shell input tap {x} {y}"); time.sleep(2); return True
            adb(f"shell input swipe {int(w*0.85)} {int(h*0.145)} {int(w*0.45)} {int(h*0.145)} 400"); time.sleep(1)
        return False
    sites.start()
    os.makedirs("/tmp/plug", exist_ok=True)
    for n, text in sites.files().items():
        open(f"/tmp/plug/{n}", "w").write(text)
    for root in ("/sdcard/MugiRead", "/sdcard/Tsundoku", "/sdcard/Documents", "/sdcard/Documents/MugiRead"):
        adb(f"shell mkdir -p {root}/lnreader_plugins"); adb(f"push /tmp/plug/. {root}/lnreader_plugins/")
    adb("push /tmp/plug /data/local/tmp/")
    print(adb(f"shell 'D=/data/data/{PKG}/files; mkdir -p $D/lnreader_plugins; cp /data/local/tmp/plug/* $D/lnreader_plugins/; chown -R $(stat -c %U:%G $D) $D/lnreader_plugins; restorecon -R $D/lnreader_plugins; ls -l $D/lnreader_plugins'"), flush=True)
    restart(); island("Home"); time.sleep(4)
    if "Harbor Novels" not in words():
        tap_text("Manga", exact=True); time.sleep(3)
    # new people start with an empty Home now: switch to the mixed one
    top_menu(); tap_text("Edit Home", exact=True); time.sleep(3); tap_text("Together", exact=True); time.sleep(1); tap_text("Done", exact=True); time.sleep(4)
    time.sleep(12); shot(f, "s01_home_mixed")
    ok("Harbor Novels" in words(), "the made-up sources are installed")
    ok("Popular now" in words() and "From 3 sources" in words(), "Home is mixed for new people")
    time.sleep(8); shot(f, "s02_home_mixed_later")
    ok("Just updated" in words() and "120" in words(), "Just updated has chapters from a front page")
    scroll(1500); time.sleep(6); shot(f, "s03_home_scrolled"); a = words()
    scroll(1500); time.sleep(6); shot(f, "s04_home_end"); a += words()
    ok("New series" in a and "Genres" in a and "Recommended" in a, "New series, Genres and Recommended are there")
    up()
    ok(tap_text("Popular now", exact=True), "the arrow opens"); time.sleep(8); shot(f, "s05_popular_all")
    for _ in range(4):
        scroll(2000)
    time.sleep(4); shot(f, "s06_popular_all_far")
    ok("From 3 sources" in words() and "Didn't load" not in words(), "more pages come by themselves")
    back(); time.sleep(2)
    if tab("Harbor Novels"):
        time.sleep(12); shot(f, "s07_source_rows")
        first = words()
        if "Trending" not in first:  # further down on a short screen (Fold)
            scroll(1500); time.sleep(3); first += " | " + words()
            for _ in range(3): scroll(-2500)
            time.sleep(1)
        ok("Trending" in first and "Latest updates" in first and "Filter" not in first, "a source shows its site's own rows, without the old buttons")
        ok(tap_text("Latest updates", exact=True), "Latest updates opens"); time.sleep(6); shot(f, "s08_latest_by_day")
        ok("Today" in words(), "updates are listed by day")
        hold_desc("Show covers", 80); time.sleep(3); shot(f, "s09_latest_covers"); hold_desc("Show a list", 80); back(); time.sleep(2)
        scroll(1700); time.sleep(5); shot(f, "s10_source_scrolled"); up()
        if tap_text("Amber Ferry"):
            time.sleep(7); shot(f, "s11_book")
            ok("made-up book" in words(), "a book from a row opens"); back(); time.sleep(2)
        ok(top_menu() and "Filter" in words(), "Filter is in the menu"); shot(f, "s12_menu"); tap_text("Filter", exact=True); time.sleep(3); shot(f, "s13_filter"); back(); time.sleep(1)
    if tab("Quill House"):
        time.sleep(12); shot(f, "s14_unreadable_source"); scroll(1200); time.sleep(5); shot(f, "s15_unreadable_scrolled")
        ok("Genres" in words() or "Finished" in words(), "a page that can't be read gets genres"); tap_text("Romance", exact=True); time.sleep(5); shot(f, "s16_genre"); up()
    if tab("Lantern Reads"):
        time.sleep(10); shot(f, "s17_two_rows_filled")
    # move a tab: hold and drag
    w, h = size(); adb(f"shell input swipe {int(w*0.4)} {int(h*0.145)} {int(w*0.95)} {int(h*0.145)} 300"); time.sleep(1)
    for t, d, x, y in nodes():
        if d == "Home" and y < h * 0.3:
            adb(f"shell input tap {x} {y}"); time.sleep(3); break
    def tabs():
        return [n for x, n in sorted((x, t) for t, d, x, y in nodes() if t in ("Harbor Novels", "Quill House", "Lantern Reads") and y < size()[1] * 0.3)]
    was = tabs(); at = [(x, y) for t, d, x, y in nodes() if was and t == was[0] and y < size()[1] * 0.3]
    if at:
        x, y = at[0]; adb(f"shell input draganddrop {x} {y} {x + int(size()[0] * 0.42)} {y} 2500"); time.sleep(2); shot(f, "s18_tab_moved")
    print("tabs:", was, "->", tabs(), flush=True)
    ok(bool(was) and tabs() != was, "a tab can be dragged")
    ok(top_menu() and tap_text("Edit Home", exact=True), "Edit Home is in the menu"); time.sleep(3); shot(f, "s19_edit_home")
    tap_text("By source", exact=True); time.sleep(2); shot(f, "s20_edit_by_source"); tap_text("Done", exact=True); time.sleep(5); shot(f, "s21_home_by_source")
    ok("See all" in words() and "Popular now" not in words(), "By source has a row for each")
    top_menu(); tap_text("Edit Home", exact=True); time.sleep(2); tap_text("Together", exact=True); tap_text("Done", exact=True); time.sleep(3)
    # no internet: last time's books are there
    adb("shell svc wifi disable"); adb("shell svc data disable"); time.sleep(2); restart(); island("Home"); time.sleep(5)
    shot(f, "s22_home_offline"); ok("Popular now" in words() and "Nothing loaded" not in words(), "Home opens with last time's books without internet")
    adb("shell svc wifi enable"); adb("shell svc data enable")
    from collections import Counter
    print("asked:", Counter((s, p.split("/")[1] + "/" + (p.split("/")[2] if p.count("/") > 1 else "")) for s, p in sites.ASKED if not p.startswith("/cover")).most_common(60), flush=True)


def new80_checks(f):
    """Beta 80, part A: smaller tabs, Welcome back only on Library, Keep closed with one tap and with a PIN."""
    if not new79_checks(f, enter_only=True):
        return
    def words():
        return " | ".join(t for t in texts() if t)
    def ok(cond, what):
        flog(cond, f"new80: {what}")
        if not cond:
            print("on screen:", words()[:500], flush=True)
    def restart():
        adb(f"shell am force-stop {PKG}"); time.sleep(1)
        for _ in range(2):
            sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
            if "Who's watching?" in texts():
                w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(12)
            if on_island():
                return
    def top_menu():
        for t, d, x, y in nodes():
            if (d or "").startswith("More") and y < size()[1] * 0.25:
                adb(f"shell input tap {x} {y}"); time.sleep(2); return True
        return False
    def middle():
        w, h = size(); adb(f"shell input tap {w//2} {int(h*0.45)}"); time.sleep(3)
    def pin(digits):
        for k in digits:
            tap_text(k, exact=True)
        time.sleep(2)
    # a book in the Library, with something in History
    island("Home"); time.sleep(5); shot(f, "e01_home_tabs")
    if tap_text("Local source"):
        time.sleep(7)
    shot(f, "e02_source_tab")
    if tap_text("Alpha Voyage"):
        time.sleep(4); tap_text("Library", exact=True); time.sleep(4)
        if tap_text("Start Ch. 1"):
            time.sleep(7); tap_text("GOT IT", exact=True); w, h = size()
            adb(f"shell input swipe {int(w*0.85)} {h//2} {int(w*0.2)} {h//2} 200"); time.sleep(2); leave_reader(); time.sleep(2)
    to_island()
    # beta 79's one-tap cover and a PIN, set from outside: they have to come along
    adb(f"shell am force-stop {PKG}")
    open("/tmp/seed80.sh", "w").write(r"""
P=/data/data/$1/shared_prefs
[ -f $P/mugi_vault.xml ] || { echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map></map>" > $P/mugi_vault.xml; chown $(stat -c %U:%G $P) $P/mugi_vault.xml; chmod 660 $P/mugi_vault.xml; restorecon $P/mugi_vault.xml; }
for x in $P/mugi_vault*.xml; do
  sed -i -e 's#<map */>#<map></map>#' "$x"
  sed -i -e '/"library_cover"/d' -e '/"closed_/d' -e '/"verify_method"/d' -e '/"app_pin_/d' -e 's#</map>#<boolean name="library_cover" value="true" /><string name="verify_method">APP_PIN</string><string name="app_pin_salt">PINSALT</string><string name="app_pin_hash">PINHASH</string><int name="app_pin_len" value="4" /></map>#' "$x"; echo "cover on in $x"
done
""".replace("PINSALT", __import__("base64").b64encode(b"0123456789abcdef").decode())
        .replace("PINHASH", __import__("base64").b64encode(__import__("hashlib").pbkdf2_hmac("sha256", b"1234", b"0123456789abcdef", 120000)).decode()))
    adb("push /tmp/seed80.sh /data/local/tmp/seed80.sh"); print(adb(f"shell sh /data/local/tmp/seed80.sh {PKG}"), flush=True)
    restart(); shot(f, "e03_welcome_back")
    ok("Welcome back" in words() and "Alpha" not in words(), "beta 79's cover came along, Library shows only words")
    ok(on_island(), "the bar can be used while the Library is closed")
    island("Home"); time.sleep(5); shot(f, "e04_home_while_closed")
    ok("Local source" in words() and "Welcome back" not in words(), "Home is open while the Library is closed")
    island("Updates"); time.sleep(3); shot(f, "e05_updates_closed")
    ok("Updates are closed" in words() and "Alpha" not in words(), "New is closed")
    tap_text("History", exact=True); time.sleep(3); shot(f, "e06_history_closed")
    ok("History is closed" in words() and "Alpha" not in words(), "History is closed")
    tap_text("Calendar", exact=True); time.sleep(3); shot(f, "e07_calendar_closed")
    ok("Calendar is closed" in words(), "Calendar is closed")
    island("Settings"); time.sleep(3); shot(f, "e08_settings_while_closed")
    ok("this week" not in words(), "Settings doesn't say how much you read")
    for group, row in (("Data & App", "Download queue"), ("Library & Reader", "Reading statistics"), ("Privacy & Security", "Read privacy")):
        to_island(); island("Settings"); time.sleep(1)
        if tap_text(group, exact=True):
            time.sleep(2); tap_text(row, exact=True); time.sleep(3); shot(f, "e09_" + row.split()[0].lower())
            ok("This page is closed" in words(), f"{row} is closed"); back(); time.sleep(1); back()
    to_island(); island("Library"); time.sleep(3); middle(); shot(f, "e10_opened")
    ok("Alpha Voyage" in words() and "Welcome back" not in words(), "one tap opens the Library")
    island("Updates"); time.sleep(2); tap_text("History", exact=True); time.sleep(3)
    ok("Alpha Voyage" in words(), "opening one opened History too")
    # only Updates, with the PIN, from the menu
    ok(top_menu() and tap_text("Keep closed", exact=True), "Keep closed is in the menu"); time.sleep(3); shot(f, "e11_sheet")
    tap_text("Only Updates", exact=True); tap_text("PIN", exact=True); time.sleep(1); shot(f, "e12_sheet_pin")
    ok("ask for your PIN" in words(), "the sheet says what will happen"); tap_text("Save", exact=True); time.sleep(3)
    ok("Alpha Voyage" in words(), "saving keeps this visit open")
    top_menu(); ok(tap_text("Close now", exact=True), "Close now is in the menu"); time.sleep(3); shot(f, "e13_history_pin")
    ok("History is closed" in words() and "PIN" in words() and "Alpha" not in words(), "Close now closes it")
    island("Library"); time.sleep(4); shot(f, "e14_library_open_no_continue")
    ok("Alpha Voyage" in words() and "Continue Reading" not in words(), "the Library stays open, without Continue Reading")
    island("Updates"); time.sleep(3); middle(); shot(f, "e15_pin_keys")
    ok("Enter your PIN" in words(), "a tap brings the PIN keys")
    for _ in range(5):
        pin("9999")
    shot(f, "e16_wrong_pins"); ok("Too many tries" in words(), "five wrong PINs have to wait")
    restart(); island("Updates"); time.sleep(3); middle(); pin("1234"); shot(f, "e17_after_restart")
    ok("Too many tries" in words(), "closing the app gives no new tries")
    time.sleep(33); pin("1234"); time.sleep(4); shot(f, "e18_right_pin")
    ok("Enter your PIN" not in words() and "are closed" not in words(), "the right PIN opens it")
    # turning it off asks for the PIN
    top_menu(); tap_text("Keep closed", exact=True); time.sleep(3); tap_text("Off", exact=True); tap_text("Save", exact=True); time.sleep(3); shot(f, "e19_off_asks")
    ok("Enter your PIN" in words(), "turning it off asks for the PIN"); pin("1234"); time.sleep(3)
    restart(); island("Updates"); time.sleep(3)
    ok("are closed" not in words(), "off stays off after a restart")


def pop79_checks(f):
    """Every pop-up, sheet and settings page of the reading side."""
    if not new79_checks(f, enter_only=True):
        return
    # open each test book once, so the app knows it; then shelves are set up from outside
    island("Home"); time.sleep(5)
    if tap_text("Local source"):
        time.sleep(7)
    if tap_text("Alpha Voyage"):
        time.sleep(4); tap_text("Library", exact=True); time.sleep(4); back()
    adb(f"shell am force-stop {PKG}")
    open("/tmp/seedpop.sh", "w").write(r"""
m=/data/data/$1/databases/tachiyomi.db
sqlite3 "$m" "update mangas set favorite=1, date_added=1700000000000 where title like 'Delta Shelf%' or title like 'Alpha%'; insert or ignore into categories(_id,name,sort,flags,content_type) values(101,'Webtoon',1,0,0),(102,'Manga',2,0,0),(103,'Novels',3,0,0),(104,'Finished',4,0,0); insert into mangas_categories(manga_id,category_id) select _id,101 from mangas where favorite=1; insert into mangas_categories(manga_id,category_id) select _id,102 from mangas where title like 'Delta Shelf 0%';"
""")
    adb("push /tmp/seedpop.sh /data/local/tmp/seedpop.sh"); print(adb(f"shell sh /data/local/tmp/seedpop.sh {PKG}"), flush=True)
    for _ in range(3):
        sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(10)
        if "Who's watching?" in texts():
            w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(10)
        if to_island():
            break
    island("Library"); time.sleep(4); shot(f, "p01_library")

    def top_more():
        for t, d, x, y in nodes():
            if (d or "").startswith("More") and y < size()[1] * 0.12:
                adb(f"shell input tap {x} {y}"); time.sleep(1.5); return True
        return False

    def tap_desc(start):
        for t, d, x, y in nodes():
            if (d or "").startswith(start):
                adb(f"shell input tap {x} {y}"); time.sleep(2); return True
        return False

    def look(ok, name):
        flog(ok, f"pop79: {name} opened"); time.sleep(1); shot(f, name)
    look(tap_desc("All shelves"), "p02_shelves"); back()
    look(hold_desc(next((d for _, d, _, _ in nodes() if (d or "").startswith("All shelves")), "All shelves")), "p03_sort_sheet"); back()
    top_more(); shot(f, "p04_library_menu")
    if tap_text("Filter & sort"):
        time.sleep(2); look(True, "p05_filter")
        flog(tap_desc("Unread: Only"), "pop79: Unread: Only can be tapped"); shot(f, "p05b_filter_picked")
        tap_desc("Unread: Hide"); shot(f, "p05c_filter_hide"); tap_desc("Unread: Hide")
        for word, name in (("Sort", "p06_sort"), ("View", "p07_view"), ("Tags", "p08_tags"), ("Sources", "p09_sources_filter")):
            look(tap_text(word, exact=True), name)
            if word == "Sort":
                tap_text("A–Z", exact=True)
        back()
    if hold_desc("Delta Shelf 02") or hold_desc(next((d for _, d, _, _ in nodes() if "Delta Shelf 02" in (d or "")), "-")):
        time.sleep(1); look(True, "p10_picking")
        tap_text("More", exact=True); look(True, "p11_picking_more"); back()
        tap_text("Move", exact=True); look(True, "p12_move"); back()
        tap_text("Delete", exact=True); look(True, "p13_delete"); back()
        tap_desc("Stop picking")
    if tap_text("Alpha Voyage"):
        time.sleep(4)
        for start, name in (("Reading options", "p14_reading_options"), ("Page bookmarks", "p15_bookmarks")):
            look(tap_desc(start), name); back(); time.sleep(1)
        look(tap_text("Tracker", exact=True), "p16_tracker"); back(); time.sleep(1)
        look(top_more(), "p17_book_menu")
        if tap_text("Edit info") or tap_text("Edit", exact=True):
            look(True, "p18_edit"); back(); back()
        else:
            back()
        time.sleep(1); scroll(600)
        look(tap_text("3 chapters"), "p19_chapter_filter"); back(); time.sleep(1)
        look(hold_desc("Chapter 2"), "p20_chapter_picking"); back(); back()
    to_island(); island("Updates"); time.sleep(2)
    look(tap_text("Calendar", exact=True), "p21_calendar")
    to_island(); island("Settings"); time.sleep(2); shot(f, "p22_settings")
    for group, rows in (
        ("Library & Reader", (("Manga reader", "p23_manga_reader"), ("Novel reader", "p24_novel_reader"), ("Appearance & layout", "p25_appearance"), ("Categories", "p26_categories"), ("Library", "p27_library_settings"))),
        ("Privacy & Security", (("Read privacy", "p28_read_privacy"), ("App lock & security", "p29_app_lock"))),
        ("Sources & Tracking", (("Browse & extensions", "p31_browse_settings"), ("Manga & novel sources", "p31b_sources"))),
        ("Data & App", (("Download queue", "p32_queue"), ("Manga downloads", "p33_downloads"), ("Storage & backup", "p34_storage"), ("Storage cleanup", "p35_cleanup"), ("All app settings", "p35b_all_settings"), ("Advanced", "p36_advanced"), ("About and updates", "p37_about"))),
    ):
        to_island(); island("Settings"); time.sleep(1)
        if not tap_text(group, exact=True):
            flog(False, f"pop79: {group} is in Settings"); continue
        time.sleep(1.5)
        for row, name in rows:
            if tap_text(row, exact=True):
                time.sleep(2); shot(f, name); flog(True, f"pop79: {name} opened"); back(); time.sleep(1.5)
                if group == "Sources & Tracking":
                    to_island(); island("Settings"); time.sleep(1); tap_text(group, exact=True); time.sleep(1.5)
            else:
                flog(False, f"pop79: {row} is in {group}")
        back()
    to_island(); island("Settings"); time.sleep(1)
    if tap_text("Notifications", exact=True):
        time.sleep(2); shot(f, "p38_notifications"); back()
    flog(not any("Voyage" in t for t in texts()), "pop79: no Voyage in Settings")


# ---- beta 80: Extensions (MUGI_ONLY=ext80) --------------------------------------------------------
# Made-up novel plugins and covers, served by this machine itself (the emulator sees it as 10.0.2.2).

EXT80_SITE = "http://10.0.2.2:8099"
EXT80 = [("harborlight", "Harbor Light", (38, 92, 150)), ("moonshelf", "Moon Shelf", (104, 70, 170)),
         ("paperlantern", "Paper Lantern", (176, 74, 58)), ("quietpages", "Quiet Pages", (120, 120, 124)),
         ("willowtales", "Willow Tales", (60, 130, 92))]


def ext80_serve():
    """Writes the plugins, their list and covers, and starts the little server. Returns the folder for the phone."""
    import json
    web, phone = "/tmp/ext80web", "/tmp/ext80phone/lnreader_plugins"
    os.makedirs(web, exist_ok=True); os.makedirs(phone, exist_ok=True)
    index = []
    for k, (pid, name, rgb) in enumerate(EXT80):
        open(f"{web}/{pid}.png", "wb").write(_png(96, 96, rgb, tuple(min(255, c + 60) for c in rgb)))
        for b in range(12):
            open(f"{web}/{pid}-{b}.png", "wb").write(_cover_png(240, 340, k * 12 + b))
        def code(version):
            return ("'use strict';\nObject.defineProperty(exports, '__esModule', { value: true });\n"
                    "function P() { this.id = '%s'; this.name = '%s'; this.version = '%s'; this.site = '%s/'; this.icon = ''; this.filters = {}; }\n"
                    "P.prototype.popularNovels = async function (page) { var out = []; if (page > 1) return out; for (var i = 0; i < 12; i++) out.push({ name: '%s book ' + (i + 1), path: '%s/book-' + (i + 1), cover: '%s/%s-' + i + '.png' }); return out; };\n"
                    "P.prototype.searchNovels = async function () { return []; };\n"
                    "P.prototype.parseNovel = async function (path) { return { path: path, name: '%s ' + path, chapters: [{ name: 'Chapter 1', path: path + '/1' }] }; };\n"
                    "P.prototype.parseChapter = async function () { return '<p>Made-up text.</p>'; };\nexports.default = new P();\n"
                    ) % (pid, name, version, EXT80_SITE, name, pid, EXT80_SITE, pid, name)
        newest = "1.1.0" if pid == "harborlight" else "1.0.0"
        open(f"{web}/{pid}.js", "w").write(code(newest))
        meta = {"id": pid, "name": name, "site": EXT80_SITE + "/", "lang": "English", "version": newest,
                "url": f"{EXT80_SITE}/{pid}.js", "iconUrl": f"{EXT80_SITE}/{pid}.png"}
        index.append(meta)
        if pid != "willowtales":  # this one is only in the store, for Get more
            open(f"{phone}/{pid}.js", "w").write(code("1.0.0"))
            open(f"{phone}/{pid}.json", "w").write(json.dumps({**meta, "version": "1.0.0", "repositoryUrl": f"{EXT80_SITE}/plugins.json"}))
    open(f"{web}/plugins.json", "w").write(json.dumps(index))
    subprocess.Popen(["python3", "-m", "http.server", "8099", "--bind", "0.0.0.0", "--directory", web], stdout=open("/tmp/ext80web.log", "w"), stderr=subprocess.STDOUT)
    time.sleep(2)
    return phone


def ext80_checks(f):
    if not new79_checks(f, enter_only=True):
        return
    ok = lambda good, what: flog(good, "ext80: " + what)
    words = lambda: " | ".join((t + " " + d).strip() for t, d, _, _ in nodes() if t or d)
    phone = ext80_serve()
    # every profile but the first has a folder of its own, in the app's folder or in its private one
    found = adb(f"shell find /sdcard/ /data/data/{PKG}/files -maxdepth 6 -name 'lnreader_plugins*' -type d").split() + [
        p + "/lnreader_plugins" for p in adb("shell ls -d /sdcard/Documents/MugiRead/profiles/*").split() if p.startswith("/sdcard")]
    print("plugin folders", found, flush=True)
    for folder in sorted(set(found + ["/sdcard/Documents/lnreader_plugins"])):
        adb(f'shell mkdir -p "{folder}"')
        for name in os.listdir(phone):
            adb(f'push "{phone}/{name}" "{folder}/{name}"')
        if folder.startswith("/data/"):
            print(adb(f"shell 'chown -R $(stat -c %u:%g /data/data/{PKG}/files) {folder}; restorecon -R {folder}'"), flush=True)
        print(adb(f'shell ls -la "{folder}"'), flush=True)

    def start():
        adb(f"shell am force-stop {PKG}")
        for _ in range(3):
            sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
            if "Who's watching?" in texts():
                w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(10)
            if to_island():
                return

    def tap_desc(label):
        for t, d, x, y in nodes():
            if d == label or t == label:
                adb(f"shell input tap {x} {y}"); time.sleep(2.5); return True
        return False

    def extensions():
        to_island(); island("Updates"); time.sleep(1); island("Home"); time.sleep(3)
        for t, d, x, y in nodes():
            if (d or "").startswith("More") and y < size()[1] * 0.25:
                adb(f"shell input tap {x} {y}"); time.sleep(2); break
        got = tap_text("Extensions", exact=True); time.sleep(5)
        return got

    def at(name):
        return next(((x, y) for t, d, x, y in nodes() if t == name), None)

    def slide(name, left):
        p = at(name); w, h = size()
        if not p:
            return False
        y = p[1] + int(h * 0.02)
        a, b = (0.75, 0.35) if left else (0.3, 0.72)
        adb(f"shell input swipe {int(w*a)} {y} {int(w*b)} {y} 450"); time.sleep(2)
        return True

    def snap(name):
        """A picture, and the words that were on it: the bar with Undo is gone before a second look."""
        shot(f, name)
        out = []
        try:
            for m in re.finditer(r'<node [^>]*>', open(f"{f}/{name}.xml", encoding="utf-8").read()):
                t = html.unescape(re.search(r' text="([^"]*)"', m[0])[1] or re.search(r'content-desc="([^"]*)"', m[0])[1])
                b = list(map(int, re.findall(r"\d+", re.search(r'bounds="([^"]*)"', m[0])[1])))
                if t:
                    out.append((t, (b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
        except Exception as e:
            print("snap", name, e, flush=True)
        return out

    says = lambda sn, *want: all(any(w in t for t, _, _ in sn) for w in want)

    def press(sn, label):
        for t, x, y in sn:
            if t == label:
                adb(f"shell input tap {x} {y}"); time.sleep(1); return True
        return False

    start()
    # Home shows the novel sources once, so their books are remembered
    island("Home"); time.sleep(5)
    for t, d, x, y in nodes():
        if d == "Switch to novels":
            adb(f"shell input tap {x} {y}"); break
    time.sleep(15); mixed_home(); shot(f, "e01_home_novels")
    scroll(1500); time.sleep(3); scroll(1500); time.sleep(3); shot(f, "e01b_home_novels_down"); scroll(-3000); scroll(-3000)
    ok(any("Harbor Light" in t for t in texts()), "the test plugins are in the app")
    if not any("Harbor Light" in t for t in texts()):
        print(adb("shell logcat -d | grep -iE 'JsPlugin|lnreader' | tail -40"), flush=True)
        print(adb(f"shell find /sdcard/Documents /data/data/{PKG}/files -maxdepth 5 -type d"), flush=True)
        return  # nothing below means anything without them

    ok(extensions(), "Extensions opens from Home's menu"); shot(f, "e02_tip_left")
    ok("Slide left to delete" in words(), "the first tip shows")
    tap_text("Next", exact=True); time.sleep(2); shot(f, "e03_tip_right")
    ok("Slide right to turn it off" in words(), "the second tip shows")
    tap_text("Got it", exact=True); time.sleep(2); shot(f, "e04_cards")
    w0 = words()
    ok("Got it" not in w0 and "4 added" in w0, "the tip is gone and four are added")
    back(); extensions(); ok("Slide left to delete" not in words(), "the tip shows only once")

    # every slide has to hold, also the first one on a card: 30 of them, a picture of each that doesn't
    import random
    random.seed(80); held = []; opened = None; names = ["Harbor Light", "Moon Shelf", "Paper Lantern", "Quiet Pages"]
    for k in range(30):
        name, left = random.choice(names), random.random() < 0.5
        before = [t for t in ("Delete", "Turn off") if t in words()]
        slide(name, left); sn = snap("z_slide"); here = [t for t, _, _ in sn if t in ("Delete", "Turn off")]
        want = "Delete" if left else "Turn off"
        # sliding an open card the other way only closes it
        good = here == ([] if opened and opened[0] == name and opened[1] != want and before else [want])
        opened = (name, here[0]) if here else None
        held.append(good)
        print("slide", k, name, "left" if left else "right", "open before", before, "now", here, "OK" if good else "MISS", flush=True)
        if not good:
            sh(f"cp {f}/z_slide.png {f}/z_miss_{k:02d}.png")
        if k % 5 == 4: back(); time.sleep(1); opened = None
        if "Harbor Light" not in texts(): extensions()
    ok(all(held), f"{sum(held)} of {len(held)} slides hold, one open at a time"); back(); time.sleep(1)
    if "Extensions" not in texts(): extensions()

    # turn off, undo, off again, on again
    slide("Moon Shelf", False); sn = snap("e05_slid_right"); ok(says(sn, "Turn off"), "slid right shows Turn off")
    press(sn, "Turn off"); sn = snap("e06_off")
    ok(says(sn, "Moon Shelf is off", "1 off", "Undo"), "it is off, and the line on top says so")
    ok(press(sn, "Undo") and "1 off" not in words(), "Undo turns it on again")
    slide("Moon Shelf", False); ok(tap_text("Turn off", exact=True), "Turn off can be tapped again"); time.sleep(6)
    to_island(); island("Updates"); time.sleep(1); island("Home"); time.sleep(4); shot(f, "e07_home_without")
    seen = texts(); scroll(1500); seen += texts(); scroll(-3000)
    ok(any("Harbor Light" in t for t in seen) and not any("Moon Shelf" in t for t in seen), "off is gone from Home")
    extensions(); sn = snap("e08_still_off"); ok(says(sn, "4 added", "1 off", "Turn on"), "the top line is there when the page opens")
    press(sn, "Turn on"); time.sleep(1); ok("1 off" not in words(), "Turn on works")

    # delete and add back
    slide("Quiet Pages", True); sn = snap("e09_slid_left"); ok(says(sn, "Delete"), "slid left shows Delete")
    press(sn, "Delete"); sn = snap("e11_deleted")
    ok(says(sn, "Quiet Pages deleted", "3 added", "Add back"), "Delete removes it at once")
    ok(press(sn, "Add back"), "Add back can be tapped"); time.sleep(4); sn = snap("e12_back"); ok(says(sn, "4 added", "Quiet Pages"), "Add back brings it back")

    # three dots, asking first, picking several
    ok(tap_desc("More for Paper Lantern"), "the three dots open"); shot(f, "e13_sheet")
    tap_text("Delete", exact=True); time.sleep(2); shot(f, "e14_asks"); ok("Delete Paper Lantern?" in words(), "from the sheet it asks first")
    tap_text("Keep it", exact=True); time.sleep(1); ok("4 added" in words(), "Keep it keeps it")
    hold_desc("Paper Lantern"); tap_text("Quiet Pages", exact=True); shot(f, "e15_picked"); ok("2 picked" in words(), "holding picks several"); back()

    # its page, with books of yours: three normal ones and one in the Private Library
    adb(f"shell am force-stop {PKG}")
    open("/tmp/seed80.sh", "w").write(r"""
D=/data/data/$1
ls $D/databases
m=$(for d in $D/databases/*.db; do [ -n "$(sqlite3 "$d" "select _id from mangas where title='Paper Lantern book 4' limit 1" 2>/dev/null)" ] && echo "$d"; done | head -1); echo "db $m"
sqlite3 "$m" "update mangas set favorite=1, date_added=1700000000000 where title in ('Paper Lantern book 1','Paper Lantern book 2','Paper Lantern book 3','Paper Lantern book 4');"
id=$(sqlite3 "$m" "select _id from mangas where title='Paper Lantern book 4' limit 1"); echo "private $id"
[ -f $D/shared_prefs/mugi_vault.xml ] || { echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map></map>" > $D/shared_prefs/mugi_vault.xml; chown $(stat -c %u:%g $D/shared_prefs) $D/shared_prefs/mugi_vault.xml; chmod 660 $D/shared_prefs/mugi_vault.xml; restorecon $D/shared_prefs/mugi_vault.xml; }
for x in $D/shared_prefs/mugi_vault*.xml; do sed -i -e 's#</map>#PRIVATE</map>#' "$x"; sed -i "s/IDHERE/$id/" "$x"; echo "$x"; cat "$x"; done
""".replace("PRIVATE", '<set name="private_ids"><string>IDHERE</string></set>'))
    adb("push /tmp/seed80.sh /data/local/tmp/seed80.sh"); print(adb(f"shell sh /data/local/tmp/seed80.sh {PKG}"), flush=True)
    start(); extensions(); tap_text("Paper Lantern", exact=True); time.sleep(5); shot(f, "e16_page")
    w0 = words()
    ok("Your books from here" in w0, "its page shows your books")
    ns = nodes(); num = [t for t, d, x, y in ns if t.isdigit()]
    ok("3" in num and "4" not in num and "Paper Lantern book 4" not in w0, "the private book is not counted or shown"); print("numbers", num, flush=True)
    scroll(420); shot(f, "e17_page_rest"); scroll(1500); shot(f, "e18_page_end")
    ok("Clear its cookies" in words(), "the rest of its page is there")
    if tap_text("Chapter order", exact=True):
        time.sleep(2); shot(f, "e18b_settings"); back()
    scroll(1500)
    if tap_text("Turn off", exact=True):
        sn = snap("e18c_page_off"); ok(says(sn, "Turn on"), "Turn off on its page works"); tap_text("Turn on", exact=True)
    for p in range(3):
        if any(t == "Your books from here" for t in texts()): break
        scroll(-900)
    tap_text("Your books from here", exact=True); time.sleep(3); sn = snap("e18d_all_books")
    ok(says(sn, "Paper Lantern book 1") and not says(sn, "Paper Lantern book 4"), "all your books, without the private one"); back(); time.sleep(1)
    back(); time.sleep(1)

    # get more: paste the store's link, get one, update one
    tap_desc("Get more"); shot(f, "e19_get_more")
    ok(tap_text("Paste a link"), "Get more has Paste a link"); time.sleep(1)
    type_into_first_field(EXT80_SITE + "/plugins.json"); time.sleep(1)
    tap_text("Add", exact=True) or tap_text("Test and add") or tap_text("Add repository"); time.sleep(8); shot(f, "e20_paste")
    tap_text("Done", exact=True) or tap_text("Close", exact=True) or back(); time.sleep(2)
    tap_text("Novels", exact=True); time.sleep(3); scroll(500); shot(f, "e21_get_more_novels")
    ok(any("Willow Tales" in t for t in texts()), "the store's plugin is listed")
    to_island(); extensions(); time.sleep(4); shot(f, "e22_update"); ok("Update 1" in words(), "one update is found")
    to_island(); extensions()
    tap_text("Harbor Light", exact=True); time.sleep(4); shot(f, "e23_page_update"); ok("Update to 1.1.0" in words(), "its page says which version is new")
    tap_text("Update to 1.1.0", exact=True); time.sleep(8); shot(f, "e24_updated"); ok("Update to 1.1.0" not in words(), "it updates")
    # deleting from its page goes back to the list, and Add back is there
    scroll(1500)
    if tap_text("Delete", exact=True):
        time.sleep(1); shot(f, "e25_page_asks"); w, h = size()
        spots = [(x, y) for t, d, x, y in nodes() if t == "Delete"]
        if spots:
            adb(f"shell input tap {max(spots, key=lambda p: p[1])[0]} {max(spots, key=lambda p: p[1])[1]}"); time.sleep(1)
        sn = snap("e26_page_deleted"); ok(says(sn, "Extensions", "Harbor Light deleted", "Add back"), "deleted from its page: back on the list with Add back")
        press(sn, "Add back"); time.sleep(4); ok("4 added" in words(), "and it comes back")
    # a closed Library: no books and no numbers
    adb(f"shell am force-stop {PKG}")
    print(adb(f"""shell "sed -i 's#</map>#<boolean name=\\"library_cover\\" value=\\"true\\" /></map>#' /data/data/{PKG}/shared_prefs/mugi_vault.xml; cat /data/data/{PKG}/shared_prefs/mugi_vault.xml" """), flush=True)
    for _ in range(2):
        sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
        if "Who's watching?" in texts():
            w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(10)
    shot(f, "e27_closed_library")
    print(open("/tmp/ext80web.log").read()[-1500:], flush=True)


# ---- beta 80, part D: first-time setup, AniList tab, Add to Library (MUGI_ONLY=set80) -------------
def _al_question():
    f = "id idMal format countryOfOrigin status chapters volumes averageScore description(asHtml:false) title{english romaji native} synonyms genres coverImage{extraLarge large} staff(perPage:3){edges{role node{name{full}}}}"
    page = lambda s: "Page(page:1,perPage:20){pageInfo{hasNextPage} media(type:MANGA,isAdult:false,sort:[%s],format_in:[NOVEL]){...F}}" % s
    return "query{r0:%s r1:%s r2:%s} fragment F on Media{%s}" % (page("TRENDING_DESC"), page("POPULARITY_DESC"), page("SCORE_DESC"), f)


def _al_made_up():
    """AniList's answer with invented books, for when it doesn't talk to this machine. Overlord is there for the made-up sources."""
    import json as J, mugi_fake_sites as sites
    def book(i, t):
        return {"id": 900000 + i, "idMal": None, "format": "NOVEL", "countryOfOrigin": "JP", "status": ["RELEASING", "FINISHED"][i % 2], "chapters": 100 + i if i % 2 else None, "volumes": 10 + i if i % 2 else None,
            "averageScore": 95 - i % 20, "description": "When the harbor bell rings a ninth time, a clock mender finds a door that was never on the map.", "title": {"english": t, "romaji": None, "native": None}, "synonyms": [t + " (another name)"],
            "genres": ["Fantasy", "Mystery"], "coverImage": {"extraLarge": f"http://10.0.2.2:8761/cover/{sites.slug(t)}.png", "large": None}, "staff": {"edges": [{"role": "Story", "node": {"name": {"full": "Mara Quill"}}}]}}
    t = sites.titles("a")
    return J.dumps({"data": {f"r{n}": {"pageInfo": {"hasNextPage": True}, "media": [book(n * 100 + i, x) for i, x in enumerate(t[n * 11:n * 11 + 20] if n else [t[0]] + t[2:20])]} for n in range(3)}})


def set80_checks(f):
    import json as J, mugi_fake_sites as sites, urllib.request
    words = lambda: " | ".join((t + " " + d).strip() for t, d, _, _ in nodes() if t or d)
    def ok(cond, what):
        flog(cond, f"set80: {what}")
        if not cond:
            print("on screen:", words()[:900], flush=True)
    # does AniList answer here, and does it take the one big question?
    try:
        r = urllib.request.urlopen(urllib.request.Request("https://graphql.anilist.co", J.dumps({"query": _al_question()}).encode(), {"Content-Type": "application/json", "User-Agent": "MugiVerse test"}), timeout=30).read().decode()
        print("AniList:", len(r), [m["title"] for m in J.loads(r)["data"]["r0"]["media"]][:3], flush=True)
    except Exception as e:
        print("AniList:", e, getattr(e, "read", lambda: b"")()[:400], flush=True)
    sites.start()
    def open_reading(stop=False):
        if stop:
            adb(f"shell am force-stop {PKG}"); time.sleep(1)
        for _ in range(3):
            sh(f"adb shell am start -W -n {PKG}/eu.kanade.tachiyomi.ui.main.MainActivity 2>&1"); time.sleep(12)
            if "Who's watching?" in texts():
                w, h = size(); tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(12)
            if on_island() or "Set up reading" in texts():
                return
    adb("root"); time.sleep(5); adb("wait-for-device")
    open_reading(); shot(f, "d01_welcome")
    ok("Set up reading" in texts() and "Skip" in texts() and "Pick a folder" in texts(), "the new setup opens first")
    back(); time.sleep(1); ok("Set up reading" in texts(), "Back stays on the first step")
    if tap_text("Pick a folder", exact=True):
        time.sleep(3); pick_storage_folder(f); time.sleep(3)
        if "Set up reading" not in texts():
            open_reading()
        shot(f, "d02_folder"); ok("Set up reading" in texts() and "Without one" not in words(), "a folder can be picked and shows")
    plug = "/tmp/plug"; os.makedirs(plug, exist_ok=True)
    for n, text in sites.files().items():
        open(f"{plug}/{n}", "w").write(text)
    adb(f"push {plug} /data/local/tmp/")
    for root in ("/sdcard/MugiRead", "/sdcard/Documents", "/sdcard/Documents/MugiRead"):
        adb(f"shell mkdir -p {root}/lnreader_plugins"); adb(f"push {plug}/. {root}/lnreader_plugins/")
    adb(f"shell 'D=/data/data/{PKG}/files; mkdir -p $D/lnreader_plugins; cp /data/local/tmp/plug/* $D/lnreader_plugins/; chown -R $(stat -c %U:%G $D) $D/lnreader_plugins; restorecon -R $D/lnreader_plugins'")
    open_reading(stop=True); ok("Set up reading" in texts(), "closing the app in the middle: the setup is there again")
    tap_text("Start", exact=True); time.sleep(5); shot(f, "d03_sources")
    ok("Pick your sources" in texts() and "Add a store" in texts() and "AniList" in texts(), "step 2: sources")
    ok("Harbor Novels" in texts(), "step 2 shows the ones you have")
    tap_text("Add a store", exact=True); time.sleep(3); shot(f, "d04_add_store"); back(); time.sleep(1)
    if "Pick your sources" not in texts():
        tap_text("Start", exact=True); time.sleep(2)
    tap_text("Continue", exact=True); time.sleep(2); shot(f, "d05_reading")
    ok("How do you read?" in texts() and "Direction" in texts(), "step 3: reading")
    tap_text("Up and down", exact=True); time.sleep(1); shot(f, "d06_reading_down"); ok("Direction" not in texts(), "up and down has no direction")
    tap_text("Side to side", exact=True); time.sleep(1); tap_text("Comics", exact=True); time.sleep(1); tap_text("Small", exact=True); time.sleep(1); shot(f, "d07_reading_picked")
    tap_text("Manga", exact=True); tap_text("Normal", exact=True); time.sleep(1)
    tap_text("Continue", exact=True); time.sleep(2); shot(f, "d08_shelves")
    ok("Make 4 shelves" in texts(), "step 4: only the four sorted shelves are checked")
    hold_desc("Smart Categories", 80); time.sleep(1); shot(f, "d09_shelves_off"); ok("Done" in texts() and "Light Novels" not in texts(), "turned off: only your own, none checked")
    hold_desc("Smart Categories", 80); time.sleep(1)
    tap_text("New shelf", exact=True); time.sleep(2); adb("shell input text 'Rainy%sdays'"); time.sleep(1); shot(f, "d10_new_shelf"); tap_text("Add", exact=True); time.sleep(2)
    if "Rainy days" not in texts():
        adb("shell input keyevent 66"); time.sleep(1)
    shot(f, "d11_new_shelf_added"); ok("Make 5 shelves" in texts() and "Rainy days" in texts(), "a shelf of your own")
    tap_text("Make 5 shelves", exact=True); time.sleep(6); shot(f, "d12_library")
    w, h = size()
    ok(on_island(), "the setup ends in the app")
    ok(("Your library awaits" in texts() or "Search your library" in words()) and "Trending now" not in texts(), "it opens on Library")
    seed_books(); seed_more_books(); seed_novel()
    open_reading(stop=True); ok("Set up reading" not in texts(), "the setup doesn't come back"); shot(f, "d13_open_again")
    # ---- AniList ----
    def tap_top(label):
        for t, d, x, y in nodes():
            if label in (t, d) and y < h * 0.3:
                adb(f"shell input tap {x} {y}"); time.sleep(3); return True
        return False
    island("Home"); time.sleep(4)
    if "Harbor Novels" not in words():
        tap_text("Manga", exact=True); time.sleep(5)
    shot(f, "d14_home"); xs = {t: x for t, d, x, y in nodes() if y < h * 0.3 and t in ("Home", "AniList", "Harbor Novels", "Lantern Reads", "Quill House")}
    print("tabs", xs, flush=True)
    ok("AniList" in xs and "Home" in xs and xs["Home"] < xs["AniList"] < min([x for t, x in xs.items() if t not in ("Home", "AniList")] or [w]), "AniList's tab is right after Home")
    tap_top("AniList"); time.sleep(14); shot(f, "d15_anilist_real"); real = "Trending now" in texts() and "didn't answer" not in words()
    print("the app got AniList's own books:", real, flush=True)
    if not real:
        open("/tmp/al.json", "w").write(_al_made_up()); adb("push /tmp/al.json /data/local/tmp/al.json")
        adb(f"shell 'D=/data/data/{PKG}/files; cp /data/local/tmp/al.json $D/mugi_anilist_novels.json; chown $(stat -c %U:%G $D) $D/mugi_anilist_novels.json; restorecon $D/mugi_anilist_novels.json'")
        open_reading(stop=True); island("Home"); time.sleep(4); tap_top("AniList"); time.sleep(16); shot(f, "d15_anilist")
    ok("Trending now" in texts() and "Find novels" in texts(), "AniList shows its rows")
    scroll(1100); time.sleep(5); shot(f, "d16_anilist_more"); ok("All time popular" in texts() or "Top rated" in texts(), "more rows")
    ok(tap_text("All time popular", exact=True), "the arrow opens"); time.sleep(6)
    for _ in range(3):
        scroll(2000)
    time.sleep(5); shot(f, "d17_popular_all"); back(); time.sleep(2)
    for _ in range(3):
        scroll(-2500)
    # the manga side has a manhwa row
    tap_top("Home"); time.sleep(2); tap_top("Novels"); time.sleep(4); tap_top("AniList"); time.sleep(14); shot(f, "d17b_anilist_manga"); scroll(1100); time.sleep(6); shot(f, "d17c_anilist_manga_more")
    ok("Popular manhwa" in texts() and "Find manga" in texts(), "the manga side has its own rows, with manhwa")
    for _ in range(3):
        scroll(-2500)
    tap_top("Home"); time.sleep(2); tap_top("Manga"); time.sleep(3); tap_top("AniList"); time.sleep(4)
    # find where to read a book the made-up sources have
    def visible_book():
        for t, d, x, y in nodes():
            if t == "Overlord" and y > h * 0.2:
                return x, y
    spot = None
    for _ in range(5):
        spot = visible_book()
        if spot:
            break
        scroll(900); time.sleep(3)
    if not spot:
        for t, d, x, y in nodes():
            if (d or "").startswith("Search AniList") or d == "Search AniList":
                adb(f"shell input tap {x} {y}"); time.sleep(2); break
        adb("shell input text Overlord"); adb("shell input keyevent 66"); time.sleep(9); shot(f, "d18_search"); spot = visible_book()
    if spot:
        adb(f"shell input tap {spot[0]} {spot[1]}"); time.sleep(3); shot(f, "d19_sheet_looking"); time.sleep(14); shot(f, "d20_sheet")
        ok("AniList has no chapters. Read it from:" in texts() and "Found" in texts(), "tapping a book finds it in your sources")
        tap_text("Book details", exact=True); time.sleep(2); shot(f, "d21_details"); ok("Open on AniList" in texts(), "book details"); tap_text("Back", exact=True); time.sleep(1)
        tap_text("Search by another name", exact=True); time.sleep(2); shot(f, "d22_names"); tap_text("Back", exact=True); time.sleep(1)
        read = next((t for t in texts() if t.startswith("Read on ")), None); ok(bool(read), "one button to read it")
        if read:
            tap_text(read, exact=True); time.sleep(8); shot(f, "d23_book"); ok("made-up book" in words(), "it opens the book in the source")
            # ---- Add to Library ----
            tap_text("Library", exact=True); time.sleep(4); shot(f, "d24_add_to_library")
            ok("Add to Library" in texts() and "Save" in texts() and "Light Novels" in texts(), "saving shows the shelves first")
            print("picked line:", [t for t in texts() if "picked" in t.lower()], flush=True)
            if "Picked for you" not in texts():
                tap_text("Light Novels", exact=True); time.sleep(1)
            shot(f, "d25_shelf_checked"); tap_text("Save", exact=True); time.sleep(5); shot(f, "d26_saved")
            to_island(); island("Library"); time.sleep(5); shot(f, "d26b_library"); ok("Open Light Novels" in texts(), "an empty shelf says where your books are")
            tap_text("Open Light Novels", exact=True); time.sleep(3); shot(f, "d26c_its_shelf"); ok("overlord" in words().lower(), "the book is on its shelf")
            island("Home"); time.sleep(2); tap_top("AniList"); time.sleep(8)
            for t, d, x, y in nodes():
                if d == "Search AniList" and y < h * 0.3:
                    adb(f"shell input tap {x} {y}"); time.sleep(2); break
            adb("shell input text Overlord"); adb("shell input keyevent 66"); time.sleep(10); shot(f, "d27_in_library_mark"); at = visible_book()
            if at:
                adb(f"shell input tap {at[0]} {at[1]}"); time.sleep(6); shot(f, "d27b_opens_yours")
            ok(bool(at) and "made-up book" in words() and "AniList has no chapters. Read it from:" not in texts(), "a book in your Library opens right away")
    else:
        ok(False, "Overlord found on AniList's tab")
    # ---- Edit Home ----
    to_island(); island("Home"); time.sleep(2)
    for t, d, x, y in nodes():
        if (d or "").startswith("More") and y < h * 0.25:
            adb(f"shell input tap {x} {y}"); time.sleep(2); break
    ok(tap_text("Edit Home", exact=True), "Edit Home is there"); time.sleep(3); shot(f, "d28_edit_home")
    ok("AniList tab" in texts(), "the tab has its switch in Edit Home")
    adb(f"shell input swipe {w//2} {int(h*0.8)} {w//2} {int(h*0.45)} 500"); time.sleep(2); shot(f, "d29_edit_rows")
    def switch_of(label):
        for t, d, x, y in nodes():
            if t == label:
                adb(f"shell input tap {int(w*0.86)} {y + int(h*0.008)}"); time.sleep(2); return True
        return False
    tap_text("Together", exact=True); time.sleep(2)
    ok(switch_of("Trending now"), "AniList's rows are in Edit Home"); shot(f, "d30_row_on"); tap_text("Done", exact=True); time.sleep(3)
    tap_top("Home"); time.sleep(4)
    seen = ""
    for k in range(5):
        seen += words(); 
        if "Trending now" in seen:
            break
        scroll(1300); time.sleep(3)
    shot(f, "d31_row_on_home"); ok("Trending now" in seen, "a row of AniList on Home")
    for _ in range(4):
        scroll(-2500)
    for t, d, x, y in nodes():
        if (d or "").startswith("More") and y < h * 0.25:
            adb(f"shell input tap {x} {y}"); time.sleep(2); break
    tap_text("Edit Home", exact=True); time.sleep(3); switch_of("AniList tab"); tap_text("Done", exact=True); time.sleep(3); shot(f, "d32_tab_off")
    ok(not any(t == "AniList" and y < h * 0.3 for t, d, _, y in nodes()), "the tab can be turned off")
    open_reading(stop=True); shot(f, "d33_restart"); ok(on_island() and "Trending now" not in texts(), "the app still opens on Library")
    island("Home"); time.sleep(4); ok(not any(t == "AniList" and y < h * 0.3 for t, d, _, y in nodes()), "it stays off")
    adb("shell svc wifi disable"); adb("shell svc data disable"); adb("shell svc wifi enable"); adb("shell svc data enable")


def make_phone(f):
    """Everything the FROM_SAVED checks begin with, then the app is closed; the workflow saves the phone after this."""
    if new79_checks(f, enter_only=True) and on_island():
        time.sleep(5)
        adb(f"shell am force-stop {PKG}"); time.sleep(3); adb("shell sync"); time.sleep(3)
        open("/tmp/phone_made", "w").write(str(PHONE_VERSION)); print("the phone is ready to be saved", flush=True)
    else:
        print("the phone didn't get through its setup; it isn't saved", flush=True)


def fake_addons():
    """Six Stremio add-ons on the computer that runs the phone, each with a few real titles from Cinemeta."""
    import json, threading, urllib.request
    from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
    names = ["Harbor", "Pinebox", "Moonreel", "Tidepool", "Lantern Cinema", "Reef"]
    pool = {}
    for kind in ("movie", "series"):
        try:
            r = urllib.request.Request(f"https://v3-cinemeta.strem.io/catalog/{kind}/top.json", headers={"User-Agent": "Mozilla/5.0"})
            pool[kind] = json.load(urllib.request.urlopen(r, timeout=40))["metas"]
        except Exception as e:
            print("no titles:", kind, e, flush=True); pool[kind] = []
        print("titles", kind, len(pool[kind]), flush=True)
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a): pass
        def do_GET(self):
            p = [x for x in self.path.split("?")[0].split("/") if x]
            i = int(p[0][1:]) if p and p[0][1:].isdigit() else 0
            kind = "application/json"
            if p[-1] == "icon.png": body, kind = _cover_png(64, 64, i), "image/png"
            elif p[-1] == "manifest.json":
                body = json.dumps({"id": f"test.a{i}", "version": "1.0.0", "name": names[i], "description": "Test", "logo": f"http://10.0.2.2:8099/a{i}/icon.png", "resources": ["catalog"], "types": ["movie", "series"],
                                   "catalogs": [{"type": t, "id": f"{c}{t}", "name": f"{names[i]} {c}"} for c in ("new", "best") for t in ("movie", "series")]}).encode()
            elif len(p) > 3 and p[1] == "catalog":
                list_ = pool.get(p[2], []); at = i * 12 + (6 if "best" in p[3] else 0)
                body = json.dumps({"metas": list_[at:at + 14]}).encode()
            else: body = b"{}"
            self.send_response(200); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    threading.Thread(target=ThreadingHTTPServer(("0.0.0.0", 8099), H).serve_forever, daemon=True).start()
    return [f"http://10.0.2.2:8099/a{i}/manifest.json" for i in range(len(names))]


def watch96_checks(f):
    """The Watch makeover: glass Home, source pills, the trailer on the big card."""
    def ok(c, what): flog(bool(c), f"watch96: {what}")
    def said(): return " | ".join(x for t, d, _, _ in nodes() for x in (t, d) if x)
    def tap_d(*labels, top=1.0, last=False):
        h = size()[1]; hit = [(x, y) for t, d, x, y in nodes() if any((d or t) == l or (d or t).startswith(l + ",") for l in labels) and y < h * top]
        if hit: adb(f"shell input tap {hit[-1 if last else 0][0]} {hit[-1 if last else 0][1]}"); time.sleep(3)
        return bool(hit)
    urls = fake_addons()
    p = f"/data/data/{PKG}/shared_prefs/nuvio_addons.xml"
    adb(f"shell am force-stop {PKG}"); adb(f"pull {p} /tmp/addons.xml")
    x = open("/tmp/addons.xml", encoding="utf-8").read(); print(x[:900], flush=True)
    x = re.sub(r'(<string name="installed_manifest_urls_\d+">)([^<]*)', lambda m: m.group(1) + m.group(2) + "&#10;" + "&#10;".join(urls), x)
    open("/tmp/addons.xml", "w", encoding="utf-8").write(x)
    own = adb(f"shell stat -c %u:%g {p}").strip(); adb(f"push /tmp/addons.xml {p}"); adb(f"shell chown {own} {p}"); adb(f"shell chmod 660 {p}")
    # something to continue: a movie and an episode, on this test phone only
    import json
    now = int(time.time() * 1000); art = "https://images.metahub.space"
    seen = [dict(contentType="movie", parentMetaId="tt1160419", parentMetaType="movie", videoId="tt1160419", title="Dune", poster=f"{art}/poster/medium/tt1160419/img", background=f"{art}/background/medium/tt1160419/img", lastPositionMs=5400000, durationMs=9300000, lastUpdatedEpochMs=now - 60000),
            dict(contentType="movie", parentMetaId="tt0816692", parentMetaType="movie", videoId="tt0816692", title="Interstellar", poster=f"{art}/poster/medium/tt0816692/img", background=f"{art}/background/medium/tt0816692/img", lastPositionMs=1800000, durationMs=10140000, lastUpdatedEpochMs=now - 120000),
            dict(contentType="series", parentMetaId="tt0903747", parentMetaType="series", videoId="tt0903747:2:3", title="Breaking Bad", seasonNumber=2, episodeNumber=3, episodeTitle="Bit by a Dead Bee", poster=f"{art}/poster/medium/tt0903747/img", background=f"{art}/background/medium/tt0903747/img", lastPositionMs=1500000, durationMs=2820000, lastUpdatedEpochMs=now - 180000)]
    q = f"/data/data/{PKG}/shared_prefs/nuvio_watch_progress.xml"
    open("/tmp/prog.xml", "w").write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="watch_progress_payload_1">' + html.escape(json.dumps({"entries": seen})) + "</string></map>\n")
    adb(f"push /tmp/prog.xml {q}"); adb(f"shell chown {own} {q}"); adb(f"shell chmod 660 {q}")
    adb("logcat -b crash -c")
    if os.environ.get("MUGI_SIZE", "").startswith("fold_cover"):  # the owner's closed Fold: 416 x 573 dp
        adb("shell wm size 1248x1718"); adb("shell wm density 480"); time.sleep(4)
    w, h = size()
    adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1"); time.sleep(22)
    for _ in range(7):
        s = said()
        if "Who's watching?" in s: tap_text("Continue", exact=True) or adb(f"shell input tap {w//2} {int(h*0.86)}"); time.sleep(12)
        elif "Movies" in s and "TV Shows" in s: break
        else:  # the saved phone was left on the reading side: over by Worlds
            shot(f, f"w00_where_{_}")
            if PKG not in adb("shell dumpsys window | grep mCurrentFocus"): adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1"); time.sleep(12); continue
            for t in ("No thanks", "Not now", "Skip"): tap_text(t, exact=True)
            if "Where to?" in s or ("Watch" in s and "Worlds" not in s): tap_text("Watch", exact=True); time.sleep(2); tap_text("Open", exact=True)
            else:
                island("Worlds"); time.sleep(3)
                # the card on the left is Watch: to the middle first, then open it
                if not any(t == "Watch" for t in texts()): adb(f"shell input tap {int(w*0.05)} {int(h*0.42)}"); time.sleep(3)
                shot(f, f"w00_worlds_{_}"); tap_text("Open", exact=True) if "Watch" in texts() else None
            time.sleep(12)
    time.sleep(14); shot(f, "w01_home"); s = said()
    ok("Popular now" in s, "the big card is there"); ok("Stremio" in s, "the Stremio pill is there"); ok("Continue watching" in s, "Continue watching shows without scrolling (only with something to continue)")
    for k in range(5): time.sleep(3); shot(f, f"w02_trailer_{k}")
    hat = [(x, y) for t, d, x, y in nodes() if (d or "").startswith("Menu") and y < h * 0.25]
    if hat: adb(f"shell input tap {hat[0][0]} {hat[0][1]}"); time.sleep(2); ok("Trackers" in said(), "the icon opens its menu"); shot(f, "w02_menu"); ("Trackers" in said()) and back()
    ok(tap_d("Stremio", top=0.35), "the pill opens"); shot(f, "w03_open"); s = said()
    ok("Next sources" in s, "there's an arrow for the next ones")
    tap_d("Next sources", top=0.35); shot(f, "w04_next")
    tap_d("Next sources", top=0.35); shot(f, "w05_last")
    tap_d("Back to the first sources", top=0.35)
    name = next((n for n in ("Harbor", "Lantern Cinema", "Cinemeta", "Moonreel") if tap_d(n, top=0.35)), None)
    ok(name, f"a source can be picked: {name}"); time.sleep(8); shot(f, "w06_picked"); ok(name and name in said(), "its name is on the pill")
    scroll(900); shot(f, "w07_picked_rows"); scroll(-3000); scroll(-3000)
    ok(tap_d("Home, everything together", top=0.35), "the house is there"); time.sleep(5)
    for tab, pic in (("TV Shows", "w08_tv"), ("Anime", "w09_anime"), ("Asian Drama", "w10_drama")):
        tap_text(tab, exact=True); time.sleep(14); shot(f, pic)
    scroll(900); shot(f, "w11_drama_down")
    scroll(-3000); scroll(-3000); tap_text("Movies", exact=True); time.sleep(8)
    for k in range(5): scroll(700); shot(f, f"w12_down_{k}")
    adb(f"shell settings put system font_scale 1.3"); time.sleep(5); home(); time.sleep(4); shot(f, "w13_big_letters"); adb("shell settings put system font_scale 1.0")
    print("TRAILER", adb("logcat -d | grep -iE \"MugiTrailer|trailer extractor\" | tail -30"), flush=True)
    crash = adb("logcat -b crash -d"); ok("FATAL" not in crash, "nothing crashed"); print("CRASH", crash[-5000:], flush=True)


def save_results(f):
    # phones that share a check each have their own list; the workflow puts them together
    name = "feature_results.txt" if PARTS == 1 else f"feature_results_{PART}.txt"
    open(f"{f}/{name}", "w").write("\n".join(FEATURE_LOG) + "\n")


def run(tag):
    global READY
    f = f"{OUT}/{tag}"
    # let the emulator settle (the launcher is often busy right after boot)
    time.sleep(10 if READY else 20)
    tap_text("Wait", exact=True)
    if READY:
        enter_saved()
        try:
            (watch96_checks if os.environ["MUGI_ONLY"] == "watch96" else new81_checks)(f)
        except SavedPhoneFailed:
            pass
        except Exception as e:
            import traceback; traceback.print_exc(); flog(False, f"{os.environ['MUGI_ONLY']} stopped: {e}")
            save_results(f); return
        else:
            save_results(f); return
        print("the saved phone didn't open the reading side: starting over with an empty app", flush=True)
        READY = False
        adb(f"shell pm clear {PKG}"); adb(f"shell pm grant {PKG} android.permission.POST_NOTIFICATIONS")
        sh(f"rm -f {SEEDED}*")
    adb("shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
    adb(f"shell am force-stop {PKG}")
    adb(f"shell monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(14)
    shot(f, "00_launch")
    mugi_welcome_and_chooser(f)
    get_past_setup()
    time.sleep(6)
    shot(f, "00b_after_setup")
    if any("watching" in (t + d).lower() for t, d, _, _ in nodes()):
        make_profile(f)
    get_past_setup()
    time.sleep(6)
    if os.environ.get("MUGI_ONLY") == "set80":
        try:
            set80_checks(f)
        except Exception as e:
            import traceback; traceback.print_exc(); flog(False, f"set80 stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    if os.environ.get("MUGI_ONLY") == "ext80":
        try:
            ext80_checks(f)
        except Exception as e:
            flog(False, f"ext80 stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    if os.environ.get("MUGI_ONLY") == "pop79":
        # the reading side only: nothing from Watch is needed
        try:
            pop79_checks(f)
        except Exception as e:
            flog(False, f"pop79 stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    # a catalog add-on so Home has something to show (Cinemeta, the public Stremio catalog)
    adb('shell am start -a android.intent.action.VIEW -d "stremio://v3-cinemeta.strem.io/manifest.json"')
    time.sleep(8)
    shot(f, "00f_addon")
    for label in ["Install", "Add", "Install add-on", "Confirm", "OK"]:
        if tap_text(label, exact=True):
            break
    time.sleep(10)
    back_to_home()
    tap_text("Home", exact=True)
    time.sleep(15)
    shot(f, "01_watch_home")
    if os.environ.get("MUGI_ONLY") == "phone":
        make_phone(f)
        return
    if os.environ.get("MUGI_ONLY") in ("new80", "src80", "logo82") + FROM_SAVED:
        try:
            {"src80": src80_checks, "logo82": logo82_checks, "new80": new80_checks, "watch96": watch96_checks}.get(os.environ["MUGI_ONLY"], new81_checks)(f)
        except Exception as e:
            flog(False, f"{os.environ['MUGI_ONLY']} stopped: {e}")
        save_results(f)
        return
    if os.environ.get("MUGI_ONLY") == "new79":
        try:
            new79_checks(f)
        except Exception as e:
            flog(False, f"new79 stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    # ten different banners: swipe the hero along
    w, h = size()
    for k in range(10):
        adb(f"shell input swipe {int(w*0.85)} {int(h*0.3)} {int(w*0.15)} {int(h*0.3)} 300")
        time.sleep(3)
        shot(f, f"05_hero_{k:02d}")
    scroll(700); shot(f, "02_watch_home_scrolled")
    scroll(900); shot(f, "03_watch_home_more")
    if os.environ.get("MUGI_ONLY") == "reader":
        try:
            reader_checks(f)
        except Exception as e:
            flog(False, f"reader checks stopped: {e}")
            open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    if os.environ.get("MUGI_ONLY") == "fold":
        fold_all(f)
        return
    if os.environ.get("MUGI_ONLY") in ("foldread", "libglass", "bookglass"):
        try:
            fold_read_checks(f)
        except Exception as e:
            flog(False, f"read stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    if os.environ.get("MUGI_ONLY") == "visual":
        visual_states(f)
        return
    if os.environ.get("MUGI_ONLY") == "populated":
        # empty-state checks first, then an isolated test history + test library on this emulator only
        for name, fn in [("atlasx", atlasx_checks), ("history", seeded_watch_history), ("nested", nested_universe), ("library", seeded_library)]:
            try:
                fn(f)
            except Exception as e:
                flog(False, f"{name} stopped: {e}")
            open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    if os.environ.get("MUGI_ONLY") == "atlasx":
        try:
            atlasx_checks(f)
        except Exception as e:
            flog(False, f"atlas expansion checks stopped: {e}")
            open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
        return
    catalog_checks(f)
    if os.environ.get("MUGI_ONLY") == "catalogs":
        return
    scroll(-3000)
    scroll(-3000); scroll(-3000); time.sleep(1.5)
    tap_text("TV Shows", exact=True); shot(f, "04_watch_tv")
    tap_text("Movies", exact=True)
    scroll(-3000); time.sleep(1)
    tap_text("Log", exact=True); shot(f, "10_captains_log")
    scroll(900); shot(f, "11_captains_log_more")
    if tap_text("Bounties"):
        shot(f, "12_bounties"); scroll(1000); shot(f, "13_bounties_more")
        scroll(-3000)
        if tap_text("My Bounty"):
            shot(f, "13b_my_bounty"); scroll(900); shot(f, "13c_my_bounty_more")
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    back_to_home()
    try:
        feature_checks(f)
    except Exception as e:
        flog(False, f"feature checks stopped: {e}")
        open(f"{f}/feature_results.txt", "w").write("\n".join(FEATURE_LOG) + "\n")
    voyage_shots(f, "14_")
    scroll(-3000); scroll(-3000); time.sleep(1)
    tap_text("Surprise", exact=True); shot(f, "15_surprise")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    tap_settings_tab(); shot(f, "16_watch_settings")
    scroll(900); shot(f, "16b_watch_settings_more")
    tap_text("Search", exact=True); time.sleep(3); shot(f, "17_watch_search")
    tap_text("My List", exact=True); time.sleep(3); shot(f, "18_watch_list")
    back_to_home()
    tap_text("Home", exact=True)
    go_mode("Ani-Drama")  # Watch -> Ani-Drama
    time.sleep(6); shot(f, "20_anidrama")
    scroll(800); shot(f, "21_anidrama_scrolled")
    scroll(-3000)
    tap_text("Log", exact=True); shot(f, "22_anidrama_log")
    adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    voyage_shots(f, "23_anidrama_")
    tap_text("Search", exact=True); time.sleep(3); shot(f, "24_anidrama_search")
    tap_text("My List", exact=True); time.sleep(3); shot(f, "25_anidrama_list")
    tap_settings_tab(); time.sleep(3); shot(f, "26_anidrama_settings")
    tap_text("Home", exact=True); time.sleep(2)
    go_mode("Read")  # Ani-Drama -> Read
    time.sleep(8)
    past_read_setup(f)
    time.sleep(4); shot(f, "30_read")
    scroll(800); shot(f, "31_read_scrolled")
    scroll(-3000)
    if tap_text("Sources ›", exact=True) or tap_text("Sources"):
        time.sleep(2); shot(f, "30b_read_quick_sources")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
    # Silent Reveal: hold the Read compass ~1.3 s (no screen lock on the emulator, so no prompt)
    for t, d, x, y in nodes():
        if "compass" in d.lower():
            adb(f"shell input swipe {x} {y} {x} {y} 1300"); time.sleep(0.4)
            shot(f, "30r1_read_hold_reveal"); time.sleep(1.5)
            shot(f, "30r2_read_revealed")
            adb(f"shell input swipe {x} {y} {x} {y} 1300"); time.sleep(1.5)
            shot(f, "30r3_read_locked_again")
            # a short tap still opens the mode chooser (no hold)
            adb(f"shell input tap {x} {y}"); time.sleep(1.5)
            shot(f, "30r4_read_tap_chooser")
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
            break
    if tap_text("Private Library"):
        # Silent Reveal: the button reveals in place (no new page), so no Back here (it would leave the app)
        time.sleep(3); shot(f, "30c_read_private_library")
        if not any(l in (t + d) for t, d, _, _ in nodes() for l in ("Library", "Updates")):
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
    tap_text("Profile", exact=True) or tap_text("More", exact=True); time.sleep(2); shot(f, "32_read_more")
    scroll(900); shot(f, "32b_read_more_scrolled")
    # Read Privacy (Profile → Privacy & Security → Read privacy)
    scroll(-3000)
    if tap_text("Privacy & Security", exact=True) and tap_text("Read privacy", exact=True):
        time.sleep(2); shot(f, "32c_read_privacy"); scroll(900); shot(f, "32d_read_privacy_more")
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
        adb("shell input keyevent KEYCODE_BACK"); time.sleep(1.5)
    try:
        real_books(f)
    except Exception as e:
        print("real books failed", e, flush=True)
    try:
        reading_atlas_check(f)
    except Exception as e:
        flog(False, f"reading atlas check stopped: {e}")
    for i, tab in enumerate(["Updates", "History", "Browse"]):
        if tap_text(tab, exact=True):
            time.sleep(4); shot(f, f"3{3 + i}_read_{tab.lower()}")
    tap_text("Library", exact=True); time.sleep(2)
    go_mode("Watch")  # Read -> Watch (cycle)
    time.sleep(5); shot(f, "40_back_to_watch")
    # the same main screens in Voyage, to check Voyage is unchanged (then back to Modern)
    back_to_home()
    tap_settings_tab(); time.sleep(2)
    if tap_text("Appearance & Layout"):
        time.sleep(2)
        if tap_text("Voyage", exact=True):
            time.sleep(3)
            shot(f, "50_voyage_appearance")
            adb("shell input keyevent KEYCODE_BACK"); time.sleep(2)
            back_to_home(); tap_text("Home", exact=True); time.sleep(8)
            shot(f, "51_voyage_watch_home")
            tap_settings_tab(); time.sleep(3); shot(f, "52_voyage_settings")
            tap_text("Home", exact=True); time.sleep(2)
            go_mode("Ani-Drama"); time.sleep(6); shot(f, "53_voyage_anidrama")
            go_mode("Read"); time.sleep(8); shot(f, "54_voyage_read")


if __name__ == "__main__":
    # the emulator's launcher is slow on CI and keeps raising "isn't responding": hide those dialogs
    adb("shell settings put global hide_error_dialogs 1")
    adb("shell settings put global anr_show_background 0")
    adb(f"shell pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    adb("shell settings put global window_animation_scale 1")
    # phone, Fold cover and Fold inner sizes
    sizes = [("phone", "1080x2400", 420), ("fold_cover", "904x2316", 420), ("fold_inner", "1812x2176", 420), ("tablet", "1600x2560", 320)]
    only = os.environ.get("MUGI_SIZE", "")
    for tag, wm, dens in [x for x in sizes if not only or x[0] == only]:
        adb(f"shell wm size {wm}")
        adb(f"shell wm density {dens}")
        time.sleep(3)
        try:
            run(tag)
        except Exception as e:
            print("failed", tag, e)
    adb("shell wm size reset"); adb("shell wm density reset")

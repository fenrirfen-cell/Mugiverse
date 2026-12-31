"""Three made-up novel sites for the test phone (http://10.0.2.2:PORT), each with its own plugin: rows on the front page,
a page that can't be read, and one with only two rows. Books, covers and words are invented; three well-known names are
there so AniList has something to answer."""
import time
import os
import functools, json, struct, threading, zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

WORDS_A = "Iron Quiet Second Paper Winter Hollow Amber Silent Broken Velvet Northern Hidden Copper Last Glass".split()
WORDS_B = "Orchard Harbor Moon Lantern Vow Bell Garden Blade Ferry Shrine Compass Kite Clock Parade River".split()
KNOWN = ["Overlord", "Lord of the Mysteries", "Omniscient Reader's Viewpoint"]


def titles(site):
    step = {"a": 1, "b": 4, "c": 7}[site]
    made = [f"{WORDS_A[i % 15]} {WORDS_B[(i * step + i // 15) % 15]}" for i in range(75)]
    return KNOWN[:2] + made if site == "a" else KNOWN[1:] + made if site == "b" else made


def slug(t):
    return "".join(c if c.isalnum() else "-" for c in t.lower().replace("'", ""))


@functools.lru_cache(None)
def cover(name):
    h = zlib.crc32(name.encode()); c1 = [(h >> s) & 255 for s in (0, 8, 16)]; c2 = [255 - c for c in c1]
    w, hh = 120, 172
    raw = b"".join(b"\0" + bytes(sum(([int(a + (b - a) * y / hh) if (x - 60) ** 2 + (y - 54) ** 2 > 800 else 235 for a, b in zip(c1, c2)] for x in range(w)), [])) for y in range(hh))
    chunk = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, hh, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b"")


def item(t, extra=""):
    return f'<div class="item"><a href="/novel/{slug(t)}"><img src="/cover/{slug(t)}.png" alt="{t}"></a><h3 class="title"><a href="/novel/{slug(t)}">{t}</a></h3>{extra}</div>'


def front(site):
    t = titles(site)
    if site == "b":
        return "<html><body><div id=app></div><script src=/app.js></script></body></html>"
    ago = lambda i: f"{i + 1} hours ago" if i < 6 else f"{i - 5} days ago"
    new = "".join(item(x, f'<span class="chapter"><a href="/novel/{slug(x)}/ch-{120 - i}">Chapter {120 - i}</a></span><span class="time">{ago(i)}</span>') for i, x in enumerate(t[12:26]))
    rows = [("Trending", "".join(map(item, t[:12]))), ("Latest Releases", new)]
    if site == "a":
        rows += [("New Series", "".join(map(item, t[26:38]))), ("Recommended", "".join(map(item, t[38:50])))]
    return "<html><head><title>x</title></head><body>" + "".join(f'<section><div class="head"><h2>{n}</h2><a href="/list/{i}">View all</a></div><div class="items">{b}</div></section>' for i, (n, b) in enumerate(rows)) + "</body></html>"


ASKED = []


DOWN = set()


def server(site, port):
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def do_GET(self):
            # a site that takes its time, and when each question came: are a page's rows asked for together?
            if "/api/" in self.path and os.environ.get("MUGI_ONLY", "").startswith("home90"):
                print("ASK", round(time.time() - T0, 2), port, self.path, flush=True); time.sleep(2)
            if site in DOWN:
                self.close_connection = True
                self.connection.close()
                return
            path = self.path.split("?")[0]; ASKED.append((site, self.path)); kind, code = "text/html", 200
            if path == "/":
                body = front(site).encode()
            elif path.startswith("/cover/"):
                body, kind = cover(path[7:-4]), "image/png"
            elif path.startswith("/api/"):
                _, _, what, page = path.split("/"); page = int(page); t = titles(site)
                if what == "latest":
                    t = t[12:] + t[:12]
                elif what.startswith("genre-"):
                    n = zlib.crc32(what.encode()) % 20; t = t[n:n + 30]
                elif what == "finished":
                    t = t[40:]
                body, kind = json.dumps([{"name": x, "path": "/novel/" + slug(x), "cover": f"http://10.0.2.2:{port}/cover/{slug(x)}.png"} for x in t[(page - 1) * 20:page * 20]]).encode(), "application/json"
            else:
                body = b"<html><body><h1>Book</h1></body></html>"
            self.send_response(code); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(body))); self.end_headers()
            try:
                self.wfile.write(body)
            except OSError:
                pass
    s = ThreadingHTTPServer(("0.0.0.0", port), H); s.daemon_threads = True
    threading.Thread(target=s.serve_forever, daemon=True).start()


T0 = time.time()
SITES = [("a", "Harbor Novels", 8761), ("b", "Quill House", 8762), ("c", "Lantern Reads", 8763)]


def plugin(site, name, port):
    genres = ["Action", "Romance", "Fantasy", "Comedy", "Adult"] + (["Mystery"] if site == "a" else [])
    return """const { fetchApi } = require('@libs/fetch');
class P {
  constructor() {
    this.id = 'ID'; this.name = 'NAME'; this.version = '1.0.0'; this.site = 'SITE/'; this.icon = '';
    this.filters = {
      genre: { type: 'Picker', label: 'Genre', value: '', options: GENRES },
      status: { type: 'Picker', label: 'Status', value: '', options: [{ label: 'All', value: '' }, { label: 'Completed', value: 'finished' }] },
    };
  }
  async list(what, page) {
    const r = await fetchApi('SITE/api/' + what + '/' + page);
    return JSON.parse(await r.text());
  }
  async popularNovels(page, { showLatestNovels, filters }) {
    const g = filters && filters.genre && filters.genre.value, s = filters && filters.status && filters.status.value;
    return this.list(showLatestNovels ? 'latest' : g ? 'genre-' + g : s ? s : 'popular', page);
  }
  async searchNovels(q, page) { return this.list('popular', page); }
  async parseNovel(path) {
    return { path, name: path.split('/').pop(), cover: 'SITE/cover/' + path.split('/').pop() + '.png', summary: 'A made-up book for the test.', author: 'Test Writer', status: 'Ongoing',
      chapters: [1, 2, 3].map(n => ({ name: 'Chapter ' + n, path: path + '/ch-' + n, releaseTime: null, chapterNumber: n })) };
  }
  async parseChapter(path) { return '<p>Words of ' + path + '</p>'; }
}
exports.default = new P();
""".replace("ID", f"test{site}").replace("NAME", name).replace("SITE", f"http://10.0.2.2:{port}").replace("GENRES", json.dumps([{"label": "All", "value": ""}] + [{"label": g, "value": g.lower()} for g in genres]))


def start():
    for site, _, port in SITES:
        server(site, port)


def files():
    """{file name: text} for the plugins folder."""
    out = {}
    for site, name, port in SITES:
        out[f"test{site}.js"] = plugin(site, name, port)
        out[f"test{site}.json"] = json.dumps({"id": f"test{site}", "name": name, "site": f"http://10.0.2.2:{port}/", "lang": "English", "version": "1.0.0", "url": "", "iconUrl": ""})
    return out

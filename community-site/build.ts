// Builds the free Cloudflare Pages site for Community: the draft legal pages and the passkey
// verification file. Nothing here is secret. Run: node --experimental-strip-types build.ts
//
// Environment (all public values):
//   PACKAGE_NAME   Android package of the build that will use passkeys (e.g. com.nuvio.app)
//   CERT_SHA256    SHA-256 fingerprint(s) of that build's signing certificate, "AA:BB:…",
//                  comma-separated for several (e.g. release and debug)
//   CONTACT_EMAIL  optional; otherwise the drafts keep the {{CONTACT_EMAIL}} placeholder
//   SITE_ORIGIN    optional, e.g. https://mugiverse-community.pages.dev (printed in the summary)

import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "dist");
const legal = join(here, "..", "community-legal");

const PAGES: Array<[string, string]> = [
  ["terms", "Terms of Service"],
  ["guidelines", "Friends Guidelines"],
  ["privacy", "Privacy Policy"],
  ["disclaimer", "Liability Disclaimer"],
  ["account-deletion", "Deleting your account"],
];

function escape(text: string): string {
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
}

function inline(text: string): string {
  return escape(text)
    .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
    .replace(/`([^`]+)`/g, "<code>$1</code>");
}

/** Small Markdown subset used by the drafts: headings, paragraphs, lists, tables, bold, code. */
export function markdown(md: string): string {
  const lines = md.split("\n");
  const html: string[] = [];
  let para: string[] = [];
  let list: { ordered: boolean; items: string[] } | null = null;
  let table: string[][] | null = null;
  const flush = () => {
    if (para.length) html.push(`<p>${inline(para.join(" "))}</p>`);
    para = [];
    if (list) html.push(`<${list.ordered ? "ol" : "ul"}>${list.items.map((i) => `<li>${inline(i)}</li>`).join("")}</${list.ordered ? "ol" : "ul"}>`);
    list = null;
    if (table) {
      const [head, , ...rows] = table;
      html.push(`<table><thead><tr>${head.map((c) => `<th>${inline(c)}</th>`).join("")}</tr></thead><tbody>${rows.map((r) => `<tr>${r.map((c) => `<td>${inline(c)}</td>`).join("")}</tr>`).join("")}</tbody></table>`);
    }
    table = null;
  };
  for (const raw of lines) {
    const line = raw.trimEnd();
    const heading = line.match(/^(#{1,3})\s+(.*)$/);
    const bullet = line.match(/^\s*[-*]\s+(.*)$/);
    const numbered = line.match(/^\s*\d+\.\s+(.*)$/);
    if (!line.trim()) {
      flush();
    } else if (heading) {
      flush();
      html.push(`<h${heading[1].length}>${inline(heading[2])}</h${heading[1].length}>`);
    } else if (line.startsWith("|")) {
      if (!table) {
        flush();
        table = [];
      }
      table.push(line.replace(/^\||\|$/g, "").split("|").map((c) => c.trim()));
    } else if (bullet || numbered) {
      const ordered = !!numbered;
      if (para.length || table || (list && list.ordered !== ordered)) flush();
      list ??= { ordered, items: [] };
      list.items.push((bullet ?? numbered)![1]);
    } else if (list && /^\s{2,}/.test(raw)) {
      list.items[list.items.length - 1] += " " + line.trim();
    } else {
      if (list || table) flush();
      para.push(line.trim());
    }
  }
  flush();
  return html.join("\n");
}

const STYLE = `
:root{color-scheme:dark;--bg:#0b1020;--card:rgba(255,255,255,.06);--line:rgba(255,255,255,.12);--text:#e8eef7;--muted:#a7b3c6;--ice:#7dd3fc}
*{box-sizing:border-box}body{margin:0;background:radial-gradient(1200px 600px at 10% -10%,#1b2a4a,transparent),var(--bg);color:var(--text);font:16px/1.6 system-ui,-apple-system,Segoe UI,Roboto,sans-serif}
main{max-width:760px;margin:0 auto;padding:24px 18px 64px}a{color:var(--ice)}h1{font-size:1.7rem;margin:.2em 0}h2{font-size:1.2rem;margin-top:2em}h3{font-size:1.05rem}
.draft{border:1px solid #f59e0b;background:rgba(245,158,11,.12);color:#fde68a;padding:10px 14px;border-radius:14px;margin:12px 0 20px}
nav{display:flex;flex-wrap:wrap;gap:8px;margin:8px 0 16px}nav a{padding:6px 12px;border:1px solid var(--line);border-radius:999px;background:var(--card);text-decoration:none}
table{border-collapse:collapse;width:100%;font-size:.92rem;display:block;overflow-x:auto}th,td{border:1px solid var(--line);padding:6px 8px;text-align:left;vertical-align:top}th{background:var(--card)}
code{background:var(--card);padding:1px 5px;border-radius:6px}p,li{color:var(--text)}`;

function page(title: string, body: string): string {
  const nav = PAGES.map(([slug, label]) => `<a href="/${slug}">${escape(label)}</a>`).join("");
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex,nofollow"><title>${escape(title)} · MugiVerse Friends (draft)</title><style>${STYLE}</style></head>
<body><main><p><a href="/">MugiVerse Friends</a></p><nav>${nav}</nav>
<div class="draft"><strong>Draft for private testing.</strong> Not in force, not legal advice, and not reviewed by a lawyer yet.</div>
${body}</main></body></html>`;
}

function fill(text: string): string {
  const email = process.env.CONTACT_EMAIL?.trim();
  return email && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) ? text.replaceAll("{{CONTACT_EMAIL}}", email) : text;
}

/** "AA:BB:…" (keytool format) → unpadded base64url, as Android puts in the passkey origin. */
export function apkKeyHash(fingerprint: string): string {
  const hex = fingerprint.replace(/:/g, "").trim();
  if (!/^[0-9a-fA-F]{64}$/.test(hex)) throw new Error(`Not a SHA-256 fingerprint: ${fingerprint}`);
  const bytes = Buffer.from(hex, "hex");
  return bytes.toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function build(): void {
  mkdirSync(join(out, ".well-known"), { recursive: true });
  for (const [slug, title] of PAGES) {
    const md = fill(readFileSync(join(legal, `${slug}.md`), "utf8"));
    writeFileSync(join(out, `${slug}.html`), page(title, markdown(md)));
  }
  writeFileSync(join(out, "index.html"), page("MugiVerse Friends", `<h1>MugiVerse Friends</h1>
<p>Private friends, chats, Story Rooms, Reading Together and Watch Party for MugiVerse, a free, noncommercial app distributed only through GitHub. Private testing, invite-only.</p>
<ul>${PAGES.map(([slug, label]) => `<li><a href="/${slug}">${escape(label)}</a></li>`).join("")}</ul>`));
  // "Send my extensions" links (owner decision, Dec 18): /x#<list>. The list stays after "#", so it never reaches this
  // site; the page only hands it to the app when the phone opened the link in a browser instead.
  writeFileSync(join(out, "x.html"), `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Add extensions in MugiVerse</title><style>body{font-family:system-ui,sans-serif;background:#0b1324;color:#eef4ff;margin:0;padding:32px 20px;line-height:1.5}
a.b{display:block;text-align:center;margin:24px 0;padding:14px;border-radius:28px;background:#19f4ff;color:#04121a;font-weight:700;text-decoration:none}p{color:#c3cee3}</style></head>
<body><h1>A friend sent you their MugiVerse extensions</h1><p>Open this link on the phone where MugiVerse is installed. The app shows what's in the list and asks before adding anything.</p>
<a class="b" id="open" href="mugiverse://extensions">Open in MugiVerse</a><p>Only repository addresses and extension names are in the list. No accounts, logins or Debrid.</p>
<script>var d=location.hash.slice(1);if(/^[A-Za-z0-9_-]{16,12000}$/.test(d)){document.getElementById("open").href="mugiverse://extensions?d="+d;}</script></body></html>`);
  // Test site: keep it out of search engines.
  writeFileSync(join(out, "robots.txt"), "User-agent: *\nDisallow: /\n");
  writeFileSync(join(out, "_headers"), [
    "/*",
    "  X-Robots-Tag: noindex, nofollow",
    "  X-Content-Type-Options: nosniff",
    "  Referrer-Policy: no-referrer",
    "  Permissions-Policy: camera=(), microphone=(), geolocation=()",
    "  Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; img-src 'self'; frame-ancestors 'none'",
    "/x",
    "  ! Content-Security-Policy",
    "  Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; frame-ancestors 'none'",
    "/.well-known/assetlinks.json",
    "  Content-Type: application/json",
    "  Access-Control-Allow-Origin: *",
    "",
  ].join("\n"));
  const pkg = process.env.PACKAGE_NAME?.trim();
  const certs = (process.env.CERT_SHA256 ?? "").split(",").map((c) => c.trim()).filter(Boolean);
  if (pkg && certs.length) {
    // Digital Asset Links: lets the app use passkeys for this domain. Public information only.
    const statement = [{
      relation: ["delegate_permission/common.handle_all_urls", "delegate_permission/common.get_login_creds"],
      target: { namespace: "android_app", package_name: pkg, sha256_cert_fingerprints: certs.map((c) => c.toUpperCase()) },
    }];
    writeFileSync(join(out, ".well-known", "assetlinks.json"), JSON.stringify(statement, null, 2) + "\n");
    const origin = process.env.SITE_ORIGIN?.trim();
    console.log("assetlinks.json written.");
    console.log("Worker setting WEBAUTHN_ORIGINS =", [origin, ...certs.map((c) => `android:apk-key-hash:${apkKeyHash(c)}`)].filter(Boolean).join(","));
  } else {
    console.log("PACKAGE_NAME / CERT_SHA256 not set: assetlinks.json skipped (passkeys won't work until it's added).");
  }
  console.log(`Site built in ${out}`);
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) build();

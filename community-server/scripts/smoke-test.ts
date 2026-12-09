// Smoke test against the private test Worker with FICTIONAL users only.
//   node --experimental-strip-types scripts/smoke-test.ts https://mugiverse-community-test.<account>.workers.dev <INVITE-CODE>
// The invite code is a multi-use invite created by the owner in the Moderation Center.
// Keys and recovery phrases live in memory only and are thrown away at the end.
// It creates 3 fictional accounts, posts, reports, starts a Watch Party, joins it and checks
// the live connection. It never sends anything about real people, sources or devices.

import { webcrypto as crypto } from "node:crypto";

const [base, invite] = process.argv.slice(2);
if (!base?.startsWith("https://") || !invite) {
  console.error("usage: smoke-test.ts <https worker url> <invite code>");
  process.exit(2);
}

const b64 = (bytes: ArrayBuffer | Uint8Array) => Buffer.from(bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes)).toString("base64");

async function api(method: string, path: string, body?: unknown, token?: string): Promise<any> {
  const res = await fetch(base + path, {
    method,
    headers: { "content-type": "application/json", ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(`${method} ${path}: ${res.status} ${JSON.stringify(data)}`);
  return data;
}

async function fictional(name: string, config: any): Promise<{ token: string; publicId: string }> {
  const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const spki = b64(await crypto.subtle.exportKey("spki", pair.publicKey));
  const challenge = await api("POST", "/v1/auth/challenge", { purpose: "register" });
  const raw = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, new TextEncoder().encode(challenge.message)));
  // DER-encode the signature as Android Keystore does.
  const int = (b: Uint8Array) => { let i = 0; while (i < b.length - 1 && b[i] === 0) i++; let v = b.slice(i); if (v[0] & 0x80) v = new Uint8Array([0, ...v]); return [0x02, v.length, ...v]; };
  const body = [...int(raw.slice(0, 32)), ...int(raw.slice(32))];
  const der = new Uint8Array([0x30, body.length, ...body]);
  const result = await api("POST", "/v1/auth/register", {
    challengeId: challenge.id, deviceKey: spki, signature: b64(der), handle: name, avatar: config.avatars[0],
    birthYear: 1990, birthMonth: 1, accepted: config.versions, turnstile: "XXXX.DUMMY.TOKEN.XXXX", invite,
  });
  return { token: result.token, publicId: result.me.id };
}

const step = (label: string) => console.log(`✓ ${label}`);
const suffix = Math.floor(Math.random() * 9000 + 1000);
const config = await api("GET", "/v1/config");
step(`config (invite-only: ${config.inviteOnly}, load: ${config.load})`);
const a = await fictional(`TestFox${suffix}`, config);
const b = await fictional(`TestOwl${suffix}`, config);
const c = await fictional(`TestElk${suffix}`, config);
step("3 fictional accounts");
const posted = await api("POST", "/v1/rooms/lounge/posts", { body: "Hello from a fictional test account" }, a.token);
step("post in the Lounge");
await api("POST", "/v1/reports", { roomId: "lounge", postId: posted.posts[0].id, category: "other", note: "smoke test" }, b.token);
step("report filed");
const refused = await fetch(base + "/v1/rooms/lounge/posts", { method: "POST", headers: { "content-type": "application/json", authorization: `Bearer ${b.token}` }, body: JSON.stringify({ body: "see example.com" }) });
if (refused.status !== 422) throw new Error("link filter didn't refuse a link");
step("link filter");
const party = await api("POST", "/v1/parties", { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "Smoke Test Film" }, a.token);
await api("POST", "/v1/parties/join", { code: party.code }, b.token);
step("Watch Party created and joined");
const ws = new WebSocket(base.replace("https://", "wss://") + `/v1/parties/${party.party.id}/live`, { headers: { authorization: `Bearer ${b.token}` } } as any);
const hello = await new Promise<any>((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error("no hello within 10 s")), 10_000);
  ws.addEventListener("message", (e: any) => { const m = JSON.parse(String(e.data)); if (m.t === "hello") { clearTimeout(timer); resolve(m); } });
  ws.addEventListener("error", () => reject(new Error("WebSocket error")));
});
step(`live party connection (state seq ${hello.state.seq})`);
ws.close();
await api("POST", `/v1/parties/${party.party.id}/host`, { action: "end" }, a.token);
for (const user of [a, b, c]) await api("DELETE", "/v1/me", undefined, user.token);
step("party ended and fictional accounts deleted");
console.log("Smoke test passed.");

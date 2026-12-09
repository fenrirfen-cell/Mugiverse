// Smoke test against the private test Worker with FICTIONAL users only.
//   node --experimental-strip-types scripts/smoke-test.ts https://mugiverse-community-test.<account>.workers.dev <INVITE-CODE>
// The invite code is a multi-use invite created by the owner in the Moderation Center.
// Keys and recovery phrases live in memory only and are thrown away at the end.
// MugiVerse Friends (private-only): it creates 3 fictional accounts, makes them friends with
// codes, checks public rooms are off, sends direct and group messages (cursing allowed, a test
// slur blocked, a link refused), previews and files a report with chosen evidence, starts a
// friends-only Watch Party with an invitation, checks the live connection, then deletes
// everything it made. It never sends anything about real people, sources or devices.

import { webcrypto as crypto } from "node:crypto";

const [base, invite] = process.argv.slice(2);
if (!(base?.startsWith("https://") || (process.env.SMOKE_LOCAL === "1" && base?.startsWith("http://127.0.0.1"))) || !invite) {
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
const pause = () => new Promise((r) => setTimeout(r, 1_100)); // chat pacing on the server
const suffix = Math.floor(Math.random() * 9000 + 1000);
const config = await api("GET", "/v1/config");
step(`config (invite-only: ${config.inviteOnly}, load: ${config.load})`);
const a = await fictional(`TestFox${suffix}`, config);
const b = await fictional(`TestOwl${suffix}`, config);
const c = await fictional(`TestElk${suffix}`, config);
step("3 fictional accounts");
const status = async (method: string, path: string, body: unknown, token: string) =>
  (await fetch(base + path, { method, headers: { "content-type": "application/json", authorization: `Bearer ${token}` }, body: JSON.stringify(body) })).status;
if (!config.privateOnly) throw new Error("server isn't in private-only mode");
if ((await status("GET", "/v1/rooms/lounge/posts", undefined, a.token)) !== 404) throw new Error("public rooms are reachable");
step("public rooms are off");
const befriend = async (x: { token: string }, y: { token: string }) => {
  const code = (await api("GET", "/v1/friends", undefined, y.token)).code;
  await api("POST", "/v1/friends/requests", { code }, x.token);
  const req = (await api("GET", "/v1/friends", undefined, y.token)).incoming[0];
  await api("POST", `/v1/friends/requests/${req.id}/accept`, {}, y.token);
};
await befriend(a, b);
await befriend(a, c);
step("friends via codes");
const dm = await api("POST", "/v1/conversations", { kind: "dm", with: b.publicId }, a.token);
const sent = await api("POST", `/v1/rooms/${dm.id}/posts`, { body: "Hello from a fictional test account, damn this is fun" }, a.token);
if ((await status("POST", `/v1/rooms/${dm.id}/posts`, { body: "canaryslurtest" }, a.token)) !== 422) throw new Error("test slur wasn't blocked");
if ((await status("POST", `/v1/rooms/${dm.id}/posts`, { body: "see example.com" }, a.token)) !== 422) throw new Error("link filter didn't refuse a link");
step("direct message, cursing allowed, test slur blocked, link refused");
if ((await status("GET", `/v1/rooms/${dm.id}/posts`, undefined, c.token)) !== 404) throw new Error("a non-member could read a direct message");
step("non-members can't read the chat");
const group = await api("POST", "/v1/conversations", { kind: "group", title: "Smoke test group", members: [b.publicId, c.publicId] }, a.token);
await pause();
await api("POST", `/v1/rooms/${group.id}/posts`, { body: "group hello" }, a.token);
const preview = await api("POST", "/v1/reports/preview", { roomId: dm.id, postId: sent.posts[0].id }, b.token);
if (preview.evidence.length !== 1) throw new Error("report preview included more than the selected message");
await api("POST", "/v1/reports", { roomId: dm.id, postId: sent.posts[0].id, category: "other", note: "smoke test" }, b.token);
step("group chat, report preview and report");
const party = await api("POST", "/v1/parties", { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "Smoke Test Film", invite: [b.publicId] }, a.token);
await api("POST", `/v1/parties/${party.party.id}/accept`, {}, b.token);
step("friends-only Watch Party created and invitation accepted");
if (process.env.SMOKE_LOCAL === "1") { console.log("(local check: live connection skipped)"); } else {
const ws = new WebSocket(base.replace("https://", "wss://") + `/v1/parties/${party.party.id}/live`, { headers: { authorization: `Bearer ${b.token}` } } as any);
const hello = await new Promise<any>((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error("no hello within 10 s")), 10_000);
  ws.addEventListener("message", (e: any) => { const m = JSON.parse(String(e.data)); if (m.t === "hello") { clearTimeout(timer); resolve(m); } });
  ws.addEventListener("error", () => reject(new Error("WebSocket error")));
});
step(`live party connection (state seq ${hello.state.seq})`);
ws.close();
}
await api("POST", `/v1/parties/${party.party.id}/host`, { action: "end" }, a.token);
await api("DELETE", `/v1/conversations/${group.id}`, undefined, a.token);
for (const user of [a, b, c]) await api("DELETE", "/v1/me", undefined, user.token);
step("party ended, chats and fictional accounts deleted");
console.log("Smoke test passed. (The report stays in the Moderation Center until its retention ends; dismiss it there.)");

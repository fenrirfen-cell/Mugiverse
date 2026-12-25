// Notifications for phones whose app is closed: who is told, what they are told, and that only their phone can read it.
import assert from "node:assert/strict";
import { test } from "node:test";
import { b64Decode, b64urlEncode, utf8 } from "../src/lib/crypto.ts";
import { encryptFor, newPushKeys, sendAll, validTarget, type PushJob } from "../src/push.ts";
import { befriend, makeWorld, register } from "./harness.ts";

const S = crypto.subtle;
const cat = (...a: Uint8Array[]) => new Uint8Array(Buffer.concat(a));

async function phone(name: string) {
  const pair = (await S.generateKey({ name: "ECDH", namedCurve: "P-256" }, true, ["deriveBits"])) as CryptoKeyPair;
  const pub = new Uint8Array((await S.exportKey("raw", pair.publicKey)) as ArrayBuffer);
  const auth = crypto.getRandomValues(new Uint8Array(16));
  const target = { endpoint: `https://fcm.googleapis.com/fcm/send/${name.padEnd(24, "x")}:APA91`, p256dh: b64urlEncode(pub), auth: b64urlEncode(auth) };
  const hkdf = async (salt: any, ikm: any, info: any, n: number) => new Uint8Array(await S.deriveBits({ name: "HKDF", hash: "SHA-256", salt, info }, await S.importKey("raw", ikm, "HKDF", false, ["deriveBits"]), n * 8));
  const read = async (m: Uint8Array) => {
    const salt = m.slice(0, 16), their = m.slice(21, 86);
    const shared = new Uint8Array(await S.deriveBits({ name: "ECDH", public: await S.importKey("raw", their, { name: "ECDH", namedCurve: "P-256" }, false, []) } as any, pair.privateKey, 256));
    const ikm = await hkdf(auth, shared, cat(utf8("WebPush: info\0"), pub, their), 32);
    const key = await S.importKey("raw", await hkdf(salt, ikm, utf8("Content-Encoding: aes128gcm\0"), 16), "AES-GCM", false, ["decrypt"]);
    const out = new Uint8Array(await S.decrypt({ name: "AES-GCM", iv: await hkdf(salt, ikm, utf8("Content-Encoding: nonce\0"), 12) }, key, m.slice(86)));
    return new TextDecoder().decode(out.slice(0, out.lastIndexOf(2)));
  };
  return { target, read };
}

test("push: only that phone can read it, and Google can check who sent it", async () => {
  const [a, b] = [await phone("a"), await phone("b")];
  const m = await encryptFor(a.target, "hi 🎉");
  assert.equal(await a.read(m), "hi 🎉");
  await assert.rejects(b.read(m));
  const keys = await newPushKeys();
  assert.match(keys.publicKey, /^[A-Za-z0-9_-]{87}$/); // the shape phones ask for
  const seen: any[] = [];
  const answers: Record<string, number> = { [a.target.endpoint]: 201, [b.target.endpoint]: 410 };
  const jobs: PushJob[] = [a, b].map((p) => ({ ...p.target, payload: "x", ttl: 60 }));
  const gone = await sendAll(jobs, keys, "https://rules.test", Date.UTC(2026, 0, 1), (async (url: string, init: any) => {
    seen.push(init);
    return new Response(null, { status: answers[url] });
  }) as any);
  assert.deepEqual(gone, [b.target.endpoint]);
  const [, jwt, k] = seen[0].headers.authorization.match(/^vapid t=([^,]+), k=(.+)$/);
  const [h, c, sig] = jwt.split(".");
  assert.equal(JSON.parse(Buffer.from(c, "base64url").toString()).aud, "https://fcm.googleapis.com");
  const pub = await S.importKey("raw", b64Decode(k), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  assert.ok(await S.verify({ name: "ECDSA", hash: "SHA-256" }, pub, b64Decode(sig), utf8(`${h}.${c}`)));
  assert.equal(seen[0].headers.urgency, "high");
});

test("push: an address that isn't Google's is refused", async () => {
  const { target } = await phone("a");
  assert.ok(validTarget(target));
  for (const endpoint of ["http://fcm.googleapis.com/fcm/send/aaaaaaaaaaaaaaaaaaaaaaaa", "https://evil.test/fcm/send/aaaaaaaaaaaaaaaaaaaaaaaa", "https://fcm.googleapis.com.evil.test/fcm/send/aaaaaaaaaaaaaaaaaaaaaaaa", "https://fcm.googleapis.com@evil.test/fcm/send/aaaaaaaaaaaaaaaaaaaaaaaa", "https://fcm.googleapis.com/other/aaaaaaaaaaaaaaaaaaaaaaaaaaaa"]) {
    assert.equal(validTarget({ ...target, endpoint }), null);
  }
  assert.equal(validTarget({ ...target, auth: "x" }), null);
});

test("push: messages, requests and invitations reach the right people", async () => {
  const w = await makeWorld({ privateOnly: true });
  const [a, b, c] = [await register(w, "Alpha"), await register(w, "Bravo"), await register(w, "Charlie")];
  const phones: Record<string, any> = {};
  for (const [name, who] of [["a", a], ["b", b], ["c", c]] as const) {
    phones[name] = await phone(name);
    assert.equal((await w.call("PUT", "/v1/push", phones[name].target, who.token)).status, 200);
    assert.deepEqual([JSON.parse(w.pushed[0].payload).k, w.pushed.splice(0).length], ["hello", 1]);
  }
  const key = (await w.call("GET", "/v1/push", undefined, a.token)).data.key;
  assert.equal((await w.call("GET", "/v1/push", undefined, b.token)).data.key, key); // the same for everyone, for good
  assert.equal((await w.call("GET", "/v1/push")).status, 401);
  const took = () => w.pushed.splice(0).map((j) => ({ to: ["a", "b", "c"].find((n) => phones[n].target.endpoint === j.endpoint), ...JSON.parse(j.payload), at: 0 })).filter((p) => p.k !== "hello");

  const code = (await w.call("POST", "/v1/friends/code", {}, b.token)).data.code;
  await w.call("POST", "/v1/friends/requests", { code }, a.token);
  assert.deepEqual(took().map((p) => [p.k, p.n]), [["request", "Alpha"]]);
  const req = (await w.call("GET", "/v1/friends", undefined, b.token)).data.incoming[0].id;
  await w.call("POST", `/v1/friends/requests/${req}/accept`, {}, b.token);
  assert.deepEqual(took().map((p) => [p.k, p.n]), [["friends", "Bravo"]]);
  await befriend(w, a, c);
  took();

  const chat = (await w.call("POST", "/v1/conversations", { kind: "dm", with: b.publicId }, a.token)).data.id;
  const say = async (who: any, body: any) => { w.clock.advance(5_000); return w.call("POST", `/v1/rooms/${chat}/posts`, body, who.token); };
  await say(a, { body: "movie tonight?" });
  let got = took();
  assert.equal(got.length, 1);
  assert.deepEqual([got[0].k, got[0].c, got[0].n, got[0].b, got[0].g], ["chat", chat, "Alpha", "movie tonight?", null]);
  await say(a, { body: "the ending!", spoiler: { kind: "whole" } });
  got = took();
  assert.deepEqual([got[0].s, got[0].b], ["spoiler", undefined]); // never on a lock screen
  await say(a, { body: "é".repeat(1_900) });
  assert.equal(took()[0].b.length, 300);
  await w.call("PUT", `/v1/conversations/${chat}/mute`, { on: true }, b.token);
  await say(a, { body: "psst" });
  assert.equal(took().length, 0);
  await w.call("PUT", `/v1/conversations/${chat}/mute`, { on: false }, b.token);

  await say(a, { sticker: undefined, body: "again" });
  took();
  const one = (await w.call("GET", "/v1/unread", undefined, b.token)).data;
  await say(a, { body: "and again" });
  took();
  const two = (await w.call("GET", "/v1/unread", undefined, b.token)).data;
  assert.deepEqual([one.chats, two.chats, two.latest > one.latest], [1, 1, true]);
  const made = await w.call("POST", "/v1/parties", { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "The Matrix", invite: [b.publicId] }, a.token);
  assert.equal(made.status, 201);
  got = took();
  assert.deepEqual(got.map((p) => [p.k, p.p, p.n, p.t]), [["party", made.data.party.id, "Alpha", "The Matrix"]]);
  // Asking again works, but not over and over; someone already inside isn't asked.
  const invite = (who: any) => w.call("POST", `/v1/parties/${made.data.party.id}/invite`, { members: [who.publicId] }, a.token);
  await invite(b);
  assert.equal(took().length, 0);
  w.clock.advance(31_000);
  await invite(b);
  assert.equal(took().length, 1);
  await invite(c);
  assert.deepEqual(took().map((p) => p.to), [c.publicId]);
  await w.call("POST", `/v1/parties/${made.data.party.id}/accept`, {}, b.token);
  w.clock.advance(31_000);
  await invite(b);
  assert.equal(took().length, 0);

  // One phone belongs to whoever signed in last; signing out forgets it.
  await w.call("PUT", "/v1/push", phones.b.target, c.token);
  await say(a, { body: "who?" });
  assert.equal(took().length, 0);
  await w.call("PUT", "/v1/push", phones.b.target, b.token);
  await w.call("DELETE", "/v1/push", { endpoint: phones.b.target.endpoint }, a.token); // not yours: nothing happens
  await say(a, { body: "you" });
  assert.equal(took().length, 1);
  await w.call("DELETE", "/v1/push", { endpoint: phones.b.target.endpoint }, b.token);
  await say(a, { body: "gone" });
  assert.equal(took().length, 0);
  await w.call("PUT", "/v1/push", phones.b.target, b.token);
  await w.call("POST", "/v1/auth/revoke-all", {}, b.token);
  await say(a, { body: "gone" });
  assert.equal(took().length, 0);
});

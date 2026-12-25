// Screen sharing in private chats: who may start, watch and stop, and that connection messages only pass between the
// person sharing and one person watching.
import assert from "node:assert/strict";
import { test } from "node:test";
import { befriend, makeWorld, register } from "./harness.ts";
import type { ShareSocket } from "../src/share.ts";

function join(w: any, chat: string, publicId: string, shareId: string, host: boolean) {
  const s = w.shares.get(chat)!;
  s.hub.shareAccess(publicId, shareId, host);
  const got: any[] = [];
  const socket: ShareSocket & { got: any[]; code: number | null; silentSince: number | null } = {
    publicId, conn: `${publicId}-${Math.random()}`, host, shareId, windowStart: 0, count: 0, got, code: null, silentSince: null as number | null,
    get seenAt() { return this.silentSince ?? w.clock.now(); },
    send: (t: string) => got.push(JSON.parse(t)),
    close: (code: number) => { socket.code = code; const i = s.sockets.indexOf(socket); if (i >= 0) s.sockets.splice(i, 1); },
    save: () => {},
  };
  s.sockets.push(socket);
  s.hub.connected(socket);
  return socket;
}

test("screen sharing: start, watch, introduce the phones, stop", async () => {
  const w = await makeWorld({ privateOnly: true });
  const [host, a, b] = [await register(w, "Host"), await register(w, "Alpha"), await register(w, "Bravo")];
  await befriend(w, host, a);
  const chat = (await w.call("POST", "/v1/conversations", { kind: "dm", with: a.publicId }, host.token)).data.id;
  assert.equal((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share, null);
  const started = await w.call("POST", `/v1/rooms/${chat}/share`, { sound: true }, host.token);
  assert.equal(started.status, 201);
  const id = started.data.id;
  // Outsiders see and start nothing.
  assert.equal((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, b.token)).status, 404);
  assert.equal((await w.call("POST", `/v1/rooms/${chat}/share`, {}, b.token)).status, 404);
  const now = (await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share;
  assert.deepEqual([now.id, now.by, now.sound, now.live], [id, host.publicId, true, true]);
  const card = async () => (await w.call("GET", `/v1/rooms/${chat}/posts`, undefined, a.token)).data.posts.find((p: any) => p.card?.shareId === id).card;
  assert.deepEqual([(await card()).kind, (await card()).minutes], ["screen", undefined]);
  // One at a time.
  assert.equal((await w.call("POST", `/v1/rooms/${chat}/share`, {}, a.token)).status, 409);

  // Only the person sharing connects as the sharer.
  const hub = w.shares.get(chat)!.hub;
  assert.throws(() => hub.shareAccess(a.publicId, id, true));
  assert.throws(() => hub.shareAccess(host.publicId, id, false));
  const hs = join(w, chat, host.publicId, id, true);
  assert.ok(hs.got[0].ice[0].urls[0].startsWith("stun:"));
  const v1 = join(w, chat, a.publicId, id, false);
  const v2 = join(w, chat, "other", id, false);
  assert.deepEqual(hs.got.filter((m: any) => m.t === "viewer").map((m: any) => m.conn), [v1.conn, v2.conn]);
  hub.message(hs, JSON.stringify({ t: "rtc", to: v1.conn, data: { sdp: "offer" } }));
  assert.deepEqual(v1.got.at(-1), { t: "rtc", from: hs.conn, data: { sdp: "offer" } });
  assert.ok(!v2.got.some((m: any) => m.t === "rtc"));
  // Someone watching only ever reaches the person sharing.
  hub.message(v1, JSON.stringify({ t: "rtc", to: v2.conn, data: { sdp: "answer" } }));
  assert.equal(hs.got.at(-1).data.sdp, "answer");
  assert.ok(!v2.got.some((m: any) => m.t === "rtc"));
  join(w, chat, "third", id, false);
  assert.throws(() => hub.shareAccess("fourth", id, false));
  // Reconnecting replaces the old connection.
  const again = join(w, chat, a.publicId, id, false);
  assert.equal(v1.code, 4002);

  // Only the sharer stops it; everyone watching is told, and the card says how long it ran.
  await w.call("DELETE", `/v1/rooms/${chat}/share?id=${id}`, undefined, a.token);
  assert.equal(again.code, null);
  w.clock.advance(48 * 60_000);
  assert.equal((await w.call("DELETE", `/v1/rooms/${chat}/share?id=${id}`, undefined, host.token)).status, 200);
  assert.equal(again.got.at(-1).t, "ended");
  assert.equal(again.code, 4000);
  assert.equal((await card()).minutes, 48);
  assert.equal((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share, null);
});

test("screen sharing: a phone that vanished ends the share by itself, and floods are cut off", async () => {
  const w = await makeWorld({ privateOnly: true });
  const [host, a] = [await register(w, "Host"), await register(w, "Alpha")];
  await befriend(w, host, a);
  const chat = (await w.call("POST", "/v1/conversations", { kind: "dm", with: a.publicId }, host.token)).data.id;
  const id = (await w.call("POST", `/v1/rooms/${chat}/share`, {}, host.token)).data.id;
  const s = w.shares.get(chat)!;
  const hs = join(w, chat, host.publicId, id, true);
  const v = join(w, chat, a.publicId, id, false);
  w.clock.advance(10 * 60_000);
  assert.ok((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share);
  // A connection that died without a word doesn't keep the share alive.
  hs.silentSince = w.clock.now();
  w.clock.advance(80_000);
  assert.equal((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share, null);
  w.clock.advance(-80_000);
  hs.silentSince = null;
  s.hub.disconnected(hs);
  s.sockets.splice(s.sockets.indexOf(hs), 1);
  assert.deepEqual(v.got.at(-1), { t: "host", on: false });
  w.clock.advance(20_000);
  assert.ok((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share, "a short drop is fine");
  w.clock.advance(60_000);
  assert.equal((await w.call("GET", `/v1/rooms/${chat}/share`, undefined, a.token)).data.share, null);
  // Then the other person can share; the old card gets its length (up to when the phone was last seen).
  assert.equal((await w.call("POST", `/v1/rooms/${chat}/share`, {}, a.token)).status, 201);
  const posts = (await w.call("GET", `/v1/rooms/${chat}/posts`, undefined, a.token)).data.posts;
  assert.equal(posts.find((p: any) => p.card?.shareId === id).card.minutes, 10);
  const id2 = posts[0].card.shareId;
  const h2 = join(w, chat, a.publicId, id2, true);
  for (let i = 0; i < 201; i++) if (h2.code === null) s.hub.message(h2, JSON.stringify({ t: "rtc", to: "x", data: {} }));
  assert.equal(h2.code, 4005);
});

test("screen sharing: the card and the notification say which show", async () => {
  const w = await makeWorld({ privateOnly: true });
  const [host, a] = [await register(w, "Host"), await register(w, "Alpha")];
  await befriend(w, host, a);
  const chat = (await w.call("POST", "/v1/conversations", { kind: "dm", with: a.publicId }, host.token)).data.id;
  const show = { format: "tv", title: "Star Harbor", mediaKey: "tmdb:tv:1399", season: 1, episode: 4 };
  const start = (s: unknown) => w.call("POST", `/v1/rooms/${chat}/share`, { sound: true, show: s }, host.token);
  // public facts only: nothing about where it comes from
  assert.equal((await start({ ...show, url: "https://example.com/a.mkv" })).status, 400);
  const started = await start(show);
  assert.equal(started.status, 201);
  const card = started.data.posts[0].card;
  assert.deepEqual([card.kind, card.titles[0].title, card.titles[0].mediaKey, card.season, card.episode], ["screen", "Star Harbor", "tmdb:tv:1399", 1, 4]);
  // an odd episode is left out, the title stays
  w.clock.advance(60_000);
  const again = await start({ ...show, season: -1 });
  assert.deepEqual([again.data.posts[0].card.titles.length, again.data.posts[0].card.season], [1, undefined]);
});

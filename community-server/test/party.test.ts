// Watch Party: private invitations, server-authoritative sync, ready checks, host controls,
// reconnection behaviour, chat under Community rules, and privacy of what is shared.
import assert from "node:assert/strict";
import { test } from "node:test";
import { apply, newState, positionAt, transferHost } from "../src/party-session.ts";
import { connect, DAY, makeOwner, makeWorld, register, relogin, send, stepUp } from "./harness.ts";

const MOVIE = { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "A Film" };
const SHOW = { mediaKey: "tmdb:tv:1399", mediaType: "tv", title: "A Show", season: 1, episode: 1 };

async function party(w: any, host: any, body: Record<string, unknown> = MOVIE) {
  const res = await w.call("POST", "/v1/parties", body, host.token);
  assert.equal(res.status, 201, JSON.stringify(res.data));
  return res.data as { party: any; code: string; state: any };
}

test("parties are private: public catalog titles only, single invitation code, limits and blocks respected", async () => {
  const w = await makeWorld();
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  // No local files, URLs or made-up ids.
  for (const bad of [{ ...MOVIE, mediaKey: "file:///movies/x.mkv" }, { ...MOVIE, mediaKey: "https://example.com/stream.m3u8" }, { ...MOVIE, mediaType: "local" }]) {
    assert.equal((await w.call("POST", "/v1/parties", bad, host.token)).status, 400);
  }
  const { party: p, code } = await party(w, host);
  assert.match(code, /^[A-Z2-9]{5}-[A-Z2-9]{5}-[A-Z2-9]{5}$/);
  assert.equal((await w.call("POST", "/v1/parties/join", { code: "AAAAA-AAAAA-AAAAA" }, guest.token)).status, 404);
  const joined = await w.call("POST", "/v1/parties/join", { code: code.toLowerCase() }, guest.token);
  assert.equal(joined.status, 200);
  assert.deepEqual(joined.data.party.members.sort(), [host.publicId, guest.publicId].sort());
  // What members get about each other: public ids, usernames and avatars only.
  const info = JSON.stringify(joined.data);
  assert.ok(!/device|recovery|role|status|email/.test(info));
  // Not a member: the party and its chat don't exist for you.
  const stranger = await register(w, "Stranger");
  assert.equal((await w.call("GET", `/v1/parties/${p.id}`, undefined, stranger.token)).status, 404);
  assert.equal((await w.call("GET", `/v1/rooms/${p.roomId}/posts`, undefined, stranger.token)).status, 404);
  // Someone the host blocked can't join.
  await w.call("PUT", `/v1/relations/${stranger.publicId}/block`, undefined, host.token);
  assert.equal((await w.call("POST", "/v1/parties/join", { code }, stranger.token)).status, 404);
  // Locked: no new members.
  await w.call("POST", `/v1/parties/${p.id}/host`, { action: "lock" }, host.token);
  const late = await register(w, "Late");
  assert.equal((await w.call("POST", "/v1/parties/join", { code }, late.token)).status, 403);
  await w.call("POST", `/v1/parties/${p.id}/host`, { action: "unlock" }, host.token);
  // Full at 8.
  for (let i = 0; i < 6; i++) {
    const m = await register(w, `Fan${i}`);
    assert.equal((await w.call("POST", "/v1/parties/join", { code }, m.token)).status, 200);
  }
  assert.equal((await w.call("POST", "/v1/parties/join", { code }, late.token)).status, 404);
  // Mature parties need Mature access.
  assert.equal((await w.call("POST", "/v1/parties", { ...MOVIE, area: "mature" }, guest.token)).status, 403);
  // A new code replaces the old one.
  const fresh = await w.call("POST", `/v1/parties/${p.id}/host`, { action: "new_code" }, host.token);
  assert.notEqual(fresh.data.code, code);
  assert.equal((await w.call("POST", `/v1/parties/${p.id}/host`, { action: "new_code" }, guest.token)).status, 403);
});

test("sync: the host controls play, pause and seek; the server keeps time; members can't take over", async () => {
  const w = await makeWorld();
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  const { party: p, code } = await party(w, host);
  await w.call("POST", "/v1/parties/join", { code }, guest.token);
  const h = connect(w, p.roomId, host.publicId);
  const g = connect(w, p.roomId, guest.publicId);
  assert.equal(g.last("hello").state.playing, false);
  assert.equal(g.last("hello").you, guest.publicId);
  // Clock samples for drift correction.
  send(w, p.roomId, g, { t: "sync", n: 7 });
  assert.equal(g.last("sync").n, 7);
  assert.equal(g.last("sync").serverMs, w.clock.now());
  // Guests can't control by default.
  send(w, p.roomId, g, { t: "control", action: "pause", positionMs: 0 });
  assert.equal(g.last("error").code, "not_host");
  send(w, p.roomId, h, { t: "control", action: "play", positionMs: 60_000 });
  assert.equal(g.last("state").action, "play");
  assert.equal(g.last("state").state.playing, true);
  w.clock.advance(10_000);
  assert.equal(w.parties.get(p.roomId)!.hub.position(), 70_000);
  send(w, p.roomId, h, { t: "control", action: "seek", positionMs: 120_000 });
  send(w, p.roomId, h, { t: "control", action: "pause" });
  assert.equal(g.last("state").state.positionMs, 120_000);
  assert.equal(g.last("state").state.playing, false);
  // Bad positions are refused.
  send(w, p.roomId, h, { t: "control", action: "seek", positionMs: -5 });
  assert.equal(h.last("error").code, "bad_position");
  // The host can let everyone control.
  send(w, p.roomId, h, { t: "settings", everyoneControls: true });
  send(w, p.roomId, g, { t: "control", action: "play", positionMs: 120_000 });
  assert.equal(h.last("state").state.by, guest.publicId);
  // Extra fields (a URL, headers, a file name) are never stored or relayed.
  send(w, p.roomId, h, { t: "control", action: "seek", positionMs: 300_000, url: "https://cdn.example/x.m3u8", headers: { Cookie: "x" }, file: "Movie.mkv" });
  const relayed = JSON.stringify(g.received);
  assert.ok(!relayed.includes("cdn.example") && !relayed.includes("Cookie") && !relayed.includes(".mkv"));
  // Status: rounded "behind" only, never exact positions.
  send(w, p.roomId, g, { t: "status", status: "buffering", positionMs: w.parties.get(p.roomId)!.hub.position() - 12_300 });
  const presence = h.last("presence").members.find((m: any) => m.id === guest.publicId);
  assert.equal(presence.status, "buffering");
  assert.equal(presence.behindS, 10);
  assert.ok(!("positionMs" in presence));
  // Flooding is limited (5 messages per second).
  for (let i = 0; i < 8; i++) send(w, p.roomId, g, { t: "sync", n: i });
  assert.equal(g.last("error").code, "slow_down");
});

test("ready checks, episodes, host away and back, host handover, kicks and leaving", async () => {
  const w = await makeWorld();
  const host = await register(w, "Host");
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const { party: p, code } = await party(w, host, SHOW);
  for (const m of [a, b]) await w.call("POST", "/v1/parties/join", { code }, m.token);
  const h = connect(w, p.roomId, host.publicId);
  const sa = connect(w, p.roomId, a.publicId);
  const sb = connect(w, p.roomId, b.publicId);
  assert.deepEqual(sa.last("hello").state.episode, { season: 1, episode: 1 });
  send(w, p.roomId, h, { t: "control", action: "play", positionMs: 0 });
  send(w, p.roomId, h, { t: "ready_check" });
  assert.equal(sa.last("state").state.playing, false);
  send(w, p.roomId, sa, { t: "ready", ready: true });
  send(w, p.roomId, sb, { t: "ready", ready: false });
  const check = h.last("state").state.readyCheck;
  assert.deepEqual(check.ready, [a.publicId]);
  assert.deepEqual(check.notReady, [b.publicId]);
  send(w, p.roomId, h, { t: "control", action: "play" });
  assert.equal(h.last("state").state.readyCheck, null);
  // Next episode: position resets, paused.
  send(w, p.roomId, sa, { t: "episode", season: 1, episode: 2 });
  assert.equal(sa.last("error").code, "not_host");
  send(w, p.roomId, h, { t: "episode", season: 1, episode: 2 });
  assert.deepEqual(sb.last("state").state.episode, { season: 1, episode: 2 });
  // Host disconnects: after a minute playback pauses so nobody runs ahead; reconnecting resumes control.
  send(w, p.roomId, h, { t: "control", action: "play", positionMs: 0 });
  const hub = w.parties.get(p.roomId)!.hub;
  h.close(1006);
  assert.ok(hub.disconnected(h));
  w.clock.advance(61_000);
  hub.alarm();
  assert.equal(sa.last("state").action, "host_away");
  assert.equal(sa.last("state").state.playing, false);
  const h2 = connect(w, p.roomId, host.publicId);
  assert.equal(sa.last("state").action, "host_back");
  // Handover, then the old host can't control.
  await w.call("POST", `/v1/parties/${p.id}/host`, { action: "transfer", publicId: a.publicId }, host.token);
  assert.equal(sb.last("state").state.host, a.publicId);
  send(w, p.roomId, h2, { t: "control", action: "play" });
  assert.equal(h2.last("error").code, "not_host");
  // Kick: their connection closes and they can't come back with the code.
  await w.call("POST", `/v1/parties/${p.id}/host`, { action: "kick", publicId: b.publicId }, a.token);
  assert.equal(sb.closedWith, 4004);
  assert.equal((await w.call("GET", `/v1/rooms/${p.roomId}/posts`, undefined, b.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/parties/join", { code }, b.token)).status, 404);
  // The host leaves: the longest-present member becomes host.
  await w.call("POST", `/v1/parties/${p.id}/leave`, undefined, a.token);
  assert.equal(h2.last("state").state.host, host.publicId);
});

test("party chat follows the rules: slurs blocked, no links, reports, Spoiler Shield, blocks", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  await w.call("PUT", "/v1/mod/hate-terms", { custom: [{ term: "zorblax", tier: "censor", lang: "en" }], allow: [] }, owner.token);
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  const { party: p, code } = await party(w, host, SHOW);
  await w.call("POST", "/v1/parties/join", { code }, guest.token);
  const g = connect(w, p.roomId, guest.publicId);
  const sent = await w.call("POST", `/v1/rooms/${p.roomId}/posts`, { body: "you z0rblax" }, host.token);
  assert.equal(sent.status, 422);
  assert.equal(sent.data.error.code, "blocked_hate");
  assert.equal((await w.call("POST", `/v1/rooms/${p.roomId}/posts`, { body: "watch at example.com" }, host.token)).status, 422);
  // Spoiler marks work the same way as in rooms.
  w.clock.advance(31_000); // new accounts post at most every 30 seconds
  const spoiler = await w.call("POST", `/v1/rooms/${p.roomId}/posts`, { body: "the ending!", spoiler: { kind: "whole" } }, host.token);
  assert.equal(spoiler.data.posts[0].spoiler.kind, "whole");
  // The guest's app is told to refresh (a ping, never the text).
  assert.ok(g.received.some((m) => m.type === "changed"));
  // Report a party message: moderators see it in the queue (as with rooms).
  const report = await w.call("POST", "/v1/reports", { roomId: p.roomId, postId: spoiler.data.posts[0].id, category: "spoiler_mislabeled" }, guest.token);
  assert.equal(report.status, 201);
  // Blocking hides the host's messages for the guest.
  await w.call("PUT", `/v1/relations/${host.publicId}/mute`, undefined, guest.token);
  assert.equal((await w.call("GET", `/v1/rooms/${p.roomId}/posts`, undefined, guest.token)).data.posts.length, 0);
  // Blocked text is never stored anywhere.
  const quoted = await w.call("GET", `/v1/rooms/${p.roomId}/posts`, undefined, host.token);
  assert.ok(!JSON.stringify(quoted.data).includes("z0rb"));
});

test("ending: host, staff and idle; chat is wiped a day later", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const ownerKey = await makeOwner(w, owner);
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  const one = await party(w, host);
  await w.call("POST", "/v1/parties/join", { code: one.code }, guest.token);
  const g = connect(w, one.party.roomId, guest.publicId);
  await w.call("POST", `/v1/rooms/${one.party.roomId}/posts`, { body: "hello" }, host.token);
  await w.call("POST", `/v1/parties/${one.party.id}/host`, { action: "end" }, host.token);
  assert.equal(g.closedWith, 4000);
  assert.equal(g.last("ended").t, "ended");
  assert.equal((await w.call("GET", `/v1/rooms/${one.party.roomId}/posts`, undefined, guest.token)).status, 404);
  const hub = w.parties.get(one.party.roomId)!.hub;
  w.clock.advance(DAY + 1);
  assert.equal(hub.alarm().wiped, true);
  assert.equal(hub.room.sql.exec(`select count(*) as n from posts`)[0].n, 0);
  // Staff can end a party a report shows is breaking the rules.
  await relogin(w, host, owner);
  const two = await party(w, host);
  await stepUp(w, owner, ownerKey);
  assert.equal((await w.call("POST", `/v1/mod/parties/${two.party.id}/end`, { reason: "Rules" }, owner.token)).status, 200);
  assert.equal((await w.call("GET", `/v1/parties/${two.party.id}`, undefined, host.token)).status, 404);
  // Idle: nobody connected for 12 hours ends the party by itself.
  const three = await party(w, host);
  const hub3 = w.parties.get(three.party.roomId)!.hub;
  w.clock.advance(12 * 3_600_000 + 1);
  assert.equal(hub3.alarm().endedNow, true);
  // Old party records are removed by the daily cleanup.
  w.clock.advance(2 * DAY);
  await w.directory.runRetention();
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from parties where id = ?`, one.party.id)[0].n, 0);
});

test("capacity: new parties stop before free limits run out; running parties and the rest of Community carry on", async () => {
  const w = await makeWorld();
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  const running = await party(w, host);
  await w.call("POST", "/v1/parties/join", { code: running.code }, guest.token);
  // 40 new parties a day across Community.
  w.directory.noteUsage({ party_starts: 40 });
  w.clock.advance(61_000);
  await relogin(w, host, guest);
  const refused = await w.call("POST", "/v1/parties", MOVIE, guest.token);
  assert.equal(refused.status, 503);
  assert.equal(refused.data.error.code, "party_capacity");
  // At 70% of a free limit, too (before the 80% "conserve" and 95% "rest" levels).
  const w2 = await makeWorld();
  const h2 = await register(w2, "Host");
  w2.directory.noteUsage({ object_requests: 71_000 });
  w2.clock.advance(61_000);
  await relogin(w2, h2);
  assert.equal((await w2.call("POST", "/v1/parties", MOVIE, h2.token)).data.error.code, "party_capacity");
  // Chat in rooms still works at that level.
  assert.equal((await w2.call("POST", "/v1/rooms/lounge/posts", { body: "still here" }, h2.token)).status, 201);
  // The running party is unaffected.
  const g = connect(w, running.party.roomId, guest.publicId);
  assert.equal(g.last("hello").t, "hello");
});

test("someone without control can ask the host to pause or go back; it changes nothing by itself", () => {
  const state = newState("host", 1_000, null);
  apply(state, "host", { t: "control", action: "play", positionMs: 60_000 }, 1_000);
  const seq = state.seq;
  for (const what of ["pause", "back"]) {
    const out = apply(state, "guest", { t: "ask", what }, 2_000);
    assert.deepEqual(out.broadcast, { t: "ask", from: "guest", what, serverMs: 2_000 });
  }
  assert.equal(state.playing, true);
  assert.equal(state.seq, seq);
  for (const what of ["stop", "<b>", 5, undefined]) assert.equal(apply(state, "guest", { t: "ask", what }, 2_000).reply?.code, "bad_ask");
  hostGone(state);
  assert.equal(apply(state, "guest", { t: "ask", what: "pause" }, 3_000).reply?.code, "ended");
});

function hostGone(state: ReturnType<typeof newState>) { state.ended = true; }

test("a play or jump counts from when the sender measured it, within limits", () => {
  const state = newState("host", 0, null);
  apply(state, "host", { t: "control", action: "play", positionMs: 5_000, at: 9_850 }, 10_000);
  assert.equal(state.at, 9_850);
  assert.equal(positionAt(state, 10_000), 5_150);
  for (const at of [1, 7_000, 99_999, -5, Number.NaN, "10000", null]) {
    apply(state, "host", { t: "control", action: "seek", positionMs: 5_000, at }, 20_000);
    assert.equal(state.at, 20_000);
  }
  apply(state, "host", { t: "control", action: "pause", positionMs: 6_000, at: 29_000 }, 30_000);
  assert.equal(state.at, 30_000);
});

test("typing is passed on without any text, and changes nothing", () => {
  const state = newState("host", 0, null);
  const out = apply(state, "guest", { t: "typing", text: "secret" }, 500);
  assert.deepEqual(out, { broadcast: { t: "typing", from: "guest", serverMs: 500 } });
  assert.equal(state.seq, 1);
});

test("changing a setting, a ready check or a new host never throws anyone back", () => {
  for (const act of [
    (st: any) => apply(st, "host", { t: "settings", everyoneControls: true }, 301_000),
    (st: any) => apply(st, "host", { t: "ready_check" }, 301_000),
    (st: any) => transferHost(st, "guest", 301_000),
  ]) {
    const state = newState("host", 1_000, null);
    apply(state, "host", { t: "control", action: "play", positionMs: 0 }, 1_000);
    act(state);
    assert.equal(positionAt(state, 301_000), 300_000);
  }
});

test("the next episode: the host offers it, everyone says ready, nothing moves by itself", () => {
  const state = newState("host", 1_000, { season: 1, episode: 1 });
  apply(state, "host", { t: "control", action: "play", positionMs: 0 }, 1_000);
  assert.equal(apply(state, "guest", { t: "next_ready", ready: true }, 2_000).reply?.code, "no_next");
  assert.equal(apply(state, "guest", { t: "next", season: 1, episode: 2 }, 2_000).reply?.code, "not_host");
  assert.equal(apply(state, "host", { t: "next", season: 1, episode: -2 }, 2_000).reply?.code, "bad_episode");
  assert.ok(apply(state, "host", { t: "next", season: 1, episode: 2 }, 2_000).broadcast);
  apply(state, "guest", { t: "next_ready", ready: true }, 3_000);
  assert.deepEqual(apply(state, "guest", { t: "next_ready", ready: true }, 3_000), {});
  assert.deepEqual(state.next, { season: 1, episode: 2, ready: ["guest"] });
  // offering the same one again keeps who was ready
  assert.deepEqual(apply(state, "host", { t: "next", season: 1, episode: 2 }, 3_500), {});
  apply(state, "host", { t: "next_ready", ready: true }, 4_000);
  apply(state, "guest", { t: "next_ready", ready: false }, 4_000);
  assert.deepEqual(state.next?.ready, ["host"]);
  assert.equal(state.playing, true);
  assert.equal(positionAt(state, 11_000), 10_000);
  apply(state, "host", { t: "next" }, 5_000);
  assert.equal(state.next, null);
  apply(state, "host", { t: "next", season: 1, episode: 2 }, 6_000);
  apply(state, "host", { t: "episode", season: 1, episode: 2 }, 7_000);
  assert.equal(state.next, null);
});

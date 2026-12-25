// MugiVerse Friends: codes, requests, presence, direct messages, groups, Story Rooms, Reading
// Together, retention and privacy. Everything is checked on the server.
import assert from "node:assert/strict";
import { test } from "node:test";
import { befriend, connect, DAY, makeOwner, makeWorld, register, relogin, send, stepUp } from "./harness.ts";

async function chat(w: any, member: any, body: Record<string, unknown>) {
  const res = await w.call("POST", "/v1/conversations", body, member.token);
  assert.equal(res.status, 201, JSON.stringify(res.data));
  return res.data;
}

async function say(w: any, member: any, roomId: string, body: string, extra: Record<string, unknown> = {}) {
  w.clock.advance(1_000);
  return w.call("POST", `/v1/rooms/${roomId}/posts`, { body, ...extra }, member.token);
}

test("friend codes: private, rate-limited lookups, two-step requests, mutual requests, rotation", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const c = await register(w, "Charlie");
  const mine = await w.call("GET", "/v1/friends", undefined, b.token);
  assert.match(mine.data.code, /^[A-Z2-9]{5}-[A-Z2-9]{5}$/);
  // Codes aren't public: nothing else exposes them.
  assert.ok(!JSON.stringify((await w.call("GET", "/v1/me", undefined, b.token)).data).includes(mine.data.code));
  // Lookup works with spaces, lowercase and the QR prefix; it shows username and avatar only.
  const qr = `MUGIFRIEND:${mine.data.code}`;
  const found = await w.call("POST", "/v1/friends/lookup", { code: qr.toLowerCase() }, a.token);
  assert.equal(found.status, 200);
  assert.deepEqual(Object.keys(found.data.profile).sort(), ["avatar", "handle", "id"]);
  assert.equal(found.data.alreadyFriends, false);
  assert.equal((await w.call("POST", "/v1/friends/lookup", { code: (await w.call("GET", "/v1/friends", undefined, a.token)).data.code }, a.token)).status, 400);
  // Guessing is slow: 10 lookups an hour.
  let limited = 0;
  for (let i = 0; i < 12; i++) {
    const r = await w.call("POST", "/v1/friends/lookup", { code: `AAAAA-AAAAA-AAAA${"BCDEFGHJKLMN"[i]}` }, c.token);
    if (r.status === 429) limited++;
    else assert.equal(r.status, 404);
  }
  assert.ok(limited >= 2);
  // Request → accept; both sides are friends.
  await befriend(w, a, b);
  const aFriends = (await w.call("GET", "/v1/friends", undefined, a.token)).data.friends;
  assert.deepEqual(aFriends.map((f: any) => f.id), [b.publicId]);
  // Mutual requests become a friendship straight away.
  const cCode = (await w.call("GET", "/v1/friends", undefined, c.token)).data.code;
  w.clock.advance(3_600_000);
  assert.equal((await w.call("POST", "/v1/friends/requests", { code: cCode }, b.token)).data.status, "sent");
  assert.equal((await w.call("POST", "/v1/friends/requests", { code: (await w.call("GET", "/v1/friends", undefined, b.token)).data.code }, c.token)).data.status, "friends");
  // Declining and cancelling.
  const out = await w.call("POST", "/v1/friends/requests", { code: cCode }, a.token);
  assert.equal(out.data.status, "sent");
  const pending = (await w.call("GET", "/v1/friends", undefined, a.token)).data.outgoing[0];
  await w.call("DELETE", `/v1/friends/requests/${pending.id}`, undefined, a.token);
  assert.equal((await w.call("GET", "/v1/friends", undefined, c.token)).data.incoming.length, 0);
  // Rotating a code stops the old one at once.
  const rotated = await w.call("POST", "/v1/friends/code", undefined, b.token);
  assert.notEqual(rotated.data.code, mine.data.code);
  assert.equal((await w.call("POST", "/v1/friends/lookup", { code: mine.data.code }, c.token)).status, 404);
  // Removing a friend.
  await w.call("DELETE", `/v1/friends/${b.publicId}`, undefined, a.token);
  assert.equal((await w.call("GET", "/v1/friends", undefined, b.token)).data.friends.some((f: any) => f.id === a.publicId), false);
});

test("blocking ends the friendship, hides your code from them, and stops direct messages", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, a, b);
  const dm = await chat(w, a, { kind: "dm", with: b.publicId });
  assert.equal((await say(w, b, dm.id, "hey")).status, 201);
  await w.call("PUT", `/v1/relations/${a.publicId}/block`, undefined, b.token);
  assert.equal((await w.call("GET", "/v1/friends", undefined, a.token)).data.friends.length, 0);
  const bCode = (await w.call("GET", "/v1/friends", undefined, b.token)).data.code;
  assert.equal((await w.call("POST", "/v1/friends/lookup", { code: bCode }, a.token)).status, 404);
  assert.equal((await say(w, a, dm.id, "hello?")).status, 403);
  assert.equal((await say(w, b, dm.id, "bye")).status, 403);
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "dm", with: b.publicId }, a.token)).status, 403);
});

test("presence is hidden by default and only ever 'active recently' for friends", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, a, b);
  const seen = async () => (await w.call("GET", "/v1/friends", undefined, a.token)).data.friends[0];
  assert.equal((await seen()).activeRecently, false);
  assert.equal((await w.call("PUT", "/v1/me/presence", { visible: true }, b.token)).data.showActivity, true);
  const f = await seen();
  assert.equal(f.activeRecently, true);
  assert.ok(!("seenAt" in f) && !("lastSeen" in f));
  w.clock.advance(11 * 60_000);
  assert.equal((await seen()).activeRecently, false);
  await w.call("PUT", "/v1/me/presence", { visible: false }, b.token);
  await w.call("GET", "/v1/friends", undefined, b.token);
  assert.equal((await seen()).activeRecently, false);
});

test("direct messages: friends only, one per pair, members only (staff included), unread and leaving", async () => {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const stranger = await register(w, "Stranger");
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "dm", with: b.publicId }, a.token)).status, 403);
  await befriend(w, a, b);
  const dm = await chat(w, a, { kind: "dm", with: b.publicId });
  assert.match(dm.id, /^conv:d-/);
  assert.equal((await chat(w, b, { kind: "dm", with: a.publicId })).id, dm.id);
  assert.equal((await say(w, a, dm.id, "hi there, what are you watching")).status, 201);
  // Nobody else can read it, list it or report from it: not strangers, not the owner.
  for (const outsider of [stranger, owner]) {
    assert.equal((await w.call("GET", `/v1/rooms/${dm.id}/posts`, undefined, outsider.token)).status, 404);
    assert.equal((await w.call("GET", `/v1/conversations/${dm.id}`, undefined, outsider.token)).status, 404);
    assert.equal((await w.call("GET", "/v1/conversations", undefined, outsider.token)).data.conversations.length, 0);
  }
  // Unread counts carry no names or text.
  const unread = await w.call("GET", "/v1/unread", undefined, b.token);
  assert.deepEqual([unread.data.requests, unread.data.chats], [0, 1]);
  await w.call("PUT", `/v1/conversations/${dm.id}/read`, undefined, b.token);
  assert.equal((await w.call("GET", "/v1/unread", undefined, b.token)).data.chats, 0);
  // Muted chats don't count.
  await say(w, a, dm.id, "ping");
  await w.call("PUT", `/v1/conversations/${dm.id}/mute`, { on: true }, b.token);
  assert.equal((await w.call("GET", "/v1/unread", undefined, b.token)).data.chats, 0);
  // Ordinary cursing is fine; slurs are blocked privately.
  assert.equal((await say(w, a, dm.id, "this episode is damn good")).status, 201);
  assert.equal((await say(w, a, dm.id, "canaryslurtest")).status, 422);
  // Leaving: the other person keeps the chat; when both have left it's deleted and wiped.
  await w.call("POST", `/v1/conversations/${dm.id}/leave`, undefined, a.token);
  assert.equal((await w.call("GET", `/v1/rooms/${dm.id}/posts`, undefined, a.token)).status, 404);
  assert.equal((await w.call("GET", `/v1/rooms/${dm.id}/posts`, undefined, b.token)).data.posts.length, 3);
  const left = await w.call("POST", `/v1/conversations/${dm.id}/leave`, undefined, b.token);
  assert.equal(left.data.deleted, true);
  assert.equal(w.rooms.get(dm.id)!.sql.exec(`select * from posts`).length, 0);
});

test("groups: friends only, size limit, roles, removal, ownership hand-over, delete for everyone, feature switch", async () => {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  const key = await makeOwner(w, owner);
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const c = await register(w, "Charlie");
  const d = await register(w, "Delta");
  await befriend(w, a, b);
  await befriend(w, a, c);
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "group", title: "Weekend", members: [d.publicId] }, a.token)).status, 403);
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "group", members: [b.publicId] }, a.token)).status, 400); // needs a name
  const many = Array.from({ length: 20 }, (_, i) => `x${i}`);
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "group", title: "Huge", members: many }, a.token)).status, 400);
  const g = await chat(w, a, { kind: "group", title: "Weekend", members: [b.publicId, c.publicId] });
  assert.equal(g.myRole, "owner");
  assert.equal(g.members.length, 3);
  // Members can't manage; the owner makes an admin, who can remove ordinary members.
  assert.equal((await w.call("DELETE", `/v1/conversations/${g.id}/members/${c.publicId}`, undefined, b.token)).status, 403);
  await w.call("PUT", `/v1/conversations/${g.id}/members/${b.publicId}/role`, { role: "admin" }, a.token);
  assert.equal((await w.call("DELETE", `/v1/conversations/${g.id}/members/${c.publicId}`, undefined, b.token)).status, 200);
  assert.equal((await w.call("GET", `/v1/rooms/${g.id}/posts`, undefined, c.token)).status, 404);
  // The owner leaving hands over to the admin.
  assert.equal((await say(w, a, g.id, "see you")).status, 201);
  await w.call("POST", `/v1/conversations/${g.id}/leave`, undefined, a.token);
  assert.equal((await w.call("GET", `/v1/conversations/${g.id}`, undefined, b.token)).data.myRole, "owner");
  // The owner can switch groups off; direct messages keep working.
  await stepUp(w, owner, key);
  await w.call("PUT", "/v1/mod/features", { groups: false }, owner.token);
  assert.equal((await say(w, b, g.id, "hello?")).status, 503);
  // Reporting still works while groups are paused.
  const earlier = w.rooms.get(g.id)!.sql.exec<any>(`select id from posts`)[0].id;
  assert.equal((await w.call("POST", "/v1/reports/preview", { roomId: g.id, postId: earlier }, b.token)).status, 200);
  const dm = await chat(w, a, { kind: "dm", with: b.publicId });
  assert.equal((await say(w, a, dm.id, "still here")).status, 201);
  await w.call("PUT", "/v1/mod/features", { groups: true }, owner.token);
  // Deleting for everyone wipes the messages; a report already filed keeps its copy.
  const postId = (await w.call("GET", `/v1/rooms/${g.id}/posts`, undefined, b.token)).data.posts[0].id;
  assert.equal((await w.call("POST", "/v1/reports", { roomId: g.id, postId, category: "spam" }, b.token)).status, 201);
  assert.equal((await w.call("DELETE", `/v1/conversations/${g.id}`, undefined, b.token)).data.deleted, true);
  assert.equal(w.rooms.get(g.id)!.sql.exec(`select * from posts`).length, 0);
  assert.ok(w.directory.sql.exec<any>(`select evidence from reports`)[0].evidence.includes("see you"));
});

test("Story Rooms: any story (original web novels too), no URLs, pins, spoiler scopes, goals, Reading Together", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, a, b);
  // Original web novel: no catalog match needed.
  const story = { format: "original_web_novel", title: "The Lantern Road", author: "Some Author" };
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "story", story: { ...story, mediaKey: "https://example.com/novel" } }, a.token)).status, 400);
  assert.equal((await w.call("POST", "/v1/conversations", { kind: "story", story: { ...story, title: "read at example.com" } }, a.token)).status, 422);
  const room = await chat(w, a, { kind: "story", story, members: [b.publicId], goal: { unit: "chapter", target: 12 } });
  assert.match(room.id, /^conv:s-/);
  assert.equal(room.title, "The Lantern Road");
  assert.equal(room.story.mediaKey, null);
  // Several rooms for the same story are fine.
  assert.notEqual((await chat(w, b, { kind: "story", story })).id, room.id);
  // Chapter-level spoiler marks work like story rooms always did.
  const spoiler = await say(w, b, room.id, "the twist!", { spoiler: { kind: "chapter", chapter: 11 } });
  assert.equal(spoiler.status, 201, JSON.stringify(spoiler.data));
  // Pins: owners/admins only, real messages only.
  const postId = spoiler.data.posts[0].id;
  assert.equal((await w.call("PUT", `/v1/conversations/${room.id}/pins/${postId}`, undefined, b.token)).status, 403);
  assert.equal((await w.call("PUT", `/v1/conversations/${room.id}/pins/nope`, undefined, a.token)).status, 404);
  assert.deepEqual((await w.call("PUT", `/v1/conversations/${room.id}/pins/${postId}`, undefined, a.token)).data.pins, [postId]);
  const pinned = await w.call("GET", `/v1/rooms/${room.id}/posts?ids=${postId}`, undefined, b.token);
  assert.equal(pinned.data.posts[0].id, postId);
  // Progress is shared only by choice; unshared progress isn't stored at all.
  await w.call("PUT", `/v1/conversations/${room.id}/reading`, { progress: 9 }, b.token);
  assert.equal(w.directory.sql.exec<any>(`select progress from conversation_members where account_id = (select id from accounts where public_id = ?)`, b.publicId)[0].progress, null);
  const shared = await w.call("PUT", `/v1/conversations/${room.id}/reading`, { share: true, progress: 9 }, b.token);
  assert.equal(shared.data.members.find((m: any) => m.id === b.publicId).progress, 9);
  // Ready check and moving on to the next chapter.
  assert.equal((await w.call("POST", `/v1/conversations/${room.id}/reading`, { action: "ready_check" }, b.token)).status, 403);
  await w.call("POST", `/v1/conversations/${room.id}/reading`, { action: "ready_check" }, a.token);
  const ready = await w.call("PUT", `/v1/conversations/${room.id}/reading`, { ready: true }, b.token);
  assert.equal(ready.data.members.find((m: any) => m.id === b.publicId).ready, true);
  const next = await w.call("POST", `/v1/conversations/${room.id}/reading`, { action: "next" }, a.token);
  assert.equal(next.data.goal.target, 13);
  assert.equal(next.data.readyCheck, false);
  // Reading Together sessions.
  const reading = await chat(w, a, { kind: "reading", story: { format: "manga", title: "A Manga", mediaKey: "anilist:30013" }, members: [b.publicId], goal: { unit: "volume", target: 2 } });
  assert.match(reading.id, /^conv:r-/);
});

test("retention: idle Story Rooms get a month's notice and go at a year; account deletion removes friends and leaves chats", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, a, b);
  const room = await chat(w, a, { kind: "story", story: { format: "novel", title: "Quiet Book" }, members: [b.publicId] });
  const g = await chat(w, a, { kind: "group", title: "Pals", members: [b.publicId] });
  await say(w, b, g.id, "hello pals");
  w.clock.advance(336 * DAY);
  await relogin(w, a, b);
  w.directory.socialRetention();
  const info = await w.call("GET", `/v1/conversations/${room.id}`, undefined, b.token);
  assert.ok(info.data.deletionNoticeAt);
  assert.ok(info.data.deletesAt > w.clock.now());
  w.clock.advance(30 * DAY);
  await relogin(w, a, b);
  w.directory.socialRetention();
  assert.equal((await w.call("GET", `/v1/conversations/${room.id}`, undefined, b.token)).status, 404);
  // Data export lists friends and chats; deletion removes friendships and memberships.
  const exported = await w.call("GET", "/v1/me/export", undefined, a.token);
  assert.equal(exported.data.friends[0].username, "Bravo");
  assert.ok(exported.data.conversations.some((c: any) => c.id === g.id));
  assert.equal((await w.call("DELETE", "/v1/me", undefined, a.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/friends", undefined, b.token)).data.friends.length, 0);
  const still = await w.call("GET", `/v1/conversations/${g.id}`, undefined, b.token);
  assert.equal(still.data.myRole, "owner");
  assert.equal(still.data.members.length, 1);
});

test("sharing titles: metadata-only cards in private chats; no links, files or extra fields", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, a, b);
  const dm = await chat(w, a, { kind: "dm", with: b.publicId });
  const card = { kind: "recommend", titles: [{ format: "anime", title: "A Show", mediaKey: "anilist:21", year: 1999 }, { format: "original_web_novel", title: "My Friend's Novel" }] };
  const sent = await say(w, a, dm.id, "", { card });
  assert.equal(sent.status, 201, JSON.stringify(sent.data));
  assert.equal(sent.data.posts[0].card.titles.length, 2);
  assert.equal(sent.data.posts[0].card.titles[1].mediaKey, null); // placeholder cover in the app
  const seen = (await w.call("GET", `/v1/rooms/${dm.id}/posts`, undefined, b.token)).data.posts[0];
  assert.equal(seen.card.kind, "recommend");
  for (const bad of [
    { kind: "share", titles: [{ format: "movie", title: "X", url: "https://example.com/x.mkv" }] },
    { kind: "share", titles: [{ format: "movie", title: "X", mediaKey: "file:///sdcard/x.mkv" }] },
    { kind: "share", titles: [{ format: "movie", title: "watch at example.com" }] },
    { kind: "share", titles: [{ format: "movie", title: "X", stream: "magnet:?xt=urn:btih:abc" }] },
    { kind: "share", titles: [] },
    { kind: "party", titles: [{ format: "movie", title: "X" }] },
  ]) {
    const r = await say(w, a, dm.id, "", { card: bad });
    assert.ok(r.status === 400 || r.status === 422, JSON.stringify(bad));
  }
});

test("Watch Party with friends: invitations, friends-only codes, schedules, reactions, version and unsupported status", async () => {
  const w = await makeWorld({ privateOnly: true });
  const host = await register(w, "Host");
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const stranger = await register(w, "Stranger");
  await befriend(w, host, a);
  await befriend(w, host, b);
  const MOVIE = { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "A Film" };
  // Only friends can be invited; at most 8 people.
  assert.equal((await w.call("POST", "/v1/parties", { ...MOVIE, invite: [stranger.publicId] }, host.token)).status, 403);
  assert.equal((await w.call("POST", "/v1/parties", { ...MOVIE, invite: Array.from({ length: 8 }, (_, i) => `x${i}`) }, host.token)).status, 400);
  // Scheduled up to two weeks ahead.
  assert.equal((await w.call("POST", "/v1/parties", { ...MOVIE, scheduledAt: w.clock.now() + 20 * DAY }, host.token)).status, 400);
  const at = w.clock.now() + 2 * 3_600_000;
  const created = await w.call("POST", "/v1/parties", { ...MOVIE, scheduledAt: at, invite: [a.publicId] }, host.token);
  assert.equal(created.status, 201);
  assert.equal(created.data.party.scheduledAt, at);
  const p = created.data.party;
  // The invitee sees title, host and time; nothing else.
  const inv = (await w.call("GET", "/v1/parties/invitations", undefined, a.token)).data.invitations;
  assert.equal(inv.length, 1);
  assert.equal(inv[0].host.id, host.publicId);
  assert.deepEqual(Object.keys(inv[0]).sort(), ["host", "invitedAt", "mediaKey", "mediaType", "partyId", "scheduledAt", "title"]);
  assert.equal((await w.call("POST", `/v1/parties/${p.id}/accept`, undefined, a.token)).status, 200);
  // Codes passed outside MugiVerse don't let strangers in.
  assert.equal((await w.call("POST", "/v1/parties/join", { code: created.data.code }, stranger.token)).status, 404);
  assert.equal((await w.call("POST", `/v1/parties/${p.id}/accept`, undefined, stranger.token)).status, 404);
  // The host invites another friend later.
  await w.call("POST", `/v1/parties/${p.id}/invite`, { members: [b.publicId] }, host.token);
  assert.equal((await w.call("POST", `/v1/parties/${p.id}/invite`, { members: [b.publicId] }, a.token)).status, 403);
  assert.equal((await w.call("POST", `/v1/parties/${p.id}/accept`, undefined, b.token)).status, 200);
  // Live: reactions, versions and an unsupported source for one person only.
  const hs = connect(w, p.roomId, host.publicId);
  const as = connect(w, p.roomId, a.publicId);
  const bs = connect(w, p.roomId, b.publicId);
  send(w, p.roomId, hs, { t: "status", status: "ready", positionMs: 0, durationMs: 8_160_000 });
  send(w, p.roomId, as, { t: "status", status: "ready", positionMs: 0, durationMs: 8_165_000 });
  send(w, p.roomId, bs, { t: "status", status: "ready", positionMs: 0, durationMs: 9_000_000 });
  const members = bs.last("presence").members;
  assert.equal(members.find((m: any) => m.id === a.publicId).version, "same");
  assert.equal(members.find((m: any) => m.id === b.publicId).version, "different");
  assert.ok(!JSON.stringify(members).includes("8160") && !JSON.stringify(members).includes("runtime"));
  send(w, p.roomId, bs, { t: "status", status: "unsupported" });
  assert.equal(hs.last("presence").members.find((m: any) => m.id === b.publicId).status, "unsupported");
  // Unsupported people stay in the party and its chat.
  assert.equal((await w.call("POST", `/v1/rooms/${p.roomId}/posts`, { body: "my source isn't supported, chatting along" }, b.token)).status, 201);
  send(w, p.roomId, as, { t: "react", emoji: "laugh" });
  assert.deepEqual({ ...hs.last("reaction"), serverMs: 0 }, { t: "reaction", from: a.publicId, emoji: "laugh", serverMs: 0 });
  send(w, p.roomId, as, { t: "react", emoji: "https://example.com/x.gif" });
  assert.equal(as.last("error").code, "bad_reaction");
});

test("original web novels with no catalog id: share, recommend, Story Room and Reading Together", async () => {
  const w = await makeWorld({ privateOnly: true });
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, a, b);
  const novel = { format: "original_web_novel", title: "Lanterns Over Glass Harbor", author: "R. Vale" };
  const dm = await chat(w, a, { kind: "dm", with: b.publicId });
  const rec = await say(w, a, dm.id, "you'd love this", { card: { kind: "recommend", titles: [novel] } });
  assert.equal(rec.status, 201);
  const seen = (await w.call("GET", `/v1/rooms/${dm.id}/posts`, undefined, b.token)).data.posts[0];
  assert.deepEqual(seen.card.titles[0], { ...novel, year: null, mediaKey: null });
  // "Discuss with friends": a Story Room for it, and Reading Together, both without a catalog id.
  const room = await chat(w, b, { kind: "story", story: novel, members: [a.publicId] });
  assert.equal(room.story.mediaKey, null);
  assert.equal(room.title, novel.title);
  const reading = await chat(w, b, { kind: "reading", story: novel, members: [a.publicId], goal: { unit: "chapter", target: 30 } });
  assert.equal(reading.goal.target, 30);
  // Only metadata is accepted: no links, files, sources or private paths.
  for (const bad of [{ ...novel, url: "https://novels.example/lanterns" }, { ...novel, source: "my-plugin" }, { ...novel, mediaKey: "content://downloads/1" }, { ...novel, title: "read it on lanternsnovel.com" }]) {
    const r = await say(w, a, dm.id, "", { card: { kind: "share", titles: [bad] } });
    assert.ok(r.status === 400 || r.status === 422, JSON.stringify(bad));
  }
  const stored = JSON.stringify([...w.rooms.values()].map((r) => r.sql.exec(`select * from posts`))) + JSON.stringify(w.directory.sql.exec(`select * from conversations`));
  assert.ok(!/https?:|content:|file:|plugin/.test(stored));
});

test("Watch Party invitations in a chat: the host's card, its state for each person, and shows as well as movies", async () => {
  const w = await makeWorld({ privateOnly: true });
  const host = await register(w, "Host");
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await befriend(w, host, a);
  await befriend(w, host, b);
  await befriend(w, a, b);
  const chat = (await w.call("POST", "/v1/conversations", { kind: "dm", with: a.publicId }, host.token)).data;
  // the apps say "series" for shows
  const created = await w.call("POST", "/v1/parties", { mediaKey: "tmdb:tv:1399", mediaType: "series", title: "A Show", season: 2, episode: 6, invite: [a.publicId] }, host.token);
  assert.equal(created.status, 201);
  assert.equal(created.data.party.mediaType, "tv");
  const id = created.data.party.id;
  const card = { kind: "party", partyId: id, season: 2, episode: 6, titles: [] };
  const posted = await w.call("POST", `/v1/rooms/${chat.id}/posts`, { body: "", card }, host.token);
  assert.equal(posted.status, 201);
  const seen = (await w.call("GET", `/v1/rooms/${chat.id}/posts`, undefined, a.token)).data.posts[0].card;
  assert.equal(seen.titles[0].title, "A Show");
  assert.deepEqual([seen.kind, seen.partyId, seen.season, seen.episode, seen.scheduledAt], ["party", id, 2, 6, null]);
  // Only the host sends it, nothing extra rides along, and only a real party.
  assert.equal((await w.call("POST", `/v1/rooms/${chat.id}/posts`, { body: "", card }, a.token)).status, 403);
  assert.equal((await w.call("POST", `/v1/rooms/${chat.id}/posts`, { body: "", card: { ...card, url: "https://x.example" } }, host.token)).status, 400);
  assert.equal((await w.call("POST", `/v1/rooms/${chat.id}/posts`, { body: "", card: { ...card, partyId: "nope" } }, host.token)).status, 404);
  const state = async (m: any) => (await w.call("GET", `/v1/parties/status?ids=${id},gone`, undefined, m.token)).data.parties.map((p: any) => p.state);
  assert.deepEqual(await state(host), ["joined", "ended"]);
  assert.deepEqual(await state(a), ["invited", "ended"]);
  assert.deepEqual(await state(b), ["closed", "ended"]);
  // The card alone lets nobody in.
  assert.equal((await w.call("POST", `/v1/parties/${id}/accept`, undefined, b.token)).status, 404);
  assert.equal((await w.call("POST", `/v1/parties/${id}/accept`, undefined, a.token)).status, 200);
  assert.deepEqual(await state(a), ["joined", "ended"]);
  await w.call("POST", `/v1/parties/${id}/host`, { action: "end" }, host.token);
  assert.deepEqual(await state(a), ["ended", "ended"]);
  assert.equal((await w.call("GET", `/v1/parties/status?ids=${id}`)).status, 401);
});

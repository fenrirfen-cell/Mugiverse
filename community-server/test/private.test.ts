// MugiVerse Friends (private social): public areas off server-side, owner feature switches,
// owner-only invitations, no staff powers inside private chats, reporter-chosen evidence.
import assert from "node:assert/strict";
import { test } from "node:test";
import { befriend, makeOwner, makeWorld, register, relogin, stepUp } from "./harness.ts";

const MOVIE = { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "A Film" };

async function partyWith(w: any, host: any, ...guests: any[]) {
  const res = await w.call("POST", "/v1/parties", MOVIE, host.token);
  assert.equal(res.status, 201, JSON.stringify(res.data));
  for (const g of guests) await befriend(w, host, g);
  for (const g of guests) assert.equal((await w.call("POST", "/v1/parties/join", { code: res.data.code }, g.token)).status, 200);
  return res.data.party as { id: string; roomId: string };
}

async function say(w: any, member: any, roomId: string, body: string): Promise<string> {
  w.clock.advance(31_000);
  const res = await w.call("POST", `/v1/rooms/${roomId}/posts`, { body }, member.token);
  assert.equal(res.status, 201, JSON.stringify(res.data));
  return res.data.posts[0].id;
}

test("private-only: public rooms, lounges, discovery and public story rooms are off on the server", async () => {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const m = await register(w, "Member");
  assert.deepEqual((await w.call("GET", "/v1/rooms", undefined, m.token)).data.rooms, []);
  assert.equal((await w.call("GET", "/v1/rooms/lounge", undefined, m.token)).status, 404);
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, m.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi" }, m.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/rooms/story", MOVIE, m.token)).status, 404);
  assert.equal((await w.call("PUT", "/v1/rooms/lounge/follow", undefined, m.token)).status, 404);
  // Staff can't reach them either.
  assert.equal((await w.call("PUT", "/v1/mod/rooms/lounge", { locked: true }, owner.token)).status, 404);
  const config = (await w.call("GET", "/v1/config")).data;
  assert.equal(config.privateOnly, true);
  assert.equal(config.features.all, true);
  assert.equal(config.memberInvites, 0);
});

test("owner feature switches pause features server-side, need a fresh passkey, and are audited", async () => {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  const key = await makeOwner(w, owner);
  const m = await register(w, "Member");
  assert.equal((await w.call("PUT", "/v1/mod/features", { watchParty: false }, m.token)).status, 404);
  w.clock.advance(6 * 60_000); // the fresh confirmation has expired
  assert.equal((await w.call("PUT", "/v1/mod/features", { watchParty: false }, owner.token)).status, 401);
  await stepUp(w, owner, key);
  const set = await w.call("PUT", "/v1/mod/features", { watchParty: false, registration: false }, owner.token);
  assert.equal(set.status, 200);
  assert.equal(set.data.features.watchParty, false);
  const blocked = await w.call("POST", "/v1/parties", MOVIE, m.token);
  assert.equal(blocked.status, 503);
  assert.equal(blocked.data.error.code, "feature_paused");
  assert.equal((await w.call("POST", "/v1/parties/join", { code: "AAAAA-AAAAA-AAAAA" }, m.token)).status, 503);
  // New registrations and invitations pause too.
  w.turnstileOk = true;
  await assert.rejects(register(w, "Newcomer"));
  assert.equal((await w.call("POST", "/v1/mod/invites", { adultInApprovedLocation: true }, owner.token)).status, 503);
  // "all" pauses everything; turning it back on restores the rest.
  await w.call("PUT", "/v1/mod/features", { watchParty: true, registration: true, all: false }, owner.token);
  assert.equal((await w.call("POST", "/v1/parties", MOVIE, m.token)).status, 503);
  await w.call("PUT", "/v1/mod/features", { all: true }, owner.token);
  assert.equal((await w.call("POST", "/v1/parties", MOVIE, m.token)).status, 201);
  const audit = JSON.stringify((await w.call("GET", "/v1/mod/audit", undefined, owner.token)).data);
  assert.ok(audit.includes("features:update"));
  assert.ok(audit.includes("watchParty:off"));
});

test("invitations are owner-only until the owner allows a few per member", async () => {
  const w2 = await makeWorld({ privateOnly: true });
  const boss = await register(w2, "Captain");
  const key = await makeOwner(w2, boss);
  const m = await register(w2, "Member");
  const refused = await w2.call("POST", "/v1/mod/invites", { adultInApprovedLocation: true }, m.token);
  assert.equal(refused.status, 403);
  assert.equal(refused.data.error.code, "invites_owner_only");
  assert.equal((await w2.call("POST", "/v1/mod/invites", { adultInApprovedLocation: true }, boss.token)).status, 201);
  await stepUp(w2, boss, key);
  assert.equal((await w2.call("PUT", "/v1/mod/member-invites", { count: 1 }, boss.token)).status, 200);
  const mine = await w2.call("POST", "/v1/mod/invites", { adultInApprovedLocation: true, uses: 10 }, m.token);
  assert.equal(mine.status, 201);
  assert.equal(mine.data.uses, 1); // members invite one person at a time
  assert.equal((await w2.call("POST", "/v1/mod/invites", { adultInApprovedLocation: true }, m.token)).status, 429);
  // Members still can't see the invitation list.
  assert.equal((await w2.call("GET", "/v1/mod/invites", undefined, m.token)).status, 404);
});

test("staff have no powers in private chats: no browsing, no held-message view, no removal tools", async () => {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  const p = await partyWith(w, host, guest);
  const postId = await say(w, host, p.roomId, "hello friends");
  // Not a member: the owner can't open the chat, list it or act on it.
  assert.equal((await w.call("GET", `/v1/rooms/${p.roomId}/posts`, undefined, owner.token)).status, 404);
  assert.equal((await w.call("POST", `/v1/mod/rooms/${p.roomId}/posts/${postId}/remove`, {}, owner.token)).status, 404);
  assert.equal((await w.call("POST", `/v1/mod/rooms/${p.roomId}/posts/${postId}/approve`, {}, owner.token)).status, 404);
  assert.equal((await w.call("PUT", `/v1/mod/rooms/${p.roomId}`, { locked: true }, owner.token)).status, 404);
  // A word-filter "review" term never holds a private message for staff.
  const ctx = await w.directory.roomContext(guest.token, p.roomId);
  assert.equal(ctx.viewer.moderator, false);
  // Even as a member, the owner sees only what any member sees.
  const ownerParty = await partyWith(w, owner, host);
  const ownerCtx = await w.directory.roomContext(owner.token, ownerParty.roomId);
  assert.equal(ownerCtx.viewer.moderator, false);
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from reports`)[0].n, 0);
});

test("reports carry only the evidence the reporter chose, after a preview; views are audited; tampering shows", async () => {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const host = await register(w, "Host");
  const guest = await register(w, "Guest");
  const stranger = await register(w, "Stranger");
  const p = await partyWith(w, host, guest);
  const before = await say(w, host, p.roomId, "earlier unrelated chat");
  const a = await say(w, host, p.roomId, "first rude line");
  const middle = await say(w, guest, p.roomId, "please stop");
  const b = await say(w, host, p.roomId, "second rude line");
  const after = await say(w, guest, p.roomId, "later unrelated chat");

  // Non-members can't report (or preview) messages from the chat.
  assert.equal((await w.call("POST", "/v1/reports/preview", { roomId: p.roomId, postId: b }, stranger.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/reports", { roomId: p.roomId, postId: b, category: "harassment" }, stranger.token)).status, 404);

  // Default: only the selected message. Nothing around it.
  const only = await w.call("POST", "/v1/reports/preview", { roomId: p.roomId, postId: b }, guest.token);
  assert.equal(only.status, 200);
  assert.deepEqual(only.data.evidence.map((e: any) => e.id), [b]);
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from reports`)[0].n, 0); // preview stores nothing

  // Extra selected messages are added; a range is ignored unless explicitly authorized.
  const picked = await w.call("POST", "/v1/reports/preview", { roomId: p.roomId, postId: b, extra: [a], snapshot: { from: a, to: b } }, guest.token);
  assert.deepEqual(picked.data.evidence.map((e: any) => e.id), [a, b]);
  const snap = await w.call("POST", "/v1/reports/preview", { roomId: p.roomId, postId: b, snapshot: { from: a, to: b, authorized: true } }, guest.token);
  assert.deepEqual(snap.data.evidence.map((e: any) => e.id), [a, middle, b]);
  assert.ok(!JSON.stringify(snap.data).includes("unrelated"));

  // Filing: the server re-reads the messages (the reporter never supplies text).
  const filed = await w.call("POST", "/v1/reports", { roomId: p.roomId, postId: b, extra: [a], category: "harassment", text: "fake words" }, guest.token);
  assert.equal(filed.status, 201);
  const row = w.directory.sql.exec<any>(`select * from reports where id = ?`, filed.data.id)[0];
  assert.ok(!row.evidence.includes("fake words"));
  assert.ok(!row.evidence.includes("unrelated"));
  assert.ok(!row.evidence.includes(before) && !row.evidence.includes(after));

  // The queue shows no message text; opening a report is recorded every time.
  const queue = await w.call("GET", "/v1/mod/reports", undefined, owner.token);
  assert.ok(!JSON.stringify(queue.data).includes("rude"));
  const detail = await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, owner.token);
  assert.equal(detail.status, 200);
  assert.equal(detail.data.evidence.length, 2);
  assert.equal(detail.data.evidenceIntact, true);
  assert.equal(detail.data.target.id, host.publicId);
  await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, owner.token);
  const audit = (await w.call("GET", "/v1/mod/audit", undefined, owner.token)).data.entries;
  assert.equal(audit.filter((e: any) => e.action === "report:view").length, 2);
  assert.ok(!JSON.stringify(audit).includes("rude"));

  // Editing stored evidence breaks the seal.
  w.directory.sql.exec(`update reports set evidence = replace(evidence, 'second', 'edited') where id = ?`, filed.data.id);
  assert.equal((await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, owner.token)).data.evidenceIntact, false);

  // After the party ends, members can still report until the chat is deleted (a day later).
  await w.call("POST", `/v1/parties/${p.id}/host`, { action: "end" }, host.token);
  assert.equal((await w.call("POST", "/v1/reports", { roomId: p.roomId, postId: a, category: "spam" }, guest.token)).status, 201);
  w.clock.advance(25 * 3_600_000);
  await relogin(w, guest);
  assert.equal((await w.call("POST", "/v1/reports", { roomId: p.roomId, postId: a, category: "threat" }, guest.token)).status, 404);
});

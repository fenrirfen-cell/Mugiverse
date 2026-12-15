// "Automatic protection, not surveillance": the private-chat moderation guarantees, one test each.
// Everything runs in private-only mode (the production default) with a fully confirmed owner.
import assert from "node:assert/strict";
import { test } from "node:test";
import { befriend, makeModerator, makeOwner, makeWorld, register, stepUp } from "./harness.ts";

async function setup() {
  const w = await makeWorld({ privateOnly: true });
  const owner = await register(w, "Captain");
  const ownerKey = await makeOwner(w, owner);
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const c = await register(w, "Charlie");
  await befriend(w, a, b);
  await befriend(w, a, c);
  const group = (await w.call("POST", "/v1/conversations", { kind: "group", title: "Movie night", members: [b.publicId, c.publicId] }, a.token)).data;
  const dm = (await w.call("POST", "/v1/conversations", { kind: "dm", with: b.publicId }, a.token)).data;
  const say = async (m: any, roomId: string, body: string) => {
    w.clock.advance(1_000);
    const r = await w.call("POST", `/v1/rooms/${roomId}/posts`, { body }, m.token);
    return r;
  };
  return { w, owner, ownerKey, a, b, c, group, dm, say };
}

test("even the owner can't browse unreported conversations (enforced on the server)", async () => {
  const { w, owner, ownerKey, a, group, dm, say } = await setup();
  await say(a, group.id, "secret plans for the weekend");
  await say(a, dm.id, "private hello");
  await stepUp(w, owner, ownerKey); // fully confirmed, fresh passkey
  for (const id of [group.id, dm.id]) {
    for (const path of [`/v1/rooms/${id}/posts`, `/v1/rooms/${id}`, `/v1/conversations/${id}`, `/v1/rooms/${id}/posts?ids=x`]) {
      assert.equal((await w.call("GET", path, undefined, owner.token)).status, 404, path);
    }
    assert.equal((await w.call("PUT", `/v1/mod/rooms/${id}`, { locked: true }, owner.token)).status, 404);
    assert.equal((await w.call("POST", `/v1/conversations/${id}/members`, { members: [owner.publicId] }, owner.token)).status, 404);
  }
  assert.deepEqual((await w.call("GET", "/v1/conversations", undefined, owner.token)).data.conversations, []);
  // There is no staff route for conversations at all.
  for (const path of ["/v1/mod/conversations", `/v1/mod/conversations/${group.id}`, `/v1/mod/rooms/${group.id}/posts`, "/v1/mod/messages"]) {
    assert.equal((await w.call("GET", path, undefined, owner.token)).status, 404, path);
  }
  // Nothing the staff tools return contains chat text.
  const staffViews = JSON.stringify([
    (await w.call("GET", "/v1/mod/overview", undefined, owner.token)).data,
    (await w.call("GET", "/v1/mod/reports", undefined, owner.token)).data,
    (await w.call("GET", `/v1/mod/members/${a.publicId}`, undefined, owner.token)).data,
    (await w.call("GET", "/v1/mod/audit", undefined, owner.token)).data,
    (await w.call("GET", "/v1/mod/infrastructure", undefined, owner.token)).data,
    (await w.call("GET", "/v1/staff/inbox", undefined, owner.token)).data,
  ]);
  assert.ok(!staffViews.includes("secret plans") && !staffViews.includes("private hello"));
});

test("a report holds only what the reporter selected: no surrounding messages, nothing from other chats", async () => {
  const { w, owner, a, b, group, dm, say } = await setup();
  const m1 = (await say(a, group.id, "context one")).data.posts[0].id;
  const m2 = (await say(a, group.id, "context two")).data.posts[0].id;
  const target = (await say(a, group.id, "the rude message")).data.posts[0].id;
  await say(a, group.id, "after the report");
  const elsewhere = (await say(a, dm.id, "a different chat")).data.posts[0].id;
  // Only the message.
  const only = await w.call("POST", "/v1/reports", { roomId: group.id, postId: target, category: "harassment" }, b.token);
  const detail = (await w.call("GET", `/v1/mod/reports/${only.data.id}`, undefined, owner.token)).data;
  assert.deepEqual(detail.evidence.map((e: any) => e.text), ["the rude message"]);
  // The message plus one picked message; an id from another chat is ignored.
  const picked = await w.call("POST", "/v1/reports", { roomId: group.id, postId: target, extra: [m1, elsewhere], category: "spam" }, b.token);
  const pickedDetail = (await w.call("GET", `/v1/mod/reports/${picked.data.id}`, undefined, owner.token)).data;
  assert.deepEqual(pickedDetail.evidence.map((e: any) => e.text), ["context one", "the rude message"]);
  // A range without explicit authorization adds nothing.
  const unauthorized = await w.call("POST", "/v1/reports/preview", { roomId: group.id, postId: target, snapshot: { from: m1, to: target } }, b.token);
  assert.deepEqual(unauthorized.data.evidence.map((e: any) => e.id), [target]);
  const authorized = await w.call("POST", "/v1/reports/preview", { roomId: group.id, postId: target, snapshot: { from: m2, to: target, authorized: true } }, b.token);
  assert.deepEqual(authorized.data.evidence.map((e: any) => e.text), ["context two", "the rude message"]);
  // The reporter can't supply text of their own as evidence.
  const forged = await w.call("POST", "/v1/reports", { roomId: group.id, postId: target, category: "threat", evidence: [{ text: "invented" }], excerpt: "invented" }, b.token);
  const forgedDetail = (await w.call("GET", `/v1/mod/reports/${forged.data.id}`, undefined, owner.token)).data;
  assert.ok(!JSON.stringify(forgedDetail).includes("invented"));
});

test("reporting never grants access to future (or past) messages", async () => {
  const { w, owner, a, b, group, say } = await setup();
  const target = (await say(a, group.id, "reported line")).data.posts[0].id;
  const filed = await w.call("POST", "/v1/reports", { roomId: group.id, postId: target, category: "harassment" }, b.token);
  await say(a, group.id, "later message one");
  await say(b, group.id, "later message two");
  const detail = (await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, owner.token)).data;
  assert.equal(detail.evidence.length, 1);
  assert.ok(!JSON.stringify(detail).includes("later message"));
  // The report's room id doesn't open the chat.
  assert.equal((await w.call("GET", `/v1/rooms/${detail.roomId}/posts`, undefined, owner.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/reports/preview", { roomId: group.id, postId: target }, owner.token)).status, 404);
  // Deciding the report (removing the message) doesn't open it either.
  await w.call("POST", `/v1/mod/reports/${filed.data.id}/decision`, { decision: "remove", reason: "Rules" }, owner.token);
  assert.equal((await w.call("GET", `/v1/rooms/${group.id}/posts`, undefined, owner.token)).status, 404);
});

test("blocked racist messages aren't stored, logged or reported; ordinary cursing is allowed", async () => {
  const { w, a, b, dm, group, say } = await setup();
  const logged: string[] = [];
  const original = { log: console.log, error: console.error, warn: console.warn, info: console.info, debug: console.debug };
  for (const k of Object.keys(original) as (keyof typeof original)[]) console[k] = (...args: unknown[]) => { logged.push(args.map(String).join(" ")); };
  try {
    for (const [room, text] of [[dm.id, "you canaryslurtest"], [group.id, "lol C4NARYSLURT3ST!!"], [dm.id, "c a n a r y s l u r t e s t"]] as const) {
      const r = await say(a, room, text);
      assert.equal(r.status, 422, text);
      assert.equal(r.data.error.code, "blocked_hate");
    }
    // Ordinary cursing goes through.
    for (const text of ["this is fucking amazing", "damn, that ending", "what the hell was that", "shit, I cried"]) {
      assert.equal((await say(b, dm.id, text)).status, 201, text);
    }
  } finally {
    Object.assign(console, original);
  }
  const everything = JSON.stringify([
    ...["reports", "audit", "settings", "usage", "notifications", "strikes", "actions", "conversations", "conversation_members"].map((t) => w.directory.sql.exec(`select * from ${t}`)),
    ...[...w.rooms.values()].map((r) => r.sql.exec(`select * from posts`)),
  ]).toLowerCase();
  for (const form of ["canaryslurtest", "c4naryslurt3st", "c a n a r y"]) {
    assert.ok(!everything.includes(form), form);
    assert.ok(!logged.join("\n").toLowerCase().includes(form), form);
  }
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from reports`)[0].n, 0);
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from strikes`)[0].n, 0);
  assert.equal((await w.call("GET", "/v1/me", undefined, a.token)).data.status, "active");
});

test("every staff view of report evidence is audited (owner and moderators), without the text", async () => {
  const { w, owner, ownerKey, a, b, c, group, say } = await setup();
  const mod = await register(w, "Delta");
  await makeModerator(w, owner, ownerKey, mod);
  const target = (await say(a, group.id, "audit me please")).data.posts[0].id;
  const filed = await w.call("POST", "/v1/reports", { roomId: group.id, postId: target, category: "harassment" }, c.token);
  await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, owner.token);
  await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, mod.token);
  await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, mod.token);
  const entries = (await w.call("GET", "/v1/mod/audit", undefined, owner.token)).data.entries.filter((e: any) => e.action === "report:view");
  assert.equal(entries.length, 3);
  assert.equal(new Set(entries.map((e: any) => e.actor)).size, 2); // owner and moderator, by staff alias
  assert.ok(entries.every((e: any) => e.target === filed.data.id && String(e.actor).startsWith("staff:")));
  assert.ok(!JSON.stringify(entries).includes("audit me please"));
  // Members can't open reports at all.
  assert.equal((await w.call("GET", `/v1/mod/reports/${filed.data.id}`, undefined, b.token)).status, 404);
  // The audit trail's chain still verifies.
  assert.equal((await w.directory.auditLog.verify()).ok, true);
});

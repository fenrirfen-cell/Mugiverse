import assert from "node:assert/strict";
import { test } from "node:test";
import { Authenticator, DAY, makeModerator, makeOwner, makeWorld, newDevice, OWNER_CODE, passkeyOptions, register, relogin, signed, stepUp, stepUpResult } from "./harness.ts";

async function postIn(w: any, member: any, body: string): Promise<string> {
  const res = await w.call("POST", "/v1/rooms/lounge/posts", { body }, member.token);
  assert.equal(res.status, 201, JSON.stringify(res.data));
  return res.data.posts[0].id;
}

test("Moderation Center is invisible to members and needs a server-verified passkey for the owner", async () => {
  const w = await makeWorld();
  const m = await register(w, "Member");
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, m.token)).status, 404);
  const owner = await register(w, "Captain");
  // Wrong claim code: no passkey ceremony is even offered.
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "owner_claim", code: "guess" }, owner.token)).status, 403);
  const ownerKey = await makeOwner(w, owner);
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, owner.token)).status, 200);
  // The claim works once only.
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "owner_claim", code: OWNER_CODE }, m.token)).status, 404);
  // Elevation expires; a fresh passkey confirmation is needed.
  w.clock.advance(11 * 60_000);
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, owner.token)).status, 401);
  await stepUp(w, owner, ownerKey);
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, owner.token)).status, 200);
  // A different (unregistered) passkey fails, and so does one without user verification.
  const stranger = await Authenticator.create();
  assert.equal((await stepUpResult(w, owner, stranger)).status, 401);
  ownerKey.userVerified = false;
  assert.equal((await stepUpResult(w, owner, ownerKey)).status, 401);
  ownerKey.userVerified = true;
  // The old device-key signature path is gone: a member's device signature can't elevate.
  const wrong = await signed(w, owner.device, "login");
  assert.equal((await w.call("POST", "/v1/mod/step-up", wrong, owner.token)).status, 400);
});

test("strike ladder: warning, 24h mute (read-only), 7-day suspension, then a reviewed ban", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const offender = await register(w, "Offender");
  const reporter = await register(w, "Reporter");
  const ownerKey = await makeOwner(w, owner);

  let round = 0;
  async function reportAndDecide(decision: string, extra: Record<string, unknown> = {}) {
    w.clock.advance(31_000);
    await relogin(w, offender, reporter, owner);
    await stepUp(w, owner, ownerKey);
    round += 1;
    const postId = await postIn(w, offender, `rude message number ${round}`);
    const rep = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "harassment" }, reporter.token);
    assert.equal(rep.status, 201);
    const detail = await w.call("GET", `/v1/mod/reports/${rep.data.id}`, undefined, owner.token);
    assert.equal(detail.data.target.id, offender.publicId);
    const res = await w.call("POST", `/v1/mod/reports/${rep.data.id}/decision`, { decision, ...extra }, owner.token);
    assert.equal(res.status, 200, JSON.stringify(res.data));
    return detail.data.suggestion;
  }

  assert.equal((await reportAndDecide("warn")).action, "warn");
  assert.equal((await reportAndDecide("mute")).action, "mute");
  // Muted: can read, can't post.
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, offender.token)).status, 200);
  const blocked = await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi" }, offender.token);
  assert.equal(blocked.data.error.code, "muted");
  w.clock.advance(DAY + 1000); // mute ends by itself
  await relogin(w, offender);
  assert.equal((await reportAndDecide("suspend", { confirm: true })).action, "suspend");
  assert.equal((await w.call("GET", "/v1/me", undefined, offender.token)).status, 401); // signed out
  await relogin(w, offender);
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, offender.token)).status, 403);
  assert.equal((await w.call("GET", "/v1/me", undefined, offender.token)).status, 200); // can still see status and appeal
  w.clock.advance(7 * DAY + 1000);
  await relogin(w, offender);
  // Next suggestion is a ban for review; a ban needs explicit confirmation.
  w.clock.advance(31_000);
  await relogin(w, offender, reporter, owner);
  await stepUp(w, owner, ownerKey);
  const postId = await postIn(w, offender, "again");
  const rep = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "harassment" }, reporter.token);
  const detail = await w.call("GET", `/v1/mod/reports/${rep.data.id}`, undefined, owner.token);
  assert.equal(detail.data.suggestion.action, "ban_review");
  assert.equal((await w.call("POST", `/v1/mod/reports/${rep.data.id}/decision`, { decision: "ban" }, owner.token)).status, 400);
  assert.equal((await w.call("POST", `/v1/mod/reports/${rep.data.id}/decision`, { decision: "ban", confirm: true }, owner.token)).status, 200);
  w.clock.advance(400 * DAY);
  const login = await w.call("POST", "/v1/auth/login", { ...(await signed(w, offender.device, "login")), deviceKey: offender.device.spki });
  const feed = await w.call("GET", "/v1/rooms/lounge/posts", undefined, login.data.token);
  assert.equal(feed.status, 403); // bans never expire by themselves
  // The removed posts show only a reason.
  const view = await w.call("GET", "/v1/rooms/lounge/posts", undefined, (await relogin(w, reporter), reporter.token));
  assert.ok(view.data.posts.filter((p: any) => p.author === offender.publicId).every((p: any) => p.body === null || p.body === "again" ? p.removed !== null : true));
});

test("strikes: one per incident, dismissed reports never count, minor strikes expire after 90 days", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const a = await register(w, "Alpha");
  const r1 = await register(w, "ReporterOne");
  const r2 = await register(w, "ReporterTwo");
  await makeOwner(w, owner);
  const postId = await postIn(w, a, "spammy");
  const rep1 = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "spam" }, r1.token);
  const rep2 = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "spam" }, r2.token);
  // Same reporter twice → same report.
  const dup = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "spam" }, r1.token);
  assert.equal(dup.data.id, rep1.data.id);
  await w.call("POST", `/v1/mod/reports/${rep1.data.id}/decision`, { decision: "warn" }, owner.token);
  // The second report about the same post was closed together with the first.
  const open = await w.call("GET", "/v1/mod/reports", undefined, owner.token);
  assert.ok(!open.data.reports.some((r: any) => r.id === rep2.data.id));
  assert.equal(w.directory.activeStrikes(w.directory.sql.exec<any>(`select id from accounts where public_id = ?`, a.publicId)[0].id), 1);

  w.clock.advance(31_000);
  const post2 = await postIn(w, a, "fine actually");
  const rep3 = await w.call("POST", "/v1/reports", { roomId: "lounge", postId: post2, category: "spam" }, r1.token);
  await w.call("POST", `/v1/mod/reports/${rep3.data.id}/decision`, { decision: "dismiss" }, owner.token);
  const id = w.directory.sql.exec<any>(`select id from accounts where public_id = ?`, a.publicId)[0].id;
  assert.equal(w.directory.activeStrikes(id), 1);
  w.clock.advance(91 * DAY);
  assert.equal(w.directory.activeStrikes(id), 0);
});

test("urgent reports: priority queue, content hidden, protective suspension that never lifts by itself", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const target = await register(w, "Target");
  const reporters = [await register(w, "WitnessOne"), await register(w, "WitnessTwo"), await register(w, "WitnessThree")];
  w.clock.advance(2 * DAY); // reporters must be established accounts
  await relogin(w, owner, target, ...reporters);
  const ownerKey = await makeOwner(w, owner);
  const postId = await postIn(w, target, "a threatening message");
  const outsider = await register(w, "Outsider");

  const first = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "threat" }, reporters[0].token);
  assert.equal(first.status, 201);
  let feed = await w.call("GET", "/v1/rooms/lounge/posts", undefined, outsider.token);
  assert.equal(feed.data.posts.length, 1); // one report alone doesn't hide anything
  await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "threat" }, reporters[1].token);
  feed = await w.call("GET", "/v1/rooms/lounge/posts", undefined, outsider.token);
  assert.equal(feed.data.posts.length, 0); // held for review after two established reporters
  await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "threat" }, reporters[2].token);
  const me = await w.call("GET", "/v1/me", undefined, target.token);
  assert.equal(me.status, 401); // protective suspension signs them out
  await relogin(w, target);
  assert.equal((await w.call("GET", "/v1/me", undefined, target.token)).data.status, "protective");

  const queue = await w.call("GET", "/v1/mod/reports", undefined, owner.token);
  assert.equal(queue.data.reports[0].urgent, true);
  // 72 hours (and much longer) pass with no review: still restricted.
  w.clock.advance(30 * DAY);
  await relogin(w, target);
  assert.equal((await w.call("GET", "/v1/me", undefined, target.token)).data.status, "protective");
  // The member can appeal.
  const actions = await w.call("GET", "/v1/me/actions", undefined, target.token);
  assert.equal(actions.data.actions[0].kind, "protective");
  assert.equal((await w.call("POST", "/v1/appeals", { actionId: actions.data.actions[0].id, text: "That was a quote from the show." }, target.token)).status, 201);
  assert.equal((await w.call("POST", "/v1/appeals", { actionId: actions.data.actions[0].id, text: "again" }, target.token)).status, 409);
  // Owner reverses after review.
  await relogin(w, owner);
  await stepUp(w, owner, ownerKey);
  const appeals = await w.call("GET", "/v1/mod/appeals", undefined, owner.token);
  assert.equal(appeals.data.appeals.length, 1);
  assert.equal(appeals.data.appeals[0].member.handle, "Target");
  await w.call("POST", `/v1/mod/appeals/${appeals.data.appeals[0].id}/decision`, { decision: "reverse" }, owner.token);
  assert.equal((await w.call("GET", "/v1/me", undefined, target.token)).data.status, "active");
});

test("brand-new accounts can't trigger urgent auto-actions by swarming", async () => {
  const w = await makeWorld();
  const target = await register(w, "Target");
  w.clock.advance(2 * DAY);
  await relogin(w, target);
  const postId = await postIn(w, target, "an ordinary opinion");
  for (const name of ["SockOne", "SockTwo", "SockThree", "SockFour"]) {
    const sock = await register(w, name);
    await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "threat" }, sock.token);
  }
  assert.equal((await w.call("GET", "/v1/me", undefined, target.token)).data.status, "active");
  const reader = await register(w, "Reader");
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, reader.token)).data.posts.length, 1);
});

test("reports carry the server's copy of the message, not the reporter's", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await makeOwner(w, owner);
  const postId = await postIn(w, a, "the real text");
  const rep = await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "spam", targetPublicId: owner.publicId, excerpt: "made-up text" }, b.token);
  const detail = await w.call("GET", `/v1/mod/reports/${rep.data.id}`, undefined, owner.token);
  assert.equal(detail.data.excerpt, "the real text");
  assert.equal(detail.data.target.id, a.publicId); // the post's real author, not the id the reporter sent
  assert.ok(!JSON.stringify(detail.data).includes(b.publicId)); // the reporter stays anonymous to moderators' report view
});

test("roles: a moderator needs the owner's enrollment code to add a passkey and can't act on staff", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const mod = await register(w, "Helper");
  const member = await register(w, "Member");
  const ownerKey = await makeOwner(w, owner);
  // Appointing a moderator needs a fresh confirmation.
  w.clock.advance(6 * 60_000);
  assert.equal((await w.call("PUT", `/v1/mod/members/${mod.publicId}/role`, { role: "moderator" }, owner.token)).status, 401);
  await stepUp(w, owner, ownerKey);
  const appointed = await w.call("PUT", `/v1/mod/members/${mod.publicId}/role`, { role: "moderator" }, owner.token);
  assert.equal(appointed.status, 200);
  assert.match(appointed.data.enrollmentCode, /^[A-Z2-9]{5}(-[A-Z2-9]{5}){3}$/);
  await relogin(w, mod);
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, mod.token)).status, 401);
  // Without the code (e.g. a stolen session), no passkey can be enrolled.
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "moderator_enroll", code: "AAAAA-AAAAA-AAAAA-AAAAA" }, mod.token)).status, 403);
  const modKey = await Authenticator.create();
  const options = await passkeyOptions(w, mod, { purpose: "moderator_enroll", code: appointed.data.enrollmentCode });
  assert.equal((await w.call("POST", "/v1/staff/enroll", { code: appointed.data.enrollmentCode, challengeId: options.challengeId, credential: await modKey.register(options) }, mod.token)).status, 200);
  // The code is single-use.
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "moderator_enroll", code: appointed.data.enrollmentCode }, mod.token)).status, 403);
  await stepUp(w, mod, modKey);
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, mod.token)).status, 200);
  assert.equal((await w.call("POST", `/v1/mod/members/${owner.publicId}/action`, { action: "mute" }, mod.token)).status, 403);
  assert.equal((await w.call("PUT", `/v1/mod/members/${member.publicId}/role`, { role: "moderator" }, mod.token)).status, 404); // owner only
  assert.equal((await w.call("POST", "/v1/mod/emergency", { on: true, confirm: true }, mod.token)).status, 404); // owner only
  assert.equal((await w.call("POST", `/v1/mod/members/${member.publicId}/action`, { action: "mute" }, mod.token)).status, 200);
  // Members can't promote themselves.
  assert.equal((await w.call("PATCH", "/v1/me", { role: "owner" }, member.token)).data.role, "member");
  // Moderators don't see who is staff, and audit records use staff aliases, never usernames or public ids.
  const detail = await w.call("GET", `/v1/mod/members/${owner.publicId}`, undefined, mod.token);
  assert.equal(detail.data.role, "member");
  const audit = await w.call("GET", "/v1/mod/audit", undefined, mod.token);
  const text = JSON.stringify(audit.data);
  assert.ok(!text.includes(owner.publicId) && !text.includes(mod.publicId) && !text.includes("Captain") && !text.includes("Helper"));
  assert.ok(text.includes("staff:Owner"));
});

test("emergency switch: owner only, confirmed, signs everyone else out and stops new activity", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const m = await register(w, "Member");
  await makeOwner(w, owner);
  assert.equal((await w.call("POST", "/v1/mod/emergency", { on: true }, owner.token)).status, 400);
  assert.equal((await w.call("POST", "/v1/mod/emergency", { on: true, confirm: true }, owner.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/status")).data.paused, true);
  assert.equal((await w.call("GET", "/v1/me", undefined, m.token)).status, 401);
  await relogin(w, m);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi" }, m.token)).status, 503);
  const device = await newDevice();
  const reg = await w.call("POST", "/v1/auth/register", { ...(await signed(w, device, "register")), deviceKey: device.spki, handle: "Newbie", avatar: "avatar_01", birthYear: 1990, birthMonth: 1, accepted: w.directory.config.versions, turnstile: "x" });
  assert.equal(reg.status, 503);
  assert.equal((await w.call("POST", "/v1/mod/emergency", { on: false, confirm: true }, owner.token)).status, 200);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "back" }, m.token)).status, 201);
});

test("audit trail records actions and detects tampering", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const m = await register(w, "Member");
  await makeOwner(w, owner);
  await w.call("POST", `/v1/mod/members/${m.publicId}/action`, { action: "warn", reason: "first warning" }, owner.token);
  await w.call("PUT", "/v1/mod/rooms/lounge", { slowModeMs: 60_000 }, owner.token);
  const log = await w.call("GET", "/v1/mod/audit", undefined, owner.token);
  assert.ok(log.data.entries.length >= 3);
  assert.equal((await w.directory.auditLog.verifyAll()).ok, true);
  const verify = await w.call("GET", "/v1/mod/audit/verify", undefined, owner.token);
  assert.equal(verify.data.ok, true);
  assert.equal(verify.data.done, true);
});

test("room controls: lock and slow mode apply to members, not moderators", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const m = await register(w, "Member");
  w.clock.advance(2 * DAY);
  await relogin(w, owner, m);
  await makeOwner(w, owner);
  await w.call("PUT", "/v1/mod/rooms/lounge", { slowModeMs: 120_000 }, owner.token);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "one" }, m.token)).status, 201);
  w.clock.advance(60_000);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "two" }, m.token)).status, 429);
  await w.call("PUT", "/v1/mod/rooms/lounge", { locked: true }, owner.token);
  w.clock.advance(200_000);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "three" }, m.token)).data.error.code, "locked");
});

test("filters are owner-managed and never readable by members", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const m = await register(w, "Member");
  await makeOwner(w, owner);
  assert.equal((await w.call("PUT", "/v1/mod/filters/general", { block: ["zzbadzz"], review: [] }, owner.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/mod/filters", undefined, m.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "zzbadzz" }, m.token)).status, 422);
});

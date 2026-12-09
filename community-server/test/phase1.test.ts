// Phase 1 completion: Mature gate, invites, passkeys, owner recovery, retention, export,
// deletion, staff inbox and free-plan limits.
import assert from "node:assert/strict";
import { test } from "node:test";
import {
  Authenticator, DAY, makeModerator, makeOwner, makeWorld, newDevice, passkeyOptions, register, relogin, signed, stepUp, stepUpResult,
} from "./harness.ts";

async function post(w: any, member: any, body: string, room = "lounge"): Promise<string> {
  const res = await w.call("POST", `/v1/rooms/${room}/posts`, { body }, member.token);
  assert.equal(res.status, 201, JSON.stringify(res.data));
  return res.data.posts[0].id;
}

test("Mature Community: 18+ confirmation, 7-day account age, no restrictions, switchable to stronger checks", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const m = await register(w, "Reader");
  const ownerKey = await makeOwner(w, owner);
  // A new account can't enter, even after confirming.
  const early = await w.call("POST", "/v1/me/mature", { adult: true, understood: true }, m.token);
  assert.equal(early.status, 403);
  assert.ok(early.data.error.missing.includes("account_age"));
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge", undefined, m.token)).status, 404);
  w.clock.advance(7 * DAY);
  await relogin(w, m, owner);
  // Both boxes are needed.
  assert.equal((await w.call("POST", "/v1/me/mature", { adult: true }, m.token)).status, 400);
  const ok = await w.call("POST", "/v1/me/mature", { adult: true, understood: true }, m.token);
  assert.equal(ok.status, 200, JSON.stringify(ok.data));
  assert.equal(ok.data.matureEligible, true);
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge/posts", undefined, m.token)).status, 200);
  // An active restriction closes Mature until it ends.
  await stepUp(w, owner, ownerKey);
  await w.call("POST", `/v1/mod/members/${m.publicId}/action`, { action: "mute", reason: "spoilers" }, owner.token);
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge/posts", undefined, m.token)).status, 404);
  w.clock.advance(DAY + 1000);
  await relogin(w, m, owner);
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge/posts", undefined, m.token)).status, 200);
  // The owner can require stronger checks; with none built, Mature closes for everyone.
  await stepUp(w, owner, ownerKey);
  assert.equal((await w.call("PUT", "/v1/mod/age-assurance", { mature: "stronger" }, owner.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge/posts", undefined, m.token)).status, 404);
  assert.equal((await w.call("GET", "/v1/config")).data.ageAssurance.mature, "stronger");
  // Stronger checks for the general area pause new sign-ups.
  await w.call("PUT", "/v1/mod/age-assurance", { mature: "declaration", general: "stronger" }, owner.token);
  await assert.rejects(register(w, "Newcomer"), /age_assurance/);
  // Leaving Mature removes the confirmation. No birth date is stored anywhere.
  await w.call("PUT", "/v1/mod/age-assurance", { general: "declaration" }, owner.token);
  assert.equal((await w.call("DELETE", "/v1/me/mature", undefined, m.token)).data.matureEligible, false);
  for (const row of w.directory.sql.exec<any>(`select * from accounts`)) {
    assert.ok(Object.keys(row).every((k) => !/birth|dob/i.test(k)));
    assert.ok(Object.values(row).every((v) => v !== 1995 && v !== "1995"));
  }
});

test("invite-only sign-up: codes are single-use, staff confirm adult testers, public sign-up stays locked", async () => {
  const w = await makeWorld({ inviteOnly: true });
  // Bootstrap the owner (tests insert directly; real servers create the first invite from the owner claim flow).
  w.directory.sql.exec(`insert or replace into settings(key, value) values ('invite_only', '0')`);
  const owner = await register(w, "Captain");
  w.directory.sql.exec(`insert or replace into settings(key, value) values ('invite_only', '1')`);
  const ownerKey = await makeOwner(w, owner);
  await assert.rejects(register(w, "NoInvite"), /invite/);
  assert.equal((await w.call("POST", "/v1/mod/invites", { uses: 1 }, owner.token)).status, 400);
  const invite = await w.call("POST", "/v1/mod/invites", { uses: 1, days: 7, adultInApprovedLocation: true }, owner.token);
  assert.equal(invite.status, 201);
  const guest = await register(w, "Guest", { invite: invite.data.code.toLowerCase() });
  await assert.rejects(register(w, "Second", { invite: invite.data.code }), /invite/);
  const list = await w.call("GET", "/v1/mod/invites", undefined, owner.token);
  assert.equal(list.data.invites[0].joined, 1);
  assert.ok(!JSON.stringify(list.data).includes(invite.data.code));
  const detail = await w.call("GET", `/v1/mod/members/${guest.publicId}`, undefined, owner.token);
  assert.equal(detail.data.invite.id, invite.data.id);
  // Opening public sign-up needs the server operator's setting as well.
  await stepUp(w, owner, ownerKey);
  const open = await w.call("PUT", "/v1/mod/invite-only", { on: false }, owner.token);
  assert.equal(open.status, 403);
  assert.equal(open.data.error.code, "public_disabled");
});

test("passkeys: backups need a fresh confirmation, the last one can't be removed, cloned counters are refused", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const key = await makeOwner(w, owner);
  w.clock.advance(6 * 60_000);
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "add_backup" }, owner.token)).status, 401);
  await stepUp(w, owner, key);
  const backup = await Authenticator.create();
  const options = await passkeyOptions(w, owner, { purpose: "add_backup" });
  const added = await w.call("POST", "/v1/staff/passkeys", { challengeId: options.challengeId, credential: await backup.register(options), label: "Spare phone" }, owner.token);
  assert.equal(added.status, 200, JSON.stringify(added.data));
  assert.equal(added.data.passkeys.length, 2);
  // A passkey from another site (wrong relying party) is refused.
  const foreign = await Authenticator.create();
  foreign.rpId = "evil.example";
  const o2 = await passkeyOptions(w, owner, { purpose: "add_backup" });
  assert.equal((await w.call("POST", "/v1/staff/passkeys", { challengeId: o2.challengeId, credential: await foreign.register(o2) }, owner.token)).status, 400);
  // Wrong origin is refused too.
  const phish = await Authenticator.create();
  phish.origin = "https://community.test.evil.example";
  const o3 = await passkeyOptions(w, owner, { purpose: "add_backup" });
  assert.equal((await w.call("POST", "/v1/staff/passkeys", { challengeId: o3.challengeId, credential: await phish.register(o3) }, owner.token)).status, 400);
  // Counters: once a passkey reports a counter, it must go up.
  backup.counter = 5;
  await stepUp(w, owner, backup);
  backup.counter = 5;
  assert.equal((await stepUpResult(w, owner, backup)).status, 401);
  backup.counter = 6;
  await stepUp(w, owner, backup);
  const first = (await w.call("GET", "/v1/staff/passkeys", undefined, owner.token)).data.passkeys[0].id;
  const second = (await w.call("GET", "/v1/staff/passkeys", undefined, owner.token)).data.passkeys[1].id;
  assert.equal((await w.call("DELETE", `/v1/staff/passkeys/${first}`, undefined, owner.token)).status, 200);
  assert.equal((await w.call("DELETE", `/v1/staff/passkeys/${second}`, undefined, owner.token)).status, 409);
  // Members can't use any of this.
  const m = await register(w, "Member");
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "assert" }, m.token)).status, 404);
  assert.equal((await w.call("GET", "/v1/staff/inbox", undefined, m.token)).status, 404);
});

test("owner recovery: one-time code, 72-hour wait, owner alerted and can cancel, role moves only after the wait", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain") as any;
  const ownerKey = await makeOwner(w, owner);
  const code = owner.ownerRecoveryCode as string;
  assert.match(code, /^[A-Z2-9]{5}(-[A-Z2-9]{5}){4}$/);
  const thief = await register(w, "Thief");
  assert.equal((await w.call("POST", "/v1/owner/recovery", { code: "WRONG-CODE0-00000-00000-00000" }, thief.token)).status, 403);
  assert.equal((await w.call("POST", "/v1/owner/recovery", { code }, thief.token)).status, 202);
  // The owner is told (security alerts can't be switched off).
  const inbox = await w.call("GET", "/v1/staff/inbox", undefined, owner.token);
  assert.ok(inbox.data.items.some((i: any) => i.kind === "security" && /recovery was started/.test(i.title)));
  // Nothing happens before the wait ends.
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "owner_recover" }, thief.token)).status, 425);
  // Any owner passkey confirmation cancels it; the used code doesn't work again.
  await stepUp(w, owner, ownerKey);
  assert.equal((await w.call("GET", "/v1/owner/recovery", undefined, thief.token)).data.pending, false);
  assert.equal((await w.call("POST", "/v1/owner/recovery", { code }, thief.token)).status, 403);
  // Genuine recovery: new code, new account (the owner lost their phone and phrase).
  const fresh = await w.call("POST", "/v1/owner/recovery-code", undefined, owner.token);
  assert.equal(fresh.status, 200);
  const newPhone = await register(w, "Captain2");
  assert.equal((await w.call("POST", "/v1/owner/recovery", { code: fresh.data.ownerRecoveryCode }, newPhone.token)).status, 202);
  w.clock.advance(72 * 3_600_000 + 1000);
  await relogin(w, newPhone);
  const newKey = await Authenticator.create();
  const options = await passkeyOptions(w, newPhone, { purpose: "owner_recover" });
  const done = await w.call("POST", "/v1/owner/recovery/complete", { challengeId: options.challengeId, credential: await newKey.register(options) }, newPhone.token);
  assert.equal(done.status, 200, JSON.stringify(done.data));
  assert.equal(done.data.me.role, "owner");
  assert.ok(done.data.ownerRecoveryCode);
  await stepUp(w, newPhone, newKey);
  assert.equal((await w.call("GET", "/v1/mod/overview", undefined, newPhone.token)).status, 200);
  // The old owner account is an ordinary member now and its passkeys are gone.
  await relogin(w, owner);
  assert.equal((await w.call("GET", "/v1/me", undefined, owner.token)).data.role, "member");
  assert.equal((await w.call("POST", "/v1/staff/passkey/options", { purpose: "assert" }, owner.token)).status, 404);
  assert.ok((await w.directory.auditLog.verifyAll()).ok);
});

test("staff inbox: urgent reports listed alone, ordinary ones grouped, no reported text in titles", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const ownerKey = await makeOwner(w, owner);
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const p1 = await post(w, a, "secret words about you");
  await w.call("POST", "/v1/reports", { roomId: "lounge", postId: p1, category: "harassment" }, b.token);
  w.clock.advance(31_000);
  const p2 = await post(w, a, "more secret words");
  await w.call("POST", "/v1/reports", { roomId: "lounge", postId: p2, category: "spam" }, b.token);
  await w.call("POST", "/v1/reports", { roomId: "lounge", postId: p2, category: "threat" }, b.token);
  const inbox = (await w.call("GET", "/v1/staff/inbox", undefined, owner.token)).data;
  const grouped = inbox.items.find((i: any) => i.kind === "reports");
  assert.equal(grouped.count, 2);
  assert.equal(inbox.items.filter((i: any) => i.kind === "urgent").length, 1);
  const text = JSON.stringify(inbox);
  assert.ok(!text.includes("secret") && !text.includes("Alpha") && !text.includes("threat"));
  assert.ok(w.inbox.length > 0); // live ping (no content)
  // Preferences: ordinary reports can be muted; security alerts can't.
  const prefs = await w.call("PUT", "/v1/staff/inbox/prefs", { reports: false, security: false }, owner.token);
  assert.equal(prefs.data.prefs.reports, false);
  assert.equal(prefs.data.prefs.security, true);
  await w.call("POST", "/v1/staff/inbox/read", {}, owner.token);
  assert.equal((await w.call("GET", "/v1/staff/inbox", undefined, owner.token)).data.unread, 0);
  void ownerKey;
});

test("data export: own account, posts and reactions only", async () => {
  const w = await makeWorld();
  const m = await register(w, "Member");
  const other = await register(w, "Other");
  const mine = await post(w, m, "my own words");
  w.clock.advance(31_000);
  const theirs = await post(w, other, "their words");
  await w.call("PUT", `/v1/rooms/lounge/posts/${theirs}/reactions/like`, undefined, m.token);
  await w.call("PUT", `/v1/relations/${other.publicId}/mute`, undefined, m.token);
  const res = await w.call("GET", "/v1/me/export", undefined, m.token);
  assert.equal(res.status, 200);
  const text = JSON.stringify(res.data);
  assert.ok(text.includes("my own words") && text.includes(mine));
  assert.ok(!text.includes("their words"));
  assert.equal(res.data.messages[0].reactions[0].reaction, "like");
  assert.equal(res.data.blockedAndMuted[0].username, "Other");
  assert.ok(!text.includes(m.recoveryPhrase.split(" ")[0] + " " + m.recoveryPhrase.split(" ")[1]));
  for (let i = 0; i < 2; i++) await w.call("GET", "/v1/me/export", undefined, m.token);
  assert.equal((await w.call("GET", "/v1/me/export", undefined, m.token)).status, 429);
});

test("deletion: works while banned, but the same device can't simply start over; live connections close", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const ownerKey = await makeOwner(w, owner);
  const bad = await register(w, "Evader");
  await post(w, bad, "hello");
  await stepUp(w, owner, ownerKey);
  assert.equal((await w.call("POST", `/v1/mod/members/${bad.publicId}/action`, { action: "ban", confirm: true, reason: "threats" }, owner.token)).status, 200);
  await relogin(w, bad);
  assert.equal((await w.call("DELETE", "/v1/me", undefined, bad.token)).status, 200);
  assert.deepEqual(w.closedLive, [`lounge:${bad.publicId}`]);
  // Same phone, new account: refused while the ban would still apply.
  const proof = await signed(w, bad.device, "register");
  const again = await w.call("POST", "/v1/auth/register", { ...proof, deviceKey: bad.device.spki, handle: "Evader2", avatar: "avatar_01", birthYear: 1990, birthMonth: 2, accepted: w.directory.config.versions, turnstile: "ok" });
  assert.equal(again.status, 403);
  assert.equal(again.data.error.code, "restricted");
  // The marker keeps only the restriction, not the username or keys.
  const marker = w.directory.sql.exec<any>(`select handle, device_key, recovery_hash, enforcement from accounts where public_id = ?`, bad.publicId)[0];
  assert.equal(marker.handle, "deleted");
  assert.equal(marker.device_key, null);
  assert.equal(marker.recovery_hash, null);
  assert.match(marker.enforcement, /banned/);
  // An ordinary member's deletion leaves no marker restriction.
  const fine = await register(w, "Ordinary");
  assert.equal((await w.call("DELETE", "/v1/me", undefined, fine.token)).status, 200);
  assert.equal(w.directory.sql.exec<any>(`select enforcement from accounts where public_id = ?`, fine.publicId)[0].enforcement, null);
  // The owner can't delete the account while holding the owner role.
  assert.equal((await w.call("DELETE", "/v1/me", undefined, owner.token)).status, 409);
});

test("retention: messages after 90 days, closed reports after 6 months, inactive accounts after 24 months; audit still verifies", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const ownerKey = await makeOwner(w, owner);
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const old = await post(w, a, "old message");
  const rep = await w.call("POST", "/v1/reports", { roomId: "lounge", postId: old, category: "spam" }, b.token);
  await w.call("POST", `/v1/mod/reports/${rep.data.id}/decision`, { decision: "dismiss" }, owner.token);
  // Rooms prune their own messages.
  w.clock.advance(91 * DAY);
  const room = w.rooms.get("lounge")!;
  assert.equal(room.prune(w.clock.now() - 90 * DAY).removed, 1);
  w.clock.advance(100 * DAY);
  const run = await w.directory.runRetention();
  assert.equal(run.removed.reports, 1);
  // Legal hold: Bravo's records stay even when old.
  await relogin(w, owner);
  await stepUp(w, owner, ownerKey);
  assert.equal((await w.call("POST", `/v1/mod/members/${b.publicId}/hold`, { reason: "Preservation request", days: 730 }, owner.token)).status, 201);
  // 24 months without signing in: Alpha is deleted; Bravo (on hold) and the owner aren't.
  w.clock.advance(729 * DAY);
  await relogin(w, owner);
  await w.directory.runRetention();
  const status = (pid: string) => w.directory.sql.exec<any>(`select status from accounts where public_id = ?`, pid)[0]?.status;
  assert.equal(status(a.publicId), "deleted");
  assert.equal(status(b.publicId), "active");
  // Audit records older than 2 years were removed from the start of the chain; the rest verifies.
  const first = await w.directory.auditLog.firstSeq();
  assert.ok(first > 1);
  assert.ok((await w.directory.auditLog.verifyAll()).ok);
  // Forging the anchor is detected.
  w.directory.sql.exec(`update audit_anchor set hash = 'forged'`);
  assert.equal((await w.directory.auditLog.verifyAll()).ok, false);
});

test("free-plan limits: Community conserves, then rests, but reading, reports and deletion keep working", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const ownerKey = await makeOwner(w, owner);
  const m = await register(w, "Member");
  const helper = await register(w, "Helper");
  w.directory.noteUsage({ worker_requests: 85_000 });
  w.directory.flushUsage();
  w.clock.advance(61_000);
  await relogin(w, m, owner);
  const story = await w.call("POST", "/v1/rooms/story", { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "A film" }, m.token);
  assert.equal(story.status, 503);
  assert.equal(story.data.error.code, "resting");
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "still fine" }, m.token)).status, 201);
  w.directory.noteUsage({ worker_requests: 11_000 });
  w.clock.advance(61_000);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "too much" }, m.token)).status, 503);
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, m.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/status")).data.load, "rest");
  await stepUp(w, owner, ownerKey);
  const infra = await w.call("GET", "/v1/mod/infrastructure", undefined, owner.token);
  assert.equal(infra.status, 200);
  assert.equal(infra.data.metrics[0].used, 96_000);
  assert.equal(infra.data.load.level, "rest");
  // Moderators can't see the infrastructure page; the owner can.
  await makeModerator(w, owner, ownerKey, helper);
  assert.equal((await w.call("GET", "/v1/mod/infrastructure", undefined, helper.token)).status, 404);
  assert.equal((await w.call("DELETE", "/v1/me", undefined, m.token)).status, 200);
  void newDevice;
});

test("first start: the owner registers with the claim code as invite; after the claim it's no longer an invite", async () => {
  const w = await makeWorld({ inviteOnly: true });
  const { OWNER_CODE } = await import("./harness.ts");
  await assert.rejects(register(w, "NoInvite"), /invite/);
  const owner = await register(w, "Captain", { invite: OWNER_CODE });
  await makeOwner(w, owner);
  await assert.rejects(register(w, "Copycat", { invite: OWNER_CODE }), /invite/);
});

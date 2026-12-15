import assert from "node:assert/strict";
import { test } from "node:test";
import { ACCEPTED, DAY, makeWorld, newDevice, register, signed } from "./harness.ts";

const PRIVATE_FIELDS = ["accountId", "account_id", "device", "deviceKey", "recovery", "birth", "email", "ip", "spki", "token_hash", "key_hash"];

function assertNoPrivateFields(value: unknown, where: string): void {
  const text = JSON.stringify(value);
  for (const field of PRIVATE_FIELDS) assert.ok(!text.includes(`"${field}`), `${where} leaks ${field}: ${text.slice(0, 200)}`);
}

test("register: signed device, terms, age, handle, avatar; recovery phrase shown once", async () => {
  const w = await makeWorld();
  const device = await newDevice();
  const proof = await signed(w, device, "register");
  const res = await w.call("POST", "/v1/auth/register", {
    ...proof, deviceKey: device.spki, handle: "SilentNavigator", avatar: "avatar_01", birthYear: 1994, birthMonth: 2, accepted: ACCEPTED, turnstile: "x",
  });
  assert.equal(res.status, 201);
  assert.equal(res.data.recoveryPhrase.split(" ").length, 12);
  assert.equal(res.data.me.handle, "SilentNavigator");
  assert.equal(res.data.me.role, "member");
  // The stored row never contains the phrase, the birth year or anything identifying.
  const row = w.directory.sql.exec<any>(`select * from accounts`)[0];
  const stored = JSON.stringify(row);
  // (Checked by column and value, not substring: random hashes can contain "1994" by chance.)
  assert.ok(Object.keys(row).every((k) => !/birth|year|month|dob/i.test(k)));
  assert.ok(Object.values(row).every((v) => v !== 1994 && v !== "1994"));
  assert.ok(!stored.includes(res.data.recoveryPhrase.split(" ")[0] + " "));
  const me = await w.call("GET", "/v1/me", undefined, res.data.token);
  assert.equal(me.status, 200);
  assertNoPrivateFields(me.data, "/me");
});

test("register refuses: replayed challenge, bad signature, wrong terms, Turnstile failure", async () => {
  const w = await makeWorld();
  const device = await newDevice();
  const proof = await signed(w, device, "register");
  const base = { deviceKey: device.spki, handle: "Kairo", avatar: "avatar_01", birthYear: 1990, birthMonth: 1, accepted: ACCEPTED, turnstile: "x" };
  const other = await newDevice();
  assert.equal((await w.call("POST", "/v1/auth/register", { ...base, ...proof, deviceKey: other.spki })).status, 401); // signature from another key
  assert.equal((await w.call("POST", "/v1/auth/register", { ...base, ...proof })).status, 400); // challenge already used
  const p2 = await signed(w, device, "login");
  assert.equal((await w.call("POST", "/v1/auth/register", { ...base, ...p2 })).status, 400); // wrong purpose
  const p3 = await signed(w, device, "register");
  assert.equal((await w.call("POST", "/v1/auth/register", { ...base, ...p3, accepted: { ...ACCEPTED, terms: "old" } })).status, 400);
  w.turnstileOk = false;
  const p4 = await signed(w, device, "register");
  assert.equal((await w.call("POST", "/v1/auth/register", { ...base, ...p4 })).status, 403);
});

test("expired challenges are refused", async () => {
  const w = await makeWorld();
  const device = await newDevice();
  const proof = await signed(w, device, "register");
  w.clock.advance(3 * 60_000);
  const res = await w.call("POST", "/v1/auth/register", {
    ...proof, deviceKey: device.spki, handle: "Late", avatar: "avatar_01", birthYear: 1990, birthMonth: 1, accepted: ACCEPTED, turnstile: "x",
  });
  assert.equal(res.status, 400);
});

test("under 18: refused, nothing stored about the person, the same device can't simply retry", async () => {
  const w = await makeWorld();
  const device = await newDevice();
  const body = (p: object, year: number) => ({ ...p, deviceKey: device.spki, handle: "Young", avatar: "avatar_01", birthYear: year, birthMonth: 1, accepted: ACCEPTED, turnstile: "x" });
  assert.equal((await w.call("POST", "/v1/auth/register", body(await signed(w, device, "register"), 2012))).status, 403);
  assert.equal(w.directory.sql.exec(`select * from accounts`).length, 0);
  const lock = w.directory.sql.exec<any>(`select * from age_locks`);
  assert.equal(lock.length, 1);
  assert.ok(!JSON.stringify(lock).includes("2012"));
  const retry = await w.call("POST", "/v1/auth/register", body(await signed(w, device, "register"), 1990));
  assert.equal(retry.status, 403);
  assert.equal(retry.data.error.code, "age_locked");
});

test("handles are unique ignoring case and look-alikes; availability check", async () => {
  const w = await makeWorld();
  await register(w, "SilentNavigator");
  assert.equal((await w.call("GET", "/v1/handles/available?handle=silentnavigator")).data.available, false);
  assert.equal((await w.call("GET", "/v1/handles/available?handle=S1lent_Navigator")).data.available, false);
  assert.equal((await w.call("GET", "/v1/handles/available?handle=Admin")).data.reason, "reserved");
  assert.equal((await w.call("GET", "/v1/handles/available?handle=Lunar")).data.available, true);
  await assert.rejects(register(w, "SILENTNAVIGATOR"));
});

test("login with the same device; logout and revoke-all end sessions", async () => {
  const w = await makeWorld();
  const m = await register(w, "Nova");
  const proof = await signed(w, m.device, "login");
  const login = await w.call("POST", "/v1/auth/login", { ...proof, deviceKey: m.device.spki });
  assert.equal(login.status, 200);
  assert.equal((await w.call("POST", "/v1/auth/logout", {}, login.data.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/me", undefined, login.data.token)).status, 401);
  assert.equal((await w.call("POST", "/v1/auth/revoke-all", {}, m.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/me", undefined, m.token)).status, 401);
});

test("sessions expire", async () => {
  const w = await makeWorld();
  const m = await register(w, "Nova");
  w.clock.advance(13 * 3_600_000);
  assert.equal((await w.call("GET", "/v1/me", undefined, m.token)).status, 401);
});

test("recovery moves the account to a new phone, signs out the old one and issues a new phrase", async () => {
  const w = await makeWorld();
  const m = await register(w, "Lunar");
  const phone = await newDevice();
  const proof = await signed(w, phone, "recover");
  const bad = await w.call("POST", "/v1/auth/recover", { ...proof, deviceKey: phone.spki, phrase: "abandon ".repeat(11) + "about", turnstile: "x" });
  assert.equal(bad.status, 404);
  const proof2 = await signed(w, phone, "recover");
  const res = await w.call("POST", "/v1/auth/recover", { ...proof2, deviceKey: phone.spki, phrase: m.recoveryPhrase, turnstile: "x" });
  assert.equal(res.status, 200);
  assert.equal(res.data.me.id, m.publicId);
  assert.notEqual(res.data.recoveryPhrase, m.recoveryPhrase);
  assert.equal((await w.call("GET", "/v1/me", undefined, m.token)).status, 401); // old session gone
  const old = await signed(w, m.device, "login");
  assert.equal((await w.call("POST", "/v1/auth/login", { ...old, deviceKey: m.device.spki })).status, 404); // old key no longer linked
  const proof3 = await signed(w, phone, "recover");
  assert.equal((await w.call("POST", "/v1/auth/recover", { ...proof3, deviceKey: phone.spki, phrase: m.recoveryPhrase, turnstile: "x" })).status, 404); // old phrase retired
});

test("rename: once per 30 days; the old name is held back and never shown as a past name", async () => {
  const w = await makeWorld();
  const m = await register(w, "Kairo");
  const r1 = await w.call("PATCH", "/v1/me", { handle: "KairoTheBold" }, m.token);
  assert.equal(r1.status, 200);
  assert.equal(r1.data.handle, "KairoTheBold");
  assert.equal((await w.call("PATCH", "/v1/me", { handle: "KairoAgain" }, m.token)).status, 429);
  await assert.rejects(register(w, "kairo")); // old name reserved for 90 days
  w.clock.advance(31 * DAY);
  const login = await w.call("POST", "/v1/auth/login", { ...(await signed(w, m.device, "login")), deviceKey: m.device.spki });
  assert.equal((await w.call("PATCH", "/v1/me", { handle: "Kairo" }, login.data.token)).status, 200); // the owner may take it back
});

test("account deletion wipes the account and its posts' text", async () => {
  const w = await makeWorld();
  const m = await register(w, "Gone");
  const reader = await register(w, "Reader");
  await w.call("POST", "/v1/rooms/lounge/posts", { body: "hello everyone" }, m.token);
  assert.equal((await w.call("DELETE", "/v1/me", undefined, m.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/me", undefined, m.token)).status, 401);
  const feed = await w.call("GET", "/v1/rooms/lounge/posts", undefined, reader.token);
  assert.equal(feed.data.posts[0].body, null);
  assert.equal(feed.data.posts[0].removed, "deleted account");
  assert.equal(feed.data.authors[0].handle, "deleted");
  const row = w.directory.sql.exec<any>(`select * from accounts where public_id = ?`, m.publicId)[0];
  assert.equal(row.device_key, null);
  assert.equal(row.recovery_hash, null);
  assert.equal(await register(w, "Gone").then(() => true), true); // name free again
});

test("updated Terms: reading still works, posting waits for acceptance", async () => {
  const w = await makeWorld();
  const m = await register(w, "Nova");
  (w.directory.config.versions as any).terms = "2027-01";
  try {
    assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, m.token)).status, 200);
    assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi" }, m.token)).status, 403);
    assert.equal((await w.call("POST", "/v1/me/terms", { accepted: { ...ACCEPTED, terms: "2027-01" } }, m.token)).status, 200);
    assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi" }, m.token)).status, 201);
  } finally {
    (w.directory.config.versions as any).terms = ACCEPTED.terms;
  }
});

test("other members only ever get id, handle and avatar", async () => {
  const w = await makeWorld();
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi from alpha" }, a.token);
  const feed = await w.call("GET", "/v1/rooms/lounge/posts", undefined, b.token);
  assert.deepEqual(Object.keys(feed.data.authors[0]).sort(), ["avatar", "handle", "id"]);
  assertNoPrivateFields(feed.data, "feed");
  const rooms = await w.call("GET", "/v1/rooms", undefined, b.token);
  assertNoPrivateFields(rooms.data, "rooms");
});

import assert from "node:assert/strict";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { AuditLog, MemoryCheckpointStore, auditKeysFromEnv, sanitizeReason } from "../src/audit.ts";
import { hmacHex } from "../src/lib/crypto.ts";
import { makeOwner, makeWorld, memorySql, register, TEST_AUDIT_KEY, TestClock } from "./harness.ts";

const K1 = "first-signing-key-first-signing-key-first-signing";
const K2 = "second-signing-key-second-signing-key-second-key";

async function chain(entries = 5) {
  const sql = memorySql();
  const clock = new TestClock();
  const checkpoints = new MemoryCheckpointStore();
  const log = new AuditLog(sql, clock, { keys: { k1: K1 }, currentId: "k1" }, checkpoints);
  for (let i = 1; i <= entries; i++) {
    clock.advance(1000);
    await log.append({ actor: "owner-public-id", action: "action:warn", target: `member-${i}`, reason: `Rule ${i}`, detail: { rule: "spam" } });
  }
  return { sql, clock, checkpoints, log };
}

test("an untouched chain verifies, in pages", async () => {
  const { log } = await chain(12);
  assert.deepEqual(await log.verifyAll(5), { ok: true, through: 12, done: true });
  const first = await log.verify(1, 5);
  assert.equal(first.done, false);
  assert.equal(first.through, 5);
});

test("tampering: an edited reason, actor, time or detail is detected", async () => {
  for (const edit of [
    `update audit set reason = 'Rule 1 (changed)' where seq = 3`,
    `update audit set actor = 'someone-else' where seq = 3`,
    `update audit set at = at + 1 where seq = 3`,
    `update audit set detail = '{"rule":"other"}' where seq = 3`,
    `update audit set target = 'member-x' where seq = 3`,
  ]) {
    const { sql, log } = await chain();
    sql.exec(edit);
    const result = await log.verifyAll();
    assert.equal(result.ok, false, edit);
    assert.match(result.problem!, /record 3 was edited/);
  }
});

test("tampering: recomputing a hash without the key doesn't help", async () => {
  const { sql, log } = await chain();
  // An attacker with database access can rewrite a row and fill in a plausible-looking hash, but
  // without the secret key the MAC can't be reproduced.
  sql.exec(`update audit set reason = 'innocent', hash = ? where seq = 2`, await hmacHex("guessed-key", "anything"));
  assert.equal((await log.verifyAll()).ok, false);
});

test("tampering: a deleted record in the middle is detected", async () => {
  const { sql, log } = await chain();
  sql.exec(`delete from audit where seq = 3`);
  const result = await log.verifyAll();
  assert.equal(result.ok, false);
  assert.match(result.problem!, /record 3 is missing/);
});

test("tampering: reordered records are detected", async () => {
  const { sql, log } = await chain();
  // Swap the contents of records 2 and 3 (keeping their positions).
  const [a, b] = [2, 3].map((n) => sql.exec<any>(`select * from audit where seq = ?`, n)[0]);
  for (const [seq, row] of [[2, b], [3, a]] as const) {
    sql.exec(`update audit set at = ?, actor = ?, action = ?, target = ?, reason = ?, detail = ?, prev_hash = ?, hash = ? where seq = ?`,
      row.at, row.actor, row.action, row.target, row.reason, row.detail, row.prev_hash, row.hash, seq);
  }
  assert.equal((await log.verifyAll()).ok, false);
});

test("tampering: an inserted forged record is detected", async () => {
  const { sql, log } = await chain();
  for (const seq of [5, 4]) sql.exec(`update audit set seq = seq + 1 where seq = ?`, seq);
  const prev = sql.exec<any>(`select hash from audit where seq = 3`)[0].hash;
  sql.exec(`insert into audit(seq, at, actor, action, target, reason, detail, key_id, prev_hash, hash) values (4, 1, 'x', 'action:ban', 'm', 'forged', null, 'k1', ?, 'deadbeef')`, prev);
  assert.equal((await log.verifyAll()).ok, false);
});

test("truncation: removing the newest records is caught by the independent checkpoint", async () => {
  const { sql, log } = await chain();
  sql.exec(`delete from audit where seq >= 4`);
  const result = await log.verifyAll();
  assert.equal(result.ok, false);
  assert.match(result.problem!, /records after 3 were removed/);
});

test("truncation: wiping the whole table is caught", async () => {
  const { sql, log } = await chain();
  sql.exec(`delete from audit`);
  assert.equal((await log.verifyAll()).ok, false);
});

test("checkpoints: a forged or rolled-back checkpoint is rejected", async () => {
  const { checkpoints, log } = await chain();
  const real = await checkpoints.latest();
  checkpoints.last = { ...real!, seq: 3, mac: "0".repeat(64) };
  assert.match((await log.verifyAll()).problem!, /checkpoint signature is invalid/);
  // An older checkpoint can't replace a newer one.
  checkpoints.last = real;
  await checkpoints.record({ ...real!, seq: 2 });
  assert.equal(checkpoints.last!.seq, 5);
});

test("key rotation: new records use the new key, old records still verify, a missing key is reported", async () => {
  const sql = memorySql();
  const clock = new TestClock();
  const checkpoints = new MemoryCheckpointStore();
  const before = new AuditLog(sql, clock, { keys: { k1: K1 }, currentId: "k1" }, checkpoints);
  await before.append({ actor: "o", action: "a", target: "t", reason: "before rotation" });
  const after = new AuditLog(sql, clock, { keys: { k1: K1, k2: K2 }, currentId: "k2" }, checkpoints);
  await after.append({ actor: "o", action: "a", target: "t", reason: "after rotation" });
  assert.deepEqual(sql.exec<any>(`select key_id from audit order by seq`).map((r) => r.key_id), ["k1", "k2"]);
  assert.equal((await after.verifyAll()).ok, true);
  const forgot = new AuditLog(sql, clock, { keys: { k2: K2 }, currentId: "k2" }, checkpoints);
  assert.match((await forgot.verifyAll()).problem!, /unknown key/);
});

test("keys come only from secrets: short keys are refused, single-key shorthand works", () => {
  assert.throws(() => auditKeysFromEnv({ AUDIT_KEYS: JSON.stringify({ k1: "short" }) }));
  assert.deepEqual(auditKeysFromEnv({ AUDIT_KEY: K1 }), { keys: { k1: K1 }, currentId: "k1" });
  assert.equal(auditKeysFromEnv({ AUDIT_KEYS: JSON.stringify({ k1: K1, k2: K2 }), AUDIT_KEY_ID: "k2" }).currentId, "k2");
});

test("records hold no signing keys or contact details; reasons are capped and redacted", async () => {
  assert.equal(sanitizeReason("call me on +1 555 123 4567"), "[reason redacted: contained contact details]");
  assert.equal(sanitizeReason("   "), "(no reason given)");
  assert.equal(sanitizeReason("x".repeat(1000)).length, 300);
  const { sql } = await chain();
  const dump = JSON.stringify(sql.exec(`select * from audit`));
  assert.ok(!dump.includes(K1));
});

test("every moderation action is recorded with reason, moderator id and time", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  const member = await register(w, "Member");
  await makeOwner(w, owner);
  await w.call("POST", `/v1/mod/members/${member.publicId}/action`, { action: "mute", reason: "Repeated spoilers" }, owner.token);
  await w.call("PUT", `/v1/mod/members/${member.publicId}/role`, { role: "moderator" }, owner.token);
  await w.call("PUT", "/v1/mod/rooms/lounge", { locked: true }, owner.token);
  await w.call("PUT", "/v1/mod/filters/general", { block: ["zzz"] }, owner.token);
  const entries = (await w.call("GET", "/v1/mod/audit", undefined, owner.token)).data.entries;
  for (const e of entries) {
    assert.ok(e.actor && e.reason && typeof e.at === "number", JSON.stringify(e));
  }
  assert.ok(entries.some((e: any) => e.action === "action:mute" && e.reason === "Repeated spoilers" && e.actor === owner.publicId));
  // Filter words themselves are not copied into the permanent record.
  assert.ok(!JSON.stringify(entries).includes("zzz"));
  // Members can't read or verify the audit trail.
  assert.equal((await w.call("GET", "/v1/mod/audit/verify", undefined, member.token)).status, 404);
});

test("the signing key never appears in the repository's server source", () => {
  const files: string[] = [];
  const walk = (dir: string) => {
    for (const name of readdirSync(dir)) {
      const path = join(dir, name);
      if (name === "node_modules" || name === "test") continue;
      if (statSync(path).isDirectory()) walk(path);
      else files.push(path);
    }
  };
  walk(new URL("..", import.meta.url).pathname);
  for (const file of files) assert.ok(!readFileSync(file, "utf8").includes(TEST_AUDIT_KEY), file);
});

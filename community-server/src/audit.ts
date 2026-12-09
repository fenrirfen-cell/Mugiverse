// Moderation audit trail: an append-only chain signed with HMAC-SHA-256.
//
//  - Keys live only in server secrets (AUDIT_KEYS / AUDIT_KEY_ID), never in the app, the
//    repository, the database or logs. Each record stores only the id of the key that signed it,
//    so keys can be rotated: old records keep verifying with their retired key.
//  - Each record's MAC covers its sequence number, time, actor, action, target, reason, detail
//    and the previous record's MAC. Edits, deletions, insertions and reordering break the chain.
//  - After every append, a signed checkpoint (sequence + MAC) is written to a separate store
//    (its own Durable Object), so cutting records off the end is detected too.
//  - Records hold public ids, report/room ids and moderator-written reasons only. Contact details
//    are redacted from reasons; no IPs, keys, emails, birth dates or private account data.
//  - Verification runs in pages so it stays within the free plan's per-request CPU limit.
//  - Retention: records older than the retention period are removed from the start of the chain
//    only. The last removed record's sequence number and MAC are kept as a signed "anchor", so
//    the remaining chain still verifies, and removing anything else (or forging the anchor) is
//    still detected.

import { type Clock, type Sql } from "./lib/core.ts";
import { hmacHex, safeEqual } from "./lib/crypto.ts";
import { findContactInfo } from "./lib/text.ts";

export interface AuditKeys {
  /** Key id → secret. Retired keys stay here (verification only) until no record uses them. */
  keys: Record<string, string>;
  /** The id used to sign new records. */
  currentId: string;
}

export interface Checkpoint {
  seq: number;
  hash: string;
  at: number;
  keyId: string;
  mac: string;
}

/** Stored separately from the audit table (a different Durable Object in production). */
export interface CheckpointStore {
  record(checkpoint: Checkpoint): Promise<void>;
  latest(): Promise<Checkpoint | null>;
}

export interface AuditEntryInput {
  actor: string;
  action: string;
  target: string | null;
  reason: string;
  detail?: Record<string, string | number | boolean | null>;
}

export interface VerifyResult {
  ok: boolean;
  /** Last sequence number checked. */
  through: number;
  /** True when the whole chain (and the checkpoint) has been checked. */
  done: boolean;
  problem?: string;
}

type Row = Record<string, unknown>;

export const AUDIT_SCHEMA = `create table if not exists audit(
  seq integer primary key,
  at integer not null,
  actor text not null,
  action text not null,
  target text,
  reason text not null,
  detail text,
  key_id text not null,
  prev_hash text not null,
  hash text not null
)`;

export const AUDIT_ANCHOR_SCHEMA = `create table if not exists audit_anchor(
  id integer primary key check (id = 1),
  seq integer not null,
  hash text not null,
  key_id text not null,
  mac text not null
)`;

const MAX_REASON = 300;

function anchorText(seq: number, hash: string): string {
  return JSON.stringify(["mugiverse-audit-anchor-v1", seq, hash]);
}

function canonical(seq: number, at: number, actor: string, action: string, target: string | null, reason: string, detail: string | null, prev: string): string {
  // JSON array encoding: unambiguous even if a field contains separators.
  return JSON.stringify(["mugiverse-audit-v1", seq, at, actor, action, target, reason, detail, prev]);
}

function checkpointText(c: { seq: number; hash: string; at: number }): string {
  return JSON.stringify(["mugiverse-audit-checkpoint-v1", c.seq, c.hash, c.at]);
}

/** Keeps personal contact details out of the permanent record. */
export function sanitizeReason(reason: string): string {
  const text = reason.replace(/\s+/g, " ").trim().slice(0, MAX_REASON);
  if (!text) return "(no reason given)";
  return findContactInfo(text) ? "[reason redacted: contained contact details]" : text;
}

export class AuditLog {
  private readonly sql: Sql;
  private readonly clock: Clock;
  private readonly keys: AuditKeys;
  private readonly checkpoints: CheckpointStore;
  private queue: Promise<unknown> = Promise.resolve();

  constructor(sql: Sql, clock: Clock, keys: AuditKeys, checkpoints: CheckpointStore) {
    if (!keys.keys[keys.currentId]) throw new Error("audit signing key missing");
    this.sql = sql;
    this.clock = clock;
    this.keys = keys;
    this.checkpoints = checkpoints;
    this.sql.exec(AUDIT_SCHEMA);
    this.sql.exec(AUDIT_ANCHOR_SCHEMA);
  }

  /** The signed start of the remaining chain after retention, or null when nothing was pruned. */
  private async anchor(): Promise<{ seq: number; hash: string } | "invalid" | null> {
    const row = this.sql.exec<Row>(`select seq, hash, key_id, mac from audit_anchor where id = 1`)[0];
    if (!row) return null;
    const key = this.keys.keys[String(row.key_id)];
    if (!key || !safeEqual(String(row.mac), await hmacHex(key, anchorText(Number(row.seq), String(row.hash))))) return "invalid";
    return { seq: Number(row.seq), hash: String(row.hash) };
  }

  /**
   * Removes up to `max` of the oldest records created before `before` (retention). The chain is
   * verified up to the cut first, so pruning can never hide earlier tampering silently: if the
   * old part doesn't verify, nothing is removed and the problem is reported.
   */
  prune(before: number, max: number): Promise<{ removed: number; problem?: string }> {
    const run = async (): Promise<{ removed: number; problem?: string }> => {
      const rows = this.sql.exec<Row>(`select seq, at, hash from audit where at < ? order by seq asc limit ?`, before, Math.max(1, max));
      if (!rows.length) return { removed: 0 };
      const newest = this.sql.exec<Row>(`select max(seq) as s from audit`)[0];
      // Always keep the newest record so the checkpoint still has something to match.
      const last = rows.filter((r) => Number(r.seq) < Number(newest.s)).pop();
      if (!last) return { removed: 0 };
      const cut = Number(last.seq);
      const anchor = await this.anchor();
      const from = anchor && anchor !== "invalid" ? anchor.seq + 1 : 1;
      const check = await this.verify(from, cut - from + 1);
      if (!check.ok) return { removed: 0, problem: check.problem };
      const hash = String(last.hash);
      const keyId = this.keys.currentId;
      const mac = await hmacHex(this.keys.keys[keyId], anchorText(cut, hash));
      this.sql.exec(
        `insert into audit_anchor(id, seq, hash, key_id, mac) values (1, ?, ?, ?, ?) on conflict(id) do update set seq = excluded.seq, hash = excluded.hash, key_id = excluded.key_id, mac = excluded.mac`,
        cut, hash, keyId, mac,
      );
      this.sql.exec(`delete from audit where seq <= ?`, cut);
      return { removed: rows.filter((r) => Number(r.seq) <= cut).length };
    };
    const next = this.queue.then(run, run);
    this.queue = next.catch(() => undefined);
    return next;
  }

  /** First sequence number still stored (1 when nothing was pruned). */
  async firstSeq(): Promise<number> {
    const anchor = await this.anchor();
    return anchor && anchor !== "invalid" ? anchor.seq + 1 : 1;
  }

  /** Appends one record. Serialized so concurrent actions can't fork the chain. */
  append(entry: AuditEntryInput): Promise<number> {
    const run = async (): Promise<number> => {
      const last = this.sql.exec<Row>(`select seq, hash from audit order by seq desc limit 1`)[0];
      const seq = last ? Number(last.seq) + 1 : 1;
      const prev = last ? String(last.hash) : "genesis";
      const at = this.clock.now();
      const reason = sanitizeReason(entry.reason);
      const detail = entry.detail ? JSON.stringify(entry.detail) : null;
      const keyId = this.keys.currentId;
      const hash = await hmacHex(this.keys.keys[keyId], canonical(seq, at, entry.actor, entry.action, entry.target, reason, detail, prev));
      this.sql.exec(
        `insert into audit(seq, at, actor, action, target, reason, detail, key_id, prev_hash, hash) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        seq, at, entry.actor, entry.action, entry.target, reason, detail, keyId, prev, hash,
      );
      const mac = await hmacHex(this.keys.keys[keyId], checkpointText({ seq, hash, at }));
      await this.checkpoints.record({ seq, hash, at, keyId, mac });
      return seq;
    };
    const next = this.queue.then(run, run);
    this.queue = next.catch(() => undefined);
    return next;
  }

  list(target?: string, limit = 200): Record<string, unknown>[] {
    const rows = target
      ? this.sql.exec<Row>(`select * from audit where target = ? order by seq desc limit ?`, target, limit)
      : this.sql.exec<Row>(`select * from audit order by seq desc limit ?`, limit);
    return rows.map((r) => ({ seq: r.seq, at: r.at, actor: r.actor, action: r.action, target: r.target, reason: r.reason, detail: r.detail }));
  }

  /**
   * Checks up to `limit` records starting at `fromSeq` (1 = beginning). Call again with
   * `through + 1` until `done`. The final page also checks the independent checkpoint.
   */
  async verify(fromSeq = 1, limit = 500): Promise<VerifyResult> {
    const anchor = await this.anchor();
    if (anchor === "invalid") return { ok: false, through: 0, done: true, problem: "retention anchor was altered" };
    const floor = anchor ? anchor.seq + 1 : 1;
    const start = Math.max(floor, Math.floor(fromSeq));
    let prev = "genesis";
    if (anchor && start === floor) {
      prev = anchor.hash;
    } else if (start > 1) {
      const before = this.sql.exec<Row>(`select seq, hash from audit where seq = ?`, start - 1)[0];
      if (!before) return { ok: false, through: start - 1, done: true, problem: `record ${start - 1} is missing` };
      prev = String(before.hash);
    }
    const rows = this.sql.exec<Row>(`select * from audit where seq >= ? order by seq asc limit ?`, start, Math.max(1, Math.min(limit, 2000)));
    let expectedSeq = start;
    for (const r of rows) {
      const seq = Number(r.seq);
      if (seq !== expectedSeq) return { ok: false, through: expectedSeq - 1, done: true, problem: `record ${expectedSeq} is missing` };
      if (String(r.prev_hash) !== prev) return { ok: false, through: seq, done: true, problem: `record ${seq} is out of order or was replaced` };
      const key = this.keys.keys[String(r.key_id)];
      if (!key) return { ok: false, through: seq, done: true, problem: `record ${seq} uses an unknown key` };
      const expect = await hmacHex(key, canonical(seq, Number(r.at), String(r.actor), String(r.action), (r.target as string | null) ?? null, String(r.reason), (r.detail as string | null) ?? null, prev));
      if (!safeEqual(String(r.hash), expect)) return { ok: false, through: seq, done: true, problem: `record ${seq} was edited` };
      prev = expect;
      expectedSeq = seq + 1;
    }
    const lastChecked = expectedSeq - 1;
    const more = this.sql.exec<Row>(`select 1 from audit where seq > ? limit 1`, lastChecked)[0];
    if (more) return { ok: true, through: lastChecked, done: false };

    // End of the chain: compare with the independently stored checkpoint (catches truncation).
    const checkpoint = await this.checkpoints.latest();
    if (!checkpoint) {
      return lastChecked < floor ? { ok: true, through: lastChecked, done: true } : { ok: false, through: lastChecked, done: true, problem: "checkpoint is missing" };
    }
    const cpKey = this.keys.keys[checkpoint.keyId];
    if (!cpKey || !safeEqual(checkpoint.mac, await hmacHex(cpKey, checkpointText(checkpoint)))) {
      return { ok: false, through: lastChecked, done: true, problem: "checkpoint signature is invalid" };
    }
    if (checkpoint.seq > lastChecked) return { ok: false, through: lastChecked, done: true, problem: `records after ${lastChecked} were removed` };
    const at = this.sql.exec<Row>(`select hash from audit where seq = ?`, checkpoint.seq)[0];
    if (!at || !safeEqual(String(at.hash), checkpoint.hash)) return { ok: false, through: lastChecked, done: true, problem: "chain doesn't match the checkpoint" };
    if (checkpoint.seq < lastChecked) return { ok: false, through: lastChecked, done: true, problem: "records were added without a checkpoint" };
    return { ok: true, through: lastChecked, done: true };
  }

  /** Verifies the whole chain page by page (tests and owner tools). */
  async verifyAll(pageSize = 500): Promise<VerifyResult> {
    let from = await this.firstSeq();
    for (;;) {
      const result = await this.verify(from, pageSize);
      if (!result.ok || result.done) return result;
      from = result.through + 1;
    }
  }
}

/** In-memory checkpoint store for local tests. */
export class MemoryCheckpointStore implements CheckpointStore {
  last: Checkpoint | null = null;
  async record(checkpoint: Checkpoint): Promise<void> {
    if (!this.last || checkpoint.seq > this.last.seq) this.last = { ...checkpoint };
  }
  async latest(): Promise<Checkpoint | null> {
    return this.last ? { ...this.last } : null;
  }
}

/** Reads AUDIT_KEYS (JSON {id: secret}) and AUDIT_KEY_ID; a single AUDIT_KEY is accepted as id "k1". */
export function auditKeysFromEnv(env: { AUDIT_KEYS?: string; AUDIT_KEY_ID?: string; AUDIT_KEY?: string }): AuditKeys {
  let keys: Record<string, string> = {};
  if (env.AUDIT_KEYS) {
    const parsed = JSON.parse(env.AUDIT_KEYS) as Record<string, unknown>;
    for (const [id, secret] of Object.entries(parsed)) if (typeof secret === "string" && secret.length >= 32) keys[id] = secret;
  }
  if (env.AUDIT_KEY && env.AUDIT_KEY.length >= 32 && !keys.k1) keys = { ...keys, k1: env.AUDIT_KEY };
  const currentId = env.AUDIT_KEY_ID ?? (keys.k1 ? "k1" : Object.keys(keys)[0]);
  if (!currentId || !keys[currentId]) throw new Error("audit signing key missing");
  return { keys, currentId };
}

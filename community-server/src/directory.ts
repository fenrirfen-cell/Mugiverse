// The Directory: one private object holding accounts, sessions, handles, the room index,
// blocks, reports and all moderation records. Room messages live in Room objects.
//
// Privacy rules enforced here:
//  - Other members only ever see PublicProfile { id, handle, avatar } (see publicProfiles()).
//  - No IP addresses, birth dates, emails, device identifiers or local profile data are stored.
//    The device key is a per-install public key used only to sign in.
//  - Internal account ids never leave this object; only random public ids do.

import { ApiError, type Clock, type CommunityConfig, DAY, DEFAULT_CONFIG, type Feature, FEATURES, HOUR, isAdult, isPrivateChat, type Sql } from "./lib/core.ts";

function parseJson<T>(raw: string | null, fallback: T): T {
  try {
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}
import {
  b64Decode, b64urlEncode, challengeMessage, hmacHex, randomBytes, randomId, randomToken, safeEqual, sha256Hex, verifyDeviceSignature,
} from "./lib/crypto.ts";
import { verifyAssertion, verifyRegistration, WebAuthnError } from "./lib/webauthn.ts";
import { HateFilter, type HateTerm, type HateTier } from "./lib/hate.ts";
import { handleKey, handleProblem } from "./lib/handles.ts";
import { MEDIA_TYPES, validMediaKey } from "./lib/media.ts";
import { newRecoveryPhrase, phraseToEntropy, recoveryHash } from "./lib/recovery.ts";
import { checkText, cleanText, type FilterTerms, TextRuleError } from "./lib/text.ts";
import { DIRECTORY_SCHEMA } from "./schema.ts";
import { newPushKeys, type PushJob, type PushKeys, validTarget } from "./push.ts";
import { SOCIAL, SOCIAL_SCHEMA, type SocialMethods } from "./social.ts";
import { AuditLog, type AuditKeys, type CheckpointStore } from "./audit.ts";

export type Role = "member" | "moderator" | "owner";
export type Status = "active" | "muted" | "suspended" | "protective" | "banned" | "deleted";
export type Area = "general" | "mature";

export interface PublicProfile {
  id: string;
  handle: string;
  avatar: string;
}

export interface Session {
  accountId: string;
  publicId: string;
  role: Role;
  status: Status;
  statusUntil: number | null;
  elevated: boolean;
  /** Passkey confirmation in the last few minutes: required for the most sensitive actions. */
  fresh: boolean;
  needsTerms: boolean;
  matureEligible: boolean;
  createdAt: number;
  /** Set when this session belongs to a linked device (a TV), not the account's own phone. */
  device?: string;
}

export interface DirectorySecrets {
  /** Server-side pepper for recovery hashes (Cloudflare secret, never in the repository). */
  recoveryPepper: string;
  /** SHA-256 hex of the one-time owner claim code (Cloudflare secret). Unset = no claim possible. */
  ownerClaimHash?: string;
  /** Audit chain signing keys (Cloudflare secrets; see audit.ts). */
  auditKeys: AuditKeys;
}

/** Callbacks into the hosting Durable Object (optional in tests). */
export interface DirectoryHooks {
  /** Staff accounts with new inbox items (live ping, no content). */
  inboxChanged?(accountIds: string[]): void;
  /** Size of this object's database in bytes. */
  databaseSize?(): number;
  /** Notifications to send to phones (nothing waits for them). */
  push?(jobs: PushJob[]): void;
}

export type LoadLevel = "normal" | "conserve" | "rest";

export const NOTIFY_KINDS = ["urgent", "reports", "appeals", "security", "escalations"] as const;
export type NotifyKind = (typeof NOTIFY_KINDS)[number];

export interface RoomInfo {
  id: string;
  kind: string;
  area: Area;
  mediaKey: string | null;
  mediaType: string | null;
  title: string;
  locked: boolean;
  slowModeMs: number;
  /** Rounded so tiny rooms can't be identified: "<10", "10+", "100+", "1k+". */
  followers: string;
  recentlyActive: boolean;
  system: boolean;
}

type Row = Record<string, unknown>;

const SYSTEM_ROOMS: Array<{ id: string; kind: string; area: Area; title: string }> = [
  { id: "lounge", kind: "lounge", area: "general", title: "General Lounge" },
  { id: "cinema", kind: "cinema", area: "general", title: "Cinema" },
  { id: "library", kind: "library", area: "general", title: "Library" },
  { id: "recommendations", kind: "recommendations", area: "general", title: "Recommendations" },
  { id: "feedback", kind: "feedback", area: "general", title: "Feedback & Suggestions" },
  { id: "mature-lounge", kind: "lounge", area: "mature", title: "Mature Lounge" },
];

/** Phones and tablets of one person that are notified. */
const PUSH_DEVICES = 5;

function countRange(n: number): string {
  if (n < 10) return "<10";
  if (n < 100) return "10+";
  if (n < 1000) return "100+";
  return "1k+";
}

function str(row: Row, key: string): string {
  return row[key] as string;
}
function num(row: Row, key: string): number {
  return Number(row[key] ?? 0);
}

type WithoutThis<T> = { [K in keyof T]: T[K] extends (this: never, ...args: infer A) => infer R ? (...args: A) => R : T[K] };
// Friends and private conversations (src/social.ts) are Directory methods too.
// eslint-disable-next-line @typescript-eslint/no-empty-object-type, @typescript-eslint/no-unsafe-declaration-merging
export interface Directory extends WithoutThis<SocialMethods> {}

// eslint-disable-next-line @typescript-eslint/no-unsafe-declaration-merging
export class Directory {
  readonly sql: Sql;
  readonly clock: Clock;
  readonly secrets: DirectorySecrets;
  readonly config: CommunityConfig;

  readonly auditLog: AuditLog;
  readonly hooks: DirectoryHooks;
  /** Usage counted in memory and written in batches (fewer database writes on the free plan). */
  private pendingUsage: Record<string, number> = {};
  private pendingTotal = 0;
  private flushingUsage = false;

  constructor(sql: Sql, clock: Clock, secrets: DirectorySecrets, checkpoints: CheckpointStore, config: CommunityConfig = DEFAULT_CONFIG, hooks: DirectoryHooks = {}) {
    this.sql = sql;
    this.clock = clock;
    this.secrets = secrets;
    this.config = config;
    this.hooks = hooks;
    for (const statement of [...DIRECTORY_SCHEMA, ...SOCIAL_SCHEMA]) this.sql.exec(statement);
    this.auditLog = new AuditLog(sql, clock, secrets.auditKeys, checkpoints);
    const now = this.clock.now();
    for (const r of SYSTEM_ROOMS) {
      this.sql.exec(
        `insert or ignore into rooms(id, kind, area, title, created_at, last_activity, system) values (?, ?, ?, ?, ?, ?, 1)`,
        r.id, r.kind, r.area, r.title, now, 0,
      );
    }
  }

  // ------------------------------------------------------------------ settings

  setting(key: string): string | null {
    const row = this.sql.exec<Row>(`select value from settings where key = ?`, key)[0];
    return row ? str(row, "value") : null;
  }

  private putSetting(key: string, value: string): void {
    this.sql.exec(`insert into settings(key, value) values (?, ?) on conflict(key) do update set value = excluded.value`, key, value);
  }

  emergency(): boolean {
    return this.setting("emergency") === "1";
  }

  privateOnly(): boolean {
    return this.config.privateOnly;
  }

  /** Owner feature switches (all on unless the owner pauses one). */
  features(): Record<Feature, boolean> {
    const saved = parseJson<Partial<Record<Feature, boolean>>>(this.setting("features"), {});
    const out = {} as Record<Feature, boolean>;
    for (const f of FEATURES) out[f] = saved[f] !== false;
    return out;
  }

  /** Throws when the owner has paused this feature (or all social features). */
  requireFeature(feature: Feature): void {
    const f = this.features();
    if (!f.all || !f[feature]) throw new ApiError(503, "feature_paused", "This feature is paused right now. Try again later.", { feature });
  }

  async setFeatures(session: Session, input: Record<string, unknown>): Promise<Record<Feature, boolean>> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    const next = this.features();
    const changed: string[] = [];
    for (const f of FEATURES) {
      if (typeof input[f] === "boolean" && input[f] !== next[f]) {
        next[f] = input[f] as boolean;
        changed.push(`${f}:${next[f] ? "on" : "off"}`);
      }
    }
    this.putSetting("features", JSON.stringify(next));
    if (changed.length) await this.audit(this.actorOf(session), "features:update", null, changed.join(", "));
    return next;
  }

  /** How many invitations each member may create per 30 days (0 = owner-only invitations). */
  memberInvites(): number {
    return Math.max(0, Math.min(Number(this.setting("member_invites") ?? "0") || 0, 10));
  }

  async setMemberInvites(session: Session, count: unknown): Promise<number> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    const n = Math.max(0, Math.min(Math.floor(Number(count) || 0), 10));
    this.putSetting("member_invites", String(n));
    await this.audit(this.actorOf(session), "invites:member_limit", null, `Member invitations per 30 days: ${n}`);
    return n;
  }

  filters(area: Area): FilterTerms {
    const raw = this.setting(`filters:${area}`);
    if (!raw) return { block: [], review: [] };
    try {
      const parsed = JSON.parse(raw) as FilterTerms;
      return { block: parsed.block ?? [], review: parsed.review ?? [] };
    } catch {
      return { block: [], review: [] };
    }
  }

  // ------------------------------------------------------------------ rate limiting (by account, never by IP)

  /** Fixed-window counter. Returns false when over the limit. */
  rate(key: string, windowMs: number, max: number): boolean {
    const now = this.clock.now();
    const row = this.sql.exec<Row>(`select window_start, count from rate where key = ?`, key)[0];
    if (!row || now - num(row, "window_start") >= windowMs) {
      this.sql.exec(`insert into rate(key, window_start, count) values (?, ?, 1) on conflict(key) do update set window_start = excluded.window_start, count = 1`, key, now);
      return true;
    }
    if (num(row, "count") >= max) return false;
    this.sql.exec(`update rate set count = count + 1 where key = ?`, key);
    return true;
  }

  // ------------------------------------------------------------------ notifications for closed apps

  /** This server's own sending keys, made once. */
  async pushKeys(): Promise<PushKeys> {
    const saved = this.setting("push_keys");
    if (saved) return JSON.parse(saved) as PushKeys;
    const made = await newPushKeys();
    const raced = this.setting("push_keys"); // someone else asked while these were being made
    if (raced) return JSON.parse(raced) as PushKeys;
    this.putSetting("push_keys", JSON.stringify(made));
    return made;
  }

  async pushKey(): Promise<{ key: string }> {
    return { key: (await this.pushKeys()).publicKey };
  }

  /** This phone wants to hear about new things. One phone belongs to whoever signed in there last. */
  savePush(session: Session, input: Record<string, unknown>): { ok: true } {
    const target = validTarget(input);
    if (!target) throw new ApiError(400, "push", "This phone can't be notified.");
    if (!this.rate(`push:save:${session.accountId}`, DAY, 60)) throw new ApiError(429, "slow_down", "Please wait a moment.");
    this.sql.exec(
      `insert into push_targets(endpoint, account_id, p256dh, auth, device, updated_at) values (?, ?, ?, ?, ?, ?)
       on conflict(endpoint) do update set account_id = excluded.account_id, p256dh = excluded.p256dh, auth = excluded.auth, device = excluded.device, updated_at = excluded.updated_at`,
      target.endpoint, session.accountId, target.p256dh, target.auth, session.device ?? null, this.clock.now(),
    );
    // the newest few phones and tablets of one person
    // a silent hello: the phone then knows this way works, and can stop looking by itself so often
    this.hooks.push?.([{ ...target, ttl: 3600, quiet: true, payload: JSON.stringify({ k: "hello", to: session.publicId, at: this.clock.now() }) }]);
    this.sql.exec(`delete from push_targets where account_id = ? and endpoint not in (select endpoint from push_targets where account_id = ? order by updated_at desc limit ${PUSH_DEVICES})`, session.accountId, session.accountId);
    return { ok: true };
  }

  dropPush(session: Session, endpoint: unknown): { ok: true } {
    if (typeof endpoint === "string") this.sql.exec(`delete from push_targets where endpoint = ? and account_id = ?`, endpoint, session.accountId);
    return { ok: true };
  }

  /** Google says these phones no longer have the app. */
  forgetPush(endpoints: string[]): void {
    for (const e of endpoints) this.sql.exec(`delete from push_targets where endpoint = ?`, e);
  }

  /** Tells these people's phones. [what] is small: who, where to open it, and the text. */
  push(accountIds: string[], what: Record<string, unknown>, ttl = DAY / 1000): void {
    if (!this.hooks.push || !accountIds.length || !this.features().all) return;
    const jobs: PushJob[] = [];
    for (const id of accountIds) {
      const rows = this.sql.exec<Row>(
        `select t.endpoint, t.p256dh, t.auth, a.public_id from push_targets t join accounts a on a.id = t.account_id
         where t.account_id = ? and a.status not in ('deleted', 'suspended', 'protective', 'banned')`, id,
      );
      for (const r of rows) {
        jobs.push({
          endpoint: str(r, "endpoint"), p256dh: str(r, "p256dh"), auth: str(r, "auth"), ttl,
          payload: JSON.stringify({ ...what, to: str(r, "public_id"), at: this.clock.now() }),
        });
      }
    }
    if (jobs.length) this.hooks.push(jobs);
  }

  // ------------------------------------------------------------------ challenges

  issueChallenge(purpose: string): { id: string; nonce: string; message: string; expiresAt: number } {
    if (!["register", "login", "recover", "link"].includes(purpose)) {
      throw new ApiError(400, "bad_purpose", "Unknown request.");
    }
    const now = this.clock.now();
    this.sql.exec(`delete from challenges where expires_at < ?`, now);
    const id = randomId();
    const nonce = randomToken(24);
    const expiresAt = now + this.config.limits.challengeMs;
    this.sql.exec(`insert into challenges(id, nonce, purpose, expires_at) values (?, ?, ?, ?)`, id, nonce, purpose, expiresAt);
    return { id, nonce, message: challengeMessage(purpose, nonce), expiresAt };
  }

  /** One use only: the challenge is deleted whether or not the signature is good. */
  private takeChallenge(id: unknown, purpose: string): string {
    if (typeof id !== "string") throw new ApiError(400, "challenge", "Please try again.");
    const row = this.sql.exec<Row>(`select nonce, purpose, expires_at from challenges where id = ?`, id)[0];
    this.sql.exec(`delete from challenges where id = ?`, id);
    if (!row || str(row, "purpose") !== purpose || num(row, "expires_at") < this.clock.now()) {
      throw new ApiError(400, "challenge", "That request expired. Please try again.");
    }
    return challengeMessage(purpose, str(row, "nonce"));
  }

  /** Passkey challenges are bound to the signed-in account that asked for them. */
  private newPasskeyChallenge(purpose: string, accountId: string): { id: string; challenge: string } {
    const now = this.clock.now();
    this.sql.exec(`delete from challenges where expires_at < ?`, now);
    const id = randomId();
    const challenge = randomToken(32);
    this.sql.exec(`insert into challenges(id, nonce, purpose, account_id, expires_at) values (?, ?, ?, ?, ?)`, id, challenge, purpose, accountId, now + this.config.limits.challengeMs);
    return { id, challenge };
  }

  private takePasskeyChallenge(id: unknown, purpose: string, accountId: string): string {
    if (typeof id !== "string") throw new ApiError(400, "challenge", "Please try again.");
    const row = this.sql.exec<Row>(`select nonce, purpose, account_id, expires_at from challenges where id = ?`, id)[0];
    this.sql.exec(`delete from challenges where id = ?`, id);
    if (!row || str(row, "purpose") !== purpose || row.account_id !== accountId || num(row, "expires_at") < this.clock.now()) {
      throw new ApiError(400, "challenge", "That request expired. Please try again.");
    }
    return str(row, "nonce");
  }

  private async requireSignature(challengeId: unknown, purpose: string, spki: unknown, signature: unknown): Promise<void> {
    const message = this.takeChallenge(challengeId, purpose);
    if (typeof spki !== "string" || typeof signature !== "string" || !(await verifyDeviceSignature(spki, message, signature))) {
      throw new ApiError(401, "signature", "This device couldn't be confirmed.");
    }
  }

  // ------------------------------------------------------------------ handles

  handleAvailable(handle: string, forAccountId?: string): { available: boolean; reason?: string } {
    const problem = handleProblem(handle);
    if (problem) return { available: false, reason: problem };
    if (this.hate().nameProblem(handle) === "censor") {
      this.count("hate_name_rejections");
      return { available: false, reason: "not_allowed" };
    }
    const key = handleKey(handle);
    const taken = this.sql.exec<Row>(`select id from accounts where handle_key = ?`, key)[0];
    if (taken && str(taken, "id") !== forAccountId) return { available: false, reason: "taken" };
    const held = this.sql.exec<Row>(`select account_id from handle_reservations where handle_key = ? and until > ?`, key, this.clock.now())[0];
    if (held && str(held, "account_id") !== forAccountId) return { available: false, reason: "taken" };
    return { available: true };
  }

  private requireHandle(handle: unknown, forAccountId?: string): string {
    if (typeof handle !== "string") throw new ApiError(400, "handle", "Choose a username.");
    const result = this.handleAvailable(handle, forAccountId);
    if (!result.available) {
      const message = result.reason === "taken" ? "That username is taken."
        : result.reason === "format" ? "Use 3–20 letters, numbers or _, starting with a letter."
        : "That username isn't allowed.";
      throw new ApiError(409, `handle_${result.reason}`, message);
    }
    return handle;
  }

  // ------------------------------------------------------------------ accounts

  private termsOk(accepted: unknown): boolean {
    if (!accepted || typeof accepted !== "object") return false;
    const a = accepted as Record<string, unknown>;
    const v = this.config.versions;
    return a.terms === v.terms && a.guidelines === v.guidelines && a.privacy === v.privacy;
  }

  async register(input: Record<string, unknown>): Promise<{ token: string; expiresAt: number; me: Record<string, unknown>; recoveryPhrase: string }> {
    if (this.emergency()) throw new ApiError(503, "paused", "Community is paused right now.");
    if (this.setting("owner_claimed") === "1") this.requireFeature("registration");
    this.requireCapacity("rest");
    const deviceKey = input.deviceKey;
    await this.requireSignature(input.challengeId, "register", deviceKey, input.signature);
    const keyHash = await sha256Hex(deviceKey as string);
    const now = this.clock.now();

    const locked = this.sql.exec<Row>(`select until from age_locks where key_hash = ? and until > ?`, keyHash, now)[0];
    if (locked) throw new ApiError(403, "age_locked", "Community isn't available on this device. If this is a mistake, use the appeal contact.");
    // A device whose account was deleted while restricted can't start over until the restriction ends.
    const restricted = this.sql.exec<Row>(`select until from restricted_keys where key_hash = ? and until > ?`, keyHash, now)[0];
    if (restricted) throw new ApiError(403, "restricted", "Community isn't available on this device right now. You can appeal through the contact on the rules page.");
    if (!this.termsOk(input.accepted)) throw new ApiError(400, "terms", "Please accept the current Terms, Guidelines and Privacy Policy.");
    if (this.ageAssurance().general === "stronger") {
      throw new ApiError(403, "age_assurance", "New Community accounts need an age check that isn't available yet. Please try again later.");
    }
    // The age answer is only evaluated here; neither the year nor the month is stored.
    if (!isAdult(Number(input.birthYear), Number(input.birthMonth), now)) {
      this.sql.exec(`insert or replace into age_locks(key_hash, until) values (?, ?)`, keyHash, now + 365 * DAY);
      throw new ApiError(403, "age", "Community is for adults (18+).");
    }
    const handle = this.requireHandle(input.handle);
    const avatar = input.avatar;
    if (typeof avatar !== "string" || !this.config.avatars.includes(avatar)) throw new ApiError(400, "avatar", "Choose one of the avatars.");
    if (this.sql.exec<Row>(`select id from accounts where device_key_hash = ?`, keyHash)[0]) {
      throw new ApiError(409, "exists", "This device already has a Community account. Sign in instead.");
    }
    if (this.sql.exec<Row>(`select 1 from linked_devices where key_hash = ?`, keyHash)[0]) {
      throw new ApiError(409, "exists", "This device is linked to an account. Sign in instead.");
    }
    const inviteId = await this.useInvite(input.invite);

    const { phrase, entropy } = await newRecoveryPhrase();
    const id = randomId();
    const publicId = randomId();
    const v = this.config.versions;
    this.sql.exec(
      `insert into accounts(id, public_id, device_key, device_key_hash, recovery_hash, handle, handle_key, avatar, adult_declared,
        terms_version, guidelines_version, privacy_version, accepted_at, created_at, last_seen_at, invite_id) values (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?)`,
      id, publicId, deviceKey, keyHash, await recoveryHash(entropy, this.secrets.recoveryPepper), handle, handleKey(handle), avatar,
      v.terms, v.guidelines, v.privacy, now, now, now, inviteId,
    );
    const session = await this.newSession(id);
    return { ...session, me: this.me(id), recoveryPhrase: phrase };
  }

  async login(input: Record<string, unknown>): Promise<{ token: string; expiresAt: number; me: Record<string, unknown> }> {
    await this.requireSignature(input.challengeId, "login", input.deviceKey, input.signature);
    const keyHash = await sha256Hex(input.deviceKey as string);
    const row = this.sql.exec<Row>(`select id, status from accounts where device_key_hash = ?`, keyHash)[0];
    if (!row) {
      // A linked device (a TV) signs in to the account it was linked to.
      const linked = this.sql.exec<Row>(
        `select a.id, a.status from linked_devices l join accounts a on a.id = l.account_id where l.key_hash = ?`, keyHash,
      )[0];
      if (!linked || str(linked, "status") === "deleted") throw new ApiError(404, "no_account", "No Community account on this device.");
      const session = await this.newSession(str(linked, "id"));
      this.sql.exec(`insert or replace into device_sessions(token_hash, key_hash) values (?, ?)`, await sha256Hex(session.token), keyHash);
      this.sql.exec(`update linked_devices set last_seen_at = ? where key_hash = ?`, this.clock.now(), keyHash);
      return { ...session, me: this.me(str(linked, "id")) };
    }
    if (str(row, "status") === "deleted") throw new ApiError(404, "no_account", "No Community account on this device.");
    const session = await this.newSession(str(row, "id"));
    return { ...session, me: this.me(str(row, "id")) };
  }

  /** Moves the account to a new device key using the recovery phrase, then issues a fresh phrase. */
  async recover(input: Record<string, unknown>): Promise<{ token: string; expiresAt: number; me: Record<string, unknown>; recoveryPhrase: string }> {
    const deviceKey = input.deviceKey;
    await this.requireSignature(input.challengeId, "recover", deviceKey, input.signature);
    const entropy = typeof input.phrase === "string" ? await phraseToEntropy(input.phrase) : null;
    if (!entropy) throw new ApiError(400, "phrase", "That recovery phrase isn't valid.");
    const hash = await recoveryHash(entropy, this.secrets.recoveryPepper);
    const row = this.sql.exec<Row>(`select id, recovery_hash from accounts where recovery_hash = ? and status != 'deleted'`, hash)[0];
    if (!row || !safeEqual(str(row, "recovery_hash"), hash)) throw new ApiError(404, "no_account", "No account matches that recovery phrase.");
    const id = str(row, "id");
    const keyHash = await sha256Hex(deviceKey as string);
    const other = this.sql.exec<Row>(`select id from accounts where device_key_hash = ?`, keyHash)[0];
    if (other && str(other, "id") !== id) throw new ApiError(409, "exists", "This device is linked to another Community account.");
    const fresh = await newRecoveryPhrase();
    this.sql.exec(
      `update accounts set device_key = ?, device_key_hash = ?, recovery_hash = ? where id = ?`,
      deviceKey, keyHash, await recoveryHash(fresh.entropy, this.secrets.recoveryPepper), id,
    );
    this.sql.exec(`delete from sessions where account_id = ?`, id); // old devices are signed out
    this.unlinkAll(id); // and linked TVs have to be linked again from the new phone
    const linkedHere = this.sql.exec<Row>(`select account_id from linked_devices where key_hash = ?`, keyHash)[0];
    if (linkedHere) this.sql.exec(`delete from linked_devices where key_hash = ?`, keyHash);
    if (this.roleOf(id) !== "member") {
      this.notifyOwner("security", "A staff account was moved to a new phone with its recovery phrase. If this wasn't expected, review Staff security.");
      await this.audit("system", "staff:recovered", this.staffAliasOf(id), "Staff account recovered to a new device");
    }
    const session = await this.newSession(id);
    return { ...session, me: this.me(id), recoveryPhrase: fresh.phrase };
  }

  private async newSession(accountId: string): Promise<{ token: string; expiresAt: number }> {
    const now = this.clock.now();
    this.sql.exec(`delete from sessions where expires_at < ?`, now);
    const token = randomToken();
    const expiresAt = now + this.config.limits.sessionMs;
    this.sql.exec(`insert into sessions(token_hash, account_id, expires_at, created_at) values (?, ?, ?, ?)`, await sha256Hex(token), accountId, expiresAt, now);
    return { token, expiresAt };
  }

  async authenticate(token: string | null | undefined): Promise<Session> {
    if (!token) throw new ApiError(401, "signed_out", "Sign in to Community.");
    const now = this.clock.now();
    const row = this.sql.exec<Row>(
      `select s.expires_at, s.elevated_until, s.fresh_until, d.key_hash as linked_key, a.* from sessions s join accounts a on a.id = s.account_id
        left join device_sessions d on d.token_hash = s.token_hash where s.token_hash = ?`,
      await sha256Hex(token),
    )[0];
    if (!row || num(row, "expires_at") < now || str(row, "status") === "deleted") throw new ApiError(401, "signed_out", "Sign in to Community.");
    // Activity date for the inactive-account rule, written at most once a day.
    if (now - num(row, "last_seen_at") > DAY) this.sql.exec(`update accounts set last_seen_at = ? where id = ?`, now, str(row, "id"));
    let status = str(row, "status") as Status;
    let statusUntil = row.status_until == null ? null : num(row, "status_until");
    // Timed mutes and suspensions end by themselves. Protective suspensions and bans never do.
    if ((status === "muted" || status === "suspended") && statusUntil !== null && statusUntil <= now) {
      this.sql.exec(`update accounts set status = 'active', status_until = null, status_reason = null where id = ?`, str(row, "id"));
      status = "active";
      statusUntil = null;
    }
    const v = this.config.versions;
    return {
      accountId: str(row, "id"),
      publicId: str(row, "public_id"),
      role: str(row, "role") as Role,
      status,
      statusUntil,
      elevated: num(row, "elevated_until") > now,
      fresh: num(row, "fresh_until") > now,
      needsTerms: str(row, "terms_version") !== v.terms || str(row, "guidelines_version") !== v.guidelines || str(row, "privacy_version") !== v.privacy,
      matureEligible: this.matureCheck(row, now).eligible,
      createdAt: num(row, "created_at"),
      ...(row.linked_key == null ? {} : { device: deviceId(str(row, "linked_key")) }),
    };
  }

  async logout(token: string): Promise<void> {
    const hash = await sha256Hex(token);
    this.sql.exec(`delete from sessions where token_hash = ?`, hash);
    this.sql.exec(`delete from device_sessions where token_hash = ?`, hash);
  }

  /** "Sign out everywhere" also unlinks every TV. */
  revokeAll(accountId: string): void {
    this.sql.exec(`delete from push_targets where account_id = ?`, accountId);
    this.sql.exec(`delete from sessions where account_id = ?`, accountId);
    this.unlinkAll(accountId);
  }

  // ------------------------------------------------------------------ linked devices

  private unlinkAll(accountId: string): void {
    const keys = this.sql.exec<Row>(`select key_hash from linked_devices where account_id = ?`, accountId).map((r) => str(r, "key_hash"));
    for (const key of keys) this.unlinkKey(key);
    this.sql.exec(`delete from link_requests where account_id = ?`, accountId);
  }

  private unlinkKey(keyHash: string): void {
    const tokens = this.sql.exec<Row>(`select token_hash from device_sessions where key_hash = ?`, keyHash).map((r) => str(r, "token_hash"));
    for (const t of tokens) this.sql.exec(`delete from sessions where token_hash = ?`, t);
    this.sql.exec(`delete from device_sessions where key_hash = ?`, keyHash);
    this.sql.exec(`delete from linked_devices where key_hash = ?`, keyHash);
    this.sql.exec(`delete from push_targets where device = ?`, deviceId(keyHash));
    this.sql.exec(`delete from device_inbox where key_hash = ?`, keyHash);
  }

  /**
   * Step 1 (the TV, not signed in): proves it holds its device key and gets a short code to show
   * as text and QR ("MUGILINK:<code>"). Nothing about any account is revealed.
   */
  async startLink(input: Record<string, unknown>): Promise<{ linkId: string; code: string; expiresAt: number }> {
    if (this.emergency()) throw new ApiError(503, "paused", "Community is paused right now.");
    this.requireCapacity("rest");
    await this.requireSignature(input.challengeId, "link", input.deviceKey, input.signature);
    const deviceKey = input.deviceKey as string;
    const keyHash = await sha256Hex(deviceKey);
    const label = typeof input.label === "string" ? input.label.replace(/[\u0000-\u001f]/g, "").trim().slice(0, 40) : "";
    if (!label) throw new ApiError(400, "label", "Give this TV a name.");
    if (this.sql.exec<Row>(`select 1 from accounts where device_key_hash = ? and status != 'deleted'`, keyHash)[0]
      || this.sql.exec<Row>(`select 1 from linked_devices where key_hash = ?`, keyHash)[0]) {
      throw new ApiError(409, "exists", "This device is already signed in to an account. Sign in instead.");
    }
    if (!this.rate(`link_start:${keyHash}`, HOUR, 6) || !this.rate("link_start_all", 60_000, 30)) {
      throw new ApiError(429, "rate", "Too many tries. Wait a little and try again.");
    }
    const now = this.clock.now();
    this.sql.exec(`delete from link_requests where expires_at < ?`, now - DAY);
    this.sql.exec(`delete from link_requests where key_hash = ? and status = 'pending'`, keyHash);
    const code = newLinkCode();
    const linkId = randomToken(24);
    const expiresAt = now + 10 * 60_000;
    this.sql.exec(
      `insert into link_requests(id, code_hash, key_hash, device_key, label, expires_at, created_at) values (?, ?, ?, ?, ?, ?, ?)`,
      await sha256Hex(linkId), await this.linkCodeHash(code), keyHash, deviceKey, label, expiresAt, now,
    );
    return { linkId, code: formatLinkCode(code), expiresAt };
  }

  /** The TV checks whether its code was approved; then it signs in with /v1/auth/login. */
  async linkStatus(linkId: unknown): Promise<{ status: "pending" | "approved" | "expired" }> {
    if (typeof linkId !== "string" || linkId.length < 16) throw new ApiError(400, "link", "Unknown link.");
    const row = this.sql.exec<Row>(`select status, expires_at from link_requests where id = ?`, await sha256Hex(linkId))[0];
    if (!row) return { status: "expired" };
    if (str(row, "status") === "approved") return { status: "approved" };
    return { status: num(row, "expires_at") < this.clock.now() ? "expired" : "pending" };
  }

  private async linkCodeHash(code: string): Promise<string> {
    return hmacHex(this.secrets.recoveryPepper, `link:${normalizeLinkCode(code)}`);
  }

  private async pendingLink(session: Session, code: unknown): Promise<Row> {
    if (session.device) throw new ApiError(403, "linked_device", "Link a TV from your phone.");
    if (session.status === "suspended" || session.status === "protective" || session.status === "banned") {
      throw new ApiError(403, "restricted", "You can't link devices right now.");
    }
    if (!this.rate(`link_code:${session.accountId}`, HOUR, 10)) throw new ApiError(429, "rate", "Too many tries. Wait a little and try again.");
    if (typeof code !== "string" || normalizeLinkCode(code).length !== 8) throw new ApiError(400, "code", "That code isn't right.");
    const row = this.sql.exec<Row>(`select * from link_requests where code_hash = ?`, await this.linkCodeHash(code))[0];
    if (!row || str(row, "status") !== "pending" || num(row, "expires_at") < this.clock.now()) {
      throw new ApiError(404, "code", "That code isn't right or has expired. Show a new one on the TV.");
    }
    return row;
  }

  /** Step 2a (the phone): what will be linked, before the member confirms. */
  async previewLink(session: Session, code: unknown): Promise<{ label: string }> {
    const row = await this.pendingLink(session, code);
    return { label: str(row, "label") };
  }

  /** Step 2b (the phone): links the TV to this account. Up to 5 TVs per account. */
  async approveLink(session: Session, code: unknown): Promise<{ label: string; devices: Record<string, unknown>[] }> {
    const row = await this.pendingLink(session, code);
    const count = num(this.sql.exec<Row>(`select count(*) as n from linked_devices where account_id = ?`, session.accountId)[0], "n");
    if (count >= 5) throw new ApiError(409, "too_many", "You already have 5 TVs linked. Unlink one first.");
    const keyHash = str(row, "key_hash");
    if (this.sql.exec<Row>(`select 1 from accounts where device_key_hash = ? and status != 'deleted'`, keyHash)[0]
      || this.sql.exec<Row>(`select 1 from linked_devices where key_hash = ?`, keyHash)[0]) {
      throw new ApiError(409, "exists", "That TV is already signed in to an account.");
    }
    const now = this.clock.now();
    this.sql.exec(
      `insert into linked_devices(key_hash, account_id, device_key, label, created_at, last_seen_at) values (?, ?, ?, ?, ?, ?)`,
      keyHash, session.accountId, str(row, "device_key"), str(row, "label"), now, now,
    );
    this.sql.exec(`update link_requests set status = 'approved', account_id = ? where id = ?`, session.accountId, str(row, "id"));
    if (session.role !== "member") {
      await this.audit("system", "staff:device_linked", this.staffAliasOf(session.accountId), "A TV was linked to a staff account");
    }
    return { label: str(row, "label"), devices: this.devices(session).devices };
  }

  /** Linked TVs (never the key itself). */
  devices(session: Session): { devices: Record<string, unknown>[]; thisDevice: string | null } {
    const rows = this.sql.exec<Row>(
      `select key_hash, label, created_at, last_seen_at from linked_devices where account_id = ? order by created_at`, session.accountId,
    );
    return {
      devices: rows.map((r) => ({
        id: deviceId(str(r, "key_hash")), label: str(r, "label"), createdAt: num(r, "created_at"), lastSeenAt: num(r, "last_seen_at"),
        current: session.device === deviceId(str(r, "key_hash")),
      })),
      thisDevice: session.device ?? null,
    };
  }

  /** The phone can unlink any TV; a TV can only unlink itself. */
  unlinkDevice(session: Session, id: unknown): { ok: true } {
    if (typeof id !== "string") throw new ApiError(400, "device", "Unknown device.");
    if (session.device && session.device !== id) throw new ApiError(403, "linked_device", "Unlink other TVs from your phone.");
    const row = this.sql.exec<Row>(`select key_hash from linked_devices where account_id = ?`, session.accountId)
      .find((r) => deviceId(str(r, "key_hash")) === id);
    if (!row) throw new ApiError(404, "device", "That TV isn't linked.");
    this.unlinkKey(str(row, "key_hash"));
    return { ok: true };
  }

  /**
   * "Send my extensions" to one of your own TVs (the phone only). The pack is the phone's own packed list
   * (base64url, at most 12,000 characters); the server never reads it. A newer pack replaces a waiting one.
   */
  sendToDevice(session: Session, id: unknown, pack: unknown): { ok: true } {
    if (session.device) throw new ApiError(403, "linked_device", "Send extensions from your phone.");
    if (typeof id !== "string") throw new ApiError(400, "device", "Unknown device.");
    if (typeof pack !== "string" || pack.length === 0 || pack.length > 12_000 || !/^[A-Za-z0-9_-]+$/.test(pack)) {
      throw new ApiError(400, "pack", "That extension list can't be sent.");
    }
    const row = this.sql.exec<Row>(`select key_hash from linked_devices where account_id = ?`, session.accountId)
      .find((r) => deviceId(str(r, "key_hash")) === id);
    if (!row) throw new ApiError(404, "device", "That TV isn't linked.");
    this.sql.exec(
      `insert or replace into device_inbox(key_hash, pack, sent_at) values (?, ?, ?)`, str(row, "key_hash"), pack, this.clock.now(),
    );
    return { ok: true };
  }

  /** The TV's waiting pack, if any (the TV only). Packs older than 7 days are dropped. */
  deviceInbox(session: Session): { pack: string | null; sentAt: number | null } {
    const keyHash = this.deviceKeyHash(session);
    this.sql.exec(`delete from device_inbox where sent_at < ?`, this.clock.now() - 7 * 24 * 3_600_000);
    const row = this.sql.exec<Row>(`select pack, sent_at from device_inbox where key_hash = ?`, keyHash)[0];
    return row ? { pack: str(row, "pack"), sentAt: num(row, "sent_at") } : { pack: null, sentAt: null };
  }

  /** The TV took (or declined) its waiting pack. */
  clearDeviceInbox(session: Session): { ok: true } {
    this.sql.exec(`delete from device_inbox where key_hash = ?`, this.deviceKeyHash(session));
    return { ok: true };
  }

  private deviceKeyHash(session: Session): string {
    if (!session.device) throw new ApiError(403, "not_device", "Only a linked TV has an inbox.");
    const row = this.sql.exec<Row>(`select key_hash from linked_devices where account_id = ?`, session.accountId)
      .find((r) => deviceId(str(r, "key_hash")) === session.device);
    if (!row) throw new ApiError(404, "device", "This TV isn't linked.");
    return str(row, "key_hash");
  }

  /** The signed-in person's own view of their account (never shown to anyone else). */
  me(accountId: string): Record<string, unknown> {
    const row = this.sql.exec<Row>(`select * from accounts where id = ?`, accountId)[0];
    if (!row) throw new ApiError(404, "no_account", "Account not found.");
    const v = this.config.versions;
    const lastRename = row.last_rename_at == null ? null : num(row, "last_rename_at");
    return {
      id: str(row, "public_id"),
      handle: str(row, "handle"),
      avatar: str(row, "avatar"),
      role: str(row, "role"),
      status: str(row, "status"),
      statusUntil: row.status_until ?? null,
      statusReason: row.status_reason ?? null,
      needsTerms: str(row, "terms_version") !== v.terms || str(row, "guidelines_version") !== v.guidelines || str(row, "privacy_version") !== v.privacy,
      versions: v,
      matureEligible: this.matureCheck(row, this.clock.now()).eligible,
      mature: this.matureCheck(row, this.clock.now()),
      renameAvailableAt: lastRename === null ? null : lastRename + this.config.limits.renameEveryMs,
      // Staff details are shown only to the staff member themselves, never on public profiles.
      staffAlias: row.staff_alias ?? null,
      passkeys: num(this.sql.exec<Row>(`select count(*) as n from passkeys where account_id = ?`, accountId)[0], "n"),
    };
  }

  rename(session: Session, handle: unknown): Record<string, unknown> {
    this.requireWritable(session);
    const row = this.sql.exec<Row>(`select handle, handle_key, last_rename_at from accounts where id = ?`, session.accountId)[0];
    const now = this.clock.now();
    if (row.last_rename_at != null && now - num(row, "last_rename_at") < this.config.limits.renameEveryMs) {
      throw new ApiError(429, "rename_wait", "You can change your username once every 30 days.");
    }
    const next = this.requireHandle(handle, session.accountId);
    // The old name stays reserved for this account (it is never shown to others as a past name).
    this.sql.exec(
      `insert into handle_reservations(handle_key, account_id, until) values (?, ?, ?) on conflict(handle_key) do update set account_id = excluded.account_id, until = excluded.until`,
      str(row, "handle_key"), session.accountId, now + this.config.limits.oldHandleReservedMs,
    );
    this.sql.exec(`update accounts set handle = ?, handle_key = ?, last_rename_at = ? where id = ?`, next, handleKey(next), now, session.accountId);
    return this.me(session.accountId);
  }

  setAvatar(session: Session, avatar: unknown): Record<string, unknown> {
    if (typeof avatar !== "string" || !this.config.avatars.includes(avatar)) throw new ApiError(400, "avatar", "Choose one of the avatars.");
    this.sql.exec(`update accounts set avatar = ? where id = ?`, avatar, session.accountId);
    return this.me(session.accountId);
  }

  acceptTerms(session: Session, accepted: unknown): Record<string, unknown> {
    if (!this.termsOk(accepted)) throw new ApiError(400, "terms", "Please accept the current Terms, Guidelines and Privacy Policy.");
    const v = this.config.versions;
    this.sql.exec(
      `update accounts set terms_version = ?, guidelines_version = ?, privacy_version = ?, accepted_at = ? where id = ?`,
      v.terms, v.guidelines, v.privacy, this.clock.now(), session.accountId,
    );
    return this.me(session.accountId);
  }

  /**
   * Deletes the account. Returns the rooms whose posts must be wiped. Ordinary moderation history
   * is removed; records of serious cases are kept (without handle or keys) only as the retention
   * policy allows, so a deletion can't erase evidence of exploitation or threats.
   */
  async deleteAccount(session: Session): Promise<{ rooms: string[]; wipe: string[] }> {
    const id = session.accountId;
    const now = this.clock.now();
    const row = this.sql.exec<Row>(`select status, status_until, device_key_hash, role from accounts where id = ?`, id)[0];
    if (str(row, "role") === "owner") {
      throw new ApiError(409, "owner", "Transfer or give up the owner role before deleting this account.");
    }
    const rooms = this.sql.exec<Row>(`select room_id from account_rooms where account_id = ?`, id).map((r) => str(r, "room_id"));
    const serious = !!this.sql.exec<Row>(`select 1 from strikes where account_id = ? and severity = 'serious' and reversed = 0`, id)[0];
    const held = this.onHold(id);
    // Deleting can't be used to escape an active restriction: a minimal marker (status and end
    // date, no username or keys) stays, and this device can't register again until it ends.
    const status = str(row, "status");
    const restrictive = ["muted", "suspended", "protective", "banned"].includes(status);
    const enforcement = restrictive || serious ? JSON.stringify({ status, until: row.status_until ?? null, serious }) : null;
    if (restrictive) {
      const until = status === "banned" || status === "protective" ? now + this.config.retention.seriousMs : num(row, "status_until") || now + DAY;
      this.sql.exec(`insert or replace into restricted_keys(key_hash, until) values (?, ?)`, str(row, "device_key_hash"), until);
    }
    this.sql.exec(
      `update accounts set status = 'deleted', device_key = null, device_key_hash = ?, recovery_hash = null, handle = 'deleted',
        handle_key = ?, avatar = ?, status_until = null, status_reason = null, mature_confirmed_at = null, staff_alias = null,
        deleted_at = ?, enforcement = ?, role = 'member' where id = ?`,
      `deleted:${id}`, `deleted:${id}`, this.config.avatars[0], now, enforcement, id,
    );
    this.sql.exec(`update parties set ended_at = ? where host_account_id = ? and ended_at is null`, now, id);
    this.sql.exec(`update party_members set left_at = ? where account_id = ? and left_at is null`, now, id);
    if (restrictive) {
      const until = status === "banned" || status === "protective" ? now + this.config.retention.seriousMs : num(row, "status_until") || now + DAY;
      for (const r of this.sql.exec<Row>(`select key_hash from linked_devices where account_id = ?`, id)) {
        this.sql.exec(`insert or replace into restricted_keys(key_hash, until) values (?, ?)`, str(r, "key_hash"), until);
      }
    }
    this.unlinkAll(id);
    for (const table of ["sessions", "follows", "account_rooms", "blocks", "passkeys", "enrollments", "handle_reservations", "notifications", "owner_recovery", "push_targets"]) {
      this.sql.exec(`delete from ${table} where account_id = ?`, id);
    }
    this.sql.exec(`delete from settings where key = ?`, `notify:${id}`);
    this.sql.exec(`delete from blocks where target_public_id = ?`, session.publicId);
    this.sql.exec(`update invites set revoked = 1 where created_by = ?`, id);
    this.sql.exec(`update reports set reporter_id = 'deleted' where reporter_id = ?`, id);
    if (!serious && !held) {
      this.sql.exec(`delete from appeals where account_id = ?`, id);
      this.sql.exec(`delete from strikes where account_id = ?`, id);
      // Ban/suspension records stay only as the marker above; ordinary history goes.
      this.sql.exec(`delete from actions where account_id = ?`, id);
    }
    const wipe = this.forgetSocial(id);
    return { rooms: rooms.filter((r) => !wipe.includes(r)), wipe };
  }

  /** The only member data other people ever receive. */
  publicProfiles(publicIds: string[]): PublicProfile[] {
    const unique = [...new Set(publicIds)].slice(0, 200);
    if (!unique.length) return [];
    const rows = this.sql.exec<Row>(
      `select public_id, handle, avatar, status from accounts where public_id in (${unique.map(() => "?").join(",")})`,
      ...unique,
    );
    return rows.map((r) =>
      str(r, "status") === "deleted"
        ? { id: str(r, "public_id"), handle: "deleted", avatar: this.config.avatars[0] }
        : { id: str(r, "public_id"), handle: str(r, "handle"), avatar: str(r, "avatar") },
    );
  }

  accountIdFor(publicId: unknown): string {
    if (typeof publicId !== "string") throw new ApiError(400, "member", "Member not found.");
    const row = this.sql.exec<Row>(`select id from accounts where public_id = ? and status != 'deleted'`, publicId)[0];
    if (!row) throw new ApiError(404, "member", "Member not found.");
    return str(row, "id");
  }

  // ------------------------------------------------------------------ posting rules

  /** Throws unless this account may post or react right now. Browsing is never blocked by a mute. */
  requireWritable(session: Session): void {
    if (this.emergency()) throw new ApiError(503, "paused", "Community is paused right now.");
    this.requireCapacity("rest");
    if (session.needsTerms) throw new ApiError(403, "terms", "Please review the updated Terms first.");
    switch (session.status) {
      case "active":
        return;
      case "muted":
        throw new ApiError(403, "muted", "You can read but not post until your mute ends.", { until: session.statusUntil });
      case "suspended":
      case "protective":
        throw new ApiError(403, "suspended", "Your Community account is suspended.", { until: session.statusUntil });
      default:
        throw new ApiError(403, "banned", "Your Community account can't post.");
    }
  }

  /** May this account open this room at all? (Mature is verified-adults only; locked by default.) */
  requireRoomAccess(session: Session | null, room: RoomInfo): void {
    if (session && (session.status === "suspended" || session.status === "protective" || session.status === "banned")) {
      throw new ApiError(403, "suspended", "Your Community account is suspended.");
    }
    if (room.area === "mature" && !(session?.matureEligible)) {
      throw new ApiError(404, "room", "Room not found.");
    }
  }

  /** Records a post: pacing, daily cap and slow mode. Returns nothing; throws when too fast. */
  notePost(session: Session, room: RoomInfo): void {
    this.requireWritable(session);
    if (room.locked && session.role === "member") throw new ApiError(403, "locked", "This room is locked.");
    const now = this.clock.now();
    const row = this.sql.exec<Row>(`select last_post_at, day_key, day_posts from accounts where id = ?`, session.accountId)[0];
    const isNew = now - session.createdAt < this.config.limits.newAccountAgeMs;
    // Private chats with friends: conversational pace (people you added yourself).
    const chat = isPrivateChat(room.id);
    const interval = chat ? this.config.limits.chatIntervalMs : Math.max(isNew ? this.config.limits.newAccountIntervalMs : this.config.limits.postIntervalMs, room.slowModeMs);
    if (session.role === "member" && now - num(row, "last_post_at") < interval) {
      throw new ApiError(429, "slow_down", "Slow down a little before posting again.", { retryAfterMs: interval - (now - num(row, "last_post_at")) });
    }
    const dayKey = new Date(now).toISOString().slice(0, 10);
    const dayPosts = str(row, "day_key") === dayKey ? num(row, "day_posts") : 0;
    if (dayPosts >= (chat ? this.config.limits.chatPerDay : this.config.limits.postsPerDay)) throw new ApiError(429, "daily_limit", "You've reached today's posting limit.");
    this.sql.exec(
      `update accounts set last_post_at = ?, day_key = ?, day_posts = ?, day_reports = case when day_key = ? then day_reports else 0 end where id = ?`,
      now, dayKey, dayPosts + 1, dayKey, session.accountId,
    );
    this.sql.exec(`insert or ignore into account_rooms(account_id, room_id) values (?, ?)`, session.accountId, room.id);
    if (!chat) this.sql.exec(`update rooms set last_activity = ? where id = ?`, now, room.id);
  }

  /**
   * Server-side text rules for every message, note and appeal: links and contact details are
   * refused; the owner's filter terms block; clear slurs block the message privately (the sender
   * can edit it). Blocked text is never stored, logged or reported.
   */
  checkUserText(text: unknown, area: Area, maxLength: number): { text: string; review: boolean } {
    if (typeof text !== "string") throw new ApiError(400, "text", "Write something first.");
    let clean: string;
    try {
      clean = cleanText(text, maxLength);
    } catch (e) {
      if (e instanceof TextRuleError) throw new ApiError(400, e.code, e.message);
      throw e;
    }
    if (!clean) throw new ApiError(400, "empty", "Write something first.");
    const verdict = checkText(clean, this.filters(area));
    if (verdict.result === "block") {
      const message = verdict.reason === "link" ? "Links aren't allowed in Community."
        : verdict.reason === "contact" ? "For everyone's safety, don't share contact details."
        : "That message breaks the Community rules.";
      throw new ApiError(422, `blocked_${verdict.reason}`, message);
    }
    // Clear slurs are blocked before delivery. Only the sender is told (with the spans of their own
    // text so the app can highlight them); nothing is reported, stored, logged or counted as a strike.
    // "Review"-tier words are often innocent and are delivered unchanged.
    const spans = this.hate().scan(clean).filter((m) => m.tier === "censor").map((m) => [m.start, m.end]);
    if (spans.length) {
      this.count("hate_blocked");
      throw new ApiError(422, "blocked_hate", "This message wasn't sent because it includes a slur. Edit it and try again.", { spans });
    }
    return { text: clean, review: verdict.result === "review" };
  }

  /** Censors free text that isn't a post (report notes, appeals, hold reasons). */
  censorText(text: string): string {
    return this.hate().censor(text).text;
  }

  /**
   * One call instead of four for room requests (keeps free-plan request counts low): signs the
   * caller in, opens the room, checks access and returns what the room needs to filter for them.
   */
  async roomContext(token: string | null, roomId: string): Promise<{ session: Session; room: RoomInfo; viewer: { publicId: string; hidden: string[]; blockedBy: string[]; moderator: boolean } }> {
    const session = await this.authenticate(token);
    const room = this.roomFor(session, roomId);
    this.requireRoomAccess(session, room);
    const relations = this.relations(session);
    // Staff have no extra powers in private chats: they see exactly what any member sees, and
    // only if they are a member. Reported messages reach them as evidence copies, never by browsing.
    const moderator = !isPrivateChat(room.id) && session.role !== "member";
    return { session, room, viewer: { publicId: session.publicId, hidden: relations.hidden, blockedBy: relations.blockedBy, moderator } };
  }

  /** Text checks, pacing and room bookkeeping for a new post, in one call. */
  preparePost(session: Session, room: RoomInfo, body: unknown, stickerOnly: boolean, tags: unknown = []): { text: string; review: boolean; me: PublicProfile; tags: string[] } {
    this.requireWritable(session);
    const allowed = this.tagsFor(room.kind);
    const chosen = Array.isArray(tags) ? [...new Set(tags)] : [];
    if (chosen.length > this.config.limits.maxTagsPerPost || !chosen.every((t) => typeof t === "string" && allowed.includes(t))) {
      throw new ApiError(400, "tags", "Choose from this room's tags.");
    }
    const text = stickerOnly && (body === undefined || body === "")
      ? { text: "", review: false }
      : this.checkUserText(body, room.area, this.config.limits.postChars);
    if (room.id.startsWith("conv:")) this.requireCanPost(session, room.id);
    this.notePost(session, room);
    if (room.id.startsWith("conv:")) this.noteConversationActivity(session, room.id);
    // Nothing in a private chat is ever held for staff review.
    const review = isPrivateChat(room.id) ? false : text.review;
    return { text: text.text, review, me: this.publicProfiles([session.publicId])[0], tags: chosen as string[] };
  }

  // ------------------------------------------------------------------ rooms index

  private roomFromRow(r: Row): RoomInfo {
    const followers = num(this.sql.exec<Row>(`select count(*) as n from follows where room_id = ?`, str(r, "id"))[0], "n");
    return {
      id: str(r, "id"),
      kind: str(r, "kind"),
      area: str(r, "area") as Area,
      mediaKey: (r.media_key as string) ?? null,
      mediaType: (r.media_type as string) ?? null,
      title: str(r, "title"),
      locked: num(r, "locked") === 1,
      slowModeMs: num(r, "slow_mode_ms"),
      followers: countRange(followers),
      recentlyActive: this.clock.now() - num(r, "last_activity") < DAY,
      system: num(r, "system") === 1,
    };
  }

  room(id: string): RoomInfo {
    // Private-only: public rooms aren't reachable at all (not just hidden in the app).
    if (this.config.privateOnly) throw new ApiError(404, "room", "Room not found.");
    const row = this.sql.exec<Row>(`select * from rooms where id = ?`, id)[0];
    if (!row) throw new ApiError(404, "room", "Room not found.");
    return this.roomFromRow(row);
  }

  /** Discovery and search: public titles only. Mature rooms are invisible unless eligible. */
  listRooms(session: Session | null, query: { kind?: string; q?: string; area?: string }): RoomInfo[] {
    if (this.config.privateOnly) return [];
    const area: Area = query.area === "mature" && session?.matureEligible ? "mature" : "general";
    const params: unknown[] = [area];
    let where = `area = ?`;
    if (query.kind) {
      where += ` and kind = ?`;
      params.push(query.kind);
    }
    if (query.q && query.q.trim()) {
      where += ` and title like ? escape '\\'`;
      params.push(`%${query.q.trim().slice(0, 60).replace(/[\\%_]/g, (c) => `\\${c}`)}%`);
    }
    const rows = this.sql.exec<Row>(`select * from rooms where ${where} order by system desc, last_activity desc limit 60`, ...params);
    return rows.map((r) => this.roomFromRow(r));
  }

  /** Story room for one public catalog title. The first person to open it sets the title text. */
  ensureStoryRoom(session: Session, input: Record<string, unknown>): RoomInfo {
    if (this.config.privateOnly) throw new ApiError(404, "not_found", "Not found.");
    this.requireWritable(session);
    const mediaKey = input.mediaKey;
    const mediaType = input.mediaType;
    if (typeof mediaKey !== "string" || !validMediaKey(mediaKey)) throw new ApiError(400, "media", "This title can't have a room yet.");
    if (typeof mediaType !== "string" || !(MEDIA_TYPES as readonly string[]).includes(mediaType)) throw new ApiError(400, "media", "Unknown kind of title.");
    const id = `story:${mediaKey}`;
    const existing = this.sql.exec<Row>(`select * from rooms where id = ?`, id)[0];
    if (existing) return this.roomFromRow(existing);
    this.requireCapacity("conserve");
    if (!this.rate(`rooms:${session.accountId}`, DAY, 20)) throw new ApiError(429, "slow_down", "You've opened a lot of new rooms today.");
    if (typeof input.title === "string" && this.hate().nameProblem(input.title) === "censor") throw new ApiError(400, "title", "That room name isn't allowed.");
    const title = this.checkUserText(input.title, "general", 120).text.replace(/\n/g, " ");
    const now = this.clock.now();
    this.sql.exec(
      `insert into rooms(id, kind, area, media_key, media_type, title, created_at, last_activity) values (?, 'story', 'general', ?, ?, ?, ?, ?)`,
      id, mediaKey, mediaType, title, now, now,
    );
    return this.room(id);
  }

  follow(session: Session, roomId: string, on: boolean): void {
    const room = this.room(roomId);
    this.requireRoomAccess(session, room);
    if (on) this.sql.exec(`insert or ignore into follows(account_id, room_id, created_at) values (?, ?, ?)`, session.accountId, roomId, this.clock.now());
    else this.sql.exec(`delete from follows where account_id = ? and room_id = ?`, session.accountId, roomId);
  }

  myRooms(session: Session): RoomInfo[] {
    const rows = this.sql.exec<Row>(
      `select r.* from follows f join rooms r on r.id = f.room_id where f.account_id = ? order by r.last_activity desc`,
      session.accountId,
    );
    return rows.map((r) => this.roomFromRow(r)).filter((r) => r.area === "general" || session.matureEligible);
  }

  // ------------------------------------------------------------------ blocks and mutes (between members)

  setBlock(session: Session, targetPublicId: unknown, kind: unknown, on: boolean): void {
    if (kind !== "block" && kind !== "mute") throw new ApiError(400, "kind", "Choose block or mute.");
    this.accountIdFor(targetPublicId);
    if (targetPublicId === session.publicId) throw new ApiError(400, "self", "You can't do that to yourself.");
    if (on) {
      this.sql.exec(`insert or ignore into blocks(account_id, target_public_id, kind, created_at) values (?, ?, ?, ?)`, session.accountId, targetPublicId, kind, this.clock.now());
      // Blocking also ends the friendship and any friend requests between you.
      if (kind === "block") this.onBlocked(session.accountId, targetPublicId as string);
    } else this.sql.exec(`delete from blocks where account_id = ? and target_public_id = ? and kind = ?`, session.accountId, targetPublicId, kind);
  }

  /** What this viewer hides, plus (server-side only) who has blocked them. */
  relations(session: Session): { hidden: string[]; blocked: string[]; blockedBy: string[] } {
    const mine = this.sql.exec<Row>(`select target_public_id, kind from blocks where account_id = ?`, session.accountId);
    const by = this.sql.exec<Row>(
      `select a.public_id from blocks b join accounts a on a.id = b.account_id where b.target_public_id = ? and b.kind = 'block'`,
      session.publicId,
    );
    return {
      hidden: mine.map((r) => str(r, "target_public_id")),
      blocked: mine.filter((r) => str(r, "kind") === "block").map((r) => str(r, "target_public_id")),
      blockedBy: by.map((r) => str(r, "public_id")),
    };
  }

  // ------------------------------------------------------------------ reports

  /**
   * Who may report from a chat: its members only (checked here, on the server). Party chats stay
   * reportable by anyone who was in the party until the chat is deleted. Returns the reporter's
   * own view filters so evidence matches what they actually saw.
   */
  reportContext(session: Session, roomId: unknown): { roomId: string; viewer: { publicId: string; hidden: string[]; blockedBy: string[]; moderator: boolean } } {
    if (typeof roomId !== "string" || !roomId) throw new ApiError(400, "room", "Choose a message to report.");
    if (roomId.startsWith("party:")) {
      const party = this.sql.exec<Row>(`select * from parties where id = ?`, roomId.slice(6))[0];
      const member = party ? this.sql.exec<Row>(`select account_id from party_members where party_id = ? and account_id = ?`, str(party, "id"), session.accountId)[0] : undefined;
      const gone = party && party.ended_at != null && num(party, "ended_at") + this.config.party.chatKeepMs < this.clock.now();
      if (!party || !member || gone) throw new ApiError(404, "room", "Chat not found.");
    } else if (roomId.startsWith("conv:")) {
      // Members can report even while the owner has paused that kind of chat.
      const member = this.sql.exec<Row>(`select 1 from conversation_members where conversation_id = ? and account_id = ?`, roomId, session.accountId)[0];
      if (!member) throw new ApiError(404, "room", "Chat not found.");
    } else {
      this.openRoom(session, roomId);
    }
    const relations = this.relations(session);
    return { roomId, viewer: { publicId: session.publicId, hidden: relations.hidden, blockedBy: relations.blockedBy, moderator: false } };
  }

  private async evidenceMac(reportId: string, evidence: string): Promise<string> {
    const keys = this.secrets.auditKeys;
    return `${keys.currentId}:${await hmacHex(keys.keys[keys.currentId], `mugiverse-evidence-v1:${reportId}:${evidence}`)}`;
  }

  private async evidenceIntact(reportId: string, evidence: string, mac: string | null): Promise<boolean> {
    if (!mac) return false;
    const [keyId, value] = mac.split(":");
    const key = this.secrets.auditKeys.keys[keyId];
    if (!key || !value) return false;
    return safeEqual(await hmacHex(key, `mugiverse-evidence-v1:${reportId}:${evidence}`), value);
  }

  /**
   * Files a report. The reported text excerpt is captured by the server from the room, never
   * supplied by the reporter. Urgent categories go to the top of the queue; repeated urgent
   * reports from established accounts hide the content and protectively suspend the account
   * until a moderator reviews it (never restored automatically).
   */
  async fileReport(
    session: Session,
    input: { targetPublicId?: string | null; roomId?: string | null; postId?: string | null; category: unknown; note?: unknown },
    excerpt: string | null,
    evidence: unknown[] | null = null,
  ): Promise<{ id: string; hideContent: boolean }> {
    if (this.emergency()) throw new ApiError(503, "paused", "Community is paused right now.");
    const category = input.category;
    if (typeof category !== "string" || !this.config.reportCategories.includes(category)) throw new ApiError(400, "category", "Choose a reason.");
    if (!this.rate(`reports:${session.accountId}`, DAY, this.config.limits.reportsPerDay)) {
      throw new ApiError(429, "report_limit", "You've sent a lot of reports today. Moderators will review them.");
    }
    const target = input.targetPublicId ? this.accountIdFor(input.targetPublicId) : null;
    if (target === session.accountId) throw new ApiError(400, "self", "You can't report yourself.");
    let note: string | null = null;
    if (typeof input.note === "string" && input.note.trim()) {
      try {
        note = this.censorText(cleanText(input.note, this.config.limits.noteChars));
      } catch {
        throw new ApiError(400, "too_long", "Keep the note short.");
      }
    }
    const urgent = this.config.urgentCategories.includes(category);
    const id = randomId();
    const now = this.clock.now();
    const existing = this.sql.exec<Row>(
      `select id from reports where reporter_id = ? and coalesce(post_id, '') = ? and coalesce(target_account_id, '') = ? and category = ?`,
      session.accountId, input.postId ?? "", target ?? "", category,
    )[0];
    if (existing) return { id: str(existing, "id"), hideContent: false };
    // Evidence is a copy of what the reporter saw, sealed so later changes would show.
    const evidenceJson = evidence && evidence.length ? JSON.stringify(evidence) : null;
    const mac = evidenceJson ? await this.evidenceMac(id, evidenceJson) : null;
    this.sql.exec(
      `insert into reports(id, reporter_id, target_account_id, room_id, post_id, category, note, excerpt, evidence, evidence_mac, priority, created_at)
       values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id, session.accountId, target, input.roomId ?? null, input.postId ?? null, category, note, excerpt ? excerpt.slice(0, 2000) : null,
      evidenceJson, mac, urgent ? 0 : 1, now,
    );
    if (urgent) this.notifyStaff("urgent", "Urgent report waiting for review", `urgent:${id}`);
    else this.notifyStaff("reports", "New reports waiting for review");
    let hideContent = false;
    if (urgent && target) {
      // Only reporters whose accounts are older than a day count, so a brand-new account swarm can't trigger this.
      const established = now - this.config.limits.newAccountAgeMs;
      const reporters = num(this.sql.exec<Row>(
        `select count(distinct r.reporter_id) as n from reports r join accounts a on a.id = r.reporter_id
         where r.target_account_id = ? and r.priority = 0 and r.status = 'open' and r.created_at > ? and a.created_at < ?`,
        target, now - DAY, established,
      )[0], "n");
      const onPost = input.postId ? num(this.sql.exec<Row>(
        `select count(distinct r.reporter_id) as n from reports r join accounts a on a.id = r.reporter_id
         where r.post_id = ? and r.priority = 0 and r.status = 'open' and a.created_at < ?`,
        input.postId, established,
      )[0], "n") : 0;
      hideContent = onPost >= 2;
      if (reporters >= 3) {
        const status = this.sql.exec<Row>(`select status from accounts where id = ?`, target)[0];
        if (status && ["active", "muted", "suspended"].includes(str(status, "status"))) {
          await this.applyAction(target, "protective", null, "Protective suspension pending urgent review", category, "system", id);
        }
      }
    }
    return { id, hideContent };
  }

  /** A post held by the filter goes to the queue as a system report (no member is blamed yet). */
  systemReport(roomId: string, postId: string, authorPublicId: string, reason: string, excerpt: string | null): void {
    const target = this.sql.exec<Row>(`select id from accounts where public_id = ?`, authorPublicId)[0];
    this.sql.exec(
      `insert or ignore into reports(id, reporter_id, target_account_id, room_id, post_id, category, note, excerpt, priority, created_at)
       values (?, 'system', ?, ?, ?, 'other', ?, ?, 1, ?)`,
      randomId(), target ? str(target, "id") : null, roomId, postId, `Held by filter: ${reason}`, excerpt ? excerpt.slice(0, 2000) : null, this.clock.now(),
    );
    this.notifyStaff("reports", "New reports waiting for review");
  }

  /** Rooms with activity in the last day (used to disconnect live listeners in an emergency). */
  recentRoomIds(): string[] {
    return this.sql.exec<Row>(`select id from rooms where last_activity > ?`, this.clock.now() - DAY).map((r) => str(r, "id"));
  }

  // ------------------------------------------------------------------ enforcement

  private async applyAction(accountId: string, kind: string, durationMs: number | null, reason: string, rule: string | null, actorPublicId: string, reportId: string | null): Promise<string> {
    const now = this.clock.now();
    const until = durationMs ? now + durationMs : null;
    const actionId = randomId();
    this.sql.exec(
      `insert into actions(id, account_id, kind, reason, rule, created_at, until, actor_public_id, report_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      actionId, accountId, kind, reason, rule, now, until, actorPublicId, reportId,
    );
    const statusFor: Record<string, Status | null> = { warn: null, remove: null, mute: "muted", suspend: "suspended", protective: "protective", ban: "banned" };
    const next = statusFor[kind] ?? null;
    if (next) {
      const current = this.sql.exec<Row>(`select status from accounts where id = ?`, accountId)[0];
      const rank: Record<string, number> = { active: 0, muted: 1, suspended: 2, protective: 3, banned: 4 };
      // Never downgrade a stronger restriction (e.g. a mute can't lift a protective suspension).
      if (current && rank[next] >= (rank[str(current, "status")] ?? 0)) {
        this.sql.exec(`update accounts set status = ?, status_until = ?, status_reason = ? where id = ?`, next, until, reason, accountId);
      }
      if (next === "suspended" || next === "protective" || next === "banned") this.revokeAll(accountId);
    }
    await this.audit(actorPublicId, `action:${kind}`, this.publicIdOf(accountId), reason, { actionId, rule, until, reportId });
    return actionId;
  }

  publicIdOf(accountId: string): string {
    const row = this.sql.exec<Row>(`select public_id from accounts where id = ?`, accountId)[0];
    return row ? str(row, "public_id") : "unknown";
  }

  activeStrikes(accountId: string): number {
    const now = this.clock.now();
    return num(this.sql.exec<Row>(
      `select count(*) as n from strikes where account_id = ? and reversed = 0 and severity = 'ordinary' and (expires_at is null or expires_at > ?)`,
      accountId, now,
    )[0], "n");
  }

  /** What the ladder suggests for the next confirmed ordinary violation. */
  ladderSuggestion(accountId: string): { strikes: number; action: string; durationMs?: number } {
    const next = this.activeStrikes(accountId) + 1;
    const step = [...this.config.ladder].reverse().find((s) => next >= s.strikes) ?? this.config.ladder[0];
    return { strikes: next, action: step.action, durationMs: step.durationMs };
  }

  // ------------------------------------------------------------------ moderator access

  requireModerator(session: Session, owner = false): void {
    if (session.role !== "owner" && (owner || session.role !== "moderator")) throw new ApiError(404, "not_found", "Not found.");
    if (!session.elevated) throw new ApiError(401, "step_up", "Confirm it's you to open the Moderation Center.");
    if (this.emergency() && !owner && session.role !== "owner") throw new ApiError(503, "paused", "Community is paused.");
  }

  // ------------------------------------------------------------------ staff identity

  roleOf(accountId: string): Role {
    const row = this.sql.exec<Row>(`select role from accounts where id = ?`, accountId)[0];
    return (row ? str(row, "role") : "member") as Role;
  }

  staffAliasOf(accountId: string): string {
    const row = this.sql.exec<Row>(`select staff_alias from accounts where id = ?`, accountId)[0];
    return (row?.staff_alias as string | null) ?? "staff";
  }

  /**
   * How a staff member appears in moderation records: a staff alias, never their Community
   * username or public id, so their everyday account isn't linked to their role.
   */
  actorOf(session: Session): string {
    return `staff:${this.staffAliasOf(session.accountId)}`;
  }

  private assignStaffAlias(accountId: string, owner: boolean): void {
    const current = this.sql.exec<Row>(`select staff_alias from accounts where id = ?`, accountId)[0];
    if (current?.staff_alias) return;
    let alias = owner ? "Owner" : "";
    while (!alias || this.sql.exec<Row>(`select 1 from accounts where staff_alias = ?`, alias)[0]) {
      alias = `Staff-${b64urlEncode(randomBytes(3)).toUpperCase().replace(/[^A-Z0-9]/g, "X")}`;
    }
    this.sql.exec(`update accounts set staff_alias = ? where id = ?`, alias, accountId);
  }

  // ------------------------------------------------------------------ passkeys (owner and moderators)

  private webauthn(): { rpId: string; origins: string[] } {
    if (!this.config.webauthn) throw new ApiError(503, "passkeys_unavailable", "Passkeys aren't set up on this server yet.");
    return this.config.webauthn;
  }

  private passkeysOf(accountId: string): Row[] {
    return this.sql.exec<Row>(`select * from passkeys where account_id = ? order by created_at asc`, accountId);
  }

  /** A short, non-secret code shown once (owner recovery, moderator enrollment, invites). */
  newCode(groups = 4): string {
    const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    const bytes = randomBytes(groups * 5);
    const chars = Array.from(bytes, (b) => alphabet[b % 32]);
    const parts: string[] = [];
    for (let i = 0; i < groups; i++) parts.push(chars.slice(i * 5, i * 5 + 5).join(""));
    return parts.join("-");
  }

  private async codeHash(code: unknown): Promise<string> {
    const normalized = typeof code === "string" ? code.toUpperCase().replace(/[^A-Z0-9]/g, "") : "";
    return hmacHex(this.secrets.recoveryPepper, `code:${normalized}`);
  }

  /**
   * Options for a passkey ceremony (the standard WebAuthn JSON that Android Credential Manager
   * accepts). Registration needs a reason: claiming the owner role with the one-time code,
   * enrolling as a new moderator with the owner's enrollment code, adding a backup passkey
   * right after a fresh confirmation, or finishing owner recovery after the waiting period.
   */
  async passkeyOptions(session: Session, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    const settings = this.webauthn();
    const purpose = input.purpose;
    if (purpose === "assert") {
      if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
      const keys = this.passkeysOf(session.accountId);
      if (!keys.length) throw new ApiError(403, "no_passkey", "Set up your passkey first.");
      const { id, challenge } = this.newPasskeyChallenge("pk_assert", session.accountId);
      return {
        challengeId: id,
        publicKey: {
          challenge, rpId: settings.rpId, timeout: this.config.limits.challengeMs, userVerification: "required",
          allowCredentials: keys.map((k) => ({ type: "public-key", id: str(k, "id") })),
        },
      };
    }
    if (purpose === "owner_claim") {
      await this.checkClaimCode(session, input.code);
    } else if (purpose === "moderator_enroll") {
      if (session.role !== "moderator") throw new ApiError(404, "not_found", "Not found.");
      await this.checkEnrollment(session, input.code, false);
    } else if (purpose === "add_backup") {
      if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
      this.requireFresh(session);
      if (this.passkeysOf(session.accountId).length >= 5) throw new ApiError(409, "too_many", "You already have 5 passkeys. Remove one first.");
    } else if (purpose === "owner_recover") {
      this.readyOwnerRecovery(session);
    } else {
      throw new ApiError(400, "bad_purpose", "Unknown request.");
    }
    const { id, challenge } = this.newPasskeyChallenge(`pk_${purpose}`, session.accountId);
    // The passkey is labelled with a neutral name; the person's username is never put in it.
    const userHandle = b64urlEncode(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`${this.secrets.recoveryPepper}:user:${session.accountId}`))).slice(0, 16));
    return {
      challengeId: id,
      publicKey: {
        challenge,
        rp: { id: settings.rpId, name: "MugiVerse Community staff" },
        user: { id: userHandle, name: "MugiVerse staff", displayName: "MugiVerse staff" },
        pubKeyCredParams: [{ type: "public-key", alg: -7 }],
        timeout: this.config.limits.challengeMs,
        attestation: "none",
        authenticatorSelection: { residentKey: "required", requireResidentKey: true, userVerification: "required" },
        excludeCredentials: this.passkeysOf(session.accountId).map((k) => ({ type: "public-key", id: str(k, "id") })),
      },
    };
  }

  private async registerPasskey(session: Session, purpose: string, input: Record<string, unknown>): Promise<void> {
    const challenge = this.takePasskeyChallenge(input.challengeId, `pk_${purpose}`, session.accountId);
    let passkey;
    try {
      passkey = await verifyRegistration(input.credential, challenge, this.webauthn());
    } catch (e) {
      if (e instanceof WebAuthnError) throw new ApiError(400, "passkey", "That passkey couldn't be confirmed.");
      throw e;
    }
    if (this.sql.exec<Row>(`select 1 from passkeys where id = ?`, passkey.id)[0]) throw new ApiError(409, "exists", "That passkey is already registered.");
    const label = typeof input.label === "string" && input.label.trim() ? cleanText(input.label, 40).replace(/\n/g, " ") : "Passkey";
    this.sql.exec(
      `insert into passkeys(id, account_id, public_key, sign_count, label, backup_eligible, created_at) values (?, ?, ?, ?, ?, ?, ?)`,
      passkey.id, session.accountId, passkey.publicKey, passkey.signCount, label, passkey.backupEligible ? 1 : 0, this.clock.now(),
    );
  }

  private async checkClaimCode(session: Session, code: unknown): Promise<void> {
    const expected = this.secrets.ownerClaimHash;
    if (!expected) throw new ApiError(404, "not_found", "Not found.");
    if (this.setting("owner_claimed") === "1") {
      // Someone is trying the claim after it was used: tell the owner.
      if (this.rate(`claim_alert`, DAY, 1)) this.notifyOwner("security", "Someone tried the owner claim code after it was already used.");
      throw new ApiError(404, "not_found", "Not found.");
    }
    if (!this.rate(`claim:${session.accountId}`, DAY, 5) || !this.rate(`claim:all`, DAY, 20)) throw new ApiError(429, "slow_down", "Too many attempts.");
    const given = typeof code === "string" ? code.trim() : "";
    if (!given || !safeEqual(await sha256Hex(given), expected)) throw new ApiError(403, "claim", "That code isn't right.");
  }

  /**
   * One-time owner claim: the code's hash is a server secret. The claiming account registers a
   * passkey verified by the server, and receives an offline owner recovery code (shown once).
   */
  async claimOwner(session: Session, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    await this.checkClaimCode(session, input.code);
    await this.registerPasskey(session, "owner_claim", input);
    this.sql.exec(`update accounts set role = 'owner' where id = ?`, session.accountId);
    this.assignStaffAlias(session.accountId, true);
    this.putSetting("owner_claimed", "1");
    const recoveryCode = await this.newOwnerRecoveryCode();
    await this.audit(`staff:${this.staffAliasOf(session.accountId)}`, "owner:claimed", null, "Owner claimed with the one-time code and a passkey");
    return { me: this.me(session.accountId), ownerRecoveryCode: recoveryCode };
  }

  private async checkEnrollment(session: Session, code: unknown, consume: boolean): Promise<void> {
    if (!this.rate(`enroll:${session.accountId}`, DAY, 10)) throw new ApiError(429, "slow_down", "Too many attempts.");
    const hash = await this.codeHash(code);
    const row = this.sql.exec<Row>(`select account_id, expires_at from enrollments where code_hash = ?`, hash)[0];
    if (!row || str(row, "account_id") !== session.accountId || num(row, "expires_at") < this.clock.now()) {
      throw new ApiError(403, "enroll", "That enrollment code isn't valid. Ask the owner for a new one.");
    }
    if (consume) this.sql.exec(`delete from enrollments where account_id = ?`, session.accountId);
  }

  /**
   * A new moderator enrolls their first passkey with the one-time code the owner gave them
   * (valid 24 hours). A stolen session alone can't enroll a passkey.
   */
  async enrollModerator(session: Session, input: Record<string, unknown>): Promise<void> {
    if (session.role !== "moderator") throw new ApiError(404, "not_found", "Not found.");
    await this.checkEnrollment(session, input.code, false);
    await this.registerPasskey(session, "moderator_enroll", input);
    await this.checkEnrollment(session, input.code, true);
    this.notifyOwner("security", "A moderator enrolled a passkey.");
    await this.audit(this.actorOf(session), "staff:passkey_enrolled", null, "Moderator enrolled a passkey");
  }

  /** Backup passkey (for example on a second phone or a security key). Needs a fresh confirmation. */
  async addPasskey(session: Session, input: Record<string, unknown>): Promise<Record<string, unknown>[]> {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    this.requireFresh(session);
    await this.registerPasskey(session, "add_backup", input);
    if (session.role === "owner") this.notifyOwner("security", "A new owner passkey was added.");
    await this.audit(this.actorOf(session), "staff:passkey_added", null, "Backup passkey added");
    return this.listPasskeys(session);
  }

  listPasskeys(session: Session): Record<string, unknown>[] {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    return this.passkeysOf(session.accountId).map((k) => ({
      id: k.id, label: k.label, createdAt: k.created_at, lastUsedAt: k.last_used_at ?? null, synced: num(k, "backup_eligible") === 1,
    }));
  }

  async removePasskey(session: Session, passkeyId: string): Promise<Record<string, unknown>[]> {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    this.requireFresh(session);
    const keys = this.passkeysOf(session.accountId);
    if (!keys.some((k) => str(k, "id") === passkeyId)) throw new ApiError(404, "passkey", "Passkey not found.");
    if (keys.length <= 1) throw new ApiError(409, "last_passkey", "Add another passkey before removing your last one.");
    this.sql.exec(`delete from passkeys where id = ? and account_id = ?`, passkeyId, session.accountId);
    if (session.role === "owner") this.notifyOwner("security", "An owner passkey was removed.");
    await this.audit(this.actorOf(session), "staff:passkey_removed", null, "Passkey removed");
    return this.listPasskeys(session);
  }

  /**
   * Strong confirmation: a passkey assertion verified by the server (user verification required).
   * Opens the Moderation Center for 10 minutes and allows sensitive actions for 5 minutes.
   * A local screen-lock prompt alone never authorizes anything: the server checks the signature.
   */
  async stepUp(session: Session, token: string, input: Record<string, unknown>): Promise<{ elevatedUntil: number; freshUntil: number }> {
    if (session.device) throw new ApiError(403, "linked_device", "Staff tools only open on your phone.");
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    if (!this.rate(`stepup:${session.accountId}`, 15 * 60_000, 10)) throw new ApiError(429, "slow_down", "Too many attempts.");
    const challenge = this.takePasskeyChallenge(input.challengeId, "pk_assert", session.accountId);
    const credentialId = typeof input.credential === "object" && input.credential ? (input.credential as Record<string, unknown>).id : null;
    const key = typeof credentialId === "string"
      ? this.sql.exec<Row>(`select * from passkeys where id = ? and account_id = ?`, credentialId.replace(/=+$/, ""), session.accountId)[0]
      : undefined;
    try {
      if (!key) throw new WebAuthnError("unknown passkey");
      const result = await verifyAssertion(input.credential, challenge, this.webauthn(), { publicKey: str(key, "public_key"), signCount: num(key, "sign_count") });
      this.sql.exec(`update passkeys set sign_count = ?, last_used_at = ? where id = ?`, result.signCount, this.clock.now(), str(key, "id"));
    } catch (e) {
      if (!(e instanceof WebAuthnError)) throw e;
      if (!this.rate(`stepup_fail:${session.accountId}`, 15 * 60_000, 2)) {
        this.notifyOwner("security", "Several staff passkey confirmations failed in a short time.");
      }
      throw new ApiError(401, "passkey", "That passkey couldn't be confirmed.");
    }
    const now = this.clock.now();
    const elevatedUntil = now + this.config.limits.elevatedMs;
    const freshUntil = now + this.config.freshAuthMs;
    this.sql.exec(`update sessions set elevated_until = ?, fresh_until = ? where token_hash = ?`, elevatedUntil, freshUntil, await sha256Hex(token));
    if (session.role === "owner") await this.cancelOwnerRecovery("Cancelled because the owner confirmed with a passkey");
    return { elevatedUntil, freshUntil };
  }

  /** Sensitive actions (bans, roles, passkeys, emergency switch, holds) need a passkey in the last 5 minutes. */
  requireFresh(session: Session): void {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    if (!session.fresh) throw new ApiError(401, "fresh_auth", "Confirm with your passkey again to do this.");
  }

  // ------------------------------------------------------------------ owner recovery

  private async newOwnerRecoveryCode(): Promise<string> {
    const code = this.newCode(5);
    this.putSetting("owner_recovery_hash", await this.codeHash(code));
    return code;
  }

  /** Replaces the offline owner recovery code (the old one stops working). */
  async regenerateOwnerRecoveryCode(session: Session): Promise<string> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    const code = await this.newOwnerRecoveryCode();
    this.notifyOwner("security", "The owner recovery code was replaced.");
    await this.audit(this.actorOf(session), "owner:recovery_code_replaced", null, "Owner recovery code replaced");
    return code;
  }

  /**
   * Starts owner recovery from any signed-in account using the offline owner recovery code.
   * The code is used up immediately. Nothing changes for 72 hours; the owner is alerted and any
   * owner passkey confirmation during that time cancels the request.
   */
  async startOwnerRecovery(session: Session, code: unknown): Promise<{ readyAt: number }> {
    if (!this.rate(`owner_recovery:all`, DAY, 5) || !this.rate(`owner_recovery:${session.accountId}`, DAY, 3)) {
      throw new ApiError(429, "slow_down", "Too many attempts. Try again tomorrow.");
    }
    const expected = this.setting("owner_recovery_hash");
    if (!expected || !safeEqual(await this.codeHash(code), expected)) {
      this.notifyOwner("security", "Someone entered a wrong owner recovery code.");
      throw new ApiError(403, "recovery", "That code isn't right.");
    }
    this.sql.exec(`delete from settings where key = 'owner_recovery_hash'`);
    const now = this.clock.now();
    const readyAt = now + this.config.ownerRecoveryDelayMs;
    this.sql.exec(`update owner_recovery set status = 'replaced' where status = 'pending'`);
    this.sql.exec(`insert into owner_recovery(id, account_id, requested_at, ready_at, status) values (?, ?, ?, ?, 'pending')`, randomId(), session.accountId, now, readyAt);
    this.notifyOwner("security", "Owner recovery was started. If this wasn't you, confirm with your passkey to cancel it, then replace the recovery code.");
    await this.audit("system", "owner:recovery_started", null, "Owner recovery requested; waiting period started");
    return { readyAt };
  }

  ownerRecoveryStatus(session: Session): { pending: boolean; readyAt: number | null } {
    const row = this.sql.exec<Row>(`select ready_at from owner_recovery where account_id = ? and status = 'pending'`, session.accountId)[0];
    return { pending: !!row, readyAt: row ? num(row, "ready_at") : null };
  }

  private readyOwnerRecovery(session: Session): Row {
    const row = this.sql.exec<Row>(`select * from owner_recovery where account_id = ? and status = 'pending'`, session.accountId)[0];
    if (!row) throw new ApiError(404, "not_found", "Not found.");
    if (num(row, "ready_at") > this.clock.now()) throw new ApiError(425, "waiting", "Owner recovery is still in its waiting period.", { readyAt: num(row, "ready_at") });
    return row;
  }

  private async cancelOwnerRecovery(reason: string): Promise<void> {
    const pending = this.sql.exec<Row>(`select id from owner_recovery where status = 'pending'`);
    if (!pending.length) return;
    this.sql.exec(`update owner_recovery set status = 'cancelled' where status = 'pending'`);
    await this.audit("system", "owner:recovery_cancelled", null, reason);
  }

  async cancelOwnerRecoveryByOwner(session: Session): Promise<void> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    await this.cancelOwnerRecovery("Cancelled by the owner");
  }

  /**
   * Finishes recovery after the waiting period: the owner role moves to this account (or stays,
   * if it is the same account), every old owner passkey is removed, a new passkey is registered
   * and a new recovery code is issued. All old owner sessions are signed out.
   */
  async completeOwnerRecovery(session: Session, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    const request = this.readyOwnerRecovery(session);
    await this.registerPasskey(session, "owner_recover", input);
    const previous = this.sql.exec<Row>(`select id, staff_alias from accounts where role = 'owner'`)[0];
    if (previous && str(previous, "id") !== session.accountId) {
      this.sql.exec(`update accounts set role = 'member', staff_alias = null where id = ?`, str(previous, "id"));
      this.sql.exec(`delete from passkeys where account_id = ?`, str(previous, "id"));
      this.revokeAll(str(previous, "id"));
    }
    this.sql.exec(`delete from passkeys where account_id = ? and created_at < ?`, session.accountId, num(request, "requested_at"));
    this.sql.exec(`update accounts set role = 'owner' where id = ?`, session.accountId);
    this.sql.exec(`update accounts set staff_alias = 'Owner' where id = ?`, session.accountId);
    this.sql.exec(`update owner_recovery set status = 'completed' where id = ?`, str(request, "id"));
    this.sql.exec(`delete from sessions where account_id = ? and token_hash not in (select token_hash from sessions where account_id = ? order by created_at desc limit 1)`, session.accountId, session.accountId);
    const code = await this.newOwnerRecoveryCode();
    this.notifyOwner("security", "Owner recovery was completed on this account.");
    await this.audit("staff:Owner", "owner:recovered", null, "Owner access recovered after the waiting period");
    return { me: this.me(session.accountId), ownerRecoveryCode: code };
  }

  // ------------------------------------------------------------------ moderation center

  overview(session: Session): Record<string, unknown> {
    this.requireModerator(session);
    const count = (q: string, ...p: unknown[]) => num(this.sql.exec<Row>(q, ...p)[0], "n");
    const now = this.clock.now();
    return {
      pendingReports: count(`select count(*) as n from reports where status = 'open'`),
      urgentReports: count(`select count(*) as n from reports where status = 'open' and priority = 0`),
      activeMembers: count(`select count(*) as n from accounts where status != 'deleted' and last_post_at > ?`, now - 30 * DAY),
      suspended: count(`select count(*) as n from accounts where status in ('suspended', 'protective')`),
      banned: count(`select count(*) as n from accounts where status = 'banned'`),
      openAppeals: count(`select count(*) as n from appeals where status = 'open'`),
      emergency: this.emergency(),
    };
  }

  listReports(session: Session, status = "open"): Record<string, unknown>[] {
    this.requireModerator(session);
    const rows = this.sql.exec<Row>(
      `select r.id, r.category, r.priority, r.created_at, r.room_id, r.post_id, r.status, a.public_id as target
       from reports r left join accounts a on a.id = r.target_account_id
       where r.status = ? order by r.priority asc, r.created_at asc limit 100`,
      status,
    );
    return rows.map((r) => ({
      id: r.id, category: r.category, urgent: num(r, "priority") === 0, createdAt: r.created_at, roomId: r.room_id,
      postId: r.post_id, status: r.status, target: r.target ? this.publicProfiles([str(r, "target")])[0] ?? null : null,
    }));
  }

  /** Report detail: the reported context and the member's enforcement summary. No private account data. */
  async reportDetail(session: Session, reportId: string): Promise<Record<string, unknown>> {
    this.requireModerator(session);
    const r = this.sql.exec<Row>(`select * from reports where id = ?`, reportId)[0];
    if (!r) throw new ApiError(404, "report", "Report not found.");
    const targetId = r.target_account_id as string | null;
    const others = targetId ? num(this.sql.exec<Row>(`select count(*) as n from reports where target_account_id = ? and id != ?`, targetId, reportId)[0], "n") : 0;
    const evidenceJson = (r.evidence as string | null) ?? null;
    const items = evidenceJson ? (JSON.parse(evidenceJson) as { author: string }[]) : [];
    // Every time staff open reported content it is recorded in the audit log (owner included).
    await this.audit(this.actorOf(session), "report:view", reportId, "Viewed reported content", { messages: items.length });
    const authors = [...new Set(items.map((i) => i.author))];
    return {
      id: r.id, category: r.category, urgent: num(r, "priority") === 0, createdAt: r.created_at, status: r.status,
      roomId: r.room_id, postId: r.post_id, excerpt: r.excerpt, note: r.note, resolution: r.resolution,
      evidence: items,
      evidenceAuthors: this.publicProfiles(authors),
      evidenceIntact: evidenceJson ? await this.evidenceIntact(reportId, evidenceJson, (r.evidence_mac as string | null) ?? null) : null,
      target: targetId ? this.publicProfiles([this.publicIdOf(targetId)])[0] : null,
      targetActiveStrikes: targetId ? this.activeStrikes(targetId) : 0,
      targetOtherReports: others,
      suggestion: targetId ? this.ladderSuggestion(targetId) : null,
    };
  }

  /**
   * Decides a report. Nothing is permanent without confirmation; bans require confirm=true and
   * a human decision (never keywords or report counts). Strikes are counted once per incident.
   * A dismissed or rejected report never counts against the member.
   */
  async decideReport(session: Session, reportId: string, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    this.requireModerator(session);
    const report = this.sql.exec<Row>(`select * from reports where id = ?`, reportId)[0];
    if (!report) throw new ApiError(404, "report", "Report not found.");
    const open = str(report, "status") === "open" || (str(report, "status") === "escalated" && session.role === "owner");
    if (!open) throw new ApiError(409, "decided", "This report was already handled.");
    const decision = input.decision;
    const allowed = ["dismiss", "remove", "warn", "mute", "suspend", "protective", "ban"];
    if (typeof decision !== "string" || !allowed.includes(decision)) throw new ApiError(400, "decision", "Choose an action.");
    if ((decision === "ban" || decision === "suspend" || decision === "protective") && input.confirm !== true) {
      throw new ApiError(400, "confirm", "Confirm this action.");
    }
    if (decision === "ban") this.requireFresh(session);
    const rule = typeof input.rule === "string" ? input.rule.slice(0, 80) : str(report, "category");
    const reason = typeof input.reason === "string" && input.reason.trim() ? input.reason.trim().slice(0, 300) : rule;
    const severity = input.severity === "serious" ? "serious" : "ordinary";
    const targetId = report.target_account_id as string | null;
    const now = this.clock.now();
    const result: Record<string, unknown> = { removePost: false };
    // Reports about staff go to the owner, so staff can't be acted on by peers (and moderators
    // learn nothing about who is staff: the reply is the same "sent for review").
    if (decision !== "dismiss" && targetId && this.roleOf(targetId) !== "member" && session.role !== "owner") {
      this.sql.exec(`update reports set status = 'escalated' where id = ?`, reportId);
      this.notifyOwner("escalations", "A report needs the owner's review");
      await this.audit(this.actorOf(session), "report:escalate", reportId, reason);
      return { removePost: false, escalated: true, roomId: report.room_id, postId: report.post_id };
    }

    if (decision !== "dismiss" && targetId) {
      // One strike per incident: the reported post, or the report itself when there's no post.
      const incident = (report.post_id as string | null) ?? `report:${reportId}`;
      const already = this.sql.exec<Row>(`select id from strikes where account_id = ? and incident = ?`, targetId, incident)[0];
      if (!already) {
        this.sql.exec(
          `insert into strikes(id, account_id, incident, severity, rule, created_at, expires_at) values (?, ?, ?, ?, ?, ?, ?)`,
          randomId(), targetId, incident, severity, rule, now, severity === "serious" ? null : now + this.config.strikeExpiryMs,
        );
      }
      if (decision !== "remove") {
        const durations: Record<string, number | null> = {
          warn: null, mute: this.config.ladder.find((s) => s.action === "mute")?.durationMs ?? DAY,
          suspend: this.config.ladder.find((s) => s.action === "suspend")?.durationMs ?? 7 * DAY, protective: null, ban: null,
        };
        const custom = typeof input.durationMs === "number" && input.durationMs > 0 ? Math.min(input.durationMs, 365 * DAY) : null;
        result.actionId = await this.applyAction(targetId, decision, custom ?? durations[decision], reason, rule, this.actorOf(session), reportId);
      }
    }
    if (decision !== "dismiss" && report.post_id) result.removePost = true;
    this.sql.exec(
      `update reports set status = ?, resolved_at = ?, resolution = ?, resolved_by = ?, serious = ? where id = ?`,
      decision === "dismiss" ? "dismissed" : "actioned", now, decision, this.actorOf(session), severity === "serious" && decision !== "dismiss" ? 1 : 0, reportId,
    );
    // Other open reports about the same post are closed together (same incident).
    if (report.post_id) {
      this.sql.exec(
        `update reports set status = ?, resolved_at = ?, resolution = ?, resolved_by = ?, serious = ? where post_id = ? and status = 'open'`,
        decision === "dismiss" ? "dismissed" : "actioned", now, `${decision} (same incident)`, this.actorOf(session), severity === "serious" && decision !== "dismiss" ? 1 : 0, report.post_id,
      );
    }
    await this.audit(this.actorOf(session), `report:${decision}`, reportId, reason, { rule, severity });
    return { ...result, roomId: report.room_id, postId: report.post_id };
  }

  memberSearch(session: Session, q: unknown): Record<string, unknown>[] {
    this.requireModerator(session);
    if (typeof q !== "string" || q.trim().length < 2) return [];
    const key = handleKey(q.trim().replace(/^@/, "")).replace(/[\\%_]/g, (c) => `\\${c}`);
    const rows = this.sql.exec<Row>(
      `select public_id, handle, avatar, status from accounts where handle_key like ? escape '\\' and status != 'deleted' limit 30`,
      `${key}%`,
    );
    return rows.map((r) => ({ id: r.public_id, handle: r.handle, avatar: r.avatar, status: r.status }));
  }

  memberDetail(session: Session, publicId: string): Record<string, unknown> {
    this.requireModerator(session);
    const id = this.accountIdFor(publicId);
    const row = this.sql.exec<Row>(`select public_id, handle, avatar, status, status_until, role, created_at from accounts where id = ?`, id)[0];
    const history = this.sql.exec<Row>(
      `select id, kind, reason, rule, created_at, until, reversed from actions where account_id = ? order by created_at desc limit 50`, id,
    );
    return {
      id: row.public_id, handle: row.handle, avatar: row.avatar, status: row.status, statusUntil: row.status_until,
      role: session.role === "owner" ? row.role : "member", joined: row.created_at,
      invite: this.inviteSummary(id),
      activeStrikes: this.activeStrikes(id), suggestion: this.ladderSuggestion(id),
      history: history.map((h) => ({ id: h.id, kind: h.kind, reason: h.reason, rule: h.rule, at: h.created_at, until: h.until, reversed: num(h, "reversed") === 1 })),
    };
  }

  /** Direct action on a member (outside a report). Same confirmation rules. */
  async actOnMember(session: Session, publicId: string, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    this.requireModerator(session);
    const id = this.accountIdFor(publicId);
    const target = this.sql.exec<Row>(`select role from accounts where id = ?`, id)[0];
    if (str(target, "role") === "owner") throw new ApiError(403, "forbidden", "That needs the owner's review.");
    if (str(target, "role") !== "member" && session.role !== "owner") {
      this.notifyOwner("escalations", "A moderator asked for a review of a member");
      await this.audit(this.actorOf(session), "member:escalate", null, "Sent for owner review");
      return { ...this.memberDetail(session, publicId), escalated: true };
    }
    if (input.action === "ban") this.requireFresh(session);
    const kind = input.action;
    if (kind === "lift") {
      this.sql.exec(`update accounts set status = 'active', status_until = null, status_reason = null where id = ?`, id);
      await this.audit(this.actorOf(session), "action:lift", publicId, typeof input.reason === "string" ? input.reason : "Restriction lifted");
      return this.memberDetail(session, publicId);
    }
    if (typeof kind !== "string" || !["warn", "mute", "suspend", "protective", "ban"].includes(kind)) throw new ApiError(400, "decision", "Choose an action.");
    if (kind !== "warn" && kind !== "mute" && input.confirm !== true) throw new ApiError(400, "confirm", "Confirm this action.");
    const reason = typeof input.reason === "string" && input.reason.trim() ? input.reason.trim().slice(0, 300) : "Community rules";
    const custom = typeof input.durationMs === "number" && input.durationMs > 0 ? Math.min(input.durationMs, 365 * DAY) : null;
    const defaults: Record<string, number | null> = { warn: null, mute: DAY, suspend: 7 * DAY, protective: null, ban: null };
    await this.applyAction(id, kind, custom ?? defaults[kind], reason, typeof input.rule === "string" ? input.rule.slice(0, 80) : null, this.actorOf(session), null);
    return this.memberDetail(session, publicId);
  }

  // ------------------------------------------------------------------ appeals

  myActions(session: Session): Record<string, unknown>[] {
    const rows = this.sql.exec<Row>(
      `select a.id, a.kind, a.reason, a.rule, a.created_at, a.until, a.reversed, p.status as appeal
       from actions a left join appeals p on p.action_id = a.id where a.account_id = ? order by a.created_at desc limit 50`,
      session.accountId,
    );
    return rows.map((r) => ({ id: r.id, kind: r.kind, reason: r.reason, rule: r.rule, at: r.created_at, until: r.until, reversed: num(r, "reversed") === 1, appeal: r.appeal ?? null }));
  }

  /** Appeals work even while suspended (only Community is restricted, never the rest of the app). */
  fileAppeal(session: Session, actionId: unknown, text: unknown): void {
    const action = typeof actionId === "string" ? this.sql.exec<Row>(`select id from actions where id = ? and account_id = ?`, actionId, session.accountId)[0] : undefined;
    if (!action) throw new ApiError(404, "action", "Nothing to appeal.");
    let body: string;
    try {
      body = this.censorText(cleanText(typeof text === "string" ? text : "", this.config.limits.appealChars));
    } catch {
      throw new ApiError(400, "too_long", "Keep your appeal under 1000 characters.");
    }
    if (!body) throw new ApiError(400, "empty", "Tell us why this should be reviewed.");
    if (this.sql.exec<Row>(`select 1 from appeals where action_id = ?`, actionId)[0]) throw new ApiError(409, "appealed", "You've already appealed this.");
    this.sql.exec(`insert into appeals(id, account_id, action_id, text, created_at) values (?, ?, ?, ?, ?)`, randomId(), session.accountId, actionId, body, this.clock.now());
    this.notifyStaff("appeals", "New appeals waiting for review");
  }

  listAppeals(session: Session): Record<string, unknown>[] {
    this.requireModerator(session);
    const rows = this.sql.exec<Row>(
      `select p.id, p.text, p.created_at, x.kind, x.reason, x.rule, x.created_at as action_at, a.public_id
       from appeals p join actions x on x.id = p.action_id join accounts a on a.id = p.account_id
       where p.status = 'open' order by p.created_at asc limit 100`,
    );
    return rows.map((r) => ({
      id: r.id, text: r.text, at: r.created_at, action: { kind: r.kind, reason: r.reason, rule: r.rule, at: r.action_at },
      member: this.publicProfiles([str(r, "public_id")])[0],
    }));
  }

  /** Upholding keeps the action. Reversing undoes it and removes its strike. */
  async decideAppeal(session: Session, appealId: string, input: Record<string, unknown>): Promise<void> {
    this.requireModerator(session);
    const appeal = this.sql.exec<Row>(`select * from appeals where id = ? and status = 'open'`, appealId)[0];
    if (!appeal) throw new ApiError(404, "appeal", "Appeal not found.");
    const reverse = input.decision === "reverse";
    if (!reverse && input.decision !== "uphold") throw new ApiError(400, "decision", "Uphold or reverse.");
    const now = this.clock.now();
    this.sql.exec(
      `update appeals set status = ?, decided_at = ?, decision = ?, decided_by = ? where id = ?`,
      reverse ? "reversed" : "upheld", now, typeof input.note === "string" ? input.note.slice(0, 300) : null, this.actorOf(session), appealId,
    );
    if (reverse) {
      const action = this.sql.exec<Row>(`select * from actions where id = ?`, str(appeal, "action_id"))[0];
      this.sql.exec(`update actions set reversed = 1 where id = ?`, action.id);
      if (action.report_id) {
        const report = this.sql.exec<Row>(`select post_id from reports where id = ?`, action.report_id)[0];
        const incident = (report?.post_id as string | null) ?? `report:${action.report_id}`;
        this.sql.exec(`update strikes set reversed = 1 where account_id = ? and incident = ?`, action.account_id, incident);
      }
      const current = this.sql.exec<Row>(`select status from accounts where id = ?`, action.account_id)[0];
      if (current && str(current, "status") !== "deleted") {
        this.sql.exec(`update accounts set status = 'active', status_until = null, status_reason = null where id = ?`, action.account_id);
      }
    }
    await this.audit(this.actorOf(session), `appeal:${reverse ? "reverse" : "uphold"}`, appealId, typeof input.note === "string" && input.note.trim() ? input.note : reverse ? "Appeal accepted" : "Appeal declined");
  }

  // ------------------------------------------------------------------ owner tools

  /**
   * Appoints or removes a moderator. Appointing returns a one-time enrollment code (valid 24
   * hours) that the owner passes on privately; the new moderator needs it to enroll a passkey.
   * Audit records name the staff alias, never the member's username or public id.
   */
  async setRole(session: Session, publicId: string, role: unknown, reason?: string): Promise<{ enrollmentCode: string | null; staffAlias: string | null }> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    if (role !== "member" && role !== "moderator") throw new ApiError(400, "role", "Choose member or moderator.");
    const id = this.accountIdFor(publicId);
    if (id === session.accountId) throw new ApiError(400, "self", "You can't change your own role.");
    if (this.roleOf(id) === "owner") throw new ApiError(403, "forbidden", "You can't change that account.");
    const before = this.staffAliasOf(id);
    this.sql.exec(`update accounts set role = ? where id = ?`, role, id);
    this.sql.exec(`update sessions set elevated_until = 0, fresh_until = 0 where account_id = ?`, id);
    if (role === "member") {
      this.sql.exec(`delete from passkeys where account_id = ?`, id);
      this.sql.exec(`delete from enrollments where account_id = ?`, id);
      this.sql.exec(`update accounts set staff_alias = null where id = ?`, id);
      await this.audit(this.actorOf(session), "role:member", `staff:${before}`, reason ?? "Moderator role removed by the owner");
      return { enrollmentCode: null, staffAlias: null };
    }
    this.assignStaffAlias(id, false);
    const code = await this.newEnrollment(id);
    await this.audit(this.actorOf(session), "role:moderator", `staff:${this.staffAliasOf(id)}`, reason ?? "Moderator appointed by the owner");
    return { enrollmentCode: code, staffAlias: this.staffAliasOf(id) };
  }

  private async newEnrollment(accountId: string): Promise<string> {
    const code = this.newCode(4);
    this.sql.exec(`delete from enrollments where account_id = ?`, accountId);
    this.sql.exec(`insert into enrollments(code_hash, account_id, expires_at) values (?, ?, ?)`, await this.codeHash(code), accountId, this.clock.now() + DAY);
    return code;
  }

  /** Owner resets a moderator's passkeys (lost phone): removes them and issues a new enrollment code. */
  async resetPasskeys(session: Session, publicId: string): Promise<{ enrollmentCode: string }> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    const id = this.accountIdFor(publicId);
    if (this.roleOf(id) !== "moderator") throw new ApiError(400, "role", "Only moderators' passkeys can be reset here.");
    this.sql.exec(`delete from passkeys where account_id = ?`, id);
    this.revokeAll(id);
    const code = await this.newEnrollment(id);
    await this.audit(this.actorOf(session), "staff:passkeys_reset", `staff:${this.staffAliasOf(id)}`, "Moderator passkeys reset by the owner");
    return { enrollmentCode: code };
  }

  /** Staff list for the owner (aliases, passkey counts). */
  staffList(session: Session): Record<string, unknown>[] {
    this.requireModerator(session, true);
    return this.sql.exec<Row>(`select id, public_id, handle, role, staff_alias from accounts where role != 'member' and status != 'deleted'`).map((r) => ({
      id: r.public_id, handle: r.handle, role: r.role, alias: r.staff_alias,
      passkeys: num(this.sql.exec<Row>(`select count(*) as n from passkeys where account_id = ?`, str(r, "id"))[0], "n"),
    }));
  }

  getFilters(session: Session): Record<Area, FilterTerms> {
    this.requireModerator(session);
    return { general: this.filters("general"), mature: this.filters("mature") };
  }

  async setFilters(session: Session, area: unknown, terms: unknown): Promise<void> {
    this.requireModerator(session);
    if (area !== "general" && area !== "mature") throw new ApiError(400, "area", "Unknown area.");
    const t = (terms ?? {}) as Record<string, unknown>;
    const clean = (list: unknown) => (Array.isArray(list) ? list : []).filter((x) => typeof x === "string" && x.trim()).map((x) => (x as string).trim().slice(0, 60)).slice(0, 2000);
    this.putSetting(`filters:${area}`, JSON.stringify({ block: clean(t.block), review: clean(t.review) }));
    await this.audit(this.actorOf(session), "filters:update", area, "Filter lists updated", { block: (t.block as unknown[] | undefined)?.length ?? 0, review: (t.review as unknown[] | undefined)?.length ?? 0 });
  }

  async setRoomControls(session: Session, roomId: string, input: Record<string, unknown>): Promise<RoomInfo> {
    this.requireModerator(session);
    this.room(roomId);
    if (typeof input.locked === "boolean") this.sql.exec(`update rooms set locked = ? where id = ?`, input.locked ? 1 : 0, roomId);
    if (typeof input.slowModeMs === "number") {
      this.sql.exec(`update rooms set slow_mode_ms = ? where id = ?`, Math.max(0, Math.min(input.slowModeMs, 10 * 60_000)), roomId);
    }
    await this.audit(this.actorOf(session), "room:controls", roomId, typeof input.reason === "string" ? input.reason : "Room controls changed", { locked: typeof input.locked === "boolean" ? input.locked : null, slowModeMs: typeof input.slowModeMs === "number" ? input.slowModeMs : null });
    return this.room(roomId);
  }

  /** Emergency switch: owner only, confirmed. Signs everyone else out; the rest of MugiVerse is unaffected. */
  async setEmergency(session: Session, on: unknown, confirm: unknown, reason?: string): Promise<void> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    if (typeof on !== "boolean" || confirm !== true) throw new ApiError(400, "confirm", "Confirm this action.");
    this.putSetting("emergency", on ? "1" : "0");
    if (on) this.sql.exec(`delete from sessions where account_id != ?`, session.accountId);
    await this.audit(this.actorOf(session), on ? "emergency:on" : "emergency:off", null, reason ?? "Emergency switch");
  }

  // ------------------------------------------------------------------ Mature Community (18+ by declaration)

  /**
   * Age assurance level per area. "declaration" (default): the neutral age question at sign-up,
   * plus, for Mature, a separate 18+ confirmation. "stronger": a stronger check is required; none
   * is built yet, so that area stays closed (new sign-ups, or Mature access) until one is.
   */
  ageAssurance(): { general: "declaration" | "stronger"; mature: "declaration" | "stronger" } {
    const raw = this.setting("age_assurance");
    const fallback = { general: "declaration", mature: "declaration" } as const;
    if (!raw) return fallback;
    try {
      const parsed = JSON.parse(raw) as Record<string, unknown>;
      return {
        general: parsed.general === "stronger" ? "stronger" : "declaration",
        mature: parsed.mature === "stronger" ? "stronger" : "declaration",
      };
    } catch {
      return fallback;
    }
  }

  async setAgeAssurance(session: Session, input: Record<string, unknown>): Promise<{ general: string; mature: string }> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    const next = { ...this.ageAssurance() };
    for (const area of ["general", "mature"] as const) {
      const v = input[area];
      if (v === "declaration" || v === "stronger") next[area] = v;
      else if (v !== undefined) throw new ApiError(400, "bad_value", "Choose declaration or stronger.");
    }
    this.putSetting("age_assurance", JSON.stringify(next));
    await this.audit(this.actorOf(session), "age_assurance:update", null, `Age assurance: general ${next.general}, mature ${next.mature}`);
    return next;
  }

  /**
   * Mature access needs all of: the member's own 18+ confirmation for Mature, an account at least
   * 7 days old, no active restriction (mute, suspension or ban), and Mature not switched to
   * "stronger" checks. Nothing about the person is collected for this.
   */
  matureCheck(row: Row, now: number): { eligible: boolean; confirmed: boolean; missing: string[]; availableAt: number | null } {
    const missing: string[] = [];
    const confirmed = row.mature_confirmed_at != null;
    const availableAt = num(row, "created_at") + this.config.matureMinAccountAgeMs;
    if (this.ageAssurance().mature === "stronger") missing.push("stronger_check");
    if (now < availableAt) missing.push("account_age");
    let status = str(row, "status");
    if ((status === "muted" || status === "suspended") && row.status_until != null && num(row, "status_until") <= now) status = "active";
    if (status !== "active") missing.push("restricted");
    if (!confirmed) missing.push("confirmation");
    return { eligible: missing.length === 0, confirmed, missing, availableAt: now < availableAt ? availableAt : null };
  }

  /** The member confirms they are 18+ and want Mature Community. Their answer is the only thing stored (a time). */
  confirmMature(session: Session, input: Record<string, unknown>): Record<string, unknown> {
    if (input.adult !== true || input.understood !== true) throw new ApiError(400, "confirm", "Confirm that you're 18 or older and agree to the Mature rules.");
    const row = this.sql.exec<Row>(`select * from accounts where id = ?`, session.accountId)[0];
    const check = this.matureCheck({ ...row, mature_confirmed_at: 1 }, this.clock.now());
    if (!check.eligible) throw new ApiError(403, "mature_unavailable", "Mature Community isn't available to this account yet.", { missing: check.missing, availableAt: check.availableAt });
    this.sql.exec(`update accounts set mature_confirmed_at = ? where id = ?`, this.clock.now(), session.accountId);
    return this.me(session.accountId);
  }

  leaveMature(session: Session): Record<string, unknown> {
    this.sql.exec(`update accounts set mature_confirmed_at = null where id = ?`, session.accountId);
    this.sql.exec(`delete from follows where account_id = ? and room_id in (select id from rooms where area = 'mature')`, session.accountId);
    return this.me(session.accountId);
  }

  // ------------------------------------------------------------------ Watch Party (private, invite-only)

  /** Rooms and party chats share the same chat rules. A party's chat id is "party:<id>". */
  roomFor(session: Session, roomId: string): RoomInfo {
    if (roomId.startsWith("conv:")) return this.conversationRoom(session, roomId);
    if (!roomId.startsWith("party:")) return this.room(roomId);
    const party = this.partyRow(roomId.slice(6));
    // Members only (staff reach party messages through reports, never by browsing).
    this.requirePartyMember(session, party);
    return {
      id: roomId, kind: "party", area: str(party, "area") as Area, mediaKey: str(party, "media_key"), mediaType: str(party, "media_type"),
      title: str(party, "title"), locked: false, slowModeMs: 0, followers: "<10", recentlyActive: true, system: false,
    };
  }

  /** For report checks: the room (or party chat) the reporter can see. */
  openRoom(session: Session, roomId: string): RoomInfo {
    const room = this.roomFor(session, roomId);
    this.requireRoomAccess(session, room);
    return room;
  }

  partyRow(partyId: string): Row {
    const row = this.sql.exec<Row>(`select * from parties where id = ?`, partyId)[0];
    if (!row || row.ended_at != null) throw new ApiError(404, "party", "This party has ended or doesn't exist.");
    return row;
  }

  private requirePartyMember(session: Session, party: Row): void {
    const m = this.sql.exec<Row>(`select kicked, left_at from party_members where party_id = ? and account_id = ?`, str(party, "id"), session.accountId)[0];
    if (!m || num(m, "kicked") === 1 || m.left_at != null) throw new ApiError(404, "party", "This party has ended or doesn't exist.");
  }

  partyMembers(partyId: string): Row[] {
    return this.sql.exec<Row>(
      `select a.public_id, m.account_id, m.joined_at from party_members m join accounts a on a.id = m.account_id
       where m.party_id = ? and m.kicked = 0 and m.left_at is null and a.status != 'deleted' order by m.joined_at asc`, partyId,
    );
  }

  /** What members see: public ids only (names and avatars come from public profiles). */
  partyInfo(session: Session, partyId: string): Record<string, unknown> {
    const party = this.partyRow(partyId);
    this.requirePartyMember(session, party);
    const members = this.partyMembers(partyId).map((m) => str(m, "public_id"));
    const host = this.sql.exec<Row>(`select public_id from accounts where id = ?`, str(party, "host_account_id"))[0];
    return {
      id: partyId, roomId: `party:${partyId}`, area: party.area, mediaKey: party.media_key, mediaType: party.media_type, title: party.title,
      host: host ? str(host, "public_id") : null, members, profiles: this.publicProfiles(members), locked: num(party, "locked") === 1,
      maxMembers: this.config.party.maxMembers, youAreHost: str(party, "host_account_id") === session.accountId,
      scheduledAt: party.scheduled_at ?? null,
      invited: this.publicProfiles(this.sql.exec<Row>(`select a.public_id from party_invites i join accounts a on a.id = i.account_id where i.party_id = ?`, partyId).map((r) => str(r, "public_id"))),
    };
  }

  /**
   * Starts a private party for a public title. The invitation code is shown to the host once;
   * only its hash is stored. Private (Secret Library) and local titles can't be used: the app
   * only offers parties for public catalog ids, and the server accepts nothing else.
   */
  async createParty(session: Session, input: Record<string, unknown>): Promise<{ party: Record<string, unknown>; code: string; episode: { season: number; episode: number } | null }> {
    this.requireFeature("watchParty");
    this.requireWritable(session);
    this.requireCapacity("conserve");
    if (session.status !== "active") throw new ApiError(403, "restricted", "You can't start a party while your account is restricted.");
    const mediaKey = typeof input.mediaKey === "string" ? input.mediaKey : "";
    // the apps call shows "series"; it was refused here, so parties only worked for movies
    const mediaType = input.mediaType === "series" ? "tv" : typeof input.mediaType === "string" ? input.mediaType : "";
    if (!validMediaKey(mediaKey) || !(MEDIA_TYPES as readonly string[]).includes(mediaType)) throw new ApiError(400, "media", "Watch Parties are only for titles from the public catalog.");
    const area: Area = input.area === "mature" && !this.config.privateOnly ? "mature" : "general";
    // Scheduled parties: up to two weeks ahead. Invitations go to friends only.
    let scheduledAt: number | null = null;
    if (input.scheduledAt !== undefined && input.scheduledAt !== null) {
      const at = Number(input.scheduledAt);
      if (!Number.isFinite(at) || at < this.clock.now() - 60_000 || at > this.clock.now() + 14 * DAY) throw new ApiError(400, "schedule", "Choose a time within the next two weeks.");
      scheduledAt = Math.round(at);
    }
    const invitees = input.invite === undefined ? [] : this.partyInvitees(session, input.invite, 1);
    if (area === "mature" && !session.matureEligible) throw new ApiError(403, "mature", "Mature parties need Mature Community access.");
    if (typeof input.title !== "string" || this.hate().nameProblem(input.title) === "censor") throw new ApiError(400, "title", "That title isn't allowed.");
    const title = this.checkUserText(input.title, area, 120).text.replace(/\n/g, " ");
    if (!this.rate(`parties:${session.accountId}`, DAY, this.config.party.perDay)) throw new ApiError(429, "slow_down", "You've started a lot of parties today.");
    const now = this.clock.now();
    // Free-plan safeguards: new parties stop early (running parties carry on, and nothing else in
    // MugiVerse depends on Community).
    const full = new ApiError(503, "party_capacity", "Watch Party is full for today to stay within its free limits. Try again tomorrow.", { level: "conserve" });
    if (this.loadLevel().ratio >= this.config.party.stopNewAt) throw full;
    if (this.activePartyCount() >= this.config.party.maxActive) throw full;
    if ((this.usageToday().party_starts ?? 0) >= this.config.party.startsPerDay) throw full;
    // One active party per host keeps things simple (and cheap).
    for (const old of this.sql.exec<Row>(`select id from parties where host_account_id = ? and ended_at is null`, session.accountId)) {
      this.sql.exec(`update parties set ended_at = ? where id = ?`, now, str(old, "id"));
    }
    const id = randomId();
    const code = this.newCode(3);
    this.sql.exec(
      `insert into parties(id, host_account_id, code_hash, area, media_key, media_type, title, created_at, scheduled_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id, session.accountId, await this.codeHash(code), area, mediaKey, mediaType, title, now, scheduledAt,
    );
    this.sql.exec(`insert into party_members(party_id, account_id, joined_at) values (?, ?, ?)`, id, session.accountId, now);
    for (const friend of invitees) {
      this.sql.exec(`insert or ignore into party_invites(party_id, account_id, invited_by, created_at) values (?, ?, ?, ?)`, id, friend, session.accountId, now);
    }
    this.pushPartyInvite(session, id, invitees);
    this.count("party_starts");
    const season = Number.isInteger(input.season) ? (input.season as number) : null;
    const ep = Number.isInteger(input.episode) ? (input.episode as number) : null;
    const episode = season !== null && ep !== null && season >= 0 && season <= 200 && ep >= 0 && ep <= 5000 ? { season, episode: ep } : null;
    return { party: this.partyInfo(session, id), code, episode };
  }

  /** Joins with a private invitation code. */
  async joinParty(session: Session, code: unknown): Promise<Record<string, unknown>> {
    if (this.emergency()) throw new ApiError(503, "paused", "Community is paused right now.");
    this.requireFeature("watchParty");
    if (["suspended", "protective", "banned"].includes(session.status)) throw new ApiError(403, "suspended", "Your Community account is suspended.");
    if (!this.rate(`party_join:${session.accountId}`, HOUR, 20)) throw new ApiError(429, "slow_down", "Too many attempts. Try again later.");
    const party = this.sql.exec<Row>(`select * from parties where code_hash = ? and ended_at is null`, await this.codeHash(code))[0];
    const nope = new ApiError(404, "party", "That invitation isn't valid, or the party is full or has ended.");
    if (!party) throw nope;
    const id = str(party, "id");
    const existing = this.sql.exec<Row>(`select kicked from party_members where party_id = ? and account_id = ?`, id, session.accountId)[0];
    if (existing && num(existing, "kicked") === 1) throw nope;
    if (str(party, "area") === "mature" && !session.matureEligible) throw nope;
    if (!existing || existing.left_at != null) {
      if (num(party, "locked") === 1) throw new ApiError(403, "locked", "The host has locked this party.");
      if (this.partyMembers(id).length >= this.config.party.maxMembers) throw nope;
    }
    // People who blocked each other aren't put in the same private party.
    const host = this.sql.exec<Row>(`select public_id from accounts where id = ?`, str(party, "host_account_id"))[0];
    const blocked = this.sql.exec<Row>(
      `select 1 from blocks where kind = 'block' and ((account_id = ? and target_public_id = ?) or (account_id = ? and target_public_id = ?))`,
      session.accountId, str(host, "public_id"), str(party, "host_account_id"), session.publicId,
    )[0];
    if (blocked) throw nope;
    // Friends only: a code passed outside MugiVerse doesn't let strangers in.
    if (this.config.privateOnly && str(party, "host_account_id") !== session.accountId && !this.areFriends(session.accountId, str(party, "host_account_id"))) throw nope;
    this.sql.exec(`delete from party_invites where party_id = ? and account_id = ?`, id, session.accountId);
    this.sql.exec(
      `insert into party_members(party_id, account_id, joined_at) values (?, ?, ?) on conflict(party_id, account_id) do update set left_at = null`,
      id, session.accountId, this.clock.now(),
    );
    return this.partyInfo(session, id);
  }

  /** Parties still open (an idle party ends itself after 12 hours; anything older is stale). */
  activePartyCount(): number {
    const now = this.clock.now();
    // Scheduled parties count from an hour before they start.
    return num(this.sql.exec<Row>(
      `select count(*) as n from parties where ended_at is null and coalesce(scheduled_at, created_at) > ? and coalesce(scheduled_at, 0) < ?`, now - DAY, now + HOUR,
    )[0], "n");
  }

  myParties(session: Session): Record<string, unknown>[] {
    return this.sql.exec<Row>(
      `select p.id from parties p join party_members m on m.party_id = p.id
       where m.account_id = ? and m.kicked = 0 and m.left_at is null and p.ended_at is null order by p.created_at desc`, session.accountId,
    ).map((r) => this.partyInfo(session, str(r, "id")));
  }

  /**
   * Leaving. If the host leaves, the longest-present member becomes host; an empty party ends.
   * Returns what the party object must be told.
   */
  leaveParty(session: Session, partyId: string): { newHost: string | null; ended: boolean } {
    const party = this.partyRow(partyId);
    this.requirePartyMember(session, party);
    this.sql.exec(`update party_members set left_at = ? where party_id = ? and account_id = ?`, this.clock.now(), partyId, session.accountId);
    if (str(party, "host_account_id") !== session.accountId) return { newHost: null, ended: false };
    const next = this.partyMembers(partyId)[0];
    if (!next) {
      this.sql.exec(`update parties set ended_at = ? where id = ?`, this.clock.now(), partyId);
      return { newHost: null, ended: true };
    }
    this.sql.exec(`update parties set host_account_id = ? where id = ?`, str(next, "account_id"), partyId);
    return { newHost: str(next, "public_id"), ended: false };
  }

  /** Host controls: lock/unlock, remove someone, hand over host, new invitation code, end. */
  async partyHostAction(session: Session, partyId: string, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    const party = this.partyRow(partyId);
    if (str(party, "host_account_id") !== session.accountId) throw new ApiError(403, "not_host", "Only the host can do that.");
    const now = this.clock.now();
    const target = typeof input.publicId === "string" ? this.sql.exec<Row>(`select id, public_id from accounts where public_id = ?`, input.publicId)[0] : undefined;
    switch (input.action) {
      case "lock":
      case "unlock":
        this.sql.exec(`update parties set locked = ? where id = ?`, input.action === "lock" ? 1 : 0, partyId);
        return { ok: true };
      case "kick":
        if (!target || str(target, "id") === session.accountId) throw new ApiError(400, "member", "Choose a member.");
        this.sql.exec(`update party_members set kicked = 1 where party_id = ? and account_id = ?`, partyId, str(target, "id"));
        return { kicked: str(target, "public_id") };
      case "transfer": {
        if (!target || !this.partyMembers(partyId).some((m) => str(m, "account_id") === str(target, "id"))) throw new ApiError(400, "member", "Choose someone in the party.");
        this.sql.exec(`update parties set host_account_id = ? where id = ?`, str(target, "id"), partyId);
        return { newHost: str(target, "public_id") };
      }
      case "new_code": {
        const code = this.newCode(3);
        this.sql.exec(`update parties set code_hash = ? where id = ?`, await this.codeHash(code), partyId);
        return { code };
      }
      case "end":
        this.sql.exec(`update parties set ended_at = ? where id = ?`, now, partyId);
        return { ended: true };
      default:
        throw new ApiError(400, "action", "Unknown action.");
    }
  }

  /** WebSocket access check: member of an active party. */
  async partyAccess(token: string | null, partyId: string): Promise<{ publicId: string; area: string }> {
    const session = await this.authenticate(token);
    this.requireFeature("watchParty");
    if (["suspended", "protective", "banned"].includes(session.status)) throw new ApiError(403, "suspended", "Your Community account is suspended.");
    const party = this.partyRow(partyId);
    this.requirePartyMember(session, party);
    if (str(party, "area") === "mature" && !session.matureEligible) throw new ApiError(404, "party", "This party has ended or doesn't exist.");
    return { publicId: session.publicId, area: str(party, "area") };
  }

  /** Called by the party object when it ends by itself (nobody connected for 12 hours). */
  partyEnded(partyId: string): void {
    this.sql.exec(`update parties set ended_at = ? where id = ? and ended_at is null`, this.clock.now(), partyId);
  }

  /** Staff can end a party that a report shows is breaking the rules. */
  async staffEndParty(session: Session, partyId: string, reason?: string): Promise<void> {
    this.requireModerator(session);
    this.partyRow(partyId);
    this.sql.exec(`update parties set ended_at = ? where id = ?`, this.clock.now(), partyId);
    await this.audit(this.actorOf(session), "party:end", `party:${partyId}`, reason ?? "Party ended by staff");
  }

  // ------------------------------------------------------------------ hate-speech filter (owner-managed terms)

  private hateCache: { key: string; filter: HateFilter } | null = null;

  /** The active filter: built-in hashed terms plus the owner's terms and allow-list. Can't be switched off. */
  hate(): HateFilter {
    const key = `${this.setting("hate_terms") ?? ""}|${this.setting("hate_allow") ?? ""}`;
    if (this.hateCache?.key === key) return this.hateCache.filter;
    const parse = <T,>(raw: string | null, fallback: T): T => {
      try {
        return raw ? (JSON.parse(raw) as T) : fallback;
      } catch {
        return fallback;
      }
    };
    const filter = new HateFilter(parse<HateTerm[]>(this.setting("hate_terms"), []), parse<string[]>(this.setting("hate_allow"), []));
    this.hateCache = { key, filter };
    return filter;
  }

  /** Owner view: their own terms and allow-list in plain text; built-in terms only as a count. */
  getHateTerms(session: Session): Record<string, unknown> {
    this.requireModerator(session, true);
    const parse = (raw: string | null) => {
      try {
        return raw ? JSON.parse(raw) : [];
      } catch {
        return [];
      }
    };
    return {
      custom: parse(this.setting("hate_terms")),
      allow: parse(this.setting("hate_allow")),
      builtIn: this.hate().size - (parse(this.setting("hate_terms")) as unknown[]).length,
      languages: ["en", "es"],
    };
  }

  /** Adds, removes or changes the owner's terms and allow-list. Takes effect immediately (no app update). */
  async setHateTerms(session: Session, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    this.requireModerator(session, true);
    const terms = (Array.isArray(input.custom) ? input.custom : []).slice(0, 2000).map((x) => x as Record<string, unknown>);
    const custom: HateTerm[] = [];
    for (const t of terms) {
      const term = typeof t.term === "string" ? t.term.trim().slice(0, 60) : "";
      const tier: HateTier = t.tier === "review" ? "review" : "censor";
      const lang = typeof t.lang === "string" && /^[a-z]{2,3}$/.test(t.lang) ? t.lang : "en";
      if (term.length >= 2) custom.push({ term, tier, lang });
    }
    const allow = (Array.isArray(input.allow) ? input.allow : []).filter((x): x is string => typeof x === "string").map((x) => x.trim().slice(0, 60)).filter((x) => x.length >= 2).slice(0, 2000);
    // Mandatory protections: never-flag words can't switch off a built-in slur.
    const weakening = allow.filter((w) => HateFilter.weakensBuiltIn(w));
    if (weakening.length) {
      throw new ApiError(400, "protected", "Some never-flag words would switch off built-in hate-speech protections, so they weren't saved.", { refused: weakening });
    }
    this.putSetting("hate_terms", JSON.stringify(custom));
    this.putSetting("hate_allow", JSON.stringify(allow));
    // The audit record has counts only; the words themselves stay out of the permanent record.
    await this.audit(this.actorOf(session), "hate_terms:update", null, "Hate-speech terms updated", { terms: custom.length, allow: allow.length });
    return this.getHateTerms(session);
  }

  /** Lets staff check what the filter would do with a phrase (nothing is stored). */
  testHate(session: Session, text: unknown): Record<string, unknown> {
    this.requireModerator(session);
    if (typeof text !== "string" || text.length > 500) throw new ApiError(400, "text", "Enter up to 500 characters.");
    const result = this.hate().censor(text);
    return { censored: result.text, censoredCount: result.censored, reviewCount: result.review, languages: result.langs, asName: this.hate().nameProblem(text) };
  }

  // ------------------------------------------------------------------ invites (invite-only testing)

  inviteOnly(): boolean {
    return this.setting("invite_only") !== "0";
  }

  /** Checks and uses an invite code at registration. Returns the invite id (or null when not invite-only). */
  private async useInvite(code: unknown): Promise<string | null> {
    if (!this.inviteOnly()) return null;
    if (typeof code !== "string" || !code.trim()) throw new ApiError(403, "invite", "Community is invite-only right now. Enter your invite code.");
    if (!this.rate("invite_attempts", 60_000, 30)) throw new ApiError(429, "slow_down", "Too many attempts. Try again in a minute.");
    // First start: before anyone holds the owner role, the one-time owner claim code also works
    // as the owner's own invite (otherwise nobody could join an invite-only Community).
    if (this.setting("owner_claimed") !== "1" && this.secrets.ownerClaimHash && safeEqual(await sha256Hex(code.trim()), this.secrets.ownerClaimHash)) {
      return "owner-bootstrap";
    }
    const row = this.sql.exec<Row>(`select id, uses_left, expires_at, revoked from invites where code_hash = ?`, await this.codeHash(code))[0];
    if (!row || num(row, "revoked") === 1 || num(row, "uses_left") < 1 || num(row, "expires_at") < this.clock.now()) {
      throw new ApiError(403, "invite", "That invite code isn't valid.");
    }
    this.sql.exec(`update invites set uses_left = uses_left - 1 where id = ?`, str(row, "id"));
    return str(row, "id");
  }

  /** Staff create invite codes (shown once; only a hash is stored). */
  async createInvite(session: Session, input: Record<string, unknown>): Promise<{ id: string; code: string; uses: number; expiresAt: number }> {
    this.requireFeature("registration");
    const owner = session.role === "owner";
    if (owner) {
      this.requireModerator(session, true);
    } else {
      // Members (and moderators, who are ordinary members here) only when the owner allows it.
      this.requireWritable(session);
      const allowed = this.memberInvites();
      if (allowed === 0) throw new ApiError(403, "invites_owner_only", "Only the owner can invite people right now.");
      const used = num(this.sql.exec<Row>(`select count(*) as n from invites where created_by = ? and created_at > ?`, session.accountId, this.clock.now() - 30 * DAY)[0], "n");
      if (used >= allowed) throw new ApiError(429, "invites_used", "You've used your invitations for now.");
    }
    // Closed testing: the inviter confirms the invitee is an adult in an approved US location (nothing else is recorded).
    if (input.adultInApprovedLocation !== true) {
      throw new ApiError(400, "confirm", "Confirm the person is an adult tester in an approved location.");
    }
    const uses = owner ? Math.max(1, Math.min(Number(input.uses) || 1, 10)) : 1;
    const days = Math.max(1, Math.min(Number(input.days) || 7, 30));
    const code = this.newCode(2);
    const id = randomId();
    const expiresAt = this.clock.now() + days * DAY;
    this.sql.exec(
      `insert into invites(id, code_hash, created_by, created_at, expires_at, uses_left) values (?, ?, ?, ?, ?, ?)`,
      id, await this.codeHash(code), session.accountId, this.clock.now(), expiresAt, uses,
    );
    await this.audit(owner ? this.actorOf(session) : "member", "invite:create", id, `Invite for ${uses} ${uses === 1 ? "person" : "people"}`);
    return { id, code, uses, expiresAt };
  }

  listInvites(session: Session): Record<string, unknown>[] {
    this.requireModerator(session);
    return this.sql.exec<Row>(`select i.*, a.staff_alias from invites i left join accounts a on a.id = i.created_by order by i.created_at desc limit 200`).map((r) => ({
      id: r.id, by: r.staff_alias ?? "a member", createdAt: r.created_at, expiresAt: r.expires_at, usesLeft: r.uses_left,
      revoked: num(r, "revoked") === 1,
      joined: num(this.sql.exec<Row>(`select count(*) as n from accounts where invite_id = ?`, str(r, "id"))[0], "n"),
    }));
  }

  async revokeInvite(session: Session, inviteId: string): Promise<void> {
    this.requireModerator(session);
    this.sql.exec(`update invites set revoked = 1 where id = ?`, inviteId);
    await this.audit(this.actorOf(session), "invite:revoke", inviteId, "Invite revoked");
  }

  async setInviteOnly(session: Session, on: unknown): Promise<void> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    if (typeof on !== "boolean") throw new ApiError(400, "bad_value", "Choose on or off.");
    // Opening public sign-up also needs the server operator's setting, so the app alone can't do it.
    if (!on && !this.config.allowPublicSignup) {
      throw new ApiError(403, "public_disabled", "Public sign-up is turned off on the server until the legal review is done.");
    }
    this.putSetting("invite_only", on ? "1" : "0");
    await this.audit(this.actorOf(session), on ? "invite_only:on" : "invite_only:off", null, "Invite-only setting changed");
  }

  /** Which invite an account joined with, and how many others joined with it (to spot ban evasion). */
  private inviteSummary(accountId: string): Record<string, unknown> | null {
    const row = this.sql.exec<Row>(`select invite_id from accounts where id = ?`, accountId)[0];
    const inviteId = row?.invite_id as string | null;
    if (!inviteId) return null;
    const restricted = num(this.sql.exec<Row>(
      `select count(*) as n from accounts where invite_id = ? and id != ? and (status in ('suspended', 'protective', 'banned') or enforcement is not null)`, inviteId, accountId,
    )[0], "n");
    const others = num(this.sql.exec<Row>(`select count(*) as n from accounts where invite_id = ? and id != ?`, inviteId, accountId)[0], "n");
    return { id: inviteId, othersJoined: others, othersRestricted: restricted };
  }

  // ------------------------------------------------------------------ staff notifications (in-app inbox)

  private notifyPrefs(accountId: string): Record<NotifyKind, boolean> {
    const defaults: Record<NotifyKind, boolean> = { urgent: true, reports: true, appeals: true, security: true, escalations: true };
    const raw = this.setting(`notify:${accountId}`);
    if (!raw) return defaults;
    try {
      const parsed = JSON.parse(raw) as Partial<Record<NotifyKind, boolean>>;
      // Security alerts can't be turned off.
      return { ...defaults, ...parsed, security: true };
    } catch {
      return defaults;
    }
  }

  /**
   * Adds an inbox item. Titles are generic: never reported text, usernames or categories.
   * Ordinary items are grouped into one unread line per kind ("4 new reports"); urgent items
   * and security alerts are listed one by one.
   */
  private notify(accountIds: string[], kind: NotifyKind, title: string, groupKey?: string): void {
    const now = this.clock.now();
    const changed: string[] = [];
    for (const accountId of accountIds) {
      if (!this.notifyPrefs(accountId)[kind]) continue;
      const grouped = kind === "reports" || kind === "appeals" || kind === "escalations";
      if (grouped) {
        const open = this.sql.exec<Row>(`select id from notifications where account_id = ? and kind = ? and read_at is null limit 1`, accountId, kind)[0];
        if (open) {
          this.sql.exec(`update notifications set count = count + 1, updated_at = ? where id = ?`, now, str(open, "id"));
          changed.push(accountId);
          continue;
        }
      }
      this.sql.exec(
        `insert or ignore into notifications(id, account_id, kind, group_key, title, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)`,
        randomId(), accountId, kind, groupKey ?? `${kind}:${randomId()}`, title, now, now,
      );
      changed.push(accountId);
    }
    if (changed.length) this.hooks.inboxChanged?.(changed);
  }

  notifyStaff(kind: NotifyKind, title: string, groupKey?: string): void {
    const staff = this.sql.exec<Row>(`select id from accounts where role in ('owner', 'moderator') and status != 'deleted'`).map((r) => str(r, "id"));
    this.notify(staff, kind, title, groupKey);
  }

  notifyOwner(kind: NotifyKind, title: string): void {
    const owner = this.sql.exec<Row>(`select id from accounts where role = 'owner'`).map((r) => str(r, "id"));
    this.notify(owner, kind, title);
  }

  /** The inbox opens without a passkey confirmation (it holds no reported content). */
  inbox(session: Session): Record<string, unknown> {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    const items = this.sql.exec<Row>(`select * from notifications where account_id = ? order by updated_at desc limit 100`, session.accountId);
    return {
      unread: items.filter((r) => r.read_at == null).length,
      items: items.map((r) => ({ id: r.id, kind: r.kind, title: r.title, count: r.count, at: r.updated_at, read: r.read_at != null })),
      prefs: this.notifyPrefs(session.accountId),
    };
  }

  markInboxRead(session: Session, ids: unknown): void {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    const now = this.clock.now();
    if (Array.isArray(ids)) {
      for (const id of ids.slice(0, 200)) if (typeof id === "string") this.sql.exec(`update notifications set read_at = ? where id = ? and account_id = ?`, now, id, session.accountId);
    } else {
      this.sql.exec(`update notifications set read_at = ? where account_id = ? and read_at is null`, now, session.accountId);
    }
  }

  setNotifyPrefs(session: Session, prefs: unknown): Record<NotifyKind, boolean> {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    const input = (prefs ?? {}) as Record<string, unknown>;
    const next = this.notifyPrefs(session.accountId);
    for (const kind of NOTIFY_KINDS) if (kind !== "security" && typeof input[kind] === "boolean") next[kind] = input[kind] as boolean;
    this.putSetting(`notify:${session.accountId}`, JSON.stringify(next));
    return this.notifyPrefs(session.accountId);
  }

  // ------------------------------------------------------------------ approved hashtags

  tagsFor(kind: string): string[] {
    const raw = this.setting("tags");
    if (raw) {
      try {
        const parsed = JSON.parse(raw) as Record<string, string[]>;
        if (Array.isArray(parsed[kind])) return parsed[kind];
      } catch {
        // fall back to defaults
      }
    }
    return this.config.tags[kind] ?? [];
  }

  allTags(): Record<string, string[]> {
    return Object.fromEntries(Object.keys(this.config.tags).map((k) => [k, this.tagsFor(k)]));
  }

  async setTags(session: Session, kind: string, tags: unknown): Promise<Record<string, string[]>> {
    this.requireModerator(session);
    if (!(kind in this.config.tags)) throw new ApiError(400, "kind", "Unknown room kind.");
    const list = (Array.isArray(tags) ? tags : []).filter((t): t is string => typeof t === "string").map((t) => t.trim().toLowerCase());
    if (!list.length || list.length > 20 || !list.every((t) => /^[a-z0-9][a-z0-9-]{1,23}$/.test(t))) {
      throw new ApiError(400, "tags", "Use 1–20 tags of 2–24 lowercase letters, numbers or dashes.");
    }
    if (list.some((t) => this.hate().nameProblem(t) === "censor")) throw new ApiError(400, "tags", "One of those tags isn't allowed.");
    const all = this.allTags();
    all[kind] = [...new Set(list)];
    this.putSetting("tags", JSON.stringify(all));
    await this.audit(this.actorOf(session), "tags:update", kind, "Approved hashtags updated", { count: all[kind].length });
    return all;
  }

  // ------------------------------------------------------------------ free-plan usage and graceful limits

  /** Counts usage in memory; written to the database in small batches. */
  count(metric: string, amount = 1): void {
    if (!amount) return;
    this.pendingUsage[metric] = (this.pendingUsage[metric] ?? 0) + amount;
    this.pendingTotal += 1;
    if (this.pendingTotal >= 50) this.flushUsage();
  }

  flushUsage(): void {
    // Writing the counters is itself counted (rows written). Before Dec 19 that re-entered flushUsage while the old
    // batch was still pending and wrote the same batch again and again (owner's 2 test sign-ups showed 238% of the
    // daily limit). Take the batch first and never re-enter.
    if (this.flushingUsage) return;
    this.flushingUsage = true;
    const batch = this.pendingUsage;
    this.pendingUsage = {};
    this.pendingTotal = 0;
    try {
      const day = new Date(this.clock.now()).toISOString().slice(0, 10);
      for (const [metric, value] of Object.entries(batch)) {
        this.sql.exec(`insert into usage(day, metric, value) values (?, ?, ?) on conflict(day, metric) do update set value = value + excluded.value`, day, metric, value);
      }
    } finally {
      this.flushingUsage = false;
    }
  }

  /** Rooms (and Worker instances) report their counters here in batches. */
  noteUsage(metrics: Record<string, unknown>): void {
    for (const [metric, value] of Object.entries(metrics ?? {})) {
      if (/^[a-z_]{1,32}$/.test(metric) && typeof value === "number" && Number.isFinite(value) && value > 0) this.pendingUsage[metric] = (this.pendingUsage[metric] ?? 0) + Math.floor(value);
    }
    this.pendingTotal += 1;
    if (this.pendingTotal >= 50) this.flushUsage();
  }

  noteRoomStats(roomId: string, bytes: number, live: number): void {
    this.sql.exec(
      `insert into room_stats(room_id, bytes, live, updated_at) values (?, ?, ?, ?) on conflict(room_id) do update set bytes = excluded.bytes, live = excluded.live, updated_at = excluded.updated_at`,
      roomId, Math.max(0, Math.floor(bytes) || 0), Math.max(0, Math.floor(live) || 0), this.clock.now(),
    );
  }

  private usageToday(): Record<string, number> {
    const day = new Date(this.clock.now()).toISOString().slice(0, 10);
    const out: Record<string, number> = {};
    for (const r of this.sql.exec<Row>(`select metric, value from usage where day = ?`, day)) out[str(r, "metric")] = num(r, "value");
    for (const [k, v] of Object.entries(this.pendingUsage)) out[k] = (out[k] ?? 0) + v;
    return out;
  }

  private storageBytes(): number {
    const rooms = num(this.sql.exec<Row>(`select coalesce(sum(bytes), 0) as n from room_stats`)[0], "n");
    return rooms + (this.hooks.databaseSize?.() ?? 0);
  }

  private loadCache: { at: number; level: LoadLevel; ratio: number } | null = null;

  /** Highest share of any free limit in use today (UTC day). */
  loadLevel(): { level: LoadLevel; ratio: number } {
    const now = this.clock.now();
    // One-time repair (Dec 19): drop the counter totals the re-entry bug above inflated, so Community isn't stuck resting.
    if (this.setting("usage_fix_1") !== "1") {
      this.sql.exec(`delete from usage where day >= ?`, new Date(now - DAY).toISOString().slice(0, 10));
      this.putSetting("usage_fix_1", "1");
      this.loadCache = null;
    }
    if (this.loadCache && now - this.loadCache.at < 60_000) return this.loadCache;
    const u = this.usageToday();
    const l = this.config.freeLimits;
    const ratio = Math.max(
      (u.worker_requests ?? 0) / l.workerRequests,
      (u.object_requests ?? 0) / l.objectRequests,
      (u.rows_read ?? 0) / l.rowsRead,
      (u.rows_written ?? 0) / l.rowsWritten,
      this.storageBytes() / l.storageBytes,
    );
    const forced = this.setting("load_override");
    const level: LoadLevel = forced === "rest" || ratio >= l.restAt ? "rest" : forced === "conserve" || ratio >= l.conserveAt ? "conserve" : "normal";
    this.loadCache = { at: now, level, ratio };
    return this.loadCache;
  }

  /**
   * "conserve": new story rooms and data exports pause. "rest": posting and reactions pause too;
   * reading, reports, appeals, sign-in and account deletion keep working. The rest of MugiVerse
   * never depends on Community.
   */
  requireCapacity(blockedAt: "conserve" | "rest"): void {
    const { level } = this.loadLevel();
    if (level === "rest" || (blockedAt === "conserve" && level === "conserve")) {
      throw new ApiError(503, "resting", "Community is resting to stay within its free limits. Try again later.", { level });
    }
  }

  /** Public status for the app (no personal data). */
  publicStatus(): Record<string, unknown> {
    // which free limit is closest (percent only, no counts or ids): lets the operator see why Community is resting
    const u = this.usageToday();
    const l = this.config.freeLimits;
    const pct = (v: number, max: number) => Math.round((v / max) * 1000) / 10;
    const pressure = {
      requests: pct(u.worker_requests ?? 0, l.workerRequests),
      objectRequests: pct(u.object_requests ?? 0, l.objectRequests),
      rowsRead: pct(u.rows_read ?? 0, l.rowsRead),
      rowsWritten: pct(u.rows_written ?? 0, l.rowsWritten),
      storage: pct(this.storageBytes(), l.storageBytes),
    };
    const topActions = Object.entries(u).filter(([k]) => k.startsWith("m:")).sort((x, y) => y[1] - x[1]).slice(0, 10)
      .map(([k, v]) => `${k.slice(2)} ${v}`);
    return { paused: this.emergency(), load: this.loadLevel().level, inviteOnly: this.inviteOnly(), publicSignup: !this.inviteOnly(), pressure, override: this.setting("load_override") ?? null, topActions };
  }

  publicConfig(): Record<string, unknown> {
    return { tags: this.allTags(), inviteOnly: this.inviteOnly(), load: this.loadLevel().level, ageAssurance: this.ageAssurance(), features: this.features(), memberInvites: this.memberInvites() };
  }

  /** Owner-only free-plan overview. Figures are Community's own counts (estimates), not Cloudflare billing data. */
  infrastructure(session: Session): Record<string, unknown> {
    this.requireModerator(session, true);
    this.flushUsage();
    this.loadCache = null;
    const u = this.usageToday();
    const l = this.config.freeLimits;
    const metric = (name: string, label: string, used: number, limit: number) => ({ name, label, used, limit, percent: Math.round((used / limit) * 1000) / 10 });
    const live = num(this.sql.exec<Row>(`select coalesce(sum(live), 0) as n from room_stats where updated_at > ?`, this.clock.now() - HOUR)[0], "n");
    const history = this.sql.exec<Row>(`select day, metric, value from usage where day >= ? order by day asc`, new Date(this.clock.now() - 13 * DAY).toISOString().slice(0, 10));
    return {
      day: new Date(this.clock.now()).toISOString().slice(0, 10),
      resetsAt: "00:00 UTC",
      metrics: [
        metric("worker_requests", "Requests today", u.worker_requests ?? 0, l.workerRequests),
        metric("object_requests", "Database object requests today", u.object_requests ?? 0, l.objectRequests),
        metric("rows_read", "Rows read today", u.rows_read ?? 0, l.rowsRead),
        metric("rows_written", "Rows written today", u.rows_written ?? 0, l.rowsWritten),
        metric("storage_bytes", "Storage used (total)", this.storageBytes(), l.storageBytes),
      ],
      liveConnections: live,
      parties: {
        active: this.activePartyCount(),
        maxActive: this.config.party.maxActive,
        startedToday: u.party_starts ?? 0,
        startsPerDay: this.config.party.startsPerDay,
        partyMessagesToday: u.party_messages ?? 0,
        stopNewAt: this.config.party.stopNewAt,
      },
      errorsToday: u.errors ?? 0,
      load: this.loadLevel(),
      thresholds: { conserveAt: l.conserveAt, restAt: l.restAt },
      emergency: this.emergency(),
      override: this.setting("load_override"),
      lastCleanup: this.setting("last_retention") ? Number(this.setting("last_retention")) : null,
      history: history.map((r) => ({ day: r.day, metric: r.metric, value: r.value })),
      notes: [
        "Counts are kept by Community itself and can be slightly behind; Cloudflare's own dashboard is authoritative.",
        "Duration (GB-seconds) isn't measured here. Parties use WebSocket hibernation, so idle connections aren't billed for duration.",
        "New Watch Parties stop at 70% of any free limit, 20 at once or 40 a day; running parties carry on.",
        "Community never upgrades the plan or enables billing. If a limit is reached, Community rests until 00:00 UTC.",
      ],
    };
  }

  /** Owner can rest Community early (or clear that) without the emergency switch. */
  async setLoadOverride(session: Session, value: unknown): Promise<void> {
    this.requireModerator(session, true);
    if (value !== null && value !== "conserve" && value !== "rest") throw new ApiError(400, "bad_value", "Choose conserve, rest or automatic.");
    if (value === null) this.sql.exec(`delete from settings where key = 'load_override'`);
    else this.putSetting("load_override", value);
    this.loadCache = null;
    await this.audit(this.actorOf(session), "load:override", null, `Capacity mode set to ${value ?? "automatic"}`);
  }

  // ------------------------------------------------------------------ legal holds

  onHold(accountId: string): boolean {
    return !!this.sql.exec<Row>(`select 1 from holds where account_id = ? and until > ?`, accountId, this.clock.now())[0];
  }

  /** Preserves one member's records past normal retention when the law requires it (owner only). */
  async placeHold(session: Session, publicId: string, input: Record<string, unknown>): Promise<void> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    const row = this.sql.exec<Row>(`select id from accounts where public_id = ?`, publicId)[0];
    if (!row) throw new ApiError(404, "member", "Member not found.");
    const reason = typeof input.reason === "string" && input.reason.trim() ? input.reason.trim().slice(0, 200) : "";
    if (!reason) throw new ApiError(400, "reason", "Give the legal reason for the hold.");
    const days = Math.max(1, Math.min(Number(input.days) || 90, 730));
    this.sql.exec(`insert into holds(id, account_id, reason, created_at, until) values (?, ?, ?, ?, ?)`, randomId(), str(row, "id"), reason, this.clock.now(), this.clock.now() + days * DAY);
    await this.audit(this.actorOf(session), "hold:place", publicId, reason, { days });
  }

  async releaseHold(session: Session, holdId: string): Promise<void> {
    this.requireModerator(session, true);
    this.requireFresh(session);
    this.sql.exec(`delete from holds where id = ?`, holdId);
    await this.audit(this.actorOf(session), "hold:release", holdId, "Legal hold released");
  }

  listHolds(session: Session): Record<string, unknown>[] {
    this.requireModerator(session, true);
    return this.sql.exec<Row>(`select h.*, a.public_id from holds h left join accounts a on a.id = h.account_id order by h.created_at desc`).map((r) => ({
      id: r.id, member: r.public_id, reason: r.reason, createdAt: r.created_at, until: r.until,
    }));
  }

  // ------------------------------------------------------------------ automatic retention

  /**
   * Daily cleanup (Durable Object alarm). Removes at most `batch` rows per kind per run and
   * reports whether more remain. Records under a legal hold are skipped. Messages are pruned by
   * each Room on its own schedule.
   */
  async runRetention(): Promise<{ more: boolean; removed: Record<string, number>; auditProblem?: string }> {
    const now = this.clock.now();
    const r = this.config.retention;
    const batch = r.batch;
    const removed: Record<string, number> = {};
    let more = false;
    const held = `(select account_id from holds where until > ${Math.floor(now)})`;
    const purge = (name: string, select: string, del: (ids: string[]) => void, ...params: unknown[]) => {
      const ids = this.sql.exec<Row>(`${select} limit ${batch + 1}`, ...params).map((x) => String(x.id));
      if (ids.length > batch) more = true;
      const chunk = ids.slice(0, batch);
      if (chunk.length) del(chunk);
      removed[name] = chunk.length;
    };
    const inList = (ids: string[]) => ids.map(() => "?").join(",");

    // Short-lived records.
    this.sql.exec(`delete from sessions where expires_at < ?`, now);
    this.sql.exec(`delete from challenges where expires_at < ?`, now);
    this.sql.exec(`delete from age_locks where until < ?`, now);
    this.sql.exec(`delete from handle_reservations where until < ?`, now);
    this.sql.exec(`delete from restricted_keys where until < ?`, now);
    this.sql.exec(`delete from enrollments where expires_at < ?`, now);
    this.sql.exec(`delete from holds where until < ?`, now);
    this.sql.exec(`delete from rate where window_start < ?`, now - 2 * DAY);
    this.sql.exec(`delete from invites where expires_at < ? and id not in (select invite_id from accounts where invite_id is not null)`, now - 30 * DAY);
    this.sql.exec(`delete from usage where day < ?`, new Date(now - 35 * DAY).toISOString().slice(0, 10));
    this.sql.exec(`delete from notifications where (read_at is not null and read_at < ?) or updated_at < ?`, now - 30 * DAY, now - 90 * DAY);
    this.sql.exec(`delete from owner_recovery where status != 'pending' and requested_at < ?`, now - 30 * DAY);
    this.sql.exec(`delete from party_members where party_id in (select id from parties where ended_at is not null and ended_at < ?)`, now - this.config.party.chatKeepMs);
    this.sql.exec(`delete from parties where ended_at is not null and ended_at < ?`, now - this.config.party.chatKeepMs);

    // Closed reports: 6 months; reports confirmed as serious: 2 years.
    purge("reports",
      `select id from reports where status not in ('open', 'escalated') and coalesce(target_account_id, '') not in ${held}
         and ((serious = 0 and resolved_at < ?) or (serious = 1 and resolved_at < ?))`,
      (ids) => this.sql.exec(`delete from reports where id in (${inList(ids)})`, ...ids),
      now - r.closedReportsMs, now - r.seriousMs);

    // Ordinary moderation history (not counting anymore) after 6 months; serious after 2 years.
    // An active ban keeps its own record.
    purge("strikes",
      `select id from strikes where account_id not in ${held}
         and ((severity = 'ordinary' and created_at < ?) or (severity = 'serious' and created_at < ?))`,
      (ids) => this.sql.exec(`delete from strikes where id in (${inList(ids)})`, ...ids),
      now - r.ordinaryHistoryMs, now - r.seriousMs);
    purge("actions",
      `select x.id from actions x join accounts a on a.id = x.account_id where x.account_id not in ${held}
         and not (x.kind in ('ban', 'protective') and a.status in ('banned', 'protective') and x.reversed = 0)
         and x.created_at < ?
         and (x.created_at < ? or not exists (select 1 from strikes s where s.account_id = x.account_id and s.severity = 'serious'))`,
      (ids) => {
        this.sql.exec(`delete from appeals where action_id in (${inList(ids)})`, ...ids);
        this.sql.exec(`delete from actions where id in (${inList(ids)})`, ...ids);
      },
      now - r.ordinaryHistoryMs, now - r.seriousMs);

    // Inactive accounts (24 months without signing in). Their messages expired long ago.
    purge("inactive_accounts",
      `select id from accounts where status != 'deleted' and role = 'member' and last_seen_at < ? and id not in ${held}`,
      (ids) => {
        for (const id of ids) {
          const row = this.sql.exec<Row>(`select public_id from accounts where id = ?`, id)[0];
          void this.deleteAccount({ accountId: id, publicId: str(row, "public_id") } as Session);
        }
      },
      now - r.inactiveAccountMs);

    // "deleted account" markers: ordinary ones after their messages are gone; restriction markers after 2 years.
    purge("deleted_markers",
      `select id from accounts where status = 'deleted' and id not in ${held}
         and ((enforcement is null and deleted_at < ?) or (enforcement is not null and deleted_at < ?))
         and not exists (select 1 from strikes s where s.account_id = accounts.id)
         and not exists (select 1 from reports p where p.target_account_id = accounts.id)`,
      (ids) => this.sql.exec(`delete from accounts where id in (${inList(ids)})`, ...ids),
      now - r.deletedMarkerMs, now - r.seriousMs);

    // Moderation audit: 2 years, pruned from the start of the chain with a signed anchor.
    const audit = await this.auditLog.prune(now - r.auditMs, batch);
    removed.audit = audit.removed;
    if (audit.removed === batch) more = true;
    if (audit.problem) this.notifyOwner("security", "The moderation audit check found a problem during cleanup. Open the audit check.");

    this.putSetting("last_retention", String(now));
    this.flushUsage();
    // Parties nobody used: end them two days after their (scheduled) start.
    this.sql.exec(`update parties set ended_at = ? where ended_at is null and coalesce(scheduled_at, created_at) < ?`, now, now - 2 * DAY);
    this.sql.exec(`delete from party_invites where party_id in (select id from parties where ended_at is not null)`);
    const social = this.socialRetention();
    removed.storyRoomsDeleted = social.deleted.length;
    return { more, removed, auditProblem: audit.problem };
  }

  // ------------------------------------------------------------------ data export

  /**
   * Everything Community holds about the signed-in member, except other people's data
   * (reported text, who blocked them, moderators' identities). Messages are added by the API
   * from each room.
   */
  exportData(session: Session): Record<string, unknown> {
    this.requireCapacity("conserve");
    if (!this.rate(`export:${session.accountId}`, DAY, 3)) throw new ApiError(429, "slow_down", "You can export your data 3 times a day.");
    const a = this.sql.exec<Row>(`select * from accounts where id = ?`, session.accountId)[0];
    const id = session.accountId;
    return {
      format: "mugiverse-community-export-v1",
      exportedAt: this.clock.now(),
      account: {
        publicId: a.public_id, username: a.handle, avatar: a.avatar, joinedAt: a.created_at, status: a.status, statusUntil: a.status_until ?? null,
        adultDeclared: num(a, "adult_declared") === 1,
        matureConfirmedAt: a.mature_confirmed_at ?? null,
        accepted: { terms: a.terms_version, guidelines: a.guidelines_version, privacy: a.privacy_version, at: a.accepted_at },
        lastUsernameChange: a.last_rename_at ?? null,
        joinedWithInvite: a.invite_id != null,
        staff: a.role !== "member" ? { role: a.role, alias: a.staff_alias, passkeys: this.passkeysOf(id).map((k) => ({ label: k.label, createdAt: k.created_at, lastUsedAt: k.last_used_at ?? null })) } : null,
      },
      follows: this.sql.exec<Row>(`select r.id, r.title, f.created_at from follows f join rooms r on r.id = f.room_id where f.account_id = ?`, id).map((r) => ({ room: r.id, title: r.title, since: r.created_at })),
      blockedAndMuted: this.sql.exec<Row>(`select b.kind, b.created_at, a.handle from blocks b left join accounts a on a.public_id = b.target_public_id where b.account_id = ?`, id).map((r) => ({ kind: r.kind, username: r.handle ?? "deleted", since: r.created_at })),
      reportsFiled: this.sql.exec<Row>(`select category, note, status, created_at from reports where reporter_id = ?`, id).map((r) => ({ category: r.category, note: r.note, status: r.status, at: r.created_at })),
      moderation: this.myActions(session),
      appeals: this.sql.exec<Row>(`select text, status, created_at, decided_at from appeals where account_id = ?`, id).map((r) => ({ text: r.text, status: r.status, at: r.created_at, decidedAt: r.decided_at ?? null })),
      roomsPostedIn: this.sql.exec<Row>(`select room_id from account_rooms where account_id = ?`, id).map((r) => str(r, "room_id")),
      ...this.socialExport(id),
      notStored: "Community doesn't store your email, real name, birth date, IP address, location, contacts, reading history, or Spoiler Shield progress. What you watch is kept only while you share it with friends (Privacy), and only the titles listed here.",
    };
  }

  // ------------------------------------------------------------------ audit (HMAC-SHA-256 chain, see audit.ts)

  /** Every moderation action: who (public id), what, on what, why, when (timestamp added by the log). */
  async audit(actor: string, action: string, target: string | null, reason: string, detail?: Record<string, string | number | boolean | null>): Promise<void> {
    await this.auditLog.append({ actor, action, target, reason, detail });
  }

  auditEntries(session: Session, target?: string): Record<string, unknown>[] {
    this.requireModerator(session);
    return this.auditLog.list(target);
  }

  /** Owner-only, paged so each request stays small. */
  async verifyAudit(session: Session, fromSeq: number, limit: number): Promise<Record<string, unknown>> {
    this.requireModerator(session, true);
    return { ...(await this.auditLog.verify(fromSeq, limit)) };
  }
}

Object.assign(Directory.prototype, SOCIAL);

// Re-exported for tests.
export { b64Decode };

// ---------------------------------------------------------------- link codes

const LINK_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O, 1/I

function newLinkCode(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(8));
  return Array.from(bytes, (b) => LINK_ALPHABET[b % LINK_ALPHABET.length]).join("");
}

function normalizeLinkCode(code: string): string {
  return code.toUpperCase().replace(/^MUGILINK:/, "").split("").filter((c) => LINK_ALPHABET.includes(c)).join("");
}

function formatLinkCode(code: string): string {
  return `${code.slice(0, 4)}-${code.slice(4)}`;
}

/** Short public id of a linked device (part of its key hash; reveals nothing about the key). */
function deviceId(keyHash: string): string {
  return keyHash.slice(0, 16);
}

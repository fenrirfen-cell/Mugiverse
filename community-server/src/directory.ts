// The Directory: one private object holding accounts, sessions, handles, the room index,
// blocks, reports and all moderation records. Room messages live in Room objects.
//
// Privacy rules enforced here:
//  - Other members only ever see PublicProfile { id, handle, avatar } (see publicProfiles()).
//  - No IP addresses, birth dates, emails, device identifiers or local profile data are stored.
//    The device key is a per-install public key used only to sign in.
//  - Internal account ids never leave this object; only random public ids do.

import { ApiError, type Clock, type CommunityConfig, DAY, DEFAULT_CONFIG, isAdult, type Sql } from "./lib/core.ts";
import {
  b64Decode, challengeMessage, hmacHex, importDeviceKey, randomId, randomToken, safeEqual, sha256Hex, verifyDeviceSignature,
} from "./lib/crypto.ts";
import { handleKey, handleProblem } from "./lib/handles.ts";
import { MEDIA_TYPES, validMediaKey } from "./lib/media.ts";
import { newRecoveryPhrase, phraseToEntropy, recoveryHash } from "./lib/recovery.ts";
import { checkText, cleanText, type FilterTerms, TextRuleError } from "./lib/text.ts";
import { DIRECTORY_SCHEMA } from "./schema.ts";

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
  needsTerms: boolean;
  matureEligible: boolean;
  createdAt: number;
}

export interface DirectorySecrets {
  /** Server-side pepper for recovery hashes (Cloudflare secret, never in the repository). */
  recoveryPepper: string;
  /** SHA-256 hex of the one-time owner claim code (Cloudflare secret). Unset = no claim possible. */
  ownerClaimHash?: string;
  /** Key for the audit chain's HMAC (Cloudflare secret), so records can't be silently rewritten. */
  auditKey: string;
}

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

export class Directory {
  readonly sql: Sql;
  readonly clock: Clock;
  readonly secrets: DirectorySecrets;
  readonly config: CommunityConfig;

  constructor(sql: Sql, clock: Clock, secrets: DirectorySecrets, config: CommunityConfig = DEFAULT_CONFIG) {
    this.sql = sql;
    this.clock = clock;
    this.secrets = secrets;
    this.config = config;
    for (const statement of DIRECTORY_SCHEMA) this.sql.exec(statement);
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

  // ------------------------------------------------------------------ challenges

  issueChallenge(purpose: string): { id: string; nonce: string; message: string; expiresAt: number } {
    if (!["register", "login", "recover", "step_up", "owner_claim", "step_up_key"].includes(purpose)) {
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
    const deviceKey = input.deviceKey;
    await this.requireSignature(input.challengeId, "register", deviceKey, input.signature);
    const keyHash = await sha256Hex(deviceKey as string);
    const now = this.clock.now();

    const locked = this.sql.exec<Row>(`select until from age_locks where key_hash = ? and until > ?`, keyHash, now)[0];
    if (locked) throw new ApiError(403, "age_locked", "Community isn't available on this device. If this is a mistake, use the appeal contact.");
    if (!this.termsOk(input.accepted)) throw new ApiError(400, "terms", "Please accept the current Terms, Guidelines and Privacy Policy.");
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

    const { phrase, entropy } = await newRecoveryPhrase();
    const id = randomId();
    const publicId = randomId();
    const v = this.config.versions;
    this.sql.exec(
      `insert into accounts(id, public_id, device_key, device_key_hash, recovery_hash, handle, handle_key, avatar, adult_declared,
        terms_version, guidelines_version, privacy_version, accepted_at, created_at) values (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?)`,
      id, publicId, deviceKey, keyHash, await recoveryHash(entropy, this.secrets.recoveryPepper), handle, handleKey(handle), avatar,
      v.terms, v.guidelines, v.privacy, now, now,
    );
    const session = await this.newSession(id);
    return { ...session, me: this.me(id), recoveryPhrase: phrase };
  }

  async login(input: Record<string, unknown>): Promise<{ token: string; expiresAt: number; me: Record<string, unknown> }> {
    await this.requireSignature(input.challengeId, "login", input.deviceKey, input.signature);
    const keyHash = await sha256Hex(input.deviceKey as string);
    const row = this.sql.exec<Row>(`select id, status from accounts where device_key_hash = ?`, keyHash)[0];
    if (!row || str(row, "status") === "deleted") throw new ApiError(404, "no_account", "No Community account on this device.");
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
      `select s.expires_at, s.elevated_until, a.* from sessions s join accounts a on a.id = s.account_id where s.token_hash = ?`,
      await sha256Hex(token),
    )[0];
    if (!row || num(row, "expires_at") < now || str(row, "status") === "deleted") throw new ApiError(401, "signed_out", "Sign in to Community.");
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
      needsTerms: str(row, "terms_version") !== v.terms || str(row, "guidelines_version") !== v.guidelines || str(row, "privacy_version") !== v.privacy,
      matureEligible: row.mature_until != null && num(row, "mature_until") > now,
      createdAt: num(row, "created_at"),
    };
  }

  async logout(token: string): Promise<void> {
    this.sql.exec(`delete from sessions where token_hash = ?`, await sha256Hex(token));
  }

  revokeAll(accountId: string): void {
    this.sql.exec(`delete from sessions where account_id = ?`, accountId);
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
      matureEligible: row.mature_until != null && num(row, "mature_until") > this.clock.now(),
      renameAvailableAt: lastRename === null ? null : lastRename + this.config.limits.renameEveryMs,
      hasStepUpKey: !!this.sql.exec<Row>(`select 1 from step_up_keys where account_id = ?`, accountId)[0],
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
  deleteAccount(session: Session): string[] {
    const id = session.accountId;
    const rooms = this.sql.exec<Row>(`select room_id from account_rooms where account_id = ?`, id).map((r) => str(r, "room_id"));
    const serious = this.sql.exec<Row>(`select 1 from strikes where account_id = ? and severity = 'serious' and reversed = 0`, id)[0];
    this.sql.exec(
      `update accounts set status = 'deleted', device_key = null, device_key_hash = ?, recovery_hash = null, handle = 'deleted',
        handle_key = ?, avatar = ?, status_until = null, status_reason = null, mature_until = null where id = ?`,
      `deleted:${id}`, `deleted:${id}`, this.config.avatars[0], id,
    );
    for (const table of ["sessions", "follows", "account_rooms", "blocks", "step_up_keys", "handle_reservations"]) {
      this.sql.exec(`delete from ${table} where account_id = ?`, id);
    }
    this.sql.exec(`delete from blocks where target_public_id = ?`, session.publicId);
    this.sql.exec(`update reports set reporter_id = 'deleted' where reporter_id = ?`, id);
    if (!serious) {
      this.sql.exec(`delete from strikes where account_id = ?`, id);
      this.sql.exec(`delete from appeals where account_id = ?`, id);
      this.sql.exec(`delete from actions where account_id = ?`, id);
    }
    return rooms;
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

  private accountIdFor(publicId: unknown): string {
    if (typeof publicId !== "string") throw new ApiError(400, "member", "Member not found.");
    const row = this.sql.exec<Row>(`select id from accounts where public_id = ? and status != 'deleted'`, publicId)[0];
    if (!row) throw new ApiError(404, "member", "Member not found.");
    return str(row, "id");
  }

  // ------------------------------------------------------------------ posting rules

  /** Throws unless this account may post or react right now. Browsing is never blocked by a mute. */
  requireWritable(session: Session): void {
    if (this.emergency()) throw new ApiError(503, "paused", "Community is paused right now.");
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
    const interval = Math.max(isNew ? this.config.limits.newAccountIntervalMs : this.config.limits.postIntervalMs, room.slowModeMs);
    if (session.role === "member" && now - num(row, "last_post_at") < interval) {
      throw new ApiError(429, "slow_down", "Slow down a little before posting again.", { retryAfterMs: interval - (now - num(row, "last_post_at")) });
    }
    const dayKey = new Date(now).toISOString().slice(0, 10);
    const dayPosts = str(row, "day_key") === dayKey ? num(row, "day_posts") : 0;
    if (dayPosts >= this.config.limits.postsPerDay) throw new ApiError(429, "daily_limit", "You've reached today's posting limit.");
    this.sql.exec(
      `update accounts set last_post_at = ?, day_key = ?, day_posts = ?, day_reports = case when day_key = ? then day_reports else 0 end where id = ?`,
      now, dayKey, dayPosts + 1, dayKey, session.accountId,
    );
    this.sql.exec(`insert or ignore into account_rooms(account_id, room_id) values (?, ?)`, session.accountId, room.id);
    this.sql.exec(`update rooms set last_activity = ? where id = ?`, now, room.id);
  }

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
    return { text: clean, review: verdict.result === "review" };
  }

  /**
   * One call instead of four for room requests (keeps free-plan request counts low): signs the
   * caller in, opens the room, checks access and returns what the room needs to filter for them.
   */
  async roomContext(token: string | null, roomId: string): Promise<{ session: Session; room: RoomInfo; viewer: { publicId: string; hidden: string[]; blockedBy: string[]; moderator: boolean } }> {
    const session = await this.authenticate(token);
    const room = this.room(roomId);
    this.requireRoomAccess(session, room);
    const relations = this.relations(session);
    return { session, room, viewer: { publicId: session.publicId, hidden: relations.hidden, blockedBy: relations.blockedBy, moderator: session.role !== "member" } };
  }

  /** Text checks, pacing and room bookkeeping for a new post, in one call. */
  preparePost(session: Session, room: RoomInfo, body: unknown, stickerOnly: boolean): { text: string; review: boolean; me: PublicProfile } {
    this.requireWritable(session);
    const text = stickerOnly && (body === undefined || body === "") ? { text: "", review: false } : this.checkUserText(body, room.area, this.config.limits.postChars);
    this.notePost(session, room);
    return { ...text, me: this.publicProfiles([session.publicId])[0] };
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
    const row = this.sql.exec<Row>(`select * from rooms where id = ?`, id)[0];
    if (!row) throw new ApiError(404, "room", "Room not found.");
    return this.roomFromRow(row);
  }

  /** Discovery and search: public titles only. Mature rooms are invisible unless eligible. */
  listRooms(session: Session | null, query: { kind?: string; q?: string; area?: string }): RoomInfo[] {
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
    this.requireWritable(session);
    const mediaKey = input.mediaKey;
    const mediaType = input.mediaType;
    if (typeof mediaKey !== "string" || !validMediaKey(mediaKey)) throw new ApiError(400, "media", "This title can't have a room yet.");
    if (typeof mediaType !== "string" || !(MEDIA_TYPES as readonly string[]).includes(mediaType)) throw new ApiError(400, "media", "Unknown kind of title.");
    const id = `story:${mediaKey}`;
    const existing = this.sql.exec<Row>(`select * from rooms where id = ?`, id)[0];
    if (existing) return this.roomFromRow(existing);
    if (!this.rate(`rooms:${session.accountId}`, DAY, 20)) throw new ApiError(429, "slow_down", "You've opened a lot of new rooms today.");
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
    if (on) this.sql.exec(`insert or ignore into blocks(account_id, target_public_id, kind, created_at) values (?, ?, ?, ?)`, session.accountId, targetPublicId, kind, this.clock.now());
    else this.sql.exec(`delete from blocks where account_id = ? and target_public_id = ? and kind = ?`, session.accountId, targetPublicId, kind);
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
   * Files a report. The reported text excerpt is captured by the server from the room, never
   * supplied by the reporter. Urgent categories go to the top of the queue; repeated urgent
   * reports from established accounts hide the content and protectively suspend the account
   * until a moderator reviews it (never restored automatically).
   */
  async fileReport(
    session: Session,
    input: { targetPublicId?: string | null; roomId?: string | null; postId?: string | null; category: unknown; note?: unknown },
    excerpt: string | null,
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
        note = cleanText(input.note, this.config.limits.noteChars);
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
    this.sql.exec(
      `insert into reports(id, reporter_id, target_account_id, room_id, post_id, category, note, excerpt, priority, created_at)
       values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id, session.accountId, target, input.roomId ?? null, input.postId ?? null, category, note, excerpt ? excerpt.slice(0, 2000) : null,
      urgent ? 0 : 1, now,
    );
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
    await this.audit(actorPublicId, `action:${kind}`, this.publicIdOf(accountId), JSON.stringify({ actionId, reason, rule, until, reportId }));
    return actionId;
  }

  private publicIdOf(accountId: string): string {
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

  /**
   * One-time owner claim: the code's hash is a server secret set by the operator. The claiming
   * account registers a separate step-up key (Android Keystore key that requires the screen lock
   * or biometrics for every use). After this, no further claims are possible.
   */
  async claimOwner(session: Session, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    const expected = this.secrets.ownerClaimHash;
    if (!expected || this.setting("owner_claimed") === "1") throw new ApiError(404, "not_found", "Not found.");
    if (!this.rate(`claim:${session.accountId}`, DAY, 5)) throw new ApiError(429, "slow_down", "Too many attempts.");
    const code = typeof input.code === "string" ? input.code.trim() : "";
    if (!code || !safeEqual(await sha256Hex(code), expected)) throw new ApiError(403, "claim", "That code isn't right.");
    await this.requireSignature(input.challengeId, "owner_claim", input.stepUpKey, input.signature);
    await importDeviceKey(input.stepUpKey as string);
    this.sql.exec(`update accounts set role = 'owner' where id = ?`, session.accountId);
    this.sql.exec(`insert or replace into step_up_keys(account_id, spki, created_at) values (?, ?, ?)`, session.accountId, input.stepUpKey, this.clock.now());
    this.putSetting("owner_claimed", "1");
    await this.audit(session.publicId, "owner:claimed", session.publicId, null);
    return this.me(session.accountId);
  }

  /** A newly appointed moderator registers their step-up key once; replacing it needs the owner. */
  async registerStepUpKey(session: Session, input: Record<string, unknown>): Promise<void> {
    if (session.role !== "moderator") throw new ApiError(404, "not_found", "Not found.");
    if (this.sql.exec<Row>(`select 1 from step_up_keys where account_id = ?`, session.accountId)[0]) {
      throw new ApiError(409, "exists", "Ask the owner to reset your confirmation key.");
    }
    await this.requireSignature(input.challengeId, "step_up_key", input.stepUpKey, input.signature);
    this.sql.exec(`insert into step_up_keys(account_id, spki, created_at) values (?, ?, ?)`, session.accountId, input.stepUpKey, this.clock.now());
    await this.audit(session.publicId, "moderator:key_registered", session.publicId, null);
  }

  /** Strong re-authentication: a fresh signature from the user-authentication-bound key. */
  async stepUp(session: Session, token: string, input: Record<string, unknown>): Promise<number> {
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    const key = this.sql.exec<Row>(`select spki from step_up_keys where account_id = ?`, session.accountId)[0];
    if (!key) throw new ApiError(403, "no_key", "Set up your confirmation key first.");
    if (!this.rate(`stepup:${session.accountId}`, 15 * 60_000, 10)) throw new ApiError(429, "slow_down", "Too many attempts.");
    await this.requireSignature(input.challengeId, "step_up", str(key, "spki"), input.signature);
    const until = this.clock.now() + this.config.limits.elevatedMs;
    this.sql.exec(`update sessions set elevated_until = ? where token_hash = ?`, until, await sha256Hex(token));
    return until;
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
  reportDetail(session: Session, reportId: string): Record<string, unknown> {
    this.requireModerator(session);
    const r = this.sql.exec<Row>(`select * from reports where id = ?`, reportId)[0];
    if (!r) throw new ApiError(404, "report", "Report not found.");
    const targetId = r.target_account_id as string | null;
    const others = targetId ? num(this.sql.exec<Row>(`select count(*) as n from reports where target_account_id = ? and id != ?`, targetId, reportId)[0], "n") : 0;
    return {
      id: r.id, category: r.category, urgent: num(r, "priority") === 0, createdAt: r.created_at, status: r.status,
      roomId: r.room_id, postId: r.post_id, excerpt: r.excerpt, note: r.note, resolution: r.resolution,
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
    if (str(report, "status") !== "open") throw new ApiError(409, "decided", "This report was already handled.");
    const decision = input.decision;
    const allowed = ["dismiss", "remove", "warn", "mute", "suspend", "protective", "ban"];
    if (typeof decision !== "string" || !allowed.includes(decision)) throw new ApiError(400, "decision", "Choose an action.");
    if ((decision === "ban" || decision === "suspend" || decision === "protective") && input.confirm !== true) {
      throw new ApiError(400, "confirm", "Confirm this action.");
    }
    const rule = typeof input.rule === "string" ? input.rule.slice(0, 80) : str(report, "category");
    const reason = typeof input.reason === "string" && input.reason.trim() ? input.reason.trim().slice(0, 300) : rule;
    const severity = input.severity === "serious" ? "serious" : "ordinary";
    const targetId = report.target_account_id as string | null;
    const now = this.clock.now();
    const result: Record<string, unknown> = { removePost: false };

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
        result.actionId = await this.applyAction(targetId, decision, custom ?? durations[decision], reason, rule, session.publicId, reportId);
      }
    }
    if (decision !== "dismiss" && report.post_id) result.removePost = true;
    this.sql.exec(
      `update reports set status = ?, resolved_at = ?, resolution = ?, resolved_by = ? where id = ?`,
      decision === "dismiss" ? "dismissed" : "actioned", now, decision, session.publicId, reportId,
    );
    // Other open reports about the same post are closed together (same incident).
    if (report.post_id) {
      this.sql.exec(
        `update reports set status = ?, resolved_at = ?, resolution = ?, resolved_by = ? where post_id = ? and status = 'open'`,
        decision === "dismiss" ? "dismissed" : "actioned", now, `${decision} (same incident)`, session.publicId, report.post_id,
      );
    }
    await this.audit(session.publicId, `report:${decision}`, reportId, JSON.stringify({ rule, severity }));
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
      role: row.role, joined: row.created_at, activeStrikes: this.activeStrikes(id), suggestion: this.ladderSuggestion(id),
      history: history.map((h) => ({ id: h.id, kind: h.kind, reason: h.reason, rule: h.rule, at: h.created_at, until: h.until, reversed: num(h, "reversed") === 1 })),
    };
  }

  /** Direct action on a member (outside a report). Same confirmation rules. */
  async actOnMember(session: Session, publicId: string, input: Record<string, unknown>): Promise<Record<string, unknown>> {
    this.requireModerator(session);
    const id = this.accountIdFor(publicId);
    const target = this.sql.exec<Row>(`select role from accounts where id = ?`, id)[0];
    if (str(target, "role") === "owner" || (str(target, "role") === "moderator" && session.role !== "owner")) {
      throw new ApiError(403, "forbidden", "You can't act on that account.");
    }
    const kind = input.action;
    if (kind === "lift") {
      this.sql.exec(`update accounts set status = 'active', status_until = null, status_reason = null where id = ?`, id);
      await this.audit(session.publicId, "action:lift", publicId, typeof input.reason === "string" ? input.reason.slice(0, 300) : null);
      return this.memberDetail(session, publicId);
    }
    if (typeof kind !== "string" || !["warn", "mute", "suspend", "protective", "ban"].includes(kind)) throw new ApiError(400, "decision", "Choose an action.");
    if (kind !== "warn" && kind !== "mute" && input.confirm !== true) throw new ApiError(400, "confirm", "Confirm this action.");
    const reason = typeof input.reason === "string" && input.reason.trim() ? input.reason.trim().slice(0, 300) : "Community rules";
    const custom = typeof input.durationMs === "number" && input.durationMs > 0 ? Math.min(input.durationMs, 365 * DAY) : null;
    const defaults: Record<string, number | null> = { warn: null, mute: DAY, suspend: 7 * DAY, protective: null, ban: null };
    await this.applyAction(id, kind, custom ?? defaults[kind], reason, typeof input.rule === "string" ? input.rule.slice(0, 80) : null, session.publicId, null);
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
      body = cleanText(typeof text === "string" ? text : "", this.config.limits.appealChars);
    } catch {
      throw new ApiError(400, "too_long", "Keep your appeal under 1000 characters.");
    }
    if (!body) throw new ApiError(400, "empty", "Tell us why this should be reviewed.");
    if (this.sql.exec<Row>(`select 1 from appeals where action_id = ?`, actionId)[0]) throw new ApiError(409, "appealed", "You've already appealed this.");
    this.sql.exec(`insert into appeals(id, account_id, action_id, text, created_at) values (?, ?, ?, ?, ?)`, randomId(), session.accountId, actionId, body, this.clock.now());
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
      reverse ? "reversed" : "upheld", now, typeof input.note === "string" ? input.note.slice(0, 300) : null, session.publicId, appealId,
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
    await this.audit(session.publicId, `appeal:${reverse ? "reverse" : "uphold"}`, appealId, null);
  }

  // ------------------------------------------------------------------ owner tools

  async setRole(session: Session, publicId: string, role: unknown): Promise<void> {
    this.requireModerator(session, true);
    if (role !== "member" && role !== "moderator") throw new ApiError(400, "role", "Choose member or moderator.");
    const id = this.accountIdFor(publicId);
    if (id === session.accountId) throw new ApiError(400, "self", "You can't change your own role.");
    this.sql.exec(`update accounts set role = ? where id = ? and role != 'owner'`, role, id);
    if (role === "member") this.sql.exec(`delete from step_up_keys where account_id = ?`, id);
    this.sql.exec(`update sessions set elevated_until = 0 where account_id = ?`, id);
    await this.audit(session.publicId, `role:${role}`, publicId, null);
  }

  /** Owner resets a moderator's confirmation key (e.g. new phone). */
  async resetStepUpKey(session: Session, publicId: string): Promise<void> {
    this.requireModerator(session, true);
    this.sql.exec(`delete from step_up_keys where account_id = ? and account_id != ?`, this.accountIdFor(publicId), session.accountId);
    await this.audit(session.publicId, "moderator:key_reset", publicId, null);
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
    await this.audit(session.publicId, "filters:update", area, null);
  }

  async setRoomControls(session: Session, roomId: string, input: Record<string, unknown>): Promise<RoomInfo> {
    this.requireModerator(session);
    this.room(roomId);
    if (typeof input.locked === "boolean") this.sql.exec(`update rooms set locked = ? where id = ?`, input.locked ? 1 : 0, roomId);
    if (typeof input.slowModeMs === "number") {
      this.sql.exec(`update rooms set slow_mode_ms = ? where id = ?`, Math.max(0, Math.min(input.slowModeMs, 10 * 60_000)), roomId);
    }
    await this.audit(session.publicId, "room:controls", roomId, JSON.stringify({ locked: input.locked, slowModeMs: input.slowModeMs }));
    return this.room(roomId);
  }

  /** Emergency switch: owner only, confirmed. Signs everyone else out; the rest of MugiVerse is unaffected. */
  async setEmergency(session: Session, on: unknown, confirm: unknown): Promise<void> {
    this.requireModerator(session, true);
    if (typeof on !== "boolean" || confirm !== true) throw new ApiError(400, "confirm", "Confirm this action.");
    this.putSetting("emergency", on ? "1" : "0");
    if (on) this.sql.exec(`delete from sessions where account_id != ?`, session.accountId);
    await this.audit(session.publicId, on ? "emergency:on" : "emergency:off", null, null);
  }

  // ------------------------------------------------------------------ audit (tamper-evident hash chain)

  private auditQueue: Promise<unknown> = Promise.resolve();

  /** Appends to the audit chain. Serialized so two actions can't fork the chain. */
  audit(actor: string, action: string, target: string | null, detail: string | null): Promise<void> {
    const run = async () => {
      const last = this.sql.exec<Row>(`select hash from audit order by seq desc limit 1`)[0];
      const prev = last ? str(last, "hash") : "genesis";
      const at = this.clock.now();
      const hash = await hmacHex(this.secrets.auditKey, `${prev}|${at}|${actor}|${action}|${target ?? ""}|${detail ?? ""}`);
      this.sql.exec(`insert into audit(at, actor, action, target, detail, prev_hash, hash) values (?, ?, ?, ?, ?, ?, ?)`, at, actor, action, target, detail, prev, hash);
    };
    const next = this.auditQueue.then(run, run);
    this.auditQueue = next.catch(() => undefined);
    return next;
  }

  auditLog(session: Session, target?: string): Record<string, unknown>[] {
    this.requireModerator(session);
    const rows = target
      ? this.sql.exec<Row>(`select * from audit where target = ? order by seq desc limit 200`, target)
      : this.sql.exec<Row>(`select * from audit order by seq desc limit 200`);
    return rows.map((r) => ({ seq: r.seq, at: r.at, actor: r.actor, action: r.action, target: r.target, detail: r.detail }));
  }

  /** True when no audit row was edited, removed or reordered (checked with the secret key). */
  async verifyAudit(): Promise<boolean> {
    let prev = "genesis";
    for (const r of this.sql.exec<Row>(`select * from audit order by seq asc`)) {
      if (str(r, "prev_hash") !== prev) return false;
      const expect = await hmacHex(this.secrets.auditKey, `${prev}|${r.at}|${r.actor}|${r.action}|${r.target ?? ""}|${r.detail ?? ""}`);
      if (!safeEqual(str(r, "hash"), expect)) return false;
      prev = expect;
    }
    return true;
  }
}

// Re-exported for tests.
export { b64Decode };

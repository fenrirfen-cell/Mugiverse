// MugiVerse Friends: friend codes and requests, optional presence, and private conversations
// (direct messages, groups, Story Rooms and Reading Together). Everything here is checked on the
// server: who is friends with whom, who is a member of what, and who may change what. Staff get
// no extra access to any of it; reported messages reach them only as evidence copies.
//
// These are Directory methods (mixed into Directory.prototype in directory.ts), so they run inside
// the Directory object with its database, clock and rules.

import { ApiError, DAY, type Feature } from "./lib/core.ts";
import { randomId } from "./lib/crypto.ts";
import { MEDIA_TYPES, validMediaKey } from "./lib/media.ts";
import type { Directory, PublicProfile, RoomInfo, Session } from "./directory.ts";

type Row = Record<string, unknown>;
const str = (r: Row, k: string) => String(r[k] ?? "");
const num = (r: Row, k: string) => Number(r[k] ?? 0);

export const SOCIAL_SCHEMA: string[] = [
  `create table if not exists friend_codes(account_id text primary key, code text not null unique, created_at integer not null)`,
  `create table if not exists presence(account_id text primary key, visible integer not null default 0, seen_at integer not null default 0)`,
  // Who can see what you watch, and who can invite you (owner-approved, Dec 21). Nothing is kept while it's "nobody".
  `create table if not exists privacy(account_id text not null, what text not null, who text not null, primary key(account_id, what))`,
  `create table if not exists privacy_chosen(account_id text not null, what text not null, friend_id text not null, primary key(account_id, what, friend_id))`,
  `create table if not exists watching(account_id text primary key, media_key text not null, media_type text not null, title text not null, started_at integer not null, seen_at integer not null)`,
  `create table if not exists watched_lately(account_id text not null, media_key text not null, media_type text not null, title text not null, at integer not null, primary key(account_id, media_key))`,
  `create table if not exists friends(account_id text not null, friend_id text not null, created_at integer not null, primary key(account_id, friend_id))`,
  `create table if not exists friend_requests(id text primary key, from_id text not null, to_id text not null, created_at integer not null, unique(from_id, to_id))`,
  `create index if not exists friend_requests_to on friend_requests(to_id)`,
  `create table if not exists conversations(
    id text primary key,
    kind text not null,
    title text,
    story text,
    goal text,
    spoiler_mode text not null default 'tagged',
    pair_key text unique,
    created_by text not null,
    created_at integer not null,
    last_activity integer not null,
    ready_check_at integer,
    notice_at integer
  )`,
  `create index if not exists conversations_activity on conversations(kind, last_activity)`,
  `create table if not exists conversation_members(
    conversation_id text not null,
    account_id text not null,
    role text not null default 'member',
    joined_at integer not null,
    last_read_at integer not null default 0,
    muted integer not null default 0,
    progress integer,
    share_progress integer not null default 0,
    ready integer not null default 0,
    primary key(conversation_id, account_id)
  )`,
  `create index if not exists conversation_members_account on conversation_members(account_id)`,
  `create table if not exists conversation_pins(conversation_id text not null, post_id text not null, pinned_at integer not null, primary key(conversation_id, post_id))`,
];

export const CONVERSATION_KINDS = ["dm", "group", "story", "reading"] as const;
export type ConversationKind = (typeof CONVERSATION_KINDS)[number];
const PREFIX: Record<ConversationKind, string> = { dm: "d", group: "g", story: "s", reading: "r" };
const FEATURE_OF: Record<ConversationKind, Feature> = { dm: "messages", group: "groups", story: "storyRooms", reading: "readingTogether" };

/** Formats a Story Room or shared title can be: catalog kinds plus original web novels and "other". */
export const STORY_FORMATS = [...MEDIA_TYPES, "original_web_novel", "other"] as const;

export const PRIVACY_DEFAULTS = { watching: "nobody", lately: "nobody", invites: "friends" } as const;
export type PrivacyWhat = keyof typeof PRIVACY_DEFAULTS;
const WHO = ["nobody", "chosen", "friends"];

export const SOCIAL_LIMITS = {
  /** "Watching now" ends by itself when the app stops saying so. */
  watchingMs: 10 * 60_000,
  /** This long on a title before it counts as watched lately. */
  latelyAfterMs: 10 * 60_000,
  latelyKept: 5,
  latelyMs: 30 * 24 * 3_600_000,
  friends: 200,
  pendingOutgoing: 50,
  groupMembers: 20,
  roomMembers: 30,
  pins: 20,
  lookupsPerHour: 10,
  lookupsPerDay: 30,
  conversationsPerDay: 20,
  /** Presence shows only "active recently" (never exact times). */
  activeWindowMs: 10 * 60_000,
  /** Story Rooms are kept while active and deleted after this long without messages (notice first). */
  storyIdleMs: 365 * DAY,
  storyNoticeMs: 30 * DAY,
};

export interface StoryIdentity {
  format: string;
  title: string;
  author: string | null;
  year: number | null;
  /** Public catalog identity when there is one ("tmdb:tv:1399", "anilist:21", …); null for originals. */
  mediaKey: string | null;
}

export interface TitleCardInput {
  kind: "share" | "recommend" | "extensions" | "party";
  titles: StoryIdentity[];
  pack?: string;
  /** kind "party" only: an invitation to the sender's own Watch Party. */
  partyId?: string;
  season?: number;
  episode?: number;
  scheduledAt?: number | null;
}

export interface Goal {
  unit: "chapter" | "volume" | "episode";
  target: number;
  dueAt: number | null;
}

function normalizeCode(code: unknown): string {
  if (typeof code !== "string") return "";
  return code.toUpperCase().replace(/^MUGIFRIEND:/, "").replace(/[^A-Z0-9]/g, "");
}

function displayCode(code: string): string {
  return code.match(/.{1,5}/g)?.join("-") ?? code;
}

function kindOf(conversationId: string): ConversationKind | null {
  const m = /^conv:([dgsr])-/.exec(conversationId);
  if (!m) return null;
  return (Object.keys(PREFIX) as ConversationKind[]).find((k) => PREFIX[k] === m[1]) ?? null;
}

/** Story Rooms keep their messages while active (the Room object deletes them after a year idle). */
export function keepsMessages(roomId: string): boolean {
  return roomId.startsWith("conv:s-");
}

export const SOCIAL = {
  // ---------------------------------------------------------------- friends

  /** The member's own friend code (made on first use). Shown only to them; never public. */
  friendCode(this: Directory, session: Session): string {
    const row = this.sql.exec<Row>(`select code from friend_codes where account_id = ?`, session.accountId)[0];
    if (row) return displayCode(str(row, "code"));
    const code = this.newCode(2).replace(/-/g, "");
    this.sql.exec(`insert into friend_codes(account_id, code, created_at) values (?, ?, ?)`, session.accountId, code, this.clock.now());
    return displayCode(code);
  },

  /** A new code: the old one stops working at once (pending requests already sent stay). */
  rotateFriendCode(this: Directory, session: Session): { code: string } {
    this.requireWritable(session);
    if (!this.rate(`friend_code:${session.accountId}`, DAY, 5)) throw new ApiError(429, "slow_down", "You've changed your code a lot today.");
    this.sql.exec(`delete from friend_codes where account_id = ?`, session.accountId);
    return { code: this.friendCode(session) };
  },

  /** Lookups are rate-limited so codes can't be guessed; blocked people simply aren't found. */
  findByCode(this: Directory, session: Session, code: unknown): string {
    if (!this.rate(`friend_lookup:${session.accountId}`, 3_600_000, SOCIAL_LIMITS.lookupsPerHour) || !this.rate(`friend_lookup_day:${session.accountId}`, DAY, SOCIAL_LIMITS.lookupsPerDay)) {
      throw new ApiError(429, "slow_down", "Too many tries. Try again later.");
    }
    const normalized = normalizeCode(code);
    const row = (normalized.length === 10 || normalized.length === 15) ? this.sql.exec<Row>(
      `select f.account_id from friend_codes f join accounts a on a.id = f.account_id where f.code = ? and a.status not in ('deleted', 'banned')`, normalized,
    )[0] : undefined;
    if (!row) throw new ApiError(404, "no_code", "No one has that friend code.");
    const id = str(row, "account_id");
    if (id === session.accountId) throw new ApiError(400, "self", "That's your own code.");
    if (this.eitherBlocked(session.accountId, id)) throw new ApiError(404, "no_code", "No one has that friend code.");
    return id;
  },

  /** Step 1: check who a code belongs to (username and avatar only) before sending a request. */
  lookupFriendCode(this: Directory, session: Session, code: unknown): { profile: PublicProfile; alreadyFriends: boolean; pending: boolean } {
    this.requireFeature("messages");
    const id = this.findByCode(session, code);
    return {
      profile: this.publicProfiles([this.publicIdOf(id)])[0],
      alreadyFriends: this.areFriends(session.accountId, id),
      pending: !!this.sql.exec<Row>(`select 1 from friend_requests where from_id = ? and to_id = ?`, session.accountId, id)[0],
    };
  },

  /** Step 2: send the request. If they already asked you, you become friends straight away. */
  sendFriendRequest(this: Directory, session: Session, code: unknown): { status: "sent" | "friends" } {
    this.requireFeature("messages");
    this.requireWritable(session);
    const id = this.findByCode(session, code);
    if (this.areFriends(session.accountId, id)) return { status: "friends" };
    const theirs = this.sql.exec<Row>(`select id from friend_requests where from_id = ? and to_id = ?`, id, session.accountId)[0];
    if (theirs) {
      this.makeFriends(session.accountId, id);
      this.push([id], { k: "friends", n: this.nameOf(session) });
      return { status: "friends" };
    }
    const outgoing = num(this.sql.exec<Row>(`select count(*) as n from friend_requests where from_id = ?`, session.accountId)[0], "n");
    if (outgoing >= SOCIAL_LIMITS.pendingOutgoing) throw new ApiError(429, "too_many", "You have a lot of requests waiting already.");
    this.requireFriendRoom(session.accountId);
    const waiting = this.sql.exec<Row>(`select 1 from friend_requests where from_id = ? and to_id = ?`, session.accountId, id)[0];
    this.sql.exec(`insert or ignore into friend_requests(id, from_id, to_id, created_at) values (?, ?, ?, ?)`, randomId(), session.accountId, id, this.clock.now());
    if (!waiting && this.rate(`push:request:${session.accountId}:${id}`, DAY, 2)) this.push([id], { k: "request", n: this.nameOf(session) });
    return { status: "sent" };
  },

  answerFriendRequest(this: Directory, session: Session, requestId: string, accept: boolean): { status: "friends" | "declined" } {
    const row = this.sql.exec<Row>(`select * from friend_requests where id = ? and to_id = ?`, requestId, session.accountId)[0];
    if (!row) throw new ApiError(404, "request", "That request is no longer there.");
    this.sql.exec(`delete from friend_requests where id = ?`, requestId);
    if (!accept) return { status: "declined" };
    this.requireFeature("messages");
    this.requireWritable(session);
    if (this.eitherBlocked(session.accountId, str(row, "from_id"))) throw new ApiError(404, "request", "That request is no longer there.");
    this.makeFriends(session.accountId, str(row, "from_id"));
    this.push([str(row, "from_id")], { k: "friends", n: this.nameOf(session) });
    return { status: "friends" };
  },

  cancelFriendRequest(this: Directory, session: Session, requestId: string): void {
    this.sql.exec(`delete from friend_requests where id = ? and from_id = ?`, requestId, session.accountId);
  },

  removeFriend(this: Directory, session: Session, publicId: unknown): void {
    const id = this.accountIdFor(publicId);
    this.sql.exec(`delete from friends where (account_id = ? and friend_id = ?) or (account_id = ? and friend_id = ?)`, session.accountId, id, id, session.accountId);
  },

  /** Friends, requests and (only for friends who chose to show it) "active recently". */
  friendsOverview(this: Directory, session: Session): Record<string, unknown> {
    this.touchPresence(session);
    const now = this.clock.now();
    const friends = this.sql.exec<Row>(
      `select a.public_id, f.created_at, p.visible, p.seen_at from friends f join accounts a on a.id = f.friend_id
       left join presence p on p.account_id = f.friend_id where f.account_id = ? and a.status != 'deleted' order by a.handle_key`,
      session.accountId,
    );
    const profiles = new Map(this.publicProfiles(friends.map((r) => str(r, "public_id"))).map((p) => [p.id, p]));
    const incoming = this.sql.exec<Row>(`select r.id, a.public_id, r.created_at from friend_requests r join accounts a on a.id = r.from_id where r.to_id = ? order by r.created_at desc`, session.accountId);
    const outgoing = this.sql.exec<Row>(`select r.id, a.public_id, r.created_at from friend_requests r join accounts a on a.id = r.to_id where r.from_id = ? order by r.created_at desc`, session.accountId);
    const requestProfiles = new Map(this.publicProfiles([...incoming, ...outgoing].map((r) => str(r, "public_id"))).map((p) => [p.id, p]));
    const me = this.sql.exec<Row>(`select visible from presence where account_id = ?`, session.accountId)[0];
    return {
      code: this.friendCode(session),
      showActivity: me ? num(me, "visible") === 1 : false,
      friends: friends.map((r) => ({
        ...profiles.get(str(r, "public_id")),
        since: r.created_at,
        activeRecently: num(r, "visible") === 1 && now - num(r, "seen_at") < SOCIAL_LIMITS.activeWindowMs,
        ...this.sharedWatching(this.accountIdFor(str(r, "public_id")), session.accountId),
      })),
      incoming: incoming.map((r) => ({ id: r.id, from: requestProfiles.get(str(r, "public_id")), at: r.created_at })),
      outgoing: outgoing.map((r) => ({ id: r.id, to: requestProfiles.get(str(r, "public_id")), at: r.created_at })),
    };
  },

  // ---------------------------------------------------------------- who can see what you watch

  privacyOf(this: Directory, accountId: string, what: PrivacyWhat): string {
    const row = this.sql.exec<Row>(`select who from privacy where account_id = ? and what = ?`, accountId, what)[0];
    return row ? str(row, "who") : PRIVACY_DEFAULTS[what];
  },

  /** May [friendId] (already a friend) see or do this with [accountId]? */
  privacyAllows(this: Directory, accountId: string, what: PrivacyWhat, friendId: string): boolean {
    const who = this.privacyOf(accountId, what);
    if (who !== "chosen") return who === "friends";
    return this.sql.exec<Row>(`select 1 from privacy_chosen where account_id = ? and what = ? and friend_id = ?`, accountId, what, friendId).length > 0;
  },

  privacySettings(this: Directory, session: Session): Record<string, unknown> {
    const me = this.sql.exec<Row>(`select visible from presence where account_id = ?`, session.accountId)[0];
    const chosen = (what: PrivacyWhat) => this.sql.exec<Row>(
      `select a.public_id from privacy_chosen c join accounts a on a.id = c.friend_id join friends f on f.account_id = c.account_id and f.friend_id = c.friend_id
       where c.account_id = ? and c.what = ? order by a.handle_key`, session.accountId, what,
    ).map((r) => str(r, "public_id"));
    const one = (what: PrivacyWhat) => ({ who: this.privacyOf(session.accountId, what), chosen: chosen(what) });
    return { active: me ? num(me, "visible") === 1 : false, watching: one("watching"), lately: one("lately"), invites: one("invites") };
  },

  setPrivacy(this: Directory, session: Session, input: Record<string, unknown>): Record<string, unknown> {
    const what = input.what as PrivacyWhat;
    if (!Object.hasOwn(PRIVACY_DEFAULTS, String(what)) || !WHO.includes(input.who as string)) throw new ApiError(400, "privacy", "Choose who can see this.");
    if (!this.rate(`privacy:${session.accountId}`, 3_600_000, 120)) throw new ApiError(429, "slow_down", "Please wait a moment.");
    if (input.chosen !== undefined) {
      if (!Array.isArray(input.chosen) || input.chosen.length > SOCIAL_LIMITS.friends) throw new ApiError(400, "privacy", "Choose from your friends.");
      const ids = [...new Set(input.chosen)].map((p) => this.accountIdFor(p));
      if (ids.some((id) => !this.areFriends(session.accountId, id))) throw new ApiError(403, "not_friends", "Choose from your friends.");
      this.sql.exec(`delete from privacy_chosen where account_id = ? and what = ?`, session.accountId, what);
      for (const id of ids) this.sql.exec(`insert into privacy_chosen(account_id, what, friend_id) values (?, ?, ?)`, session.accountId, what, id);
    }
    this.sql.exec(`insert into privacy(account_id, what, who) values (?, ?, ?) on conflict(account_id, what) do update set who = excluded.who`, session.accountId, what, input.who as string);
    // "nobody" also forgets what was kept
    if (input.who === "nobody") this.forgetWatching(session.accountId, what);
    return this.privacySettings(session);
  },

  forgetWatching(this: Directory, accountId: string, what: PrivacyWhat): void {
    if (what === "lately") this.sql.exec(`delete from watched_lately where account_id = ?`, accountId);
    if (what !== "invites" && this.privacyOf(accountId, "watching") === "nobody" && this.privacyOf(accountId, "lately") === "nobody") this.sql.exec(`delete from watching where account_id = ?`, accountId);
  },

  /** The app says what's on: a public catalog title only, never the episode's source. Kept only when someone may see it. */
  setWatching(this: Directory, session: Session, input: Record<string, unknown>): { shared: boolean } {
    const now = this.privacyOf(session.accountId, "watching") !== "nobody";
    const lately = this.privacyOf(session.accountId, "lately") !== "nobody";
    if (input.stop === true || (!now && !lately)) {
      this.sql.exec(`delete from watching where account_id = ?`, session.accountId);
      return { shared: now || lately };
    }
    const type = input.mediaType === "series" ? "tv" : input.mediaType;
    if (typeof input.mediaKey !== "string" || !validMediaKey(input.mediaKey) || typeof type !== "string" || !(MEDIA_TYPES as readonly string[]).includes(type)) throw new ApiError(400, "media", "Only titles from the public catalog can be shown.");
    if (!this.rate(`watching:${session.accountId}`, 3_600_000, 60)) throw new ApiError(429, "slow_down", "Please wait a moment.");
    if (typeof input.title !== "string" || this.hate().nameProblem(input.title) === "censor") throw new ApiError(400, "title", "That title can't be shown.");
    const title = this.checkUserText(input.title, "general", 120).text.replace(/\n/g, " ");
    const at = this.clock.now();
    const before = this.sql.exec<Row>(`select media_key, started_at, seen_at from watching where account_id = ?`, session.accountId)[0];
    const same = before && str(before, "media_key") === input.mediaKey && at - num(before, "seen_at") < SOCIAL_LIMITS.watchingMs;
    const started = same ? num(before, "started_at") : at;
    this.sql.exec(
      `insert into watching(account_id, media_key, media_type, title, started_at, seen_at) values (?, ?, ?, ?, ?, ?)
       on conflict(account_id) do update set media_key = excluded.media_key, media_type = excluded.media_type, title = excluded.title, started_at = excluded.started_at, seen_at = excluded.seen_at`,
      session.accountId, input.mediaKey, type, title, started, at,
    );
    if (lately && at - started >= SOCIAL_LIMITS.latelyAfterMs) {
      this.sql.exec(
        `insert into watched_lately(account_id, media_key, media_type, title, at) values (?, ?, ?, ?, ?) on conflict(account_id, media_key) do update set title = excluded.title, at = excluded.at`,
        session.accountId, input.mediaKey, type, title, at,
      );
      this.sql.exec(`delete from watched_lately where account_id = ? and media_key not in (select media_key from watched_lately where account_id = ? order by at desc limit ?)`, session.accountId, session.accountId, SOCIAL_LIMITS.latelyKept);
    }
    return { shared: true };
  },

  /** What one friend may see of another: only what that person shares, with them. */
  sharedWatching(this: Directory, accountId: string, viewerId: string): Record<string, unknown> {
    const now = this.clock.now();
    const out: Record<string, unknown> = {};
    if (this.privacyAllows(accountId, "watching", viewerId)) {
      const w = this.sql.exec<Row>(`select media_key, media_type, title, seen_at from watching where account_id = ?`, accountId)[0];
      if (w && now - num(w, "seen_at") < SOCIAL_LIMITS.watchingMs) out.watching = { mediaKey: w.media_key, mediaType: w.media_type, title: w.title };
    }
    if (this.privacyAllows(accountId, "lately", viewerId)) {
      const list = this.sql.exec<Row>(`select media_key, media_type, title from watched_lately where account_id = ? and at > ? order by at desc`, accountId, now - SOCIAL_LIMITS.latelyMs);
      if (list.length) out.lately = list.map((r) => ({ mediaKey: r.media_key, mediaType: r.media_type, title: r.title }));
    }
    return out;
  },

  /** Hidden by default. When shown, friends only ever see "active recently". */
  setPresence(this: Directory, session: Session, visible: unknown): { showActivity: boolean } {
    const on = visible === true;
    this.sql.exec(
      `insert into presence(account_id, visible, seen_at) values (?, ?, ?) on conflict(account_id) do update set visible = excluded.visible, seen_at = excluded.seen_at`,
      session.accountId, on ? 1 : 0, on ? this.clock.now() : 0,
    );
    return { showActivity: on };
  },

  touchPresence(this: Directory, session: Session): void {
    const row = this.sql.exec<Row>(`select visible, seen_at from presence where account_id = ?`, session.accountId)[0];
    if (row && num(row, "visible") === 1 && this.clock.now() - num(row, "seen_at") > 2 * 60_000) {
      this.sql.exec(`update presence set seen_at = ? where account_id = ?`, this.clock.now(), session.accountId);
    }
  },

  areFriends(this: Directory, a: string, b: string): boolean {
    return !!this.sql.exec<Row>(`select 1 from friends where account_id = ? and friend_id = ?`, a, b)[0];
  },

  eitherBlocked(this: Directory, a: string, b: string): boolean {
    return !!this.sql.exec<Row>(
      `select 1 from blocks x join accounts aa on aa.public_id = x.target_public_id
       where x.kind = 'block' and ((x.account_id = ? and aa.id = ?) or (x.account_id = ? and aa.id = ?))`,
      a, b, b, a,
    )[0];
  },

  requireFriendRoom(this: Directory, accountId: string): void {
    const n = num(this.sql.exec<Row>(`select count(*) as n from friends where account_id = ?`, accountId)[0], "n");
    if (n >= SOCIAL_LIMITS.friends) throw new ApiError(409, "friends_full", "Friend lists can hold up to 200 people.");
  },

  makeFriends(this: Directory, a: string, b: string): void {
    this.requireFriendRoom(a);
    this.requireFriendRoom(b);
    const now = this.clock.now();
    this.sql.exec(`insert or ignore into friends(account_id, friend_id, created_at) values (?, ?, ?)`, a, b, now);
    this.sql.exec(`insert or ignore into friends(account_id, friend_id, created_at) values (?, ?, ?)`, b, a, now);
    this.sql.exec(`delete from friend_requests where (from_id = ? and to_id = ?) or (from_id = ? and to_id = ?)`, a, b, b, a);
  },

  /** Blocking someone also ends the friendship and any requests between you. */
  onBlocked(this: Directory, accountId: string, targetPublicId: string): void {
    const target = this.accountIdFor(targetPublicId);
    this.sql.exec(`delete from friends where (account_id = ? and friend_id = ?) or (account_id = ? and friend_id = ?)`, accountId, target, target, accountId);
    this.sql.exec(`delete from friend_requests where (from_id = ? and to_id = ?) or (from_id = ? and to_id = ?)`, accountId, target, target, accountId);
  },

  // ---------------------------------------------------------------- conversations

  /**
   * New conversation. Direct messages: one per pair of friends (opening it again returns the same
   * one). Groups, Story Rooms and Reading Together: the creator invites friends.
   */
  createConversation(this: Directory, session: Session, input: Record<string, unknown>): Record<string, unknown> {
    const kind = input.kind as ConversationKind;
    if (!(CONVERSATION_KINDS as readonly string[]).includes(kind)) throw new ApiError(400, "kind", "Choose what to start.");
    this.requireFeature(FEATURE_OF[kind]);
    this.requireWritable(session);
    this.requireCapacity("conserve");
    const now = this.clock.now();
    if (kind === "dm") {
      const other = this.accountIdFor(input.with);
      if (!this.areFriends(session.accountId, other) || this.eitherBlocked(session.accountId, other)) {
        throw new ApiError(403, "not_friends", "You can message friends only.");
      }
      const pair = [session.accountId, other].sort().join(":");
      const existing = this.sql.exec<Row>(`select id from conversations where pair_key = ?`, pair)[0];
      if (existing) {
        // Someone who left a direct message is added back when it's opened again.
        for (const id of [session.accountId, other]) {
          this.sql.exec(`insert or ignore into conversation_members(conversation_id, account_id, role, joined_at) values (?, ?, 'member', ?)`, str(existing, "id"), id, now);
        }
        return this.conversationInfo(session, str(existing, "id"));
      }
      if (!this.rate(`conversations:${session.accountId}`, DAY, SOCIAL_LIMITS.conversationsPerDay * 3)) throw new ApiError(429, "slow_down", "You've started a lot of chats today.");
      const id = `conv:d-${randomId()}`;
      this.sql.exec(`insert into conversations(id, kind, pair_key, created_by, created_at, last_activity) values (?, 'dm', ?, ?, ?, ?)`, id, pair, session.accountId, now, now);
      for (const m of [session.accountId, other]) {
        this.sql.exec(`insert into conversation_members(conversation_id, account_id, role, joined_at) values (?, ?, 'member', ?)`, id, m, now);
      }
      return this.conversationInfo(session, id);
    }
    if (!this.rate(`conversations:${session.accountId}`, DAY, SOCIAL_LIMITS.conversationsPerDay)) throw new ApiError(429, "slow_down", "You've started a lot of chats today.");
    const title = this.conversationTitle(input.title, kind !== "group");
    const story = kind === "story" || kind === "reading" ? this.storyIdentity(input.story) : null;
    const goal = input.goal === undefined || input.goal === null ? null : this.goal(input.goal);
    const spoilerMode = input.spoilerMode === "strict" ? "strict" : "tagged";
    const invitees = this.inviteesFor(session, input.members, 0, kind);
    const id = `conv:${PREFIX[kind]}-${randomId()}`;
    this.sql.exec(
      `insert into conversations(id, kind, title, story, goal, spoiler_mode, created_by, created_at, last_activity) values (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id, kind, title ?? (story ? story.title : null), story ? JSON.stringify(story) : null, goal ? JSON.stringify(goal) : null, spoilerMode, session.accountId, now, now,
    );
    this.sql.exec(`insert into conversation_members(conversation_id, account_id, role, joined_at) values (?, ?, 'owner', ?)`, id, session.accountId, now);
    for (const m of invitees) this.sql.exec(`insert into conversation_members(conversation_id, account_id, role, joined_at) values (?, ?, 'member', ?)`, id, m, now);
    return this.conversationInfo(session, id);
  },

  conversationTitle(this: Directory, title: unknown, optional: boolean): string | null {
    if (title === undefined || title === null || title === "") {
      if (optional) return null;
      throw new ApiError(400, "title", "Give the group a name.");
    }
    if (typeof title !== "string" || this.hate().nameProblem(title) === "censor") throw new ApiError(400, "title", "That name isn't allowed.");
    return this.checkUserText(title, "general", 80).text.replace(/\n/g, " ");
  },

  /** Any story, including original web novels: a title and format, optionally an author and a public catalog id. No URLs. */
  storyIdentity(this: Directory, input: unknown): StoryIdentity {
    const s = (input ?? {}) as Record<string, unknown>;
    if (typeof s.format !== "string" || !(STORY_FORMATS as readonly string[]).includes(s.format)) throw new ApiError(400, "format", "Choose what kind of story it is.");
    if (typeof s.title !== "string" || !s.title.trim() || this.hate().nameProblem(s.title) === "censor") throw new ApiError(400, "title", "Add the story's title.");
    const title = this.checkUserText(s.title, "general", 120).text.replace(/\n/g, " ");
    let author: string | null = null;
    if (typeof s.author === "string" && s.author.trim()) {
      if (this.hate().nameProblem(s.author) === "censor") throw new ApiError(400, "author", "That name isn't allowed.");
      author = this.checkUserText(s.author, "general", 80).text.replace(/\n/g, " ");
    }
    const year = typeof s.year === "number" && Number.isInteger(s.year) && s.year > 1800 && s.year < 2200 ? s.year : null;
    let mediaKey: string | null = null;
    if (s.mediaKey !== undefined && s.mediaKey !== null) {
      if (typeof s.mediaKey !== "string" || !validMediaKey(s.mediaKey)) throw new ApiError(400, "media", "That isn't a public catalog title.");
      mediaKey = s.mediaKey;
    }
    return { format: s.format, title, author, year, mediaKey };
  },

  goal(this: Directory, input: unknown): Goal {
    const g = (input ?? {}) as Record<string, unknown>;
    if (g.unit !== "chapter" && g.unit !== "volume" && g.unit !== "episode") throw new ApiError(400, "goal", "Choose chapters, volumes or episodes.");
    const target = Number(g.target);
    if (!Number.isInteger(target) || target < 1 || target > 100_000) throw new ApiError(400, "goal", "Choose a chapter, volume or episode number.");
    const dueAt = typeof g.dueAt === "number" && g.dueAt > this.clock.now() ? g.dueAt : null;
    return { unit: g.unit, target, dueAt };
  },

  /** Only your friends (not blocked either way), within the size limit. */
  inviteesFor(this: Directory, session: Session, members: unknown, current: number, kind: ConversationKind): string[] {
    const list = Array.isArray(members) ? [...new Set(members.filter((x): x is string => typeof x === "string"))] : [];
    const max = kind === "group" ? SOCIAL_LIMITS.groupMembers : SOCIAL_LIMITS.roomMembers;
    if (current + list.length + (current === 0 ? 1 : 0) > max) throw new ApiError(400, "too_many", `Up to ${max} people can be in this.`);
    return list.map((publicId) => {
      const id = this.accountIdFor(publicId);
      if (id === session.accountId) throw new ApiError(400, "self", "You're already in it.");
      if (!this.areFriends(session.accountId, id) || this.eitherBlocked(session.accountId, id)) throw new ApiError(403, "not_friends", "You can only add your friends.");
      return id;
    });
  },

  conversationRow(this: Directory, conversationId: string): Row {
    const row = this.sql.exec<Row>(`select * from conversations where id = ?`, conversationId)[0];
    if (!row) throw new ApiError(404, "conversation", "Chat not found.");
    return row;
  },

  /** Members only; otherwise the chat doesn't exist for you (staff included). */
  membership(this: Directory, session: Session, conversationId: string): { row: Row; member: Row } {
    const row = this.conversationRow(conversationId);
    const member = this.sql.exec<Row>(`select * from conversation_members where conversation_id = ? and account_id = ?`, conversationId, session.accountId)[0];
    if (!member) throw new ApiError(404, "conversation", "Chat not found.");
    this.requireFeature(FEATURE_OF[str(row, "kind") as ConversationKind]);
    return { row, member };
  },

  requireConversationAdmin(this: Directory, member: Row, ownerOnly = false): void {
    const role = str(member, "role");
    if (role !== "owner" && (ownerOnly || role !== "admin")) throw new ApiError(403, "not_admin", ownerOnly ? "Only the owner can do that." : "Only owners and admins can do that.");
  },

  /** Room details for the message routes (conversation chats reuse the room code). */
  conversationRoom(this: Directory, session: Session, conversationId: string): RoomInfo {
    const { row } = this.membership(session, conversationId);
    const kind = str(row, "kind");
    const story = row.story ? (JSON.parse(str(row, "story")) as StoryIdentity) : null;
    return {
      id: conversationId, kind: kind === "story" || kind === "reading" ? "story" : kind, area: "general",
      mediaKey: story?.mediaKey ?? null, mediaType: story?.format ?? null, title: str(row, "title"),
      locked: false, slowModeMs: 0, followers: "<10", recentlyActive: true, system: false,
    };
  },

  /** Direct messages need you to still be friends and not blocked; everyone else just needs membership. */
  requireCanPost(this: Directory, session: Session, conversationId: string): void {
    const { row } = this.membership(session, conversationId);
    if (str(row, "kind") !== "dm") return;
    const other = this.sql.exec<Row>(`select account_id from conversation_members where conversation_id = ? and account_id != ?`, conversationId, session.accountId)[0]
      ?? { account_id: str(row, "pair_key").split(":").find((x) => x !== session.accountId) };
    const otherId = str(other, "account_id");
    if (this.eitherBlocked(session.accountId, otherId) || !this.areFriends(session.accountId, otherId)) {
      throw new ApiError(403, "not_friends", "You can't send messages in this chat.");
    }
  },

  noteConversationActivity(this: Directory, session: Session, conversationId: string): void {
    const now = this.clock.now();
    this.sql.exec(`update conversations set last_activity = ?, notice_at = null where id = ?`, now, conversationId);
    this.sql.exec(`update conversation_members set last_read_at = ? where conversation_id = ? and account_id = ?`, now, conversationId, session.accountId);
    this.touchPresence(session);
  },

  conversationInfo(this: Directory, session: Session, conversationId: string): Record<string, unknown> {
    const { row, member } = this.membership(session, conversationId);
    const members = this.sql.exec<Row>(
      `select a.public_id, m.role, m.progress, m.share_progress, m.ready, m.joined_at from conversation_members m join accounts a on a.id = m.account_id
       where m.conversation_id = ? and a.status != 'deleted' order by m.joined_at asc`, conversationId,
    );
    const profiles = new Map(this.publicProfiles(members.map((r) => str(r, "public_id"))).map((p) => [p.id, p]));
    const kind = str(row, "kind");
    const readyCheck = row.ready_check_at != null;
    const noticeAt = row.notice_at != null ? num(row, "notice_at") : null;
    return {
      id: conversationId,
      kind,
      title: row.title ?? null,
      story: row.story ? JSON.parse(str(row, "story")) : null,
      goal: row.goal ? JSON.parse(str(row, "goal")) : null,
      spoilerMode: str(row, "spoiler_mode"),
      myRole: str(member, "role"),
      muted: num(member, "muted") === 1,
      lastActivity: row.last_activity,
      unread: num(row, "last_activity") > num(member, "last_read_at"),
      members: members.map((r) => ({
        ...profiles.get(str(r, "public_id")),
        role: str(r, "role"),
        // Reading progress only for people who chose to share it.
        progress: num(r, "share_progress") === 1 && r.progress != null ? num(r, "progress") : null,
        ready: readyCheck ? num(r, "ready") === 1 : null,
      })),
      readyCheck,
      pins: this.sql.exec<Row>(`select post_id from conversation_pins where conversation_id = ? order by pinned_at desc`, conversationId).map((r) => str(r, "post_id")),
      // Story Rooms: when deletion after a year without messages is coming up.
      deletionNoticeAt: noticeAt,
      deletesAt: kind === "story" && noticeAt ? num(row, "last_activity") + SOCIAL_LIMITS.storyIdleMs : null,
    };
  },

  listConversations(this: Directory, session: Session): Record<string, unknown>[] {
    this.touchPresence(session);
    const rows = this.sql.exec<Row>(
      `select c.*, m.last_read_at, m.muted, m.role from conversation_members m join conversations c on c.id = m.conversation_id
       where m.account_id = ? order by c.last_activity desc limit 200`, session.accountId,
    );
    const features = this.features();
    const out: Record<string, unknown>[] = [];
    for (const r of rows) {
      const kind = str(r, "kind") as ConversationKind;
      const others = this.sql.exec<Row>(
        `select a.public_id from conversation_members m join accounts a on a.id = m.account_id where m.conversation_id = ? and m.account_id != ? and a.status != 'deleted' order by m.joined_at limit 4`,
        str(r, "id"), session.accountId,
      ).map((x) => str(x, "public_id"));
      out.push({
        id: r.id, kind, title: r.title ?? null, story: r.story ? JSON.parse(str(r, "story")) : null,
        with: this.publicProfiles(others), lastActivity: r.last_activity, unread: num(r, "last_activity") > num(r, "last_read_at"),
        muted: num(r, "muted") === 1, myRole: r.role, paused: !features.all || !features[FEATURE_OF[kind]],
      });
    }
    return out;
  },

  /** Unread counts for the app badge (no names, titles or text). */
  socialUnread(this: Directory, session: Session): { requests: number; chats: number; latest: number } {
    const waiting = this.sql.exec<Row>(
      `select count(*) as n, max(c.last_activity) as latest from conversation_members m join conversations c on c.id = m.conversation_id where m.account_id = ? and m.muted = 0 and c.last_activity > m.last_read_at`,
      session.accountId,
    )[0];
    return {
      requests: num(this.sql.exec<Row>(`select count(*) as n from friend_requests where to_id = ?`, session.accountId)[0], "n"),
      chats: num(waiting, "n"),
      // so the small check notices one more message in a chat that already waits
      latest: num(waiting, "latest"),
    };
  },

  updateConversation(this: Directory, session: Session, conversationId: string, input: Record<string, unknown>): Record<string, unknown> {
    const { row, member } = this.membership(session, conversationId);
    if (str(row, "kind") === "dm") throw new ApiError(400, "dm", "Direct messages have no settings.");
    this.requireWritable(session);
    this.requireConversationAdmin(member);
    if (input.title !== undefined) this.sql.exec(`update conversations set title = ? where id = ?`, this.conversationTitle(input.title, str(row, "kind") !== "group"), conversationId);
    if (input.goal !== undefined) this.sql.exec(`update conversations set goal = ? where id = ?`, input.goal === null ? null : JSON.stringify(this.goal(input.goal)), conversationId);
    if (input.spoilerMode !== undefined) this.sql.exec(`update conversations set spoiler_mode = ? where id = ?`, input.spoilerMode === "strict" ? "strict" : "tagged", conversationId);
    if (input.story !== undefined && (str(row, "kind") === "story" || str(row, "kind") === "reading")) {
      this.sql.exec(`update conversations set story = ? where id = ?`, JSON.stringify(this.storyIdentity(input.story)), conversationId);
    }
    return this.conversationInfo(session, conversationId);
  },

  addConversationMembers(this: Directory, session: Session, conversationId: string, members: unknown): Record<string, unknown> {
    const { row, member } = this.membership(session, conversationId);
    const kind = str(row, "kind") as ConversationKind;
    if (kind === "dm") throw new ApiError(400, "dm", "Start a group to chat with more people.");
    this.requireWritable(session);
    this.requireConversationAdmin(member);
    const current = num(this.sql.exec<Row>(`select count(*) as n from conversation_members where conversation_id = ?`, conversationId)[0], "n");
    const now = this.clock.now();
    for (const id of this.inviteesFor(session, members, current, kind)) {
      this.sql.exec(`insert or ignore into conversation_members(conversation_id, account_id, role, joined_at) values (?, ?, 'member', ?)`, conversationId, id, now);
    }
    return this.conversationInfo(session, conversationId);
  },

  removeConversationMember(this: Directory, session: Session, conversationId: string, publicId: unknown): Record<string, unknown> {
    const { member } = this.membership(session, conversationId);
    this.requireConversationAdmin(member);
    const target = this.accountIdFor(publicId);
    const theirs = this.sql.exec<Row>(`select role from conversation_members where conversation_id = ? and account_id = ?`, conversationId, target)[0];
    if (!theirs) throw new ApiError(404, "member", "They're not in this chat.");
    if (str(theirs, "role") === "owner" || (str(theirs, "role") === "admin" && str(member, "role") !== "owner")) throw new ApiError(403, "not_admin", "You can't remove them.");
    this.sql.exec(`delete from conversation_members where conversation_id = ? and account_id = ?`, conversationId, target);
    return this.conversationInfo(session, conversationId);
  },

  setConversationRole(this: Directory, session: Session, conversationId: string, publicId: unknown, role: unknown): Record<string, unknown> {
    const { member } = this.membership(session, conversationId);
    this.requireConversationAdmin(member, true);
    const target = this.accountIdFor(publicId);
    if (target === session.accountId) throw new ApiError(400, "self", "Choose someone else.");
    if (role !== "admin" && role !== "member" && role !== "owner") throw new ApiError(400, "role", "Choose a role.");
    const theirs = this.sql.exec<Row>(`select 1 from conversation_members where conversation_id = ? and account_id = ?`, conversationId, target)[0];
    if (!theirs) throw new ApiError(404, "member", "They're not in this chat.");
    this.sql.exec(`update conversation_members set role = ? where conversation_id = ? and account_id = ?`, role, conversationId, target);
    // Handing over ownership makes the old owner an admin.
    if (role === "owner") this.sql.exec(`update conversation_members set role = 'admin' where conversation_id = ? and account_id = ?`, conversationId, session.accountId);
    return this.conversationInfo(session, conversationId);
  },

  /**
   * Leave. The last person out deletes the chat. An owner who leaves hands over to the longest-
   * standing admin (or member). Returns whether the chat's messages should now be wiped.
   */
  leaveConversation(this: Directory, session: Session, conversationId: string): { deleted: boolean } {
    const row = this.conversationRow(conversationId);
    const member = this.sql.exec<Row>(`select role from conversation_members where conversation_id = ? and account_id = ?`, conversationId, session.accountId)[0];
    if (!member) throw new ApiError(404, "conversation", "Chat not found.");
    this.sql.exec(`delete from conversation_members where conversation_id = ? and account_id = ?`, conversationId, session.accountId);
    const left = this.sql.exec<Row>(`select account_id, role from conversation_members where conversation_id = ? order by case role when 'admin' then 0 else 1 end, joined_at asc`, conversationId);
    // A direct message stays for the other person until they leave too.
    if (!left.length) return this.dropConversation(conversationId);
    if (str(member, "role") === "owner" && str(row, "kind") !== "dm") {
      this.sql.exec(`update conversation_members set role = 'owner' where conversation_id = ? and account_id = ?`, conversationId, str(left[0], "account_id"));
    }
    return { deleted: false };
  },

  /** Owner only: deletes the chat for everyone. Reports already filed keep their evidence copies. */
  deleteConversation(this: Directory, session: Session, conversationId: string): { deleted: boolean } {
    const { row, member } = this.membership(session, conversationId);
    if (str(row, "kind") === "dm") throw new ApiError(400, "dm", "Leave the chat instead.");
    this.requireConversationAdmin(member, true);
    return this.dropConversation(conversationId);
  },

  dropConversation(this: Directory, conversationId: string): { deleted: boolean } {
    for (const table of ["conversation_members", "conversation_pins"]) this.sql.exec(`delete from ${table} where conversation_id = ?`, conversationId);
    this.sql.exec(`delete from conversations where id = ?`, conversationId);
    this.sql.exec(`delete from account_rooms where room_id = ?`, conversationId);
    return { deleted: true };
  },

  markConversationRead(this: Directory, session: Session, conversationId: string): void {
    this.membership(session, conversationId);
    this.sql.exec(`update conversation_members set last_read_at = ? where conversation_id = ? and account_id = ?`, this.clock.now(), conversationId, session.accountId);
  },

  muteConversation(this: Directory, session: Session, conversationId: string, on: unknown): void {
    this.membership(session, conversationId);
    this.sql.exec(`update conversation_members set muted = ? where conversation_id = ? and account_id = ?`, on === true ? 1 : 0, conversationId, session.accountId);
  },

  /** Pins: owners and admins; the message must exist in this chat (checked by the caller). */
  setPin(this: Directory, session: Session, conversationId: string, postId: string, on: boolean): string[] {
    const { row, member } = this.membership(session, conversationId);
    if (str(row, "kind") !== "dm") this.requireConversationAdmin(member);
    if (on) {
      const n = num(this.sql.exec<Row>(`select count(*) as n from conversation_pins where conversation_id = ?`, conversationId)[0], "n");
      if (n >= SOCIAL_LIMITS.pins) throw new ApiError(409, "pins_full", "Unpin something first.");
      this.sql.exec(`insert or ignore into conversation_pins(conversation_id, post_id, pinned_at) values (?, ?, ?)`, conversationId, postId, this.clock.now());
    } else {
      this.sql.exec(`delete from conversation_pins where conversation_id = ? and post_id = ?`, conversationId, postId);
    }
    return this.sql.exec<Row>(`select post_id from conversation_pins where conversation_id = ? order by pinned_at desc`, conversationId).map((r) => str(r, "post_id"));
  },

  // ---------------------------------------------------------------- Watch Party invitations (friends only)

  /** Friends you can invite (not blocked, not already in), within the 8-person limit. */
  partyInvitees(this: Directory, session: Session, members: unknown, current: number): string[] {
    const list = Array.isArray(members) ? [...new Set(members.filter((x): x is string => typeof x === "string"))] : [];
    if (current + list.length > this.config.party.maxMembers) throw new ApiError(400, "too_many", `Up to ${this.config.party.maxMembers} people can watch together.`);
    return list.map((publicId) => {
      const id = this.accountIdFor(publicId);
      if (id === session.accountId) throw new ApiError(400, "self", "You're already in it.");
      if (!this.areFriends(session.accountId, id) || this.eitherBlocked(session.accountId, id)) throw new ApiError(403, "not_friends", "You can only invite your friends.");
      if (!this.privacyAllows(id, "invites", session.accountId)) {
        throw new ApiError(403, "invites_off", `${this.publicProfiles([publicId])[0]?.handle ?? "This friend"} isn't taking party invites right now.`);
      }
      return id;
    });
  },

  /** The host invites more friends (host only, even when controls are shared). */
  inviteToParty(this: Directory, session: Session, partyId: string, members: unknown): Record<string, unknown> {
    this.requireFeature("watchParty");
    const party = this.partyRow(partyId);
    if (str(party, "host_account_id") !== session.accountId) throw new ApiError(403, "not_host", "Only the host can invite people.");
    if (num(party, "locked") === 1) throw new ApiError(403, "locked", "Unlock the party to invite people.");
    const pending = num(this.sql.exec<Row>(`select count(*) as n from party_invites where party_id = ?`, partyId)[0], "n");
    const now = this.clock.now();
    const invited = this.partyInvitees(session, members, this.partyMembers(partyId).length + pending);
    for (const id of invited) {
      this.sql.exec(`insert or ignore into party_invites(party_id, account_id, invited_by, created_at) values (?, ?, ?, ?)`, partyId, id, session.accountId, now);
    }
    this.pushPartyInvite(session, partyId, invited);
    return this.partyInfo(session, partyId);
  },

  nameOf(this: Directory, session: Session): string {
    return this.publicProfiles([session.publicId])[0]?.handle ?? "A friend";
  },

  /** "Come watch": to everyone just invited (asking the same person again works after half a minute). */
  pushPartyInvite(this: Directory, session: Session, partyId: string, accountIds: string[]): void {
    const party = this.partyRow(partyId);
    const inside = new Set(this.partyMembers(partyId).map((m) => str(m, "account_id")));
    const to = accountIds.filter((id) => !inside.has(id) && this.rate(`push:party:${partyId}:${id}`, 30_000, 1));
    // an invitation to something happening now is old news after a few hours
    this.push(to, { k: "party", p: partyId, n: this.nameOf(session), t: str(party, "title"), when: party.scheduled_at ?? null }, party.scheduled_at == null ? 3 * 3600 : 86_400);
  },

  /** A new message in a private chat, to everyone in it who didn't mute it or block the sender. */
  pushPost(this: Directory, session: Session, conversationId: string, post: { id: string; text: string; sticker: boolean; spoiler: boolean; card: { kind: string; title: string | null } | null }): void {
    if (!this.hooks.push) return;
    const row = this.conversationRow(conversationId);
    const to = this.sql.exec<Row>(`select account_id from conversation_members where conversation_id = ? and account_id != ? and muted = 0`, conversationId, session.accountId)
      .map((r) => str(r, "account_id")).filter((id) => !this.eitherBlocked(session.accountId, id));
    const text = [...post.text].slice(0, 300).join("");
    this.push(to, {
      k: "chat", c: conversationId, i: post.id, n: this.nameOf(session), g: str(row, "kind") === "dm" ? null : row.title ?? "Group chat",
      ...(post.spoiler ? { s: "spoiler" } : post.card ? { s: post.card.kind, m: post.card.title, b: text } : post.sticker ? { s: "sticker" } : { b: text }),
    });
  },

  /** Invitations waiting for you: title, host and time only. */
  partyInvitations(this: Directory, session: Session): Record<string, unknown>[] {
    const rows = this.sql.exec<Row>(
      `select p.id, p.title, p.media_key, p.media_type, p.scheduled_at, i.created_at, a.public_id as host from party_invites i
       join parties p on p.id = i.party_id join accounts a on a.id = p.host_account_id
       where i.account_id = ? and p.ended_at is null order by coalesce(p.scheduled_at, i.created_at) asc`, session.accountId,
    );
    const hosts = new Map(this.publicProfiles(rows.map((r) => str(r, "host"))).map((p) => [p.id, p]));
    return rows.map((r) => ({
      partyId: r.id, title: r.title, mediaKey: r.media_key, mediaType: r.media_type, scheduledAt: r.scheduled_at ?? null,
      invitedAt: r.created_at, host: hosts.get(str(r, "host")) ?? null,
    }));
  },

  /**
   * Where invitation cards in your chats stand, for you: invited (Join), joined (Open), ended, or closed (declined,
   * removed or never invited). Says nothing else about a party you aren't in.
   */
  partyStatuses(this: Directory, session: Session, ids: string[]): { id: string; state: string }[] {
    const now = this.clock.now();
    return [...new Set(ids)].slice(0, 20).map((id) => {
      const party = this.sql.exec<Row>(`select * from parties where id = ?`, id)[0];
      // an idle party ends after 12 hours; anything a day past its start is over
      const started = party ? num(party, party.scheduled_at == null ? "created_at" : "scheduled_at") : 0;
      if (!party || party.ended_at != null || started < now - DAY) return { id, state: "ended" };
      const member = this.sql.exec<Row>(`select kicked, left_at from party_members where party_id = ? and account_id = ?`, id, session.accountId)[0];
      if (member && num(member, "kicked") === 1) return { id, state: "closed" };
      if (member && member.left_at == null) return { id, state: "joined" };
      const invited = this.sql.exec<Row>(`select 1 from party_invites where party_id = ? and account_id = ?`, id, session.accountId)[0];
      return { id, state: invited ? "invited" : "closed" };
    });
  },

  /** Accept (join without a code) or decline an invitation. */
  answerPartyInvite(this: Directory, session: Session, partyId: string, accept: boolean): Record<string, unknown> {
    const invite = this.sql.exec<Row>(`select 1 from party_invites where party_id = ? and account_id = ?`, partyId, session.accountId)[0];
    const nope = new ApiError(404, "party", "That invitation isn't valid, or the party is full or has ended.");
    if (!invite) throw nope;
    this.sql.exec(`delete from party_invites where party_id = ? and account_id = ?`, partyId, session.accountId);
    if (!accept) return { ok: true };
    this.requireFeature("watchParty");
    if (["suspended", "protective", "banned"].includes(session.status)) throw new ApiError(403, "suspended", "Your account is restricted.");
    const party = this.sql.exec<Row>(`select * from parties where id = ? and ended_at is null`, partyId)[0];
    if (!party) throw nope;
    const existing = this.sql.exec<Row>(`select kicked, left_at from party_members where party_id = ? and account_id = ?`, partyId, session.accountId)[0];
    if (existing && num(existing, "kicked") === 1) throw nope;
    if (!existing || existing.left_at != null) {
      if (num(party, "locked") === 1) throw new ApiError(403, "locked", "The host has locked this party.");
      if (this.partyMembers(partyId).length >= this.config.party.maxMembers) throw nope;
    }
    if (this.eitherBlocked(session.accountId, str(party, "host_account_id"))) throw nope;
    this.sql.exec(
      `insert into party_members(party_id, account_id, joined_at) values (?, ?, ?) on conflict(party_id, account_id) do update set left_at = null`,
      partyId, session.accountId, this.clock.now(),
    );
    return this.partyInfo(session, partyId);
  },

  // ---------------------------------------------------------------- sharing titles

  /**
   * A title card for a message: up to 10 titles, metadata only (format, title, optional author,
   * year and public catalog id). Links, files, sources and anything else are refused.
   */
  titleCard(this: Directory, session: Session, input: unknown): TitleCardInput | null {
    if (input === undefined || input === null) return null;
    const c = input as Record<string, unknown>;
    // Owner decision (Dec 18): a friend can send their extension list (repository addresses and plugin names, packed on
    // their phone; never accounts, logins, Debrid keys or Stremio add-on links). The recipient's app asks before adding.
    if (c.kind === "extensions") {
      if (Object.keys(c).some((k) => k !== "kind" && k !== "pack" && k !== "titles")) throw new ApiError(400, "card", "Only an extension list can be sent here.");
      if (typeof c.pack !== "string" || !/^[A-Za-z0-9_-]{16,12000}$/.test(c.pack)) throw new ApiError(400, "card", "That extension list can't be sent.");
      return { kind: "extensions", titles: [], pack: c.pack };
    }
    // Owner decision (Dec 21): a Watch Party invitation inside a chat. The title and time come from the party itself,
    // and only its host can send it. The card alone lets nobody in: joining still needs the invitation.
    if (c.kind === "party") {
      if (Object.keys(c).some((k) => !["kind", "partyId", "season", "episode", "titles"].includes(k)) || typeof c.partyId !== "string") throw new ApiError(400, "card", "Only an invitation can be sent here.");
      const party = this.partyRow(c.partyId);
      if (str(party, "host_account_id") !== session.accountId) throw new ApiError(403, "not_host", "Only the host can invite people.");
      const whole = (v: unknown, max: number) => (typeof v === "number" && Number.isInteger(v) && v >= 0 && v <= max ? v : null);
      const season = whole(c.season, 200);
      const episode = whole(c.episode, 5000);
      return {
        kind: "party", partyId: c.partyId,
        titles: [{ format: str(party, "media_type"), title: str(party, "title"), author: null, year: null, mediaKey: str(party, "media_key") }],
        ...(season !== null && episode !== null ? { season, episode } : {}),
        scheduledAt: party.scheduled_at == null ? null : num(party, "scheduled_at"),
      };
    }
    if (c.kind !== "share" && c.kind !== "recommend") throw new ApiError(400, "card", "Choose share or recommend.");
    if (!Array.isArray(c.titles) || c.titles.length < 1 || c.titles.length > 10) throw new ApiError(400, "card", "Share between 1 and 10 titles.");
    const allowed = new Set(["format", "title", "author", "year", "mediaKey"]);
    for (const t of c.titles) {
      if (!t || typeof t !== "object" || Object.keys(t).some((k) => !allowed.has(k))) throw new ApiError(400, "card", "Only titles can be shared.");
    }
    return { kind: c.kind, titles: c.titles.map((t) => this.storyIdentity(t)) };
  },

  /** The show someone starts sharing: one title and the episode, nothing else. */
  shareCard(this: Directory, session: Session, input: unknown): { titles: TitleCardInput["titles"]; place: { season?: number; episode?: number } } {
    if (!input || typeof input !== "object") throw new ApiError(400, "card", "Only a title can be shared.");
    const { season, episode, ...title } = input as Record<string, unknown>;
    const card = this.titleCard(session, { kind: "share", titles: [title] })!;
    const whole = (v: unknown, max: number) => typeof v === "number" && Number.isInteger(v) && v >= 0 && v <= max;
    return { titles: card.titles, place: whole(season, 200) && whole(episode, 5000) ? { season: season as number, episode: episode as number } : {} };
  },

  // ---------------------------------------------------------------- reading goals and Reading Together

  /**
   * Your place in the story (a chapter, volume or episode number) only if you choose to share it,
   * and whether you're ready for the next part. Nobody's content is shared; everyone reads in
   * their own app at their own pace.
   */
  setReadingStatus(this: Directory, session: Session, conversationId: string, input: Record<string, unknown>): Record<string, unknown> {
    const { row } = this.membership(session, conversationId);
    if (str(row, "kind") !== "story" && str(row, "kind") !== "reading") throw new ApiError(400, "kind", "This chat has no reading goal.");
    if (input.share !== undefined) {
      this.sql.exec(`update conversation_members set share_progress = ? where conversation_id = ? and account_id = ?`, input.share === true ? 1 : 0, conversationId, session.accountId);
      if (input.share !== true) this.sql.exec(`update conversation_members set progress = null where conversation_id = ? and account_id = ?`, conversationId, session.accountId);
    }
    if (input.progress !== undefined) {
      const share = num(this.sql.exec<Row>(`select share_progress from conversation_members where conversation_id = ? and account_id = ?`, conversationId, session.accountId)[0], "share_progress") === 1;
      const value = Number(input.progress);
      if (input.progress !== null && (!Number.isInteger(value) || value < 0 || value > 100_000)) throw new ApiError(400, "progress", "Choose a chapter, volume or episode number.");
      // Progress that isn't shared isn't stored either.
      this.sql.exec(`update conversation_members set progress = ? where conversation_id = ? and account_id = ?`, share && input.progress !== null ? value : null, conversationId, session.accountId);
    }
    if (input.ready !== undefined) {
      if (row.ready_check_at == null) throw new ApiError(409, "no_check", "There's no ready check right now.");
      this.sql.exec(`update conversation_members set ready = ? where conversation_id = ? and account_id = ?`, input.ready === true ? 1 : 0, conversationId, session.accountId);
    }
    return this.conversationInfo(session, conversationId);
  },

  /** Owners/admins: start a ready check, or move everyone on to the next part (ends the check). */
  readingControl(this: Directory, session: Session, conversationId: string, action: unknown): Record<string, unknown> {
    const { row, member } = this.membership(session, conversationId);
    if (str(row, "kind") !== "story" && str(row, "kind") !== "reading") throw new ApiError(400, "kind", "This chat has no reading goal.");
    this.requireConversationAdmin(member);
    if (action === "ready_check") {
      this.sql.exec(`update conversations set ready_check_at = ? where id = ?`, this.clock.now(), conversationId);
      this.sql.exec(`update conversation_members set ready = 0 where conversation_id = ?`, conversationId);
    } else if (action === "end_check") {
      this.sql.exec(`update conversations set ready_check_at = null where id = ?`, conversationId);
    } else if (action === "next") {
      const goal = row.goal ? (JSON.parse(str(row, "goal")) as Goal) : null;
      if (!goal) throw new ApiError(409, "no_goal", "Set a goal first.");
      this.sql.exec(`update conversations set goal = ?, ready_check_at = null where id = ?`, JSON.stringify({ ...goal, target: goal.target + 1, dueAt: null }), conversationId);
      this.sql.exec(`update conversation_members set ready = 0 where conversation_id = ?`, conversationId);
    } else {
      throw new ApiError(400, "action", "Unknown action.");
    }
    return this.conversationInfo(session, conversationId);
  },

  // ---------------------------------------------------------------- account lifecycle and retention

  /** Account deletion: friendships, requests, codes and memberships go (chats with others stay for them). */
  forgetSocial(this: Directory, accountId: string): string[] {
    this.sql.exec(`delete from friends where account_id = ? or friend_id = ?`, accountId, accountId);
    this.sql.exec(`delete from friend_requests where from_id = ? or to_id = ?`, accountId, accountId);
    this.sql.exec(`delete from privacy_chosen where friend_id = ?`, accountId);
    for (const table of ["friend_codes", "presence", "privacy", "privacy_chosen", "watching", "watched_lately"]) this.sql.exec(`delete from ${table} where account_id = ?`, accountId);
    const wiped: string[] = [];
    const mine = this.sql.exec<Row>(`select conversation_id from conversation_members where account_id = ?`, accountId).map((r) => str(r, "conversation_id"));
    for (const id of mine) {
      if (this.leaveAs(accountId, id).deleted) wiped.push(id);
    }
    return wiped;
  },

  leaveAs(this: Directory, accountId: string, conversationId: string): { deleted: boolean } {
    const member = this.sql.exec<Row>(`select role from conversation_members where conversation_id = ? and account_id = ?`, conversationId, accountId)[0];
    this.sql.exec(`delete from conversation_members where conversation_id = ? and account_id = ?`, conversationId, accountId);
    const left = this.sql.exec<Row>(`select account_id from conversation_members where conversation_id = ? order by case role when 'admin' then 0 else 1 end, joined_at asc`, conversationId);
    if (!left.length) return this.dropConversation(conversationId);
    if (member && str(member, "role") === "owner") this.sql.exec(`update conversation_members set role = 'owner' where conversation_id = ? and account_id = ?`, conversationId, str(left[0], "account_id"));
    return { deleted: false };
  },

  /**
   * Daily: Story Rooms get a deletion notice a month before a year without messages and are
   * deleted at a year (the Room object removes its own messages on the same schedule). Direct
   * messages, groups and Reading Together keep 90 days of messages (handled by the Room objects).
   */
  socialRetention(this: Directory): { noticed: number; deleted: string[] } {
    const now = this.clock.now();
    const idle = now - SOCIAL_LIMITS.storyIdleMs;
    const noticeFrom = idle + SOCIAL_LIMITS.storyNoticeMs;
    const noticed = this.sql.exec<Row>(`select id from conversations where kind = 'story' and notice_at is null and last_activity < ?`, noticeFrom);
    for (const r of noticed) this.sql.exec(`update conversations set notice_at = ? where id = ?`, now, str(r, "id"));
    const deleted = this.sql.exec<Row>(`select id from conversations where kind = 'story' and last_activity < ? limit 200`, idle).map((r) => str(r, "id"));
    for (const id of deleted) this.dropConversation(id);
    // Empty conversations (everyone left or was deleted) go too.
    const empty = this.sql.exec<Row>(`select c.id from conversations c where not exists (select 1 from conversation_members m where m.conversation_id = c.id) limit 200`).map((r) => str(r, "id"));
    for (const id of empty) this.dropConversation(id);
    return { noticed: noticed.length, deleted: [...deleted, ...empty] };
  },

  /** For data export: your friends and chats (names and settings; messages are exported per chat). */
  socialExport(this: Directory, accountId: string): Record<string, unknown> {
    return {
      watchingShared: {
        ...Object.fromEntries((Object.keys(PRIVACY_DEFAULTS) as PrivacyWhat[]).map((what) => [what, this.privacyOf(accountId, what)])),
        now: this.sql.exec<Row>(`select title from watching where account_id = ?`, accountId).map((r) => r.title)[0] ?? null,
        titles: this.sql.exec<Row>(`select title, at from watched_lately where account_id = ? order by at desc`, accountId).map((r) => ({ title: r.title, at: r.at })),
      },
      friends: this.sql.exec<Row>(`select a.handle, f.created_at from friends f join accounts a on a.id = f.friend_id where f.account_id = ?`, accountId).map((r) => ({ username: r.handle, since: r.created_at })),
      conversations: this.sql.exec<Row>(
        `select c.id, c.kind, c.title, c.story, m.role, m.joined_at from conversation_members m join conversations c on c.id = m.conversation_id where m.account_id = ?`, accountId,
      ).map((r) => ({ id: r.id, kind: r.kind, title: r.title ?? null, story: r.story ? JSON.parse(str(r, "story")) : null, role: r.role, joinedAt: r.joined_at })),
    };
  },
};

export type SocialMethods = typeof SOCIAL;
export { kindOf as conversationKind };

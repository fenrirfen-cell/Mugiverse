// Cloudflare Workers entry (Workers Free plan: SQLite-backed Durable Objects, no billing).
// Not imported by the local tests; those drive api.ts with in-process objects instead.

import { DurableObject } from "cloudflare:workers";
import { type Backend, handleApi } from "./api.ts";
import { auditKeysFromEnv, type Checkpoint, type CheckpointStore } from "./audit.ts";
import { Directory, type DirectorySecrets } from "./directory.ts";
import { ApiError, DAY, DEFAULT_CONFIG, type Sql, systemClock } from "./lib/core.ts";
import { Room } from "./room.ts";
import { ShareHub, type ShareSocket } from "./share.ts";
import { BUSY_LIMITS, BUSY_METHODS, BusyHub } from "./busy.ts";
import { keepsMessages, SOCIAL_LIMITS } from "./social.ts";
import { PartyHub, PartyRoom, type PartySocket, type SocketStore } from "./party.ts";
import type { Presence } from "./party-session.ts";
import { sendAll } from "./push.ts";

export interface Env {
  DIRECTORY: DurableObjectNamespace<CommunityDirectory>;
  ROOMS: DurableObjectNamespace<CommunityRoom>;
  PARTIES: DurableObjectNamespace<CommunityParty>;
  /** Independent store for signed audit checkpoints (detects removed records). */
  AUDIT_CHECKPOINTS: DurableObjectNamespace<CommunityAuditCheckpoints>;
  /** Secrets (wrangler secret put). Never committed, never logged, never sent to the app. */
  RECOVERY_PEPPER: string;
  /** JSON {"k1": "<secret>", "k2": "<secret>"}: current and retired audit signing keys. */
  AUDIT_KEYS?: string;
  /** Which key in AUDIT_KEYS signs new records. */
  AUDIT_KEY_ID?: string;
  /** Single-key shorthand (treated as "k1"). */
  AUDIT_KEY?: string;
  OWNER_CLAIM_HASH?: string;
  TURNSTILE_SECRET?: string;
  /** Public contact for appeals/legal and the rules page address (plain settings, not secrets). */
  CONTACT_EMAIL?: string;
  RULES_URL?: string;
  /** Passkeys: the domain passkeys belong to (the Pages site) and allowed origins, comma-separated
   *  (https://<domain> and android:apk-key-hash:<hash of the app's signing certificate>). Not secrets. */
  WEBAUTHN_RP_ID?: string;
  WEBAUTHN_ORIGINS?: string;
  /** Turnstile site key (public; the secret is TURNSTILE_SECRET). */
  TURNSTILE_SITE_KEY?: string;
  /** "1" allows the owner to turn off invite-only sign-up. Unset during closed testing. */
  ALLOW_PUBLIC_SIGNUP?: string;
  /** Local development only: "1" skips Turnstile. Must never be set on a deployed Worker. */
  DEV_SKIP_TURNSTILE?: string;
}

type Wire = { ok: true; value: unknown } | { ok: false; error: { status: number; code: string; message: string; detail?: Record<string, unknown> } };

/** SQL access that also counts rows read and written (free-plan usage). */
function sqlOf(storage: DurableObjectStorage, count: (read: number, written: number) => void): Sql {
  return {
    exec: (query, ...params) => {
      const cursor = storage.sql.exec(query, ...params);
      const rows = cursor.toArray();
      count(cursor.rowsRead, cursor.rowsWritten);
      return rows as never;
    },
  };
}

function configFor(env: Env) {
  const email = env.CONTACT_EMAIL && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(env.CONTACT_EMAIL) ? env.CONTACT_EMAIL : null;
  const rulesUrl = env.RULES_URL && env.RULES_URL.startsWith("https://") ? env.RULES_URL : null;
  const origins = (env.WEBAUTHN_ORIGINS ?? "").split(",").map((o) => o.trim()).filter((o) => o.startsWith("https://") || o.startsWith("android:apk-key-hash:"));
  const webauthn = env.WEBAUTHN_RP_ID && origins.length ? { rpId: env.WEBAUTHN_RP_ID, origins } : null;
  return { ...DEFAULT_CONFIG, contact: { email, rulesUrl }, webauthn, turnstileSiteKey: env.TURNSTILE_SITE_KEY ?? null, allowPublicSignup: env.ALLOW_PUBLIC_SIGNUP === "1" };
}

/** Next daily cleanup at 03:17 UTC (off the busy hour boundaries). */
function nextCleanup(now: number): number {
  const d = new Date(now);
  const next = Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate(), 3, 17);
  return next > now ? next : next + DAY;
}

async function wrap(run: () => unknown): Promise<Wire> {
  try {
    return { ok: true, value: await run() };
  } catch (error) {
    if (error instanceof ApiError) return { ok: false, error: { status: error.status, code: error.code, message: error.message, detail: error.detail } };
    console.error("community error", error instanceof Error ? error.name : "unknown"); // no message: it could contain user text
    return { ok: false, error: { status: 500, code: "server", message: "Something went wrong. Please try again." } };
  }
}

function unwrap(wire: Wire): unknown {
  if (wire.ok) return wire.value;
  throw new ApiError(wire.error.status, wire.error.code, wire.error.message, wire.error.detail);
}

export class CommunityDirectory extends DurableObject<Env> {
  private directory: Directory;

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    if (!env.RECOVERY_PEPPER) throw new Error("missing secrets");
    const secrets: DirectorySecrets = { recoveryPepper: env.RECOVERY_PEPPER, auditKeys: auditKeysFromEnv(env), ownerClaimHash: env.OWNER_CLAIM_HASH };
    const store = env.AUDIT_CHECKPOINTS.get(env.AUDIT_CHECKPOINTS.idFromName("checkpoints"));
    const checkpoints: CheckpointStore = {
      record: (checkpoint) => store.record(checkpoint),
      latest: () => store.latest(),
    };
    let directory: Directory | null = null;
    const sql = sqlOf(ctx.storage, (read, written) => {
      directory?.count("rows_read", read);
      directory?.count("rows_written", written);
    });
    directory = new Directory(sql, systemClock, secrets, checkpoints, configFor(env), {
      inboxChanged: (accountIds) => {
        for (const id of accountIds) {
          for (const socket of ctx.getWebSockets(`staff:${id}`)) {
            try {
              socket.send(JSON.stringify({ type: "inbox" }));
            } catch {
              // closed
            }
          }
        }
      },
      databaseSize: () => ctx.storage.sql.databaseSize,
      push: (jobs) => {
        ctx.waitUntil((async () => {
          if (!directory) return;
          const gone = await sendAll(jobs, await directory.pushKeys(), env.RULES_URL?.startsWith("https://") ? env.RULES_URL : "https://mugiverse-friends.pages.dev", Date.now());
          if (gone.length) directory.forgetPush(gone);
        })().catch(() => undefined));
      },
    });
    this.directory = directory;
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    void ctx.blockConcurrencyWhile(async () => {
      if (!(await ctx.storage.getAlarm())) await ctx.storage.setAlarm(nextCleanup(Date.now()));
    });
  }

  async call(method: string, args: unknown[]): Promise<Wire> {
    const fn = (this.directory as unknown as Record<string, unknown>)[method];
    if (typeof fn !== "function" || method.startsWith("_") || method === "constructor") {
      return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
    }
    this.directory.count("object_requests");
    this.directory.count(`m:${method}`); // per-action counts (names only) so the operator can find wasted requests
    const result = await wrap(() => (fn as (...a: unknown[]) => unknown).apply(this.directory, args));
    if (!result.ok && result.error.status >= 500 && result.error.code === "server") this.directory.count("errors");
    return result;
  }

  /** Daily retention run; continues a minute later while there is more to remove. */
  async alarm(): Promise<void> {
    const result = await wrap(() => this.directory.runRetention());
    const more = result.ok && (result.value as { more: boolean }).more;
    await this.ctx.storage.setAlarm(more ? Date.now() + 60_000 : nextCleanup(Date.now()));
  }

  /** Staff inbox live pings. The Worker has already checked the session and role. */
  async fetch(request: Request): Promise<Response> {
    const accountId = request.headers.get("x-staff-account");
    if (request.headers.get("upgrade") !== "websocket" || !accountId) return new Response("Not found", { status: 404 });
    const pair = new WebSocketPair();
    this.ctx.acceptWebSocket(pair[1], [`staff:${accountId}`]);
    return new Response(null, { status: 101, webSocket: pair[0] });
  }

  async webSocketClose(socket: WebSocket, code: number): Promise<void> {
    try {
      socket.close(code, "bye");
    } catch {
      // closed
    }
  }
}

/** Holds only the newest signed checkpoint (sequence number, MAC, time, key id): no personal data. */
export class CommunityAuditCheckpoints extends DurableObject<Env> {
  async record(checkpoint: Checkpoint): Promise<void> {
    const current = await this.ctx.storage.get<Checkpoint>("latest");
    // Never move backwards: an older checkpoint can't overwrite a newer one.
    if (!current || checkpoint.seq > current.seq) await this.ctx.storage.put("latest", checkpoint);
  }

  async latest(): Promise<Checkpoint | null> {
    return (await this.ctx.storage.get<Checkpoint>("latest")) ?? null;
  }
}

const CHANGES = new Set(["create", "react", "deleteOwn", "remove", "approve", "holdForReview", "purgeAuthor", "finishShare"]);

interface ShareAttachment {
  publicId: string;
  conn: string;
  host: boolean;
  shareId: string;
  joinedAt: number;
  windowStart: number;
  count: number;
}

export class CommunityRoom extends DurableObject<Env> {
  private room: Room;
  private shares: ShareHub;
  private busy: BusyHub;
  private usage: Record<string, number> = {};
  private calls = 0;
  /** The room id (passed by the Worker with each call; kept for usage reports). */
  private name = "unknown";

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    const sql = sqlOf(ctx.storage, (read, written) => {
      this.usage.rows_read = (this.usage.rows_read ?? 0) + read;
      this.usage.rows_written = (this.usage.rows_written ?? 0) + written;
    });
    this.room = new Room(sql, systemClock);
    this.busy = new BusyHub(sql, systemClock);
    this.shares = new ShareHub(sql, systemClock, () => ctx.getWebSockets("share").map((ws) => this.shareSocket(ws)));
    // Keep-alive pings are answered without waking the object (no billed duration).
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  private directory() {
    return this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName("directory"));
  }

  private shareSocket(ws: WebSocket): ShareSocket {
    const a = ws.deserializeAttachment() as ShareAttachment;
    const socket: ShareSocket = {
      ...a,
      seenAt: Math.max(a.joinedAt, this.ctx.getWebSocketAutoResponseTimestamp(ws)?.getTime() ?? 0),
      send: (text) => ws.send(text),
      close: (code, reason) => ws.close(code, reason),
      save: () => ws.serializeAttachment({ ...a, windowStart: socket.windowStart, count: socket.count }),
    };
    return socket;
  }

  /** Usage is sent to the Directory every 50 calls (one extra request per 50). */
  private async countCall(): Promise<void> {
    this.usage.object_requests = (this.usage.object_requests ?? 0) + 1;
    if (++this.calls % 50 !== 0) return;
    const usage = this.usage;
    this.usage = {};
    await this.directory().call("noteUsage", [usage]);
    await this.directory().call("noteRoomStats", [this.name, this.ctx.storage.sql.databaseSize, this.ctx.getWebSockets().length]);
  }

  async call(method: string, args: unknown[], roomId?: string): Promise<Wire> {
    if (roomId && this.name === "unknown") {
      this.name = roomId;
      await this.ctx.storage.put("name", roomId);
    }
    if (BUSY_METHODS.includes(method)) {
      if (!roomId?.startsWith("busy:")) return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
      const result = await wrap(() => (this.busy as unknown as Record<string, (...a: unknown[]) => unknown>)[method].apply(this.busy, args));
      // everything is deleted soon after the last player went quiet
      if (method === "busyPlaying") await this.ctx.storage.setAlarm(Date.now() + BUSY_LIMITS.forMs + 60_000);
      return result;
    }
    if (["shareNow", "shareStart", "sharePosted", "shareStop"].includes(method)) {
      const share = (this.shares as unknown as Record<string, (...a: unknown[]) => unknown>)[method];
      const result = await wrap(() => share.apply(this.shares, args));
      await this.countCall();
      return result;
    }
    const fn = (this.room as unknown as Record<string, unknown>)[method];
    if (typeof fn !== "function" || method === "constructor" || method === "prune") return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
    const result = await wrap(() => (fn as (...a: unknown[]) => unknown).apply(this.room, args));
    if (result.ok && method === "create" && !(await this.ctx.storage.getAlarm())) {
      await this.ctx.storage.setAlarm(nextCleanup(Date.now()));
    }
    // Anything that changes what people see pings live listeners (no content in the ping).
    if (result.ok && CHANGES.has(method)) await this.notify({ type: "changed" });
    await this.countCall();
    return result;
  }

  /** Daily: removes messages older than the retention period and reports room size. */
  async alarm(): Promise<void> {
    const now = Date.now();
    if (this.name === "unknown") this.name = (await this.ctx.storage.get<string>("name")) ?? "unknown";
    if (this.name.startsWith("busy:")) {
      await this.ctx.storage.deleteAll();
      this.name = "unknown";
      return;
    }
    if (keepsMessages(this.name)) {
      // Story Rooms keep their messages while active; a year with no messages deletes them all
      // (the Directory gives members a month's notice and removes the room on the same schedule).
      const newest = this.room.newest();
      if (newest !== null && newest < now - SOCIAL_LIMITS.storyIdleMs) this.room.wipe();
      else if (newest !== null) await this.ctx.storage.setAlarm(nextCleanup(now));
      return;
    }
    const result = this.room.prune(now - DEFAULT_CONFIG.retention.messagesMs);
    const usage = this.usage;
    this.usage = {};
    await this.directory().call("noteUsage", [usage]);
    await this.directory().call("noteRoomStats", [this.name, this.ctx.storage.sql.databaseSize, this.ctx.getWebSockets().length]);
    if (result.more) await this.ctx.storage.setAlarm(now + 60_000);
    else if (this.room.oldest() !== null) await this.ctx.storage.setAlarm(nextCleanup(now));
  }

  /** Live updates: the Worker has already checked the session and access. Hibernation keeps idle sockets free. */
  async fetch(request: Request): Promise<Response> {
    if (request.headers.get("upgrade") !== "websocket") return new Response("Not found", { status: 404 });
    const member = request.headers.get("x-member") ?? "unknown";
    const pair = new WebSocketPair();
    const shareId = request.headers.get("x-share");
    if (shareId) {
      const host = request.headers.get("x-share-host") === "1";
      const allowed = await wrap(() => this.shares.shareAccess(member, shareId, host));
      if (!allowed.ok) return new Response(null, { status: allowed.error.status });
      // the member tag closes it too when they're signed out, suspended or removed
      this.ctx.acceptWebSocket(pair[1], [`member:${member}`, "share"]);
      const attachment: ShareAttachment = { publicId: member, conn: crypto.randomUUID(), host, shareId, joinedAt: Date.now(), windowStart: 0, count: 0 };
      pair[1].serializeAttachment(attachment);
      this.shares.connected(this.shareSocket(pair[1]));
      return new Response(null, { status: 101, webSocket: pair[0] });
    }
    // Tagged with the member's random public id so their connections can be closed on deletion or suspension.
    this.ctx.acceptWebSocket(pair[1], [`member:${member}`]);
    pair[1].send(JSON.stringify({ type: "hello" }));
    return new Response(null, { status: 101, webSocket: pair[0] });
  }

  /** Only tiny "something changed" pings go out; clients re-fetch through the API with their own filters. */
  async notify(event: Record<string, unknown>): Promise<void> {
    const text = JSON.stringify(event);
    for (const socket of this.ctx.getWebSockets()) {
      if (this.ctx.getTags(socket).includes("share")) continue; // connection messages only
      try {
        socket.send(text);
      } catch {
        // closed
      }
    }
  }

  async closeLive(): Promise<void> {
    for (const socket of this.ctx.getWebSockets()) {
      try {
        socket.close(4003, "paused");
      } catch {
        // closed
      }
    }
  }

  async closeLiveFor(publicId: string): Promise<void> {
    for (const socket of this.ctx.getWebSockets(`member:${publicId}`)) {
      try {
        socket.close(4001, "signed out");
      } catch {
        // closed
      }
    }
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    // Chat listeners only send keep-alive pings (answered automatically); anything else from them is ignored.
    if (this.ctx.getTags(ws).includes("share")) this.shares.message(this.shareSocket(ws), message);
  }

  async webSocketClose(socket: WebSocket, code: number): Promise<void> {
    if (this.ctx.getTags(socket).includes("share")) this.shares.disconnected(this.shareSocket(socket));
    try {
      socket.close(code, "bye");
    } catch {
      // closed
    }
  }
}

interface SocketAttachment {
  publicId: string;
  presence: Presence;
  windowStart: number;
  count: number;
}

/** One Watch Party: its chat (a Room) and its live playback hub. */
export class CommunityParty extends DurableObject<Env> {
  private party: PartyRoom;
  private hub: PartyHub;
  private name = "unknown";
  /** Counted in memory and sent to the Directory every 200 messages (estimate, like rooms). */
  private usage: Record<string, number> = {};
  private messages = 0;

  private async countUsage(metric: string, amount = 1): Promise<void> {
    this.usage[metric] = (this.usage[metric] ?? 0) + amount;
    if (++this.messages % 200 !== 0) return;
    // 20 incoming WebSocket messages count as one request on the free plan.
    const usage = { ...this.usage, object_requests: (this.usage.object_requests ?? 0) + Math.ceil((this.usage.party_messages ?? 0) / 20) };
    this.usage = {};
    await this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName("directory")).call("noteUsage", [usage]);
  }

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    this.party = new PartyRoom(sqlOf(ctx.storage, (read, written) => {
      this.usage.rows_read = (this.usage.rows_read ?? 0) + read;
      this.usage.rows_written = (this.usage.rows_written ?? 0) + written;
    }), systemClock);
    const wrap = (ws: WebSocket): PartySocket => {
      const a = (ws.deserializeAttachment() ?? { publicId: "unknown", presence: { status: "loading", behindS: 0 }, windowStart: 0, count: 0 }) as SocketAttachment;
      const socket: PartySocket = {
        publicId: a.publicId, presence: a.presence, windowStart: a.windowStart, count: a.count,
        send: (text) => ws.send(text),
        close: (code, reason) => ws.close(code, reason),
        save: () => ws.serializeAttachment({ publicId: socket.publicId, presence: socket.presence, windowStart: socket.windowStart, count: socket.count }),
      };
      return socket;
    };
    const store: SocketStore = {
      all: () => ctx.getWebSockets().map(wrap),
      forMember: (publicId) => ctx.getWebSockets(`member:${publicId}`).map(wrap),
    };
    this.hub = new PartyHub(this.party, systemClock, store, DEFAULT_CONFIG.party);
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  private async schedule(at: number | null): Promise<void> {
    if (at === null) return;
    const current = await this.ctx.storage.getAlarm();
    if (!current || at < current) await this.ctx.storage.setAlarm(at);
  }

  /** Chat methods (same as rooms) and party controls, called by the Worker after its checks. */
  async call(method: string, args: unknown[], roomId?: string): Promise<Wire> {
    if (roomId && this.name === "unknown") {
      this.name = roomId;
      await this.ctx.storage.put("name", roomId);
    }
    await this.countUsage("object_requests");
    if (method.startsWith("party")) {
      const fn = (this.hub as unknown as Record<string, unknown>)[method];
      if (typeof fn !== "function") return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
      const result = await wrap(() => (fn as (...a: unknown[]) => unknown).apply(this.hub, args));
      if (result.ok && method === "partyEnd") await this.ctx.storage.setAlarm(result.value as number);
      return result;
    }
    const fn = (this.party as unknown as Record<string, unknown>)[method];
    const allowed = ["list", "get", "create", "react", "deleteOwn", "remove", "holdForReview", "approve", "purgeAuthor", "excerpt", "evidence", "pick", "exportAuthor"];
    if (typeof fn !== "function" || !allowed.includes(method)) return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
    const result = await wrap(() => (fn as (...a: unknown[]) => unknown).apply(this.party, args));
    // New or changed chat: a tiny ping; clients re-read through the API with their own filters.
    if (result.ok && CHANGES.has(method)) this.hub.chatChanged();
    return result;
  }

  /** Live connection; the Worker has checked the session and membership. */
  async fetch(request: Request): Promise<Response> {
    const member = request.headers.get("x-member");
    if (request.headers.get("upgrade") !== "websocket" || !member) return new Response("Not found", { status: 404 });
    const pair = new WebSocketPair();
    this.ctx.acceptWebSocket(pair[1], [`member:${member}`]);
    const attachment: SocketAttachment = { publicId: member, presence: { status: "loading", behindS: 0 }, windowStart: 0, count: 0 };
    pair[1].serializeAttachment(attachment);
    await this.schedule(this.hub.connected({
      ...attachment,
      send: (text) => pair[1].send(text),
      close: (code, reason) => pair[1].close(code, reason),
      save: () => pair[1].serializeAttachment(attachment),
    }));
    return new Response(null, { status: 101, webSocket: pair[0] });
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    const a = ws.deserializeAttachment() as SocketAttachment;
    const socket: PartySocket = {
      ...a,
      send: (text) => ws.send(text),
      close: (code, reason) => ws.close(code, reason),
      save: () => ws.serializeAttachment({ publicId: socket.publicId, presence: socket.presence, windowStart: socket.windowStart, count: socket.count }),
    };
    this.hub.message(socket, message);
    await this.countUsage("party_messages");
  }

  async webSocketClose(ws: WebSocket, code: number): Promise<void> {
    const a = ws.deserializeAttachment() as SocketAttachment;
    try {
      ws.close(code, "bye");
    } catch {
      // closed
    }
    await this.schedule(this.hub.disconnected({ ...a, send: () => undefined, close: () => undefined, save: () => undefined }));
  }

  async closeLive(): Promise<void> {
    for (const ws of this.ctx.getWebSockets()) {
      try {
        ws.close(4003, "paused");
      } catch {
        // closed
      }
    }
  }

  async closeLiveFor(publicId: string): Promise<void> {
    this.hub.partyKick(publicId);
  }

  async alarm(): Promise<void> {
    if (this.name === "unknown") this.name = (await this.ctx.storage.get<string>("name")) ?? "unknown";
    const result = this.hub.alarm();
    if (result.endedNow && this.name.startsWith("party:")) {
      await this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName("directory")).call("partyEnded", [this.name.slice(6)]);
    }
    if (result.next !== null) await this.ctx.storage.setAlarm(result.next);
  }
}

/** Requests counted in this Worker instance, sent to the Directory every 50 (estimate). */
let workerRequests = 0;
let workerErrors = 0;

function backendFor(env: Env, ctx: ExecutionContext): Backend {
  const directory = () => env.DIRECTORY.get(env.DIRECTORY.idFromName("directory"));
  // Party chats ("party:<id>") live in their own objects with the playback hub.
  const room = (id: string) =>
    (id.startsWith("party:") ? env.PARTIES.get(env.PARTIES.idFromName(id)) : env.ROOMS.get(env.ROOMS.idFromName(id))) as unknown as DurableObjectStub<CommunityRoom>;
  return {
    config: configFor(env),
    dir: (async (method: string, ...args: unknown[]) => unwrap(await directory().call(method, args))) as Backend["dir"],
    room: (async (roomId: string, method: string, ...args: unknown[]) => unwrap(await room(roomId).call(method, args, roomId))) as Backend["room"],
    closeLive: async (roomId) => {
      await room(roomId).closeLive();
    },
    closeLiveFor: async (roomId, publicId) => {
      await room(roomId).closeLiveFor(publicId);
    },
    later: (work) => ctx.waitUntil(work.catch(() => undefined)),
    verifyTurnstile: async (token) => {
      if (env.DEV_SKIP_TURNSTILE === "1") return true;
      if (!env.TURNSTILE_SECRET || typeof token !== "string" || !token || token.length > 2048) return false;
      // The visitor's IP address is deliberately not sent (it is optional).
      const form = new FormData();
      form.append("secret", env.TURNSTILE_SECRET);
      form.append("response", token);
      const result = await fetch("https://challenges.cloudflare.com/turnstile/v0/siteverify", { method: "POST", body: form });
      const data = (await result.json()) as { success?: boolean };
      return data.success === true;
    },
  };
}

async function countRequest(env: Env, failed: boolean): Promise<void> {
  workerRequests++;
  if (failed) workerErrors++;
  if (workerRequests < 50) return;
  const metrics = { worker_requests: workerRequests, errors: workerErrors };
  workerRequests = 0;
  workerErrors = 0;
  await env.DIRECTORY.get(env.DIRECTORY.idFromName("directory")).call("noteUsage", [metrics]);
}

async function upgrade(request: Request, env: Env, backend: Backend, url: URL): Promise<Response | null> {
  if (request.headers.get("upgrade") !== "websocket") return null;
  const header = request.headers.get("authorization");
  const token = header?.startsWith("Bearer ") ? header.slice(7) : null;
  // Live room updates: authenticate and check access here, then hand the socket to the room.
  const live = url.pathname.match(/^\/v1\/rooms\/([^/]+)\/live$/);
  if (live) {
    const roomId = decodeURIComponent(live[1]);
    if (roomId.startsWith("party:")) return new Response("Not found", { status: 404 }); // parties use /v1/parties/<id>/live
    const session = await backend.dir("authenticate", token);
    // Members only for private chats (checked on the server), public rooms as before.
    const info = await backend.dir("openRoom", session, roomId);
    return env.ROOMS.get(env.ROOMS.idFromName(info.id)).fetch(new Request("https://room/live", { headers: { upgrade: "websocket", "x-member": session.publicId } }));
  }
  // Screen sharing: members of the chat only; the room checks that the share is on and who is sharing.
  const share = url.pathname.match(/^\/v1\/rooms\/([^/]+)\/share\/live$/);
  if (share) {
    const session = await backend.dir("authenticate", token);
    const info = await backend.dir("openRoom", session, decodeURIComponent(share[1]));
    if (!info.id.startsWith("conv:")) return new Response("Not found", { status: 404 });
    const headers = { upgrade: "websocket", "x-member": session.publicId, "x-share": url.searchParams.get("id") ?? "none", "x-share-host": url.searchParams.get("host") === "1" ? "1" : "0" };
    return env.ROOMS.get(env.ROOMS.idFromName(info.id)).fetch(new Request("https://room/share", { headers }));
  }
  // Watch Party live connection: membership checked here, then handed to the party object.
  const party = url.pathname.match(/^\/v1\/parties\/([A-Za-z0-9_-]{1,64})\/live$/);
  if (party) {
    const access = await backend.dir("partyAccess", token, party[1]);
    return env.PARTIES.get(env.PARTIES.idFromName(`party:${party[1]}`)).fetch(new Request("https://party/live", { headers: { upgrade: "websocket", "x-member": access.publicId } }));
  }
  // Staff inbox pings (no content; the app then reads the inbox).
  if (url.pathname === "/v1/staff/live") {
    const session = await backend.dir("authenticate", token);
    if (session.role === "member") throw new ApiError(404, "not_found", "Not found.");
    return env.DIRECTORY.get(env.DIRECTORY.idFromName("directory")).fetch(new Request("https://directory/live", { headers: { upgrade: "websocket", "x-staff-account": session.accountId } }));
  }
  return null;
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    const backend = backendFor(env, ctx);
    let response: Response;
    try {
      response = (await upgrade(request, env, backend, url)) ?? (await handleApi(request, backend));
    } catch (error) {
      response = new Response(null, { status: error instanceof ApiError ? error.status : 500 });
    }
    ctx.waitUntil(countRequest(env, response.status >= 500).catch(() => undefined));
    return response;
  },
} satisfies ExportedHandler<Env>;

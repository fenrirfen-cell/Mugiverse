// Cloudflare Workers entry (Workers Free plan: SQLite-backed Durable Objects, no billing).
// Not imported by the local tests; those drive api.ts with in-process objects instead.

import { DurableObject } from "cloudflare:workers";
import { type Backend, handleApi } from "./api.ts";
import { auditKeysFromEnv, type Checkpoint, type CheckpointStore } from "./audit.ts";
import { Directory, type DirectorySecrets } from "./directory.ts";
import { ApiError, DAY, DEFAULT_CONFIG, type Sql, systemClock } from "./lib/core.ts";
import { Room } from "./room.ts";

export interface Env {
  DIRECTORY: DurableObjectNamespace<CommunityDirectory>;
  ROOMS: DurableObjectNamespace<CommunityRoom>;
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

const CHANGES = new Set(["create", "react", "deleteOwn", "remove", "approve", "holdForReview", "purgeAuthor"]);

export class CommunityRoom extends DurableObject<Env> {
  private room: Room;
  private usage: Record<string, number> = {};
  private calls = 0;
  /** The room id (passed by the Worker with each call; kept for usage reports). */
  private name = "unknown";

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    this.room = new Room(sqlOf(ctx.storage, (read, written) => {
      this.usage.rows_read = (this.usage.rows_read ?? 0) + read;
      this.usage.rows_written = (this.usage.rows_written ?? 0) + written;
    }), systemClock);
    // Keep-alive pings are answered without waking the object (no billed duration).
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  private directory() {
    return this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName("directory"));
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
    // Tagged with the member's random public id so their connections can be closed on deletion or suspension.
    this.ctx.acceptWebSocket(pair[1], [`member:${member}`]);
    pair[1].send(JSON.stringify({ type: "hello" }));
    return new Response(null, { status: 101, webSocket: pair[0] });
  }

  /** Only tiny "something changed" pings go out; clients re-fetch through the API with their own filters. */
  async notify(event: Record<string, unknown>): Promise<void> {
    const text = JSON.stringify(event);
    for (const socket of this.ctx.getWebSockets()) {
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

  async webSocketMessage(): Promise<void> {
    // Clients only send keep-alive pings (answered automatically); anything else is ignored.
  }

  async webSocketClose(socket: WebSocket, code: number): Promise<void> {
    try {
      socket.close(code, "bye");
    } catch {
      // closed
    }
  }
}

/** Requests counted in this Worker instance, sent to the Directory every 50 (estimate). */
let workerRequests = 0;
let workerErrors = 0;

function backendFor(env: Env): Backend {
  const directory = () => env.DIRECTORY.get(env.DIRECTORY.idFromName("directory"));
  const room = (id: string) => env.ROOMS.get(env.ROOMS.idFromName(id));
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
    const session = await backend.dir("authenticate", token);
    const info = await backend.dir("room", roomId);
    await backend.dir("requireRoomAccess", session, info);
    return env.ROOMS.get(env.ROOMS.idFromName(info.id)).fetch(new Request("https://room/live", { headers: { upgrade: "websocket", "x-member": session.publicId } }));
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
    const backend = backendFor(env);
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

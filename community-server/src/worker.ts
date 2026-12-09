// Cloudflare Workers entry (Workers Free plan: SQLite-backed Durable Objects, no billing).
// Not imported by the local tests; those drive api.ts with in-process objects instead.

import { DurableObject } from "cloudflare:workers";
import { type Backend, handleApi } from "./api.ts";
import { auditKeysFromEnv, type Checkpoint, type CheckpointStore } from "./audit.ts";
import { Directory, type DirectorySecrets } from "./directory.ts";
import { ApiError, DEFAULT_CONFIG, type Sql, systemClock } from "./lib/core.ts";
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
  /** Local development only: "1" skips Turnstile. Must never be set on a deployed Worker. */
  DEV_SKIP_TURNSTILE?: string;
}

type Wire = { ok: true; value: unknown } | { ok: false; error: { status: number; code: string; message: string; detail?: Record<string, unknown> } };

function sqlOf(storage: DurableObjectStorage): Sql {
  return { exec: (query, ...params) => storage.sql.exec(query, ...params).toArray() as never };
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
    this.directory = new Directory(sqlOf(ctx.storage), systemClock, secrets, checkpoints, DEFAULT_CONFIG);
  }

  async call(method: string, args: unknown[]): Promise<Wire> {
    const fn = (this.directory as unknown as Record<string, unknown>)[method];
    if (typeof fn !== "function" || method.startsWith("_") || method === "constructor") {
      return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
    }
    return wrap(() => (fn as (...a: unknown[]) => unknown).apply(this.directory, args));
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

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    this.room = new Room(sqlOf(ctx.storage), systemClock);
  }

  async call(method: string, args: unknown[]): Promise<Wire> {
    const fn = (this.room as unknown as Record<string, unknown>)[method];
    if (typeof fn !== "function" || method === "constructor") return { ok: false, error: { status: 404, code: "not_found", message: "Not found." } };
    const result = await wrap(() => (fn as (...a: unknown[]) => unknown).apply(this.room, args));
    // Anything that changes what people see pings live listeners (no content in the ping).
    if (result.ok && CHANGES.has(method)) await this.notify({ type: "changed" });
    return result;
  }

  /** Live updates: the Worker has already checked the session and access. Hibernation keeps idle sockets free. */
  async fetch(request: Request): Promise<Response> {
    if (request.headers.get("upgrade") !== "websocket") return new Response("Not found", { status: 404 });
    const pair = new WebSocketPair();
    this.ctx.acceptWebSocket(pair[1]);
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

  async webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    // Clients only send keep-alive pings; anything else is ignored.
    if (message === "ping") socket.send("pong");
  }

  async webSocketClose(socket: WebSocket, code: number): Promise<void> {
    try {
      socket.close(code, "bye");
    } catch {
      // closed
    }
  }
}

function backendFor(env: Env): Backend {
  const directory = () => env.DIRECTORY.get(env.DIRECTORY.idFromName("directory"));
  const room = (id: string) => env.ROOMS.get(env.ROOMS.idFromName(id));
  const email = env.CONTACT_EMAIL && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(env.CONTACT_EMAIL) ? env.CONTACT_EMAIL : null;
  const rulesUrl = env.RULES_URL && env.RULES_URL.startsWith("https://") ? env.RULES_URL : null;
  return {
    config: { ...DEFAULT_CONFIG, contact: { email, rulesUrl } },
    dir: (async (method: string, ...args: unknown[]) => unwrap(await directory().call(method, args))) as Backend["dir"],
    room: (async (roomId: string, method: string, ...args: unknown[]) => unwrap(await room(roomId).call(method, args))) as Backend["room"],
    closeLive: async (roomId) => {
      await room(roomId).closeLive();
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

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const backend = backendFor(env);
    // Live room updates: authenticate and check access here, then hand the socket to the room.
    const live = url.pathname.match(/^\/v1\/rooms\/([^/]+)\/live$/);
    if (live && request.headers.get("upgrade") === "websocket") {
      try {
        const roomId = decodeURIComponent(live[1]);
        const header = request.headers.get("authorization");
        const session = await backend.dir("authenticate", header?.startsWith("Bearer ") ? header.slice(7) : null);
        const info = await backend.dir("room", roomId);
        await backend.dir("requireRoomAccess", session, info);
        return env.ROOMS.get(env.ROOMS.idFromName(info.id)).fetch(new Request("https://room/live", { headers: { upgrade: "websocket" } }));
      } catch (error) {
        const status = error instanceof ApiError ? error.status : 500;
        return new Response(null, { status });
      }
    }
    return handleApi(request, backend);
  },
} satisfies ExportedHandler<Env>;

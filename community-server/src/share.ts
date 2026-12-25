// Screen sharing in a private chat (owner decision, Dec 21). The picture and sound go straight from phone to phone,
// encrypted; the server only introduces the phones to each other (small connection messages, never stored) and
// remembers that a share is on. One share at a time per chat, up to three watching.

import { ApiError, type Clock, type Sql } from "./lib/core.ts";
import { randomId } from "./lib/crypto.ts";

type Row = Record<string, unknown>;

export const SHARE_LIMITS = { viewers: 3, messageBytes: 32_768, perTenSeconds: 200, hostAwayMs: 45_000, silentMs: 75_000, maxMs: 6 * 3_600_000 };

/** How the phones find each other. A relay for networks that block direct connections can be added here later. */
export const ICE_SERVERS = [{ urls: ["stun:stun.cloudflare.com:3478"] }];

export const SHARE_SCHEMA = [
  `create table if not exists shares(id text primary key, by_id text not null, post_id text, sound integer not null, started_at integer not null, ended_at integer, host_seen integer not null)`,
];

export interface ShareView {
  id: string;
  by: string;
  sound: boolean;
  startedAt: number;
  live: boolean;
}

export interface ShareSocket {
  readonly publicId: string;
  /** Random per connection: who a connection message is for. */
  readonly conn: string;
  readonly host: boolean;
  readonly shareId: string;
  /** Last time the phone was heard from (it pings every 20 s); a dead connection can look open for long. */
  readonly seenAt: number;
  windowStart: number;
  count: number;
  send(text: string): void;
  close(code: number, reason: string): void;
  save(): void;
}

export class ShareHub {
  private sql: Sql;
  private clock: Clock;
  private sockets: () => ShareSocket[];

  constructor(sql: Sql, clock: Clock, sockets: () => ShareSocket[]) {
    this.sql = sql;
    this.clock = clock;
    this.sockets = sockets;
    for (const s of SHARE_SCHEMA) sql.exec(s);
  }

  private row(): Row | null {
    return this.sql.exec<Row>(`select * from shares order by started_at desc limit 1`)[0] ?? null;
  }

  private isLive(row: Row): boolean {
    const now = this.clock.now();
    if (row.ended_at != null || now - Number(row.started_at) > SHARE_LIMITS.maxMs) return false;
    const connected = this.hosts(String(row.id)).some((s) => now - s.seenAt < SHARE_LIMITS.silentMs);
    // a phone that lost its connection gets a moment to come back
    return connected || now - Number(row.host_seen) < SHARE_LIMITS.hostAwayMs;
  }

  /** The newest share, or null when it's over. */
  shareNow(): ShareView | null {
    const row = this.row();
    if (!row || !this.isLive(row)) return null;
    return { id: String(row.id), by: String(row.by_id), sound: Number(row.sound) === 1, startedAt: Number(row.started_at), live: true };
  }

  shareStart(by: string, sound: boolean): { id: string; replaced: { postId: string; minutes: number } | null } {
    const row = this.row();
    let replaced = null;
    if (row && row.ended_at == null) {
      if (this.isLive(row) && row.by_id !== by) throw new ApiError(409, "sharing", "Someone is already sharing their screen here.");
      replaced = this.finish(row);
    }
    const id = randomId();
    const now = this.clock.now();
    this.sql.exec(`delete from shares where ended_at is not null`);
    this.sql.exec(`insert into shares(id, by_id, sound, started_at, host_seen) values (?, ?, ?, ?, ?)`, id, by, sound ? 1 : 0, now, now);
    return { id, replaced };
  }

  sharePosted(id: string, postId: string): void {
    this.sql.exec(`update shares set post_id = ? where id = ?`, postId, id);
  }

  /** Ends [by]'s share; tells everyone watching. Returns the chat card to mark as over. */
  shareStop(by: string, id: string): { postId: string; minutes: number } | null {
    const row = this.row();
    if (!row || row.id !== id || row.by_id !== by || row.ended_at != null) return null;
    return this.finish(row);
  }

  private finish(row: Row): { postId: string; minutes: number } | null {
    const now = this.clock.now();
    // ran until now, or until the phone sharing was last seen
    const seen = this.hosts(String(row.id)).map((s) => (now - s.seenAt < SHARE_LIMITS.silentMs ? now : s.seenAt));
    const end = Math.max(Number(row.host_seen), ...seen);
    this.sql.exec(`update shares set ended_at = ? where id = ?`, now, String(row.id));
    for (const s of [...this.sockets()]) {
      if (s.shareId !== row.id) continue;
      this.tell(s, { t: "ended" });
      s.close(4000, "ended");
    }
    if (row.post_id == null) return null;
    return { postId: String(row.post_id), minutes: Math.max(0, Math.round((end - Number(row.started_at)) / 60_000)) };
  }

  /** Checks before a connection is accepted. */
  shareAccess(publicId: string, shareId: string, host: boolean): void {
    const row = this.row();
    if (!row || row.id !== shareId || !this.isLive(row)) throw new ApiError(404, "share", "This screen share has ended.");
    if (host !== (row.by_id === publicId)) throw new ApiError(403, "share", "You can't join this way.");
    if (!host && this.watchers(shareId).filter((s) => s.publicId !== publicId).length >= SHARE_LIMITS.viewers) {
      throw new ApiError(409, "full", `Up to ${SHARE_LIMITS.viewers} people can watch at once.`);
    }
  }

  private watchers(shareId: string): ShareSocket[] {
    return this.sockets().filter((s) => !s.host && s.shareId === shareId);
  }

  private hosts(shareId: string): ShareSocket[] {
    return this.sockets().filter((s) => s.host && s.shareId === shareId);
  }

  private tell(s: ShareSocket, message: Record<string, unknown>): void {
    try {
      s.send(JSON.stringify(message));
    } catch {
      // closed
    }
  }

  connected(socket: ShareSocket): void {
    // one connection per person: a newer one replaces the older
    for (const s of [...this.sockets()]) {
      if (s.conn !== socket.conn && s.shareId === socket.shareId && s.publicId === socket.publicId) s.close(4002, "replaced");
    }
    if (socket.host) {
      this.sql.exec(`update shares set host_seen = ? where id = ?`, this.clock.now(), socket.shareId);
      const watchers = this.watchers(socket.shareId);
      this.tell(socket, { t: "welcome", ice: ICE_SERVERS, viewers: watchers.map((s) => ({ conn: s.conn, id: s.publicId })) });
      for (const s of watchers) this.tell(s, { t: "host", on: true });
    } else {
      this.tell(socket, { t: "welcome", ice: ICE_SERVERS, host: this.hosts(socket.shareId).length > 0 });
      for (const h of this.hosts(socket.shareId)) this.tell(h, { t: "viewer", on: true, conn: socket.conn, id: socket.publicId });
    }
  }

  message(socket: ShareSocket, raw: string | ArrayBuffer): void {
    if (typeof raw !== "string" || raw.length > SHARE_LIMITS.messageBytes) return socket.close(4004, "too big");
    const now = this.clock.now();
    if (now - socket.windowStart > 10_000) {
      socket.windowStart = now;
      socket.count = 0;
    }
    if (++socket.count > SHARE_LIMITS.perTenSeconds) return socket.close(4005, "too fast");
    socket.save();
    let msg: Record<string, unknown>;
    try {
      msg = JSON.parse(raw) as Record<string, unknown>;
    } catch {
      return;
    }
    if (!msg || msg.t !== "rtc" || typeof msg.data !== "object" || msg.data === null) return;
    // only between the person sharing and one person watching, never between people watching
    const to = socket.host ? this.watchers(socket.shareId).filter((s) => s.conn === msg.to) : this.hosts(socket.shareId);
    for (const s of to) this.tell(s, { t: "rtc", from: socket.conn, data: msg.data });
  }

  disconnected(socket: ShareSocket): void {
    if (socket.host) {
      this.sql.exec(`update shares set host_seen = ? where id = ?`, this.clock.now(), socket.shareId);
      if (this.hosts(socket.shareId).every((s) => s.conn === socket.conn)) for (const s of this.watchers(socket.shareId)) this.tell(s, { t: "host", on: false });
    } else {
      for (const h of this.hosts(socket.shareId)) this.tell(h, { t: "viewer", on: false, conn: socket.conn, id: socket.publicId });
    }
  }
}

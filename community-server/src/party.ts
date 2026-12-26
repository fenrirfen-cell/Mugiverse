// One CommunityParty object per Watch Party: its chat (same rules and storage as a Room) plus
// the server-authoritative playback state. Chat goes through the same API routes as rooms, so
// text rules, the hate-speech filter, slow mode, blocks, reports and Spoiler Shield all apply.

import type { Clock, Sql } from "./lib/core.ts";
import { Room } from "./room.ts";
import { apply, type Episode, hostAway, newState, parseMessage, type PlaybackState, positionAt, type Presence, publicState, sameCopy, transferHost, versionMatch } from "./party-session.ts";

export const PARTY_SCHEMA = `create table if not exists party_state(id integer primary key check (id = 1), json text not null)`;

export class PartyRoom extends Room {
  constructor(sql: Sql, clock: Clock) {
    super(sql, clock);
    sql.exec(PARTY_SCHEMA);
  }

  state(): PlaybackState | null {
    const row = this.sql.exec<Record<string, unknown>>(`select json from party_state where id = 1`)[0];
    return row ? (JSON.parse(String(row.json)) as PlaybackState) : null;
  }

  save(state: PlaybackState): void {
    this.sql.exec(`insert into party_state(id, json) values (1, ?) on conflict(id) do update set json = excluded.json`, JSON.stringify(state));
  }

  /** Called once when the party is created. */
  init(host: string, episode: Episode | null, now: number): PlaybackState {
    const existing = this.state();
    if (existing) return existing;
    const state = newState(host, now, episode);
    this.save(state);
    return state;
  }

  /** Party over: removes all chat and state (reports keep their own copies for moderators). */
  wipe(): void {
    this.sql.exec(`delete from reactions`);
    this.sql.exec(`delete from posts`);
    this.sql.exec(`delete from party_state`);
  }
}

// ---------------------------------------------------------------- live connections (WebSocket hub)


export interface PartySocket {
  publicId: string;
  presence: Presence;
  /** Rate limit window (messages per second). */
  windowStart: number;
  count: number;
  send(text: string): void;
  close(code: number, reason: string): void;
  /** Persists presence and counters (hibernation-safe). */
  save(): void;
}

export interface SocketStore {
  all(): PartySocket[];
  forMember(publicId: string): PartySocket[];
}

export interface PartyLimits {
  hostAwayMs: number;
  idleEndMs: number;
  chatKeepMs: number;
}

const MAX_MESSAGES_PER_SECOND = 5;

/**
 * Party behaviour shared by the Durable Object and the tests: hello, control messages, ready
 * checks, presence, host away/back, kicks, ending and cleanup. Returns the next alarm time
 * when one is needed.
 */
export class PartyHub {
  readonly room: PartyRoom;
  private readonly clock: Clock;
  private readonly sockets: SocketStore;
  private readonly limits: PartyLimits;

  constructor(room: PartyRoom, clock: Clock, sockets: SocketStore, limits: PartyLimits) {
    this.room = room;
    this.clock = clock;
    this.sockets = sockets;
    this.limits = limits;
  }

  private broadcast(event: Record<string, unknown>): void {
    const text = JSON.stringify(event);
    for (const s of this.sockets.all()) {
      try {
        s.send(text);
      } catch {
        // closed
      }
    }
  }

  private presence(): Record<string, unknown>[] {
    const byMember = new Map<string, Presence>();
    for (const s of this.sockets.all()) byMember.set(s.publicId, s.presence);
    const host = this.room.state()?.host;
    const hosting = host ? byMember.get(host) : undefined;
    const hostRuntime = hosting?.runtimeS;
    return [...byMember].map(([id, p]) => {
      const same = id === host ? null : sameCopy(hosting?.copy, p.copy);
      return {
      id, status: p.status, behindS: p.behindS,
      version: p.status === "unsupported" ? "unknown" : id === host ? "same" : versionMatch(hostRuntime, p.runtimeS),
      ...(p.quality ? { quality: p.quality } : {}),
      ...(id === host && p.copy?.length ? { copy: p.copy } : {}),
      ...(id === host && p.family ? { family: p.family } : {}),
      ...(same === null ? {} : { sameCopy: same }),
      };
    });
  }

  private snapshotEvent(t: string): Record<string, unknown> | null {
    const state = this.room.state();
    if (!state) return null;
    return { t, state: publicState(state), presence: this.presence(), serverMs: this.clock.now(), stamps: true, sound: true };
  }

  // -------------------------------------------------------------- calls from the Worker

  /** New or changed chat: a tiny ping; apps re-read through the API with their own filters. */
  chatChanged(): void {
    this.broadcast({ type: "changed" });
  }

  partyInit(host: string, episode: { season: number; episode: number } | null): Record<string, unknown> {
    return publicState(this.room.init(host, episode, this.clock.now()));
  }

  partySnapshot(): Record<string, unknown> | null {
    return this.snapshotEvent("snapshot");
  }

  partySetHost(publicId: string): void {
    const state = this.room.state();
    if (!state || state.ended) return;
    const event = transferHost(state, publicId, this.clock.now());
    state.hostAway = this.sockets.forMember(publicId).length === 0;
    this.room.save(state);
    this.broadcast(event);
  }

  partyKick(publicId: string): void {
    for (const s of this.sockets.forMember(publicId)) {
      try {
        s.send(JSON.stringify({ t: "kicked" }));
        s.close(4004, "removed");
      } catch {
        // closed
      }
    }
  }

  /** Closes the party. Chat is wiped after the keep period (for late reports). */
  partyEnd(): number {
    const now = this.clock.now();
    const state = this.room.state();
    if (state && !state.ended) {
      state.ended = true;
      state.endedAt = now;
      state.playing = false;
      this.room.save(state);
    }
    this.broadcast({ t: "ended" });
    for (const s of this.sockets.all()) {
      try {
        s.close(4000, "party ended");
      } catch {
        // closed
      }
    }
    return now + this.limits.chatKeepMs;
  }

  // -------------------------------------------------------------- socket events

  connected(socket: PartySocket): number | null {
    const hello = this.snapshotEvent("hello");
    if (!hello) {
      socket.close(4000, "party ended");
      return null;
    }
    socket.send(JSON.stringify({ ...hello, you: socket.publicId }));
    const state = this.room.state()!;
    if (socket.publicId === state.host) {
      const back = hostAway(state, false, this.clock.now());
      if (back) {
        this.room.save(state);
        this.broadcast(back);
      }
    }
    this.broadcast({ t: "presence", members: this.presence() });
    return null;
  }

  message(socket: PartySocket, raw: string | ArrayBuffer): void {
    const now = this.clock.now();
    if (now - socket.windowStart >= 1000) {
      socket.windowStart = now;
      socket.count = 0;
    }
    if (++socket.count > MAX_MESSAGES_PER_SECOND) {
      socket.save();
      if (socket.count === MAX_MESSAGES_PER_SECOND + 1) socket.send(JSON.stringify({ t: "error", code: "slow_down", message: "Slow down a little." }));
      return;
    }
    const msg = parseMessage(raw);
    const state = this.room.state();
    if (!msg || !state) {
      socket.send(JSON.stringify({ t: "error", code: "bad_message", message: "Unknown message." }));
      return;
    }
    const before = state.seq;
    const outcome = apply(state, socket.publicId, msg, now);
    if (state.seq !== before) this.room.save(state);
    if (outcome.reply) socket.send(JSON.stringify(outcome.reply));
    if (outcome.broadcast) this.broadcast(outcome.broadcast);
    if (outcome.presence) {
      const changed = outcome.presence.status !== socket.presence.status || outcome.presence.behindS !== socket.presence.behindS || outcome.presence.runtimeS !== socket.presence.runtimeS || (outcome.presence.quality ?? null) !== (socket.presence.quality ?? null) || (outcome.presence.copy ?? []).join() !== (socket.presence.copy ?? []).join() || (outcome.presence.family ?? null) !== (socket.presence.family ?? null);
      socket.presence = outcome.presence;
      socket.save();
      if (changed) this.broadcast({ t: "presence", members: this.presence() });
    } else {
      socket.save();
    }
  }

  /** Returns when to check again (host away, or idle end). */
  disconnected(socket: PartySocket): number | null {
    const state = this.room.state();
    if (!state || state.ended) return null;
    this.broadcast({ t: "presence", members: this.presence().filter((m) => m.id !== socket.publicId || this.sockets.forMember(socket.publicId).length > 1) });
    const now = this.clock.now();
    if (this.sockets.all().filter((s) => s !== socket).length === 0) return now + Math.min(this.limits.hostAwayMs, this.limits.idleEndMs);
    if (socket.publicId === state.host && this.sockets.forMember(state.host).filter((s) => s !== socket).length === 0) return now + this.limits.hostAwayMs;
    return null;
  }

  /**
   * Scheduled check. Pauses while the host is away, ends an idle party, and wipes chat once the
   * keep period after the end has passed. Returns { next, ended } for the Durable Object.
   */
  alarm(): { next: number | null; endedNow: boolean; wiped: boolean } {
    const now = this.clock.now();
    const state = this.room.state();
    if (!state) return { next: null, endedNow: false, wiped: false };
    if (state.ended) {
      if (now >= (state.endedAt ?? now) + this.limits.chatKeepMs) {
        this.room.wipe();
        return { next: null, endedNow: false, wiped: true };
      }
      return { next: (state.endedAt ?? now) + this.limits.chatKeepMs, endedNow: false, wiped: false };
    }
    const online = this.sockets.all();
    if (online.length === 0 && now - state.at >= this.limits.idleEndMs) {
      return { next: this.partyEnd(), endedNow: true, wiped: false };
    }
    if (this.sockets.forMember(state.host).length === 0) {
      const event = hostAway(state, true, now);
      if (event) {
        this.room.save(state);
        this.broadcast(event);
      }
    }
    return { next: online.length === 0 ? state.at + this.limits.idleEndMs : null, endedNow: false, wiped: false };
  }

  /** Current party position (for tests and status). */
  position(): number {
    const state = this.room.state();
    return state ? positionAt(state, this.clock.now()) : 0;
  }
}

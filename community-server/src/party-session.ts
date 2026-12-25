// Watch Party playback state: server-authoritative, pure logic (no I/O), so it can be tested in
// Node and used by the CommunityParty Durable Object.
//
// What is shared between participants: play/pause, a position in milliseconds, the episode
// number (for series), readiness, a coarse "behind by about N seconds" status and the video's quality ("1080p"). Never stream
// URLs, request headers, file names, torrent hashes, sources, accounts or profile data. Each
// participant plays the title from their own authorized source.

export interface Episode {
  season: number;
  episode: number;
}

export interface PlaybackState {
  playing: boolean;
  /** Position at `at` (server clock, ms). While playing, position advances in real time. */
  positionMs: number;
  at: number;
  rate: number;
  /** Increases with every change; clients ignore older states. */
  seq: number;
  /** Public id of whoever made the last change (null = the server, e.g. auto-pause). */
  by: string | null;
  episode: Episode | null;
  /** The host's episode is ending: this one is next, and it starts when the people watching said they're ready. */
  next?: { season: number; episode: number; ready: string[] } | null;
  readyCheck: { id: number; startedAt: number; ready: string[]; notReady: string[] } | null;
  /** When false (default) only the host controls playback. */
  everyoneControls: boolean;
  host: string;
  hostAway: boolean;
  ended: boolean;
  endedAt?: number;
}

export type MemberStatus = "loading" | "buffering" | "ready" | "playing" | "paused" | "away" | "unsupported";
export const QUALITIES = ["2160p", "1440p", "1080p", "720p", "480p"];
const STATUSES: MemberStatus[] = ["loading", "buffering", "ready", "playing", "paused", "away", "unsupported"];

export interface Presence {
  status: MemberStatus;
  /** Rounded "behind the party by" in seconds (0 = in step). Exact positions aren't shared. */
  behindS: number;
  /**
   * The video's length rounded to 10 seconds (kept on the server, never sent to others): used only
   * to tell members "same version" / "different version" (e.g. an extended cut). Null = unknown.
   */
  runtimeS?: number | null;
  /** Quality of the video ("1080p"), so someone joining can look for the same among their own sources. Nothing else about a source. */
  quality?: string | null;
  /**
   * Up to three scrambled marks (12 hex, mixed with the party's id on the device) of the exact file, and one of its
   * release, so a friend can pick the very same one among their own sources. Only the host's are passed on.
   */
  copy?: string[];
  family?: string | null;
}

/** Emoji reactions during playback (the same set as chat reactions). */
export const PARTY_REACTIONS = ["like", "love", "laugh", "wow", "sad", "fire", "clap", "think"];

/** Same version if the lengths are within 15 seconds; unknown if either side didn't say. */
export function versionMatch(host: number | null | undefined, mine: number | null | undefined): "same" | "different" | "unknown" {
  if (host == null || mine == null) return "unknown";
  return Math.abs(host - mine) <= 15 ? "same" : "different";
}

/** The very same file as the host's; null if either side can't tell. */
export function sameCopy(host: string[] | undefined, mine: string[] | undefined): boolean | null {
  if (!host?.length || !mine?.length) return null;
  return mine.some((m) => host.includes(m));
}

const MARK = /^[0-9a-f]{12}$/;
function marks(value: unknown): string[] {
  return Array.isArray(value) ? value.slice(0, 3).filter((v): v is string => typeof v === "string" && MARK.test(v)) : [];
}

export interface Outcome {
  /** Sent back to the sender only. */
  reply?: Record<string, unknown>;
  /** Sent to everyone in the party (including the sender). */
  broadcast?: Record<string, unknown>;
  /** New presence for the sender, if it changed. */
  presence?: Presence;
}

export const MAX_POSITION_MS = 24 * 3_600_000;
const BEHIND_STEP_S = 5;

export function newState(host: string, now: number, episode: Episode | null): PlaybackState {
  return {
    playing: false, positionMs: 0, at: now, rate: 1, seq: 1, by: null, episode, readyCheck: null,
    everyoneControls: false, host, hostAway: false, ended: false,
  };
}

/** Where the party is now. */
export function positionAt(state: PlaybackState, now: number): number {
  const pos = state.playing ? state.positionMs + Math.max(0, now - state.at) * state.rate : state.positionMs;
  return Math.min(MAX_POSITION_MS, Math.max(0, Math.round(pos)));
}

function validPosition(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) && value >= 0 && value <= MAX_POSITION_MS ? Math.round(value) : null;
}

function validEpisode(season: unknown, episode: unknown): boolean {
  return Number.isInteger(season) && Number.isInteger(episode) && (season as number) >= 0 && (season as number) <= 200 && (episode as number) >= 0 && (episode as number) <= 5000;
}

/** When the sender's position was true (their estimate of this clock). Only a moment ago counts; anything else means now. */
function measuredAt(value: unknown, now: number): number {
  return typeof value === "number" && Number.isFinite(value) && value <= now + 100 && value >= now - 2_000 ? Math.min(now, Math.round(value)) : now;
}

function error(code: string, message: string): Outcome {
  return { reply: { t: "error", code, message } };
}

/** The view sent to clients (no private data: only public ids). */
export function publicState(state: PlaybackState): Record<string, unknown> {
  return { ...state };
}

/**
 * Applies one message from a participant. `state` is changed in place when the message is
 * accepted. Unknown or malformed messages are refused politely and change nothing.
 */
export function apply(state: PlaybackState, from: string, msg: Record<string, unknown>, now: number): Outcome {
  if (state.ended) return error("ended", "This party has ended.");
  const isHost = from === state.host;
  const canControl = isHost || state.everyoneControls;
  const change = (action: string, mutate: () => void, at = now): Outcome => {
    // the position belongs to a moment: moving the moment without the position would throw everyone back
    state.positionMs = positionAt(state, now);
    mutate();
    state.seq += 1;
    state.by = from;
    state.at = at;
    return { broadcast: { t: "state", action, state: publicState(state), serverMs: now } };
  };

  switch (msg.t) {
    case "sync":
      // Clock sample: the client measures the round trip and estimates the server clock.
      return { reply: { t: "sync", n: typeof msg.n === "number" ? msg.n : 0, serverMs: now } };

    case "control": {
      if (!canControl) return error("not_host", "Only the host controls playback in this party.");
      const action = msg.action;
      const position = msg.positionMs === undefined ? positionAt(state, now) : validPosition(msg.positionMs);
      if (position === null) return error("bad_position", "That position isn't valid.");
      const at = msg.positionMs === undefined ? now : measuredAt(msg.at, now);
      if (action === "play") return change("play", () => { state.positionMs = position; state.playing = true; state.readyCheck = null; }, at);
      if (action === "pause") return change("pause", () => { state.positionMs = position; state.playing = false; });
      if (action === "seek") return change("seek", () => { state.positionMs = position; }, at);
      return error("bad_action", "Unknown action.");
    }

    case "episode": {
      if (!isHost) return error("not_host", "Only the host can change the episode.");
      const season = msg.season;
      const episode = msg.episode;
      if (!validEpisode(season, episode)) {
        return error("bad_episode", "That episode isn't valid.");
      }
      return change("episode", () => {
        state.episode = { season: season as number, episode: episode as number };
        state.positionMs = 0;
        state.playing = false;
        state.readyCheck = null;
        state.next = null;
      });
    }

    case "ready_check": {
      if (!isHost) return error("not_host", "Only the host can start a ready check.");
      return change("ready_check", () => {
        state.playing = false;
        state.readyCheck = { id: (state.readyCheck?.id ?? 0) + 1, startedAt: now, ready: [], notReady: [] };
      });
    }

    case "ready": {
      const check = state.readyCheck;
      if (!check) return error("no_check", "There's no ready check right now.");
      const ready = msg.ready === true;
      check.ready = check.ready.filter((p) => p !== from);
      check.notReady = check.notReady.filter((p) => p !== from);
      (ready ? check.ready : check.notReady).push(from);
      state.seq += 1;
      return { broadcast: { t: "state", action: "ready", state: publicState(state), serverMs: now } };
    }

    case "next": {
      if (!isHost) return error("not_host", "Only the host can go on to the next episode.");
      if (msg.season === undefined && msg.episode === undefined) {
        if (!state.next) return {};
        state.next = null;
      } else {
        if (!validEpisode(msg.season, msg.episode)) return error("bad_episode", "That episode isn't valid.");
        const season = msg.season as number;
        const episode = msg.episode as number;
        if (state.next?.season === season && state.next.episode === episode) return {};
        state.next = { season, episode, ready: [] };
      }
      state.seq += 1;
      return { broadcast: { t: "state", action: "next", state: publicState(state), serverMs: now } };
    }

    case "next_ready": {
      const next = state.next;
      if (!next) return error("no_next", "There's no next episode right now.");
      const was = next.ready.includes(from);
      if (was === (msg.ready === true)) return {};
      next.ready = next.ready.filter((p) => p !== from);
      if (!was) next.ready.push(from);
      state.seq += 1;
      return { broadcast: { t: "state", action: "next_ready", state: publicState(state), serverMs: now } };
    }

    case "settings": {
      if (!isHost) return error("not_host", "Only the host can change party settings.");
      if (typeof msg.everyoneControls !== "boolean") return error("bad_settings", "Unknown setting.");
      const value = msg.everyoneControls;
      return change("settings", () => { state.everyoneControls = value; }); // change() keeps the place
    }

    case "status": {
      const status = msg.status as MemberStatus;
      if (!STATUSES.includes(status)) return error("bad_status", "Unknown status.");
      const durationMs = validPosition(msg.durationMs);
      const runtimeS = durationMs === null || durationMs === 0 ? null : Math.round(durationMs / 10_000) * 10;
      // An unsupported source (checked on the device): out of sync for this person only; they stay in the party and chat.
      if (status === "unsupported") return { presence: { status, behindS: 0, runtimeS: null } };
      const position = validPosition(msg.positionMs);
      const gap = position === null ? 0 : Math.max(0, positionAt(state, now) - position);
      // Rounded to 5-second steps: enough for "behind" notices without sharing exact positions.
      const behindS = gap < 2_000 ? 0 : Math.max(BEHIND_STEP_S, Math.round(gap / 1000 / BEHIND_STEP_S) * BEHIND_STEP_S);
      const quality = typeof msg.quality === "string" && QUALITIES.includes(msg.quality) ? msg.quality : null;
      const family = marks([msg.family])[0] ?? null;
      return { presence: { status, behindS, runtimeS, quality, copy: marks(msg.copy), family } };
    }

    case "react": {
      if (typeof msg.emoji !== "string" || !PARTY_REACTIONS.includes(msg.emoji)) return error("bad_reaction", "Unknown reaction.");
      return { broadcast: { t: "reaction", from, emoji: msg.emoji, serverMs: now } };
    }

    // "typing…" for the others; never what is typed.
    case "typing":
      return { broadcast: { t: "typing", from, serverMs: now } };

    // A second of the show's own sound, made into 16 yes-or-no marks every 20 ms on the host's phone (it can't be turned
    // back into sound): friends whose copy starts a little earlier or later find the same moment in their own. Never stored.
    case "sound": {
      if (!isHost) return {};
      const at = validPosition(msg.at);
      if (at === null || typeof msg.code !== "string" || msg.code.length > 400 || !/^[A-Za-z0-9+/]+={0,2}$/.test(msg.code)) return error("bad_sound", "Unknown message.");
      return { broadcast: { t: "sound", at, code: msg.code } };
    }

    // Someone who can't control playback would like the host to pause or go back. It changes nothing by itself.
    case "ask": {
      if (msg.what !== "pause" && msg.what !== "back") return error("bad_ask", "Unknown request.");
      return { broadcast: { t: "ask", from, what: msg.what, serverMs: now } };
    }

    default:
      return error("bad_message", "Unknown message.");
  }
}

/** Host left (or came back). Playback pauses while the host is away, so nobody runs ahead. */
export function hostAway(state: PlaybackState, away: boolean, now: number): Record<string, unknown> | null {
  if (state.ended || state.hostAway === away) return null;
  state.hostAway = away;
  if (away && state.playing) {
    state.positionMs = positionAt(state, now);
    state.playing = false;
  }
  state.seq += 1;
  state.by = null;
  state.at = now;
  return { t: "state", action: away ? "host_away" : "host_back", state: publicState(state), serverMs: now };
}

export function transferHost(state: PlaybackState, to: string, now: number): Record<string, unknown> {
  state.positionMs = positionAt(state, now);
  state.host = to;
  state.hostAway = false;
  state.seq += 1;
  state.by = null;
  state.at = now;
  return { t: "state", action: "host", state: publicState(state), serverMs: now };
}

/** Parses a client message safely (small JSON objects only). */
export function parseMessage(raw: string | ArrayBuffer): Record<string, unknown> | null {
  if (typeof raw !== "string" || raw.length > 1024) return null;
  try {
    const value = JSON.parse(raw) as unknown;
    return value && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : null;
  } catch {
    return null;
  }
}

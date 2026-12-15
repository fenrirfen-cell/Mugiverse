// Shared plumbing: the SQL interface (Durable Object SQLite in production, node:sqlite in tests),
// the clock, API errors and the default configuration.

export interface Sql {
  /** Runs one statement with positional `?` parameters and returns all rows. */
  exec<T = Record<string, unknown>>(query: string, ...params: unknown[]): T[];
}

export interface Clock {
  now(): number;
}

export const systemClock: Clock = { now: () => Date.now() };

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly detail?: Record<string, unknown>;
  constructor(status: number, code: string, message: string, detail?: Record<string, unknown>) {
    super(message);
    this.status = status;
    this.code = code;
    this.detail = detail;
  }
}

export const HOUR = 3_600_000;

/** Owner switches that pause one social feature without an app update ("all" pauses every one). */
export const FEATURES = ["registration", "messages", "groups", "storyRooms", "watchParty", "readingTogether", "all"] as const;
export type Feature = (typeof FEATURES)[number];

/** Chats that only their members can open: party chats and private conversations. */
export function isPrivateChat(roomId: string): boolean {
  return roomId.startsWith("party:") || roomId.startsWith("conv:");
}
export const DAY = 24 * HOUR;

export interface LadderStep {
  /** Number of active confirmed ordinary strikes that triggers this step. */
  strikes: number;
  action: "warn" | "mute" | "suspend" | "ban_review";
  durationMs?: number;
}

export interface CommunityConfig {
  /** Public contact details, set from server settings (never hard-coded). Null until provided. */
  contact: { email: string | null; rulesUrl: string | null };
  versions: { terms: string; guidelines: string; privacy: string; ageQuestion: string };
  avatars: string[];
  reactions: string[];
  /** Original MugiVerse stickers (phase 3). Server accepts only these ids. */
  stickers: string[];
  /** Approved hashtags per room kind; story rooms share one list. */
  tags: Record<string, string[]>;
  limits: {
    postChars: number;
    noteChars: number;
    appealChars: number;
    postIntervalMs: number;
    newAccountIntervalMs: number;
    newAccountAgeMs: number;
    postsPerDay: number;
    /** Private chats with friends: minimum gap between messages and a daily cap. */
    chatIntervalMs: number;
    chatPerDay: number;
    reportsPerDay: number;
    renameEveryMs: number;
    oldHandleReservedMs: number;
    sessionMs: number;
    elevatedMs: number;
    challengeMs: number;
    pageSize: number;
    maxTagsPerPost: number;
  };
  ladder: LadderStep[];
  strikeExpiryMs: number;
  /** How long records are kept (see community-legal/privacy.md). Legal holds pause deletion. */
  retention: {
    messagesMs: number;
    closedReportsMs: number;
    seriousMs: number;
    auditMs: number;
    inactiveAccountMs: number;
    /** Ordinary moderation history (warnings, mutes, their appeals) after it stops counting. */
    ordinaryHistoryMs: number;
    /** "deleted account" markers kept so old messages resolve; after this, messages are gone anyway. */
    deletedMarkerMs: number;
    /** Max rows removed per table per cleanup run (keeps each run inside free-plan limits). */
    batch: number;
  };
  /** Workers Free plan limits (per UTC day unless noted). Community slows down before reaching them. */
  freeLimits: {
    workerRequests: number;
    objectRequests: number;
    rowsRead: number;
    rowsWritten: number;
    storageBytes: number;
    /** Fraction of a limit where nonessential features pause, and where Community rests. */
    conserveAt: number;
    restAt: number;
  };
  /** Passkeys (WebAuthn) for the owner and moderators. Null until the domain is set up. */
  webauthn: { rpId: string; origins: string[] } | null;
  /** Turnstile site key (public). Null = not configured. */
  turnstileSiteKey: string | null;
  freshAuthMs: number;
  /** Mature Community: account age needed before the 18+ confirmation is accepted. */
  matureMinAccountAgeMs: number;
  party: {
    maxMembers: number;
    perDay: number;
    /** A party with nobody connected ends after this long. */
    idleEndMs: number;
    /** Party chat is deleted this long after the party ends (time to report something). */
    chatKeepMs: number;
    /** Playback pauses when the host has been disconnected this long. */
    hostAwayMs: number;
    /** At most this many parties at once (all of Community). */
    maxActive: number;
    /** At most this many new parties per UTC day (all of Community). */
    startsPerDay: number;
    /** New parties stop when any free limit reaches this share (running parties carry on). */
    stopNewAt: number;
  };
  /** Public sign-up stays off (invite-only) unless the server operator sets ALLOW_PUBLIC_SIGNUP=1. */
  allowPublicSignup: boolean;
  /**
   * MugiVerse Friends: private social only. Public rooms, lounges, discovery, public story rooms
   * and the Mature area are switched off server-side (their code is kept for later).
   */
  privateOnly: boolean;
  ownerRecoveryDelayMs: number;
  /** Categories that skip the ladder: priority queue and protective suspension (no automatic restore). */
  urgentCategories: string[];
  reportCategories: string[];
}

export const DEFAULT_CONFIG: CommunityConfig = {
  contact: { email: null, rulesUrl: null },
  versions: { terms: "2026-12-draft3", guidelines: "2026-12-draft3", privacy: "2026-12-draft3", ageQuestion: "1" },
  // Placeholders until the owner's original avatar art arrives (ids stay stable).
  avatars: Array.from({ length: 24 }, (_, i) => `avatar_${String(i + 1).padStart(2, "0")}`),
  reactions: ["like", "love", "laugh", "wow", "sad", "fire", "clap", "think"],
  stickers: [],
  tags: {
    lounge: ["intro", "chat", "question", "fun"],
    cinema: ["movies", "tv", "anime", "asian-drama", "news", "question"],
    library: ["manga", "manhwa", "manhua", "webtoon", "novels", "comics", "question"],
    recommendations: ["looking-for", "hidden-gem", "must-watch", "must-read", "underrated"],
    feedback: ["idea", "bug", "design", "question"],
    story: ["theory", "review", "question", "favorite-moment", "discussion"],
  },
  limits: {
    postChars: 2000,
    noteChars: 500,
    appealChars: 1000,
    postIntervalMs: 3_000,
    newAccountIntervalMs: 30_000,
    newAccountAgeMs: DAY,
    postsPerDay: 300,
    chatIntervalMs: 700,
    chatPerDay: 800,
    reportsPerDay: 30,
    renameEveryMs: 30 * DAY,
    oldHandleReservedMs: 90 * DAY,
    sessionMs: 12 * HOUR,
    elevatedMs: 10 * 60_000,
    challengeMs: 2 * 60_000,
    pageSize: 50,
    maxTagsPerPost: 3,
  },
  ladder: [
    { strikes: 1, action: "warn" },
    { strikes: 2, action: "mute", durationMs: DAY },
    { strikes: 3, action: "suspend", durationMs: 7 * DAY },
    { strikes: 4, action: "ban_review" },
  ],
  strikeExpiryMs: 90 * DAY,
  retention: {
    messagesMs: 90 * DAY,
    closedReportsMs: 182 * DAY,
    seriousMs: 730 * DAY,
    auditMs: 730 * DAY,
    inactiveAccountMs: 730 * DAY,
    ordinaryHistoryMs: 182 * DAY,
    deletedMarkerMs: 120 * DAY,
    batch: 500,
  },
  freeLimits: {
    workerRequests: 100_000,
    objectRequests: 100_000,
    rowsRead: 5_000_000,
    rowsWritten: 100_000,
    storageBytes: 5 * 1024 ** 3,
    conserveAt: 0.8,
    restAt: 0.95,
  },
  webauthn: null,
  turnstileSiteKey: null,
  freshAuthMs: 5 * 60_000,
  matureMinAccountAgeMs: 7 * DAY,
  party: { maxMembers: 8, perDay: 6, idleEndMs: 12 * HOUR, chatKeepMs: DAY, hostAwayMs: 60_000, maxActive: 20, startsPerDay: 40, stopNewAt: 0.7 },
  allowPublicSignup: false,
  privateOnly: true,
  ownerRecoveryDelayMs: 72 * HOUR,
  urgentCategories: ["exploitation", "grooming", "threat", "doxxing"],
  reportCategories: [
    "spam", "harassment", "hate", "spoiler_untagged", "spoiler_mislabeled", "sexual_content", "violence_gore",
    "self_harm", "links_or_sources", "personal_info", "impersonation", "underage", "exploitation", "grooming",
    "threat", "doxxing", "other",
  ],
};

/** The age question: only "adult or not" is derived; the year and month are never stored. */
export function isAdult(birthYear: number, birthMonth: number, now: number): boolean {
  if (!Number.isInteger(birthYear) || !Number.isInteger(birthMonth)) return false;
  if (birthMonth < 1 || birthMonth > 12) return false;
  const today = new Date(now);
  const year = today.getUTCFullYear();
  if (birthYear < year - 120 || birthYear > year) return false;
  const age = year - birthYear - (today.getUTCMonth() + 1 < birthMonth ? 1 : 0);
  // Without a day, someone born this month counts as not yet 18 (conservative).
  if (year - birthYear === 18 && today.getUTCMonth() + 1 === birthMonth) return false;
  return age >= 18;
}

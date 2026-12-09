// Public media identities and Spoiler Shield scopes.
// Rooms are keyed by canonical public catalog ids, never by title alone, never by local data.

import { ApiError } from "./core.ts";

export const MEDIA_TYPES = [
  "movie", "tv", "anime", "asian_drama", "manga", "manhwa", "manhua", "webtoon", "light_novel", "web_novel",
  "novel", "comic",
] as const;
export type MediaType = (typeof MEDIA_TYPES)[number];

const MEDIA_KEY_PATTERNS: RegExp[] = [
  /^tmdb:(movie|tv):\d{1,10}$/,
  /^imdb:tt\d{5,10}$/,
  /^anilist:\d{1,10}$/,
  /^kitsu:\d{1,10}$/,
  /^mal:\d{1,10}$/,
  /^mangadex:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/,
  /^mangaupdates:\d{1,16}$/,
  /^novelupdates:[a-z0-9-]{1,80}$/,
  /^comicvine:\d{1,10}$/,
];

export function validMediaKey(key: string): boolean {
  return MEDIA_KEY_PATTERNS.some((p) => p.test(key));
}

/**
 * Where a post's spoilers stop. "none" = safe for everyone; "unknown" = hidden for everyone
 * until a moderator tags it; otherwise a structured boundary the app compares locally with
 * the reader's own confirmed progress (progress is never sent to the server).
 */
export type SpoilerScope =
  | { kind: "none" }
  | { kind: "unknown" }
  | { kind: "episode"; version?: string; season: number; episode: number }
  | { kind: "chapter"; version?: string; volume?: number; chapter: number }
  | { kind: "whole"; version?: string }; // the whole work, e.g. a finale or movie ending

const VERSION = /^[a-z0-9][a-z0-9 _.\-]{0,31}$/i;

function int(value: unknown, min: number, max: number): number | null {
  return typeof value === "number" && Number.isInteger(value) && value >= min && value <= max ? value : null;
}

/** Validates a client-supplied scope; story rooms must say something, never nothing. */
export function parseSpoilerScope(input: unknown, storyRoom: boolean): SpoilerScope {
  const bad = () => new ApiError(400, "spoiler_scope", "Mark where this post's spoilers stop.");
  if (input === undefined || input === null) {
    if (storyRoom) throw bad();
    return { kind: "none" };
  }
  if (typeof input !== "object") throw bad();
  const o = input as Record<string, unknown>;
  const version = o.version === undefined ? undefined : typeof o.version === "string" && VERSION.test(o.version) ? o.version : null;
  if (version === null) throw bad();
  switch (o.kind) {
    case "none":
      return { kind: "none" };
    case "unknown":
      return { kind: "unknown" };
    case "whole":
      return version ? { kind: "whole", version } : { kind: "whole" };
    case "episode": {
      const season = int(o.season, 0, 200);
      const episode = int(o.episode, 0, 5000);
      if (season === null || episode === null) throw bad();
      return version ? { kind: "episode", version, season, episode } : { kind: "episode", season, episode };
    }
    case "chapter": {
      const chapter = typeof o.chapter === "number" && Number.isFinite(o.chapter) && o.chapter >= 0 && o.chapter <= 100000 ? Math.round(o.chapter * 10) / 10 : null;
      const volume = o.volume === undefined ? undefined : int(o.volume, 0, 1000);
      if (chapter === null || volume === null) throw bad();
      const scope: SpoilerScope = { kind: "chapter", chapter };
      if (volume !== undefined) scope.volume = volume;
      if (version) scope.version = version;
      return scope;
    }
    default:
      throw bad();
  }
}

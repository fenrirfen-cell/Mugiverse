// Community usernames: unique ignoring case and look-alike letters, never derived from
// anything local (the app never pre-fills them), protected against impersonation.

import { foldForMatch, findContactInfo, findLink } from "./text.ts";

export const HANDLE_PATTERN = /^[A-Za-z][A-Za-z0-9_]{2,19}$/;

/** The uniqueness key: case, look-alikes and underscores folded away. "S1lent_Nav" == "silentnav". */
export function handleKey(handle: string): string {
  // Stricter than message matching: letters that look alike in most fonts count as the same.
  return foldForMatch(handle).replace(/_/g, "").replace(/rn/g, "m").replace(/vv/g, "w").replace(/i/g, "l");
}

// Exact reserved names (after folding).
const RESERVED_EXACT = new Set([
  "admin", "administrator", "owner", "moderator", "mod", "mods", "staff", "support", "official", "mugiverse",
  "mugi", "system", "security", "help", "helpdesk", "team", "nuvio", "tsundoku", "root", "everyone", "here",
  "null", "undefined", "anonymous", "deleted", "deletedaccount", "verified", "ceo", "founder", "safety", "trust",
  "trustandsafety", "community", "announcements", "bot", "server", "api", "giphy", "cloudflare", "google",
  "samsung", "anthropic", "claude", "police", "fbi", "legal", "copyright", "dmca", "appeals",
]);
// Reserved anywhere inside a handle (impersonation of staff or the app).
const RESERVED_PARTS = ["admin", "moderat", "mugiverse", "official", "staff", "support", "owner", "safety", "verified", "appeal"];

const RESERVED_EXACT_KEYS = new Set([...RESERVED_EXACT].map((name) => handleKey(name)));
const RESERVED_PART_KEYS = RESERVED_PARTS.map((part) => handleKey(part));

export type HandleProblem = "format" | "reserved" | "not_allowed";

export function handleProblem(handle: string): HandleProblem | null {
  if (!HANDLE_PATTERN.test(handle)) return "format";
  const key = handleKey(handle);
  if (RESERVED_EXACT_KEYS.has(key)) return "reserved";
  for (const part of RESERVED_PART_KEYS) if (key.includes(part)) return "reserved";
  if (findLink(handle) || findContactInfo(handle)) return "not_allowed";
  return null;
}

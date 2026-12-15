// Text rules applied on the server to every message, handle, room name and tag.
// Normalizes disguises (zero-width characters, look-alike letters, "dot com" spellings)
// before checking for links, contact details and the owner's configurable filter terms.

const ZERO_WIDTH = /[­͏؜ᅟᅠ឴឵᠎​-‏‪-‮⁠-⁤⁪-⁯ㅤ︀-️﻿ﾠ]/g;
const CONTROL = /[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F]/g;

/** Look-alike letters and common digit swaps, folded to plain Latin. */
const CONFUSABLES: Record<string, string> = {
  "0": "o", "1": "l", "3": "e", "4": "a", "5": "s", "7": "t", "8": "b", "9": "g",
  "@": "a", "$": "s", "!": "i", "|": "l", "€": "e", "£": "l",
  // Cyrillic
  "а": "a", "в": "b", "е": "e", "ё": "e", "к": "k", "м": "m", "н": "h", "о": "o", "р": "p", "с": "c",
  "т": "t", "у": "y", "х": "x", "і": "i", "ј": "j", "ѕ": "s", "ԁ": "d", "ԛ": "q", "ԝ": "w", "ү": "y",
  // Greek
  "α": "a", "β": "b", "ε": "e", "η": "n", "ι": "i", "κ": "k", "ν": "v", "ο": "o", "ρ": "p", "τ": "t",
  "υ": "u", "χ": "x", "ω": "w",
};

/** Clean text for storage: Unicode NFC, no control or invisible characters, tidy whitespace. */
export function cleanText(input: string, maxLength: number): string {
  let text = input.normalize("NFC").replace(ZERO_WIDTH, "").replace(CONTROL, "").replace(/\r\n?/g, "\n");
  text = text.replace(/[ \t]+\n/g, "\n").replace(/\n{3,}/g, "\n\n").trim();
  if ([...text].length > maxLength) throw new TextRuleError("too_long", `Keep it under ${maxLength} characters.`);
  return text;
}

/** Folded form used only for matching (never stored or shown). */
export function foldForMatch(input: string): string {
  const base = input.normalize("NFKD").replace(/[̀-ͯ]/g, "").replace(ZERO_WIDTH, "").toLowerCase();
  let out = "";
  for (const ch of base) out += CONFUSABLES[ch] ?? ch;
  return out;
}

/** Folded and with every separator removed: catches "d i s c o r d . g g" style spacing. */
export function squash(input: string): string {
  return foldForMatch(input).replace(/[^a-z0-9]/g, "");
}

export class TextRuleError extends Error {
  readonly code: string;
  constructor(code: string, message: string) {
    super(message);
    this.code = code;
  }
}

// Top-level domains seen in links people try to sneak in. Deliberately excludes short
// English words ("it", "so", "is", "at", "in", "no", "me") to avoid flagging normal sentences;
// well-known short hosts using those are listed separately.
const LINK_TLDS = [
  "com", "net", "org", "io", "tv", "gg", "co", "xyz", "info", "biz", "ru", "cc", "to", "ly", "be", "app",
  "dev", "site", "online", "live", "stream", "watch", "link", "click", "top", "club", "fun", "pw", "ws",
  "su", "la", "ml", "tk", "ga", "cf", "gq", "li", "sh", "ai", "nu", "am", "fm", "cx", "ac", "lol", "one",
  "store", "shop", "website", "space", "page", "pro", "uk", "us", "ca", "de", "fr", "es", "jp", "kr", "cn",
  "br", "mx", "nl", "pl", "se", "ch", "eu", "asia", "moe", "anime", "zip", "mov", "cloud", "network",
];
const KNOWN_HOSTS_SQUASHED = [
  "discordgg", "discordcom", "discordappcom", "tme/", "telegramme", "telegramorg", "wame", "bitly", "tinyurl",
  "linktree", "linktr", "googl", "rebrandly", "cutt", "shorturl", "isgd", "tco/", "magnet", "ipfs",
];
const TLD_GROUP = LINK_TLDS.join("|");
const SCHEME = /\b(?:https?|ftp|magnet|ipfs|data|file|intent|market|tg|whatsapp|mailto|sms|tel)\s*:/i;
const WWW = /\bw\s*w\s*w\s*(?:\.|dot|\(dot\)|\[dot\])/i;
const IPV4 = /\b(?:\d{1,3}\s*[.,]\s*){3}\d{1,3}\b/;
const DOT_WORDS = /\s*(?:\(\s*dot\s*\)|\[\s*dot\s*\]|\{\s*dot\s*\}|\bdot\b|\bd0t\b|\bpunto\b|\bpoint\b)\s*/g;
const DOMAIN = new RegExp(`(?:^|[^a-z0-9])[a-z0-9][a-z0-9-]{0,62}\\s*\\.\\s*(?:${TLD_GROUP})(?![a-z0-9])`, "i");
const EMAIL = /[a-z0-9._%+-]+\s*(?:@|\(\s*at\s*\)|\[\s*at\s*\]|\s+at\s+)\s*[a-z0-9-]+\s*(?:\.|\bdot\b|\(\s*dot\s*\))\s*[a-z]{2,}/i;
const PHONE = /(?:\+\s*)?(?:\d[\s().\-‐–—]*){9,}/;
const HANDLE_ELSEWHERE = /(?:^|\s)(?:snap(?:chat)?|insta(?:gram)?|ig|tiktok|kik|telegram|whatsapp|discord|wechat|line\s*id|signal|skype)\s*[:@-]/i;

/** Returns why the text looks like it contains a link, or null. */
export function findLink(text: string): string | null {
  if (SCHEME.test(text)) return "link";
  if (WWW.test(text)) return "link";
  if (IPV4.test(text.normalize("NFKC"))) return "link";
  const folded = foldForMatch(text).replace(DOT_WORDS, ".");
  if (DOMAIN.test(folded)) return "link";
  const squashed = foldForMatch(text).replace(/[^a-z0-9/]/g, "");
  for (const host of KNOWN_HOSTS_SQUASHED) if (squashed.includes(host)) return "link";
  return null;
}

/** Returns why the text looks like it shares contact details, or null. */
export function findContactInfo(text: string): string | null {
  const folded = foldForMatch(text);
  if (EMAIL.test(folded)) return "contact";
  if (PHONE.test(text)) return "contact";
  if (HANDLE_ELSEWHERE.test(text.normalize("NFKC").toLowerCase()) || HANDLE_ELSEWHERE.test(folded)) return "contact";
  return null;
}

export interface FilterTerms {
  /** Never allowed in this area: the post is refused. */
  block: string[];
  /** Allowed but sent to moderators for review. */
  review: string[];
}

export type FilterVerdict = { result: "ok" } | { result: "block"; reason: string } | { result: "review"; reason: string };

function containsTerm(folded: string, squashed: string, term: string): boolean {
  const t = foldForMatch(term).trim();
  if (!t) return false;
  const escaped = t.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  if (new RegExp(`(?:^|[^a-z0-9])${escaped}(?:$|[^a-z0-9])`).test(folded)) return true;
  // Spaced-out spellings only for longer terms, to avoid matching inside ordinary words.
  const tSquashed = t.replace(/[^a-z0-9]/g, "");
  return tSquashed.length >= 5 && squashed.includes(tSquashed);
}

/**
 * Full server-side check for user text. Links and contact details are always refused.
 * Filter terms come from the owner's settings (kept out of the public repository).
 */
export function checkText(text: string, terms: FilterTerms): FilterVerdict {
  if (findLink(text)) return { result: "block", reason: "link" };
  if (findContactInfo(text)) return { result: "block", reason: "contact" };
  const folded = foldForMatch(text);
  const squashed = squash(text);
  for (const term of terms.block) if (containsTerm(folded, squashed, term)) return { result: "block", reason: "filtered" };
  for (const term of terms.review) if (containsTerm(folded, squashed, term)) return { result: "review", reason: "filtered" };
  return { result: "ok" };
}

// Hate-speech filter: racist and other identity-based slurs are censored on the server before a
// message becomes visible. Free, local and deterministic (no AI service, no external calls).
//
// How it works
//  - Text is folded the same way for every check: Unicode compatibility forms, accents removed,
//    invisible characters removed, look-alike letters (Cyrillic/Greek) and digit/symbol swaps
//    (1→i, 3→e, @→a, $→s …) folded, repeated letters capped at two.
//  - Candidates are whole words, words with symbols inside them removed ("n.a.m.e"), the parts of
//    a word split at symbols, and short pieces spaced out across words ("n a m e", "na me").
//  - Only whole candidates are compared, never substrings of ordinary words, so innocent words
//    that merely contain a slur's letters are not touched. A built-in allow-list covers known
//    innocent look-alikes; the owner can add more.
//  - The built-in list is stored only as one-way hashes, so the public repository and the app
//    contain no slurs. The owner's own terms live only in server settings.
//
// Tiers: "censor" (replaced with asterisks; the post goes up and moderators get a flag) and
// "review" (words that are often innocent: nothing is hidden, moderators get a flag).
// Usernames, room names and hashtags with a "censor" term are refused outright.
// Nothing here ever bans anyone: a person always decides enforcement.

import { DEFAULT_HATE_ALLOW, DEFAULT_HATE_HASHES } from "./hate-defaults.ts";

export type HateTier = "censor" | "review";

export interface HateTerm {
  term: string;
  tier: HateTier;
  /** ISO language code ("en", "es", …): for the owner's overview only; matching is the same. */
  lang: string;
}

export interface HateMatch {
  start: number;
  end: number;
  tier: HateTier;
  lang: string;
}

const ZERO_WIDTH = /[­͏؜ᅟᅠ឴឵᠎​-‏‪-‮⁠-⁤⁪-⁯ㅤ︀-️﻿ﾠ]/g;

const FOLD: Record<string, string> = {
  "0": "o", "1": "i", "3": "e", "4": "a", "5": "s", "6": "g", "7": "t", "8": "b", "9": "g",
  "@": "a", "$": "s", "!": "i", "|": "i", "€": "e", "£": "l", "¡": "i", "ß": "ss", "æ": "ae", "œ": "oe", "ø": "o", "đ": "d", "ł": "l",
  // Cyrillic
  "а": "a", "в": "b", "е": "e", "ё": "e", "к": "k", "м": "m", "н": "h", "о": "o", "р": "p", "с": "c",
  "т": "t", "у": "y", "х": "x", "і": "i", "ї": "i", "ј": "j", "ѕ": "s", "ԁ": "d", "ԛ": "q", "ԝ": "w", "ү": "y", "г": "r", "п": "n", "и": "u",
  // Greek
  "α": "a", "β": "b", "ε": "e", "η": "n", "ι": "i", "κ": "k", "ν": "v", "ο": "o", "ρ": "p", "τ": "t",
  "υ": "u", "χ": "x", "ω": "w", "γ": "y", "μ": "u",
};

/** Characters that count as letters for matching (real letters, digits, and folded symbols). */
function letterish(ch: string): boolean {
  return /[\p{L}\p{N}]/u.test(ch) || ch in FOLD;
}

/** Folded to a–z only (accents, invisible characters, look-alikes and digit/symbol swaps handled). */
function fold(input: string): string {
  const base = input.normalize("NFKD").replace(/[̀-ͯ]/g, "").replace(ZERO_WIDTH, "").toLowerCase();
  let out = "";
  for (const ch of base) out += FOLD[ch] ?? ch;
  return out.replace(/[^a-z]/g, "");
}

/** Canonical form of one candidate: folded, runs of the same letter capped at two. */
export function canonical(input: string): string {
  return fold(input).replace(/(.)\1{2,}/g, "$1$1");
}

/**
 * Forms to look up for one candidate: the canonical form, plus versions where stretched letters
 * ("aaaa") count as one letter. Leading and trailing punctuation is ignored ("word!!").
 */
function forms(raw: string): string[] {
  const out = new Set<string>();
  const trimmed = raw.replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, "");
  for (const source of trimmed && trimmed !== raw ? [raw, trimmed] : [raw]) {
    const f = fold(source);
    out.add(f.replace(/(.)\1{2,}/g, "$1$1"));
    const runs = [...f.matchAll(/(.)\1{2,}/g)].slice(0, 3);
    for (let mask = 1; mask < 1 << runs.length; mask++) {
      let i = 0;
      out.add(f.replace(/(.)\1{2,}/g, (_m, ch: string) => ((mask >> i++) & 1 ? ch : ch + ch)));
    }
  }
  return [...out];
}

/** 64-bit FNV-1a with a fixed prefix (not secret: only keeps plain words out of the repository). */
export function termHash(canonicalTerm: string): string {
  let h = 0xcbf29ce484222325n;
  const prime = 0x100000001b3n;
  for (const byte of new TextEncoder().encode(`mugiverse-hate-v1:${canonicalTerm}`)) {
    h ^= BigInt(byte);
    h = (h * prime) & 0xffffffffffffffffn;
  }
  return h.toString(16).padStart(16, "0");
}

// Common inflections removed before lookup (English and Spanish plurals and diminutives).
const SUFFIXES = ["", "s", "es", "z", "as", "os", "itas", "itos", "ita", "ito", "ish", "y", "ie", "ies"];

/** The word and its likely stems ("bunnies" → "bunny"), for phrase lookups. */
function stems(word: string): string[] {
  const out: string[] = [];
  for (const suffix of SUFFIXES) {
    if (suffix && (!word.endsWith(suffix) || word.length - suffix.length < 3)) continue;
    out.push(suffix ? word.slice(0, word.length - suffix.length) : word);
  }
  if (word.endsWith("ies") && word.length > 4) out.push(word.slice(0, -3) + "y");
  return out;
}

export class HateFilter {
  private readonly table = new Map<string, { tier: HateTier; lang: string }>();
  private readonly allow: Set<string>;
  readonly size: number;

  constructor(custom: HateTerm[] = [], allow: string[] = []) {
    for (const [hash, [tier, lang]] of Object.entries(DEFAULT_HATE_HASHES)) this.table.set(hash, { tier, lang });
    // The owner's terms win over the built-in tier for the same word.
    for (const t of custom) {
      const key = HateFilter.keyFor(t.term);
      if (!key) continue;
      // The owner's terms can add or tighten, never loosen a built-in "censor" term.
      if (this.table.get(key)?.tier === "censor" && DEFAULT_HATE_HASHES[key]) continue;
      this.table.set(key, { tier: t.tier, lang: t.lang });
    }
    // Allow-list entries can't switch off built-in protections (checked again when saved).
    const safeAllow = allow.filter((w) => !HateFilter.weakensBuiltIn(w));
    this.allow = new Set([...DEFAULT_HATE_ALLOW, ...safeAllow].map(canonical).filter(Boolean));
    this.size = this.table.size;
  }

  /** Lookup key for a term: single words by their canonical form, phrases as "p:" + words. */
  static keyFor(term: string): string | null {
    const words = term.trim().split(/\s+/).map(canonical).filter(Boolean);
    if (!words.length || words.join("").length < 2) return null;
    return termHash(words.length === 1 ? words[0] : `p:${words.join(" ")}`);
  }

  /**
   * True when a never-flag word would hide a built-in "censor" term (the word itself, or a
   * built-in slur inside it), unless it's one of the built-in innocent look-alikes.
   */
  static weakensBuiltIn(word: string): boolean {
    const c = canonical(word);
    if (!c || DEFAULT_HATE_ALLOW.map(canonical).includes(c)) return false;
    const builtIn = (h: string) => DEFAULT_HATE_HASHES[h]?.[0] === "censor";
    for (const form of forms(word)) {
      for (const suffix of SUFFIXES) {
        if (suffix && (!form.endsWith(suffix) || form.length - suffix.length < 3)) continue;
        if (builtIn(termHash(suffix ? form.slice(0, form.length - suffix.length) : form))) return true;
      }
    }
    for (let len = Math.min(c.length, 20); len >= 4; len--) {
      for (let i = 0; i + len <= c.length; i++) if (builtIn(termHash(c.slice(i, i + len)))) return true;
    }
    return false;
  }

  /** Phrase lookup over consecutive words (inflections tried on the last word). */
  private lookupPhrase(words: string[]): { tier: HateTier; lang: string } | null {
    const canon = words.map((w) => canonical(w.replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, "")));
    if (canon.some((w) => !w)) return null;
    for (const tail of stems(canon[canon.length - 1])) {
      const hit = this.table.get(termHash(`p:${[...canon.slice(0, -1), tail].join(" ")}`));
      if (hit) return hit;
    }
    return null;
  }

  /** Looks one canonical candidate up, trying common inflections; allow-listed words never match. */
  private lookup(c: string): { tier: HateTier; lang: string } | null {
    if (c.length < 2 || this.allow.has(c)) return null;
    for (const suffix of SUFFIXES) {
      if (suffix && (!c.endsWith(suffix) || c.length - suffix.length < 3)) continue;
      const stem = suffix ? c.slice(0, c.length - suffix.length) : c;
      if (this.allow.has(stem)) continue;
      const hit = this.table.get(termHash(stem));
      if (hit) return hit;
    }
    if (c.endsWith("ies") && c.length > 4) {
      const y = c.slice(0, -3) + "y";
      if (!this.allow.has(y)) return this.table.get(termHash(y)) ?? null;
    }
    return null;
  }

  private lookupForms(raw: string): { tier: HateTier; lang: string } | null {
    let review: { tier: HateTier; lang: string } | null = null;
    for (const form of forms(raw)) {
      const hit = this.lookup(form);
      if (hit?.tier === "censor") return hit;
      review ??= hit;
    }
    return review;
  }

  /** Finds slurs in free text. Spans index into `text` (cleaned text, as stored). */
  scan(text: string): HateMatch[] {
    const words: Array<{ start: number; end: number; raw: string }> = [];
    const re = /\S+/gu;
    for (let m = re.exec(text); m; m = re.exec(text)) words.push({ start: m.index, end: m.index + m[0].length, raw: m[0] });
    const matches: HateMatch[] = [];
    const covered = new Set<number>();
    const add = (start: number, end: number, hit: { tier: HateTier; lang: string }) => {
      matches.push({ start, end, tier: hit.tier, lang: hit.lang });
      for (let i = start; i < end; i++) covered.add(i);
    };

    // 1) Each word: whole (symbols inside removed) and its parts split at symbols.
    for (const w of words) {
      // An allow-listed word ("honky-tonk") is left alone entirely, parts included.
      if (forms(w.raw).some((f) => this.allow.has(f))) continue;
      const hit = this.lookupForms(w.raw);
      if (hit) {
        // Hide the word itself, not punctuation around it ("word," keeps its comma).
        const lead = w.raw.length - w.raw.replace(/^[^\p{L}\p{N}]+/u, "").length;
        const trail = w.raw.length - w.raw.replace(/[^\p{L}\p{N}]+$/u, "").length;
        const inner = lead + trail < w.raw.length;
        add(w.start + (inner ? lead : 0), w.end - (inner ? trail : 0), hit);
        continue;
      }
      let offset = 0;
      for (const part of w.raw.split(/(?=[^\p{L}\p{N}@$!|€£¡])|(?<=[^\p{L}\p{N}@$!|€£¡])/u)) {
        const start = w.start + offset;
        offset += part.length;
        if (![...part].some(letterish)) continue;
        const h = this.lookupForms(part);
        if (h) add(start, start + part.length, h);
      }
    }

    // 2) Multi-word phrases (2 to 4 words), each word folded the same way ("p0rch m0nkey").
    for (let i = 0; i < words.length; i++) {
      for (let n = 4; n >= 2; n--) {
        if (i + n > words.length) continue;
        const span = words.slice(i, i + n);
        if (covered.has(span[0].start) && covered.has(span[n - 1].start)) continue;
        const hit = this.lookupPhrase(span.map((x) => x.raw));
        if (hit) {
          const first = span[0].raw;
          const last = span[n - 1].raw;
          const lead = first.length - first.replace(/^[^\p{L}\p{N}]+/u, "").length;
          const trail = last.length - last.replace(/[^\p{L}\p{N}]+$/u, "").length;
          add(span[0].start + (lead < first.length ? lead : 0), span[n - 1].end - (trail < last.length ? trail : 0), hit);
          break;
        }
      }
    }

    // 3) Spaced-out spellings across words: "n a m e" or "na me". Only "censor" terms, and only
    //    when every piece is short, so two ordinary words don't combine into a false match.
    for (let i = 0; i < words.length; i++) {
      if (covered.has(words[i].start)) continue;
      let joined = "";
      for (let j = i; j < Math.min(words.length, i + 16); j++) {
        const piece = canonical(words[j].raw);
        if (!piece || piece.length > 4) break;
        joined += piece;
        if (j === i) continue;
        const allSingles = words.slice(i, j + 1).every((x) => canonical(x.raw).length === 1);
        if (!allSingles && (j - i > 3 || joined.length < 5)) continue;
        if (allSingles && joined.length < 3) continue;
        const hit = this.lookup(joined);
        if (hit && hit.tier === "censor") {
          add(words[i].start, words[j].end, hit);
          i = j;
          break;
        }
      }
    }
    return matches.sort((a, b) => a.start - b.start);
  }

  /** Replaces "censor" matches with asterisks (letters only; spaces kept). */
  censor(text: string): { text: string; censored: number; review: number; langs: string[] } {
    const matches = this.scan(text);
    const hidden = new Set<number>();
    const langs = new Set<string>();
    let censored = 0;
    let review = 0;
    for (const m of matches) {
      langs.add(m.lang);
      if (m.tier === "censor") {
        censored++;
        for (let i = m.start; i < m.end; i++) hidden.add(i);
      } else {
        review++;
      }
    }
    let out = "";
    let i = 0;
    for (const ch of text) {
      out += hidden.has(i) && !/\s/.test(ch) ? "*" : ch;
      i += ch.length;
    }
    return { text: out, censored, review, langs: [...langs] };
  }

  /**
   * Names (usernames, room names, hashtags): a "censor" term anywhere is refused, including
   * inside joined words ("coolNAMEguy", "name_lord"), except inside allow-listed words.
   */
  nameProblem(name: string): HateTier | null {
    const spaced = name.replace(/[_\-.]+/g, " ").replace(/([a-z])([A-Z])/g, "$1 $2");
    const found = this.scan(spaced);
    if (found.some((m) => m.tier === "censor")) return "censor";
    let key = canonical(name);
    for (const word of this.allow) if (word.length >= 4) key = key.split(word).join("#");
    for (let len = Math.min(key.length, 20); len >= 4; len--) {
      for (let i = 0; i + len <= key.length; i++) {
        const piece = key.slice(i, i + len);
        if (piece.includes("#")) continue;
        const hit = this.table.get(termHash(piece));
        if (hit?.tier === "censor") return "censor";
      }
    }
    return found.some((m) => m.tier === "review") ? "review" : null;
  }
}

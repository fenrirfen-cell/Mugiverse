// Recovery phrase: standard BIP-0039 encoding of 128 random bits (12 words with checksum).
// The server only ever stores a peppered SHA-256 of the entropy; the phrase is shown once.

import { BIP39_ENGLISH } from "./bip39-english.ts";
import { randomBytes, sha256, sha256Hex, toHex } from "./crypto.ts";

const WORD_INDEX: Map<string, number> = new Map(BIP39_ENGLISH.map((w, i) => [w, i]));

export async function entropyToPhrase(entropy: Uint8Array): Promise<string> {
  if (entropy.length !== 16) throw new Error("entropy must be 128 bits");
  const checksum = (await sha256(entropy))[0] >> 4; // 4 bits for 128-bit entropy
  let bits = "";
  for (const byte of entropy) bits += byte.toString(2).padStart(8, "0");
  bits += checksum.toString(2).padStart(4, "0");
  const words: string[] = [];
  for (let i = 0; i < 12; i++) words.push(BIP39_ENGLISH[parseInt(bits.slice(i * 11, i * 11 + 11), 2)]);
  return words.join(" ");
}

/** Returns the 16-byte entropy, or null when the phrase is not a valid 12-word BIP-0039 phrase. */
export async function phraseToEntropy(phrase: string): Promise<Uint8Array | null> {
  const words = phrase.normalize("NFKD").toLowerCase().trim().split(/\s+/);
  if (words.length !== 12) return null;
  let bits = "";
  for (const word of words) {
    const index = WORD_INDEX.get(word);
    if (index === undefined) return null;
    bits += index.toString(2).padStart(11, "0");
  }
  const entropy = new Uint8Array(16);
  for (let i = 0; i < 16; i++) entropy[i] = parseInt(bits.slice(i * 8, i * 8 + 8), 2);
  const checksum = parseInt(bits.slice(128), 2);
  if (((await sha256(entropy))[0] >> 4) !== checksum) return null;
  return entropy;
}

export async function newRecoveryPhrase(): Promise<{ phrase: string; entropy: Uint8Array }> {
  const entropy = randomBytes(16);
  return { phrase: await entropyToPhrase(entropy), entropy };
}

/** What the database keeps: SHA-256(pepper || entropy). Never the phrase or the entropy. */
export async function recoveryHash(entropy: Uint8Array, pepper: string): Promise<string> {
  return sha256Hex(`${pepper}:${toHex(entropy)}`);
}

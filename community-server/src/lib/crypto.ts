// Standard primitives only (WebCrypto, available in Cloudflare Workers and Node 22).
// Nothing here invents cryptography: ECDSA P-256 / SHA-256 verification and random tokens.

const encoder = new TextEncoder();

/** Bytes backed by a plain ArrayBuffer (what WebCrypto accepts). */
export type Bytes = Uint8Array<ArrayBuffer>;

export function utf8(text: string): Bytes {
  return new Uint8Array(encoder.encode(text));
}

export function b64urlEncode(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** Accepts standard or URL-safe base64, with or without padding. Throws on bad input. */
export function b64Decode(text: string): Bytes {
  const clean = text.trim().replace(/-/g, "+").replace(/_/g, "/");
  if (!/^[A-Za-z0-9+/]*={0,2}$/.test(clean)) throw new Error("bad base64");
  const padded = clean + "=".repeat((4 - (clean.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

export function randomBytes(length: number): Bytes {
  const out = new Uint8Array(length);
  crypto.getRandomValues(out);
  return out;
}

/** 256-bit random token, URL-safe. */
export function randomToken(bytes = 32): string {
  return b64urlEncode(randomBytes(bytes));
}

/** Short random id for rows (128 bits). */
export function randomId(): string {
  return b64urlEncode(randomBytes(16));
}

export async function sha256(data: Bytes | string): Promise<Bytes> {
  const bytes = typeof data === "string" ? utf8(data) : data;
  return new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
}

export async function sha256Hex(data: Bytes | string): Promise<string> {
  return toHex(await sha256(data));
}

export function toHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i++) out += bytes[i].toString(16).padStart(2, "0");
  return out;
}

/** Constant-time comparison for equal-length strings (hex digests). */
export function safeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/**
 * Android's SHA256withECDSA produces ASN.1 DER signatures; WebCrypto expects the raw
 * 64-byte r||s form (IEEE P1363). Converts DER to raw; returns raw input unchanged.
 */
export function ecdsaDerToRaw(signature: Bytes, size = 32): Bytes {
  if (signature.length === size * 2) return signature;
  let i = 0;
  if (signature[i++] !== 0x30) throw new Error("bad signature");
  let seqLen = signature[i++];
  if (seqLen & 0x80) {
    const n = seqLen & 0x7f;
    seqLen = 0;
    for (let k = 0; k < n; k++) seqLen = (seqLen << 8) | signature[i++];
  }
  const readInt = (): Bytes => {
    if (signature[i++] !== 0x02) throw new Error("bad signature");
    const len = signature[i++];
    let value = signature.slice(i, i + len);
    i += len;
    while (value.length > size && value[0] === 0) value = value.slice(1);
    if (value.length > size) throw new Error("bad signature");
    const out = new Uint8Array(size);
    out.set(value, size - value.length);
    return out;
  };
  const r = readInt();
  const s = readInt();
  const raw = new Uint8Array(size * 2);
  raw.set(r, 0);
  raw.set(s, size);
  return raw;
}

/** Imports an X.509 SubjectPublicKeyInfo (what Android's PublicKey.getEncoded() returns) for P-256. */
export async function importDeviceKey(spkiB64: string): Promise<CryptoKey> {
  const spki = b64Decode(spkiB64);
  if (spki.length < 80 || spki.length > 120) throw new Error("bad key");
  return crypto.subtle.importKey("spki", spki, { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
}

/** Verifies an ECDSA P-256 / SHA-256 signature (DER or raw) over a UTF-8 message. */
export async function verifyDeviceSignature(spkiB64: string, message: string, signatureB64: string): Promise<boolean> {
  try {
    const key = await importDeviceKey(spkiB64);
    const raw = ecdsaDerToRaw(b64Decode(signatureB64));
    return await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, raw, utf8(message));
  } catch {
    return false;
  }
}

/** The exact text a device signs. Purpose-bound so a login signature can't be replayed elsewhere. */
export function challengeMessage(purpose: string, nonce: string): string {
  return `mugiverse-community:v1:${purpose}:${nonce}`;
}

/** HMAC-SHA-256 (hex) with a server secret key. */
export async function hmacHex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", utf8(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return toHex(new Uint8Array(await crypto.subtle.sign("HMAC", key, utf8(message))));
}

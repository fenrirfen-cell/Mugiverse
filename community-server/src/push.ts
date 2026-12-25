// Notifications for phones whose app is closed. Web Push on WebCrypto only: RFC 8291 (each message is encrypted for one
// phone, so Google only passes on something it can't read) and RFC 8292 (the server signs who is sending).
import { type Bytes, b64Decode, b64urlEncode, randomBytes, utf8 } from "./lib/crypto.ts";

export interface PushTarget {
  endpoint: string;
  p256dh: string;
  auth: string;
}
export interface PushJob extends PushTarget {
  /** Small JSON; see Directory.push. */
  payload: string;
  /** How long Google keeps it for a phone that's off, in seconds. */
  ttl: number;
  /** Nothing to show: no need to wake a sleeping phone. */
  quiet?: boolean;
}
export interface PushKeys {
  publicKey: string;
  privateJwk: JsonWebKey;
}

const EC = { name: "ECDH", namedCurve: "P-256" };
const SIGN = { name: "ECDSA", namedCurve: "P-256" };
const MAX_PAYLOAD = 3_000;

/** Google's delivery service only: an address from a phone must never make this server call anything else. */
export function validTarget(input: Record<string, unknown>): PushTarget | null {
  const { endpoint, p256dh, auth } = input;
  if (typeof endpoint !== "string" || !/^https:\/\/fcm\.googleapis\.com\/(fcm\/send|wp)\/[A-Za-z0-9_:.%-]{20,1000}$/.test(endpoint)) return null;
  if (typeof p256dh !== "string" || !/^B[A-Za-z0-9_-]{86}$/.test(p256dh) || typeof auth !== "string" || !/^[A-Za-z0-9_-]{22}$/.test(auth)) return null;
  return { endpoint, p256dh, auth };
}

function join(...parts: Uint8Array[]): Bytes {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0)) as Bytes;
  let at = 0;
  for (const p of parts) {
    out.set(p, at);
    at += p.length;
  }
  return out;
}

async function hkdf(salt: Bytes, ikm: Bytes, info: Bytes, length: number): Promise<Bytes> {
  const key = await crypto.subtle.importKey("raw", ikm, "HKDF", false, ["deriveBits"]);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt, info }, key, length * 8)) as Bytes;
}

export async function newPushKeys(): Promise<PushKeys> {
  const pair = (await crypto.subtle.generateKey(SIGN, true, ["sign", "verify"])) as CryptoKeyPair;
  const raw = (await crypto.subtle.exportKey("raw", pair.publicKey)) as ArrayBuffer;
  return { publicKey: b64urlEncode(new Uint8Array(raw)), privateJwk: (await crypto.subtle.exportKey("jwk", pair.privateKey)) as JsonWebKey };
}

/** One message, readable only by the phone that owns the keys. */
export async function encryptFor(target: PushTarget, text: string): Promise<Bytes> {
  const theirs = b64Decode(target.p256dh);
  const mine = (await crypto.subtle.generateKey(EC, true, ["deriveBits"])) as CryptoKeyPair;
  const myPublic = new Uint8Array((await crypto.subtle.exportKey("raw", mine.publicKey)) as ArrayBuffer);
  const peer = await crypto.subtle.importKey("raw", theirs, EC, false, []);
  const shared = new Uint8Array(await crypto.subtle.deriveBits({ name: "ECDH", public: peer } as unknown as Parameters<typeof crypto.subtle.deriveBits>[0], mine.privateKey, 256)) as Bytes;
  const ikm = await hkdf(b64Decode(target.auth), shared, join(utf8("WebPush: info\0"), theirs, myPublic), 32);
  const salt = randomBytes(16);
  const key = await crypto.subtle.importKey("raw", await hkdf(salt, ikm, utf8("Content-Encoding: aes128gcm\0"), 16), "AES-GCM", false, ["encrypt"]);
  const iv = await hkdf(salt, ikm, utf8("Content-Encoding: nonce\0"), 12);
  const body = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, join(utf8(text), new Uint8Array([2]))));
  return join(salt, new Uint8Array([0, 0, 16, 0, 65]), myPublic, body);
}

/** Proof of who is sending, valid for 12 hours. */
export async function signature(keys: PushKeys, origin: string, contact: string, now: number): Promise<string> {
  const part = (v: unknown) => b64urlEncode(utf8(JSON.stringify(v)));
  const text = `${part({ typ: "JWT", alg: "ES256" })}.${part({ aud: origin, exp: Math.floor(now / 1000) + 43_200, sub: contact })}`;
  const key = await crypto.subtle.importKey("jwk", keys.privateJwk, SIGN, false, ["sign"]);
  const signed = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, utf8(text));
  return `vapid t=${text}.${b64urlEncode(new Uint8Array(signed))}, k=${keys.publicKey}`;
}

/** Sends every job; returns the addresses that no longer exist (the app was removed), so they can be forgotten. */
export async function sendAll(jobs: PushJob[], keys: PushKeys, contact: string, now: number, call: typeof fetch = fetch): Promise<string[]> {
  if (!jobs.length) return [];
  const gone: string[] = [];
  const authorization = await signature(keys, "https://fcm.googleapis.com", contact, now);
  await Promise.all(jobs.map(async (job) => {
    if (job.payload.length > MAX_PAYLOAD) return;
    const send = async () => call(job.endpoint, {
      method: "POST", redirect: "manual", body: await encryptFor(job, job.payload),
      headers: { authorization, "content-encoding": "aes128gcm", "content-type": "application/octet-stream", ttl: String(job.ttl), urgency: job.quiet ? "normal" : "high" },
    });
    try {
      let answer = await send();
      if (answer.status >= 500) answer = await send(); // a hiccup at Google: once more, then the phone's own check finds it
      if (answer.status === 404 || answer.status === 410) gone.push(job.endpoint);
      await answer.body?.cancel();
    } catch {
      // no connection to Google: the phone's own check still finds it
    }
  }));
  return gone;
}

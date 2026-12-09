// Passkeys (WebAuthn Level 2) for the owner and moderators, verified on the server.
//
// Scope, on purpose small and dependency-free:
//  - ES256 (ECDSA P-256 / SHA-256) only: what Android passkeys and most security keys use.
//  - Attestation "none": we don't need to know the authenticator's make or model (privacy), and
//    the attestation statement is ignored.
//  - User verification is required (screen lock, PIN or biometrics on the person's own device).
//    The server never sees biometrics; it only checks the device's signature over a one-time
//    challenge, the origin and the relying-party id.

import { b64Decode, b64urlEncode, type Bytes, ecdsaDerToRaw, sha256, safeEqual, utf8 } from "./crypto.ts";

export class WebAuthnError extends Error {}

// ---------------------------------------------------------------- minimal CBOR (RFC 8949) decoder

type Cbor = number | bigint | string | boolean | null | undefined | Bytes | Cbor[] | Map<Cbor, Cbor>;

export function cborDecode(data: Uint8Array, offset = 0): { value: Cbor; next: number } {
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  let pos = offset;
  const need = (n: number) => {
    if (pos + n > data.length) throw new WebAuthnError("cbor: truncated");
  };
  const readArg = (info: number): number => {
    if (info < 24) return info;
    if (info === 24) { need(1); return data[pos++]; }
    if (info === 25) { need(2); const v = view.getUint16(pos); pos += 2; return v; }
    if (info === 26) { need(4); const v = view.getUint32(pos); pos += 4; return v; }
    if (info === 27) {
      need(8);
      const v = view.getBigUint64(pos);
      pos += 8;
      if (v > BigInt(Number.MAX_SAFE_INTEGER)) throw new WebAuthnError("cbor: integer too large");
      return Number(v);
    }
    throw new WebAuthnError("cbor: indefinite lengths not supported");
  };
  const item = (depth: number): Cbor => {
    if (depth > 16) throw new WebAuthnError("cbor: too deep");
    need(1);
    const first = data[pos++];
    const major = first >> 5;
    const info = first & 31;
    switch (major) {
      case 0: return readArg(info);
      case 1: return -1 - readArg(info);
      case 2: { const n = readArg(info); need(n); const out = new Uint8Array(n); out.set(data.subarray(pos, pos + n)); pos += n; return out as Bytes; }
      case 3: { const n = readArg(info); need(n); const s = new TextDecoder("utf-8", { fatal: true }).decode(data.subarray(pos, pos + n)); pos += n; return s; }
      case 4: { const n = readArg(info); if (n > 1000) throw new WebAuthnError("cbor: too long"); const a: Cbor[] = []; for (let i = 0; i < n; i++) a.push(item(depth + 1)); return a; }
      case 5: { const n = readArg(info); if (n > 1000) throw new WebAuthnError("cbor: too long"); const m = new Map<Cbor, Cbor>(); for (let i = 0; i < n; i++) { const k = item(depth + 1); m.set(k, item(depth + 1)); } return m; }
      case 7:
        if (info === 20) return false;
        if (info === 21) return true;
        if (info === 22) return null;
        if (info === 23) return undefined;
        throw new WebAuthnError("cbor: unsupported simple value");
      default:
        throw new WebAuthnError("cbor: unsupported type");
    }
  };
  const value = item(0);
  return { value, next: pos };
}

// ---------------------------------------------------------------- authenticator data

const FLAG_UP = 0x01;
const FLAG_UV = 0x04;
const FLAG_BE = 0x08;
const FLAG_BS = 0x10;
const FLAG_AT = 0x40;

export interface AuthData {
  rpIdHash: Bytes;
  flags: number;
  signCount: number;
  credentialId?: Bytes;
  publicKeyRaw?: Bytes;
}

function parseAuthData(data: Bytes): AuthData {
  if (data.length < 37) throw new WebAuthnError("authenticator data too short");
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const rpIdHash = data.slice(0, 32) as Bytes;
  const flags = data[32];
  const signCount = view.getUint32(33);
  if (!(flags & FLAG_AT)) return { rpIdHash, flags, signCount };
  if (data.length < 55) throw new WebAuthnError("credential data too short");
  const idLength = view.getUint16(53);
  if (idLength < 16 || idLength > 1023 || 55 + idLength > data.length) throw new WebAuthnError("bad credential id");
  const credentialId = data.slice(55, 55 + idLength) as Bytes;
  const { value } = cborDecode(data, 55 + idLength);
  if (!(value instanceof Map)) throw new WebAuthnError("bad public key");
  // COSE_Key: kty 2 (EC2), alg -7 (ES256), crv 1 (P-256), x, y.
  if (value.get(1) !== 2 || value.get(3) !== -7 || value.get(-1) !== 1) throw new WebAuthnError("only ES256 passkeys are supported");
  const x = value.get(-2);
  const y = value.get(-3);
  if (!(x instanceof Uint8Array) || !(y instanceof Uint8Array) || x.length !== 32 || y.length !== 32) throw new WebAuthnError("bad public key");
  const raw = new Uint8Array(65);
  raw[0] = 4;
  raw.set(x, 1);
  raw.set(y, 33);
  return { rpIdHash, flags, signCount, credentialId, publicKeyRaw: raw as Bytes };
}

// ---------------------------------------------------------------- client data

function checkClientData(clientDataJSON: Bytes, type: string, challenge: string, origins: string[]): void {
  let parsed: Record<string, unknown>;
  try {
    parsed = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(clientDataJSON)) as Record<string, unknown>;
  } catch {
    throw new WebAuthnError("bad client data");
  }
  if (parsed.type !== type) throw new WebAuthnError("wrong ceremony");
  if (typeof parsed.challenge !== "string" || !safeEqual(parsed.challenge, challenge)) throw new WebAuthnError("wrong challenge");
  if (typeof parsed.origin !== "string" || !origins.includes(parsed.origin)) throw new WebAuthnError("wrong origin");
  if (parsed.crossOrigin === true) throw new WebAuthnError("cross-origin not allowed");
}

async function checkRp(auth: AuthData, rpId: string): Promise<void> {
  if (!safeEqual(b64urlEncode(auth.rpIdHash), b64urlEncode(await sha256(utf8(rpId))))) throw new WebAuthnError("wrong relying party");
  if (!(auth.flags & FLAG_UP)) throw new WebAuthnError("user not present");
  if (!(auth.flags & FLAG_UV)) throw new WebAuthnError("user not verified");
}

function field(obj: unknown, ...path: string[]): string {
  let cur: unknown = obj;
  for (const p of path) cur = cur && typeof cur === "object" ? (cur as Record<string, unknown>)[p] : undefined;
  if (typeof cur !== "string" || !cur || cur.length > 8192) throw new WebAuthnError(`missing ${path.join(".")}`);
  return cur;
}

export interface WebAuthnSettings {
  rpId: string;
  origins: string[];
}

export interface NewPasskey {
  id: string;
  publicKey: string;
  signCount: number;
  backupEligible: boolean;
}

/**
 * Verifies a registration response (the JSON a browser or Android Credential Manager returns
 * for navigator.credentials.create / CreatePublicKeyCredentialRequest).
 */
export async function verifyRegistration(response: unknown, challenge: string, settings: WebAuthnSettings): Promise<NewPasskey> {
  const id = field(response, "id");
  const clientDataJSON = b64Decode(field(response, "response", "clientDataJSON"));
  const attestationObject = b64Decode(field(response, "response", "attestationObject"));
  checkClientData(clientDataJSON, "webauthn.create", challenge, settings.origins);
  const { value } = cborDecode(attestationObject);
  if (!(value instanceof Map)) throw new WebAuthnError("bad attestation");
  const authDataBytes = value.get("authData");
  if (!(authDataBytes instanceof Uint8Array)) throw new WebAuthnError("bad attestation");
  const auth = parseAuthData(authDataBytes as Bytes);
  await checkRp(auth, settings.rpId);
  if (!auth.credentialId || !auth.publicKeyRaw) throw new WebAuthnError("no credential");
  if (b64urlEncode(auth.credentialId) !== id.replace(/=+$/, "")) throw new WebAuthnError("credential id mismatch");
  // Make sure the key is usable before storing it.
  await crypto.subtle.importKey("raw", auth.publicKeyRaw, { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  return { id: b64urlEncode(auth.credentialId), publicKey: b64urlEncode(auth.publicKeyRaw), signCount: auth.signCount, backupEligible: !!(auth.flags & FLAG_BE) };
}

/** Verifies an assertion response. Returns the new signature counter. */
export async function verifyAssertion(
  response: unknown,
  challenge: string,
  settings: WebAuthnSettings,
  stored: { publicKey: string; signCount: number },
): Promise<{ signCount: number; backedUp: boolean }> {
  const clientDataJSON = b64Decode(field(response, "response", "clientDataJSON"));
  const authData = b64Decode(field(response, "response", "authenticatorData"));
  const signature = b64Decode(field(response, "response", "signature"));
  checkClientData(clientDataJSON, "webauthn.get", challenge, settings.origins);
  const auth = parseAuthData(authData);
  await checkRp(auth, settings.rpId);
  const key = await crypto.subtle.importKey("raw", b64Decode(stored.publicKey), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  const signed = new Uint8Array(authData.length + 32);
  signed.set(authData, 0);
  signed.set(await sha256(clientDataJSON), authData.length);
  let raw: Bytes;
  try {
    raw = ecdsaDerToRaw(signature);
  } catch {
    throw new WebAuthnError("bad signature");
  }
  if (!(await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, raw, signed))) throw new WebAuthnError("bad signature");
  // Counters: many passkeys always report 0. If either side is non-zero it must increase (clone detection).
  if ((auth.signCount !== 0 || stored.signCount !== 0) && auth.signCount <= stored.signCount) throw new WebAuthnError("counter went backwards");
  return { signCount: auth.signCount, backedUp: !!(auth.flags & FLAG_BS) };
}

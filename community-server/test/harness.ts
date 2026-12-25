// Local test harness: the real API handler over in-process Directory/Room objects backed by
// node:sqlite, a controllable clock and fictional users with real ECDSA P-256 device keys.

import { DatabaseSync } from "node:sqlite";
import { type Backend, handleApi } from "../src/api.ts";
import { MemoryCheckpointStore } from "../src/audit.ts";
import { Directory } from "../src/directory.ts";
import { PartyHub, PartyRoom, type PartySocket, type SocketStore } from "../src/party.ts";
import type { Presence } from "../src/party-session.ts";
import { ApiError, type Clock, type CommunityConfig, DEFAULT_CONFIG, type Sql } from "../src/lib/core.ts";
import { b64urlEncode, challengeMessage, sha256, sha256Hex, utf8 } from "../src/lib/crypto.ts";
import { Room } from "../src/room.ts";
import type { PushJob } from "../src/push.ts";
import { ShareHub, type ShareSocket } from "../src/share.ts";
import { BUSY_METHODS, BusyHub } from "../src/busy.ts";

export function memorySql(): Sql {
  const db = new DatabaseSync(":memory:");
  return {
    exec: (query: string, ...params: unknown[]) => db.prepare(query).all(...(params as never[])) as never,
  };
}

export class TestClock implements Clock {
  t = Date.UTC(2026, 11, 9, 12, 0, 0);
  now(): number {
    return this.t;
  }
  advance(ms: number): void {
    this.t += ms;
  }
}

/** Round-trips every value through JSON, like the Durable Object boundary does. */
function wire<T>(value: T): T {
  return value === undefined ? value : JSON.parse(JSON.stringify(value));
}

export interface World {
  clock: TestClock;
  directory: Directory;
  rooms: Map<string, Room>;
  /** Watch Party hubs with fake sockets (see FakeSocket). */
  parties: Map<string, { hub: PartyHub; sockets: FakeSocket[] }>;
  call(method: string, path: string, body?: unknown, token?: string | null, ip?: string): Promise<{ status: number; data: any }>;
  /** Screen sharing per chat, with fake sockets. */
  shares: Map<string, { hub: ShareHub; sockets: ShareSocket[] }>;
  turnstileOk: boolean;
  closedLive: string[];
  inbox: string[];
  /** Notifications that would go out to phones. */
  pushed: PushJob[];
}

export const OWNER_CODE = "claim-code-for-tests-only";
export const TEST_AUDIT_KEY = "test-audit-key-test-audit-key-test-audit-key";

export const RP_ID = "community.test";
export const ORIGIN = "https://community.test";
// The older public-Community tests keep exercising the (switched-off) public code; private tests
// use makeWorld({ privateOnly: true }), which is the production default.
export const TEST_CONFIG: CommunityConfig = { ...DEFAULT_CONFIG, privateOnly: false, webauthn: { rpId: RP_ID, origins: [ORIGIN, "android:apk-key-hash:dGVzdA"] } };
export const PRIVATE_CONFIG: CommunityConfig = { ...TEST_CONFIG, privateOnly: true };

export async function makeWorld(options: { inviteOnly?: boolean; privateOnly?: boolean } = {}): Promise<World> {
  const config = options.privateOnly ? PRIVATE_CONFIG : TEST_CONFIG;
  const clock = new TestClock();
  const checkpoints = new MemoryCheckpointStore();
  const inbox: string[] = [];
  const pushed: PushJob[] = [];
  const waiting: Promise<unknown>[] = [];
  const directory = new Directory(memorySql(), clock, {
    recoveryPepper: "test-pepper",
    auditKeys: { keys: { k1: TEST_AUDIT_KEY }, currentId: "k1" },
    ownerClaimHash: await sha256Hex(OWNER_CODE),
  }, checkpoints, config, { inboxChanged: (ids) => inbox.push(...ids), databaseSize: () => 4096, push: (jobs) => pushed.push(...jobs) });
  // Most tests don't need invites; invite tests turn invite-only back on.
  if (!options.inviteOnly) directory.sql.exec(`insert or replace into settings(key, value) values ('invite_only', '0')`);
  const rooms = new Map<string, Room>();
  const parties = new Map<string, { hub: PartyHub; sockets: FakeSocket[] }>();
  const partyFor = (id: string) => {
    let p = parties.get(id);
    if (!p) {
      const sockets: FakeSocket[] = [];
      const room = new PartyRoom(memorySql(), clock);
      rooms.set(id, room);
      const store: SocketStore = { all: () => sockets.filter((x) => x.open), forMember: (pid) => sockets.filter((x) => x.open && x.publicId === pid) };
      p = { hub: new PartyHub(room, clock, store, DEFAULT_CONFIG.party), sockets };
      parties.set(id, p);
    }
    return p;
  };
  const roomFor = (id: string): any => {
    if (id.startsWith("party:")) return partyFor(id).hub.room;
    let r = rooms.get(id);
    if (!r) {
      r = new Room(memorySql(), clock);
      rooms.set(id, r);
    }
    return r;
  };
  const busy = new Map<string, BusyHub>();
  const shares = new Map<string, { hub: ShareHub; sockets: ShareSocket[] }>();
  const shareFor = (id: string) => {
    let s = shares.get(id);
    if (!s) {
      const sockets: ShareSocket[] = [];
      s = { hub: new ShareHub(roomFor(id).sql, clock, () => sockets), sockets };
      shares.set(id, s);
    }
    return s;
  };
  const world: World = {
    shares,
    clock,
    directory,
    rooms,
    parties,
    turnstileOk: true,
    closedLive: [],
    inbox,
    pushed,
    async call(method, path, body, token, ip) {
      const headers: Record<string, string> = { "content-type": "application/json" };
      if (token) headers.authorization = `Bearer ${token}`;
      if (ip) headers["cf-connecting-ip"] = ip;
      const response = await handleApi(
        new Request(`https://community.test${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) }),
        backend,
      );
      const text = await response.text();
      await Promise.all(waiting.splice(0));
      return { status: response.status, data: text ? JSON.parse(text) : null };
    },
  };
  const backend: Backend = {
    config,
    later: (work) => waiting.push(work),
    dir: (async (method: string, ...args: unknown[]) => {
      try {
        return wire(await (directory as any)[method](...wire(args)));
      } catch (e) {
        if (e instanceof ApiError) throw e;
        throw e;
      }
    }) as Backend["dir"],
    room: (async (roomId: string, method: string, ...args: unknown[]) => {
      if (BUSY_METHODS.includes(method)) {
        if (!busy.has(roomId)) busy.set(roomId, new BusyHub(memorySql(), clock));
        return wire((busy.get(roomId) as any)[method](...wire(args)));
      }
      if (["shareNow", "shareStart", "sharePosted", "shareStop"].includes(method)) return wire(await (shareFor(roomId).hub as any)[method](...wire(args)));
      const target = roomId.startsWith("party:") && method.startsWith("party") ? partyFor(roomId).hub : roomFor(roomId);
      const result = wire(await (target as any)[method](...wire(args)));
      if (roomId.startsWith("party:") && ["create", "react", "deleteOwn", "remove", "approve", "holdForReview", "purgeAuthor"].includes(method)) partyFor(roomId).hub.chatChanged();
      return result;
    }) as Backend["room"],
    closeLive: async () => {},
    closeLiveFor: async (roomId, publicId) => {
      world.closedLive.push(`${roomId}:${publicId}`);
    },
    verifyTurnstile: async () => world.turnstileOk,
  };
  return world;
}

export interface Device {
  spki: string;
  sign(message: string): Promise<string>;
}

export async function newDevice(): Promise<Device> {
  const pair = (await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"])) as CryptoKeyPair;
  const spki = b64urlEncode(new Uint8Array((await crypto.subtle.exportKey("spki", pair.publicKey)) as ArrayBuffer));
  return {
    spki,
    async sign(message: string) {
      const sig = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, utf8(message)));
      return b64urlEncode(sig);
    },
  };
}

export async function signed(world: World, device: Device, purpose: string): Promise<{ challengeId: string; signature: string }> {
  const ch = await world.call("POST", "/v1/auth/challenge", { purpose });
  if (ch.status !== 200) throw new Error(`challenge ${ch.status}`);
  return { challengeId: ch.data.id, signature: await device.sign(challengeMessage(purpose, ch.data.nonce)) };
}

export const ACCEPTED = { ...DEFAULT_CONFIG.versions };

export interface Member {
  device: Device;
  token: string;
  publicId: string;
  handle: string;
  recoveryPhrase: string;
}

export async function register(world: World, handle: string, extra: Record<string, unknown> = {}): Promise<Member> {
  const device = await newDevice();
  const proof = await signed(world, device, "register");
  const res = await world.call("POST", "/v1/auth/register", {
    ...proof, deviceKey: device.spki, handle, avatar: "avatar_03", birthYear: 1995, birthMonth: 4, accepted: ACCEPTED, turnstile: "ok", ...extra,
  });
  if (res.status !== 201) throw new Error(`register ${handle}: ${res.status} ${JSON.stringify(res.data)}`);
  return { device, token: res.data.token, publicId: res.data.me.id, handle, recoveryPhrase: res.data.recoveryPhrase };
}

// ---------------------------------------------------------------- simulated passkey authenticator

function cborHead(major: number, n: number): number[] {
  if (n < 24) return [(major << 5) | n];
  if (n < 256) return [(major << 5) | 24, n];
  return [(major << 5) | 25, n >> 8, n & 255];
}

/** Tiny CBOR encoder for tests (ints, text, bytes, maps). */
export function cbor(value: unknown): Uint8Array {
  const out: number[] = [];
  const put = (v: unknown): void => {
    if (typeof v === "number") out.push(...(v >= 0 ? cborHead(0, v) : cborHead(1, -1 - v)));
    else if (typeof v === "string") { const b = utf8(v); out.push(...cborHead(3, b.length), ...b); }
    else if (v instanceof Uint8Array) out.push(...cborHead(2, v.length), ...v);
    else if (v instanceof Map) { out.push(...cborHead(5, v.size)); for (const [k, x] of v) { put(k); put(x); } }
    else throw new Error("cbor: unsupported");
  };
  put(value);
  return new Uint8Array(out);
}

function toDer(raw: Uint8Array): Uint8Array {
  const int = (b: Uint8Array) => {
    let i = 0;
    while (i < b.length - 1 && b[i] === 0) i++;
    let v = b.slice(i);
    if (v[0] & 0x80) v = new Uint8Array([0, ...v]);
    return [0x02, v.length, ...v];
  };
  const body = [...int(raw.slice(0, 32)), ...int(raw.slice(32))];
  return new Uint8Array([0x30, body.length, ...body]);
}

export class Authenticator {
  credId = crypto.getRandomValues(new Uint8Array(32));
  counter = 0;
  rpId = RP_ID;
  origin = ORIGIN;
  userVerified = true;
  private pair!: CryptoKeyPair;

  static async create(): Promise<Authenticator> {
    const a = new Authenticator();
    a.pair = (await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"])) as CryptoKeyPair;
    return a;
  }

  private async authData(withCredential: boolean): Promise<Uint8Array> {
    const rpHash = await sha256(this.rpId);
    const flags = 0x01 | (this.userVerified ? 0x04 : 0) | (withCredential ? 0x40 : 0);
    const count = [this.counter >>> 24, (this.counter >>> 16) & 255, (this.counter >>> 8) & 255, this.counter & 255];
    const parts: number[] = [...rpHash, flags, ...count];
    if (withCredential) {
      const raw = new Uint8Array((await crypto.subtle.exportKey("raw", this.pair.publicKey)) as ArrayBuffer);
      const cose = cbor(new Map<unknown, unknown>([[1, 2], [3, -7], [-1, 1], [-2, raw.slice(1, 33)], [-3, raw.slice(33)]]));
      parts.push(...new Uint8Array(16), this.credId.length >> 8, this.credId.length & 255, ...this.credId, ...cose);
    }
    return new Uint8Array(parts);
  }

  private clientData(type: string, challenge: string): Uint8Array {
    return utf8(JSON.stringify({ type, challenge, origin: this.origin, crossOrigin: false }));
  }

  async register(options: any): Promise<Record<string, unknown>> {
    const clientData = this.clientData("webauthn.create", options.publicKey.challenge);
    const attestation = cbor(new Map<unknown, unknown>([["fmt", "none"], ["attStmt", new Map()], ["authData", await this.authData(true)]]));
    return { id: b64urlEncode(this.credId), rawId: b64urlEncode(this.credId), type: "public-key", response: { clientDataJSON: b64urlEncode(clientData), attestationObject: b64urlEncode(attestation) } };
  }

  async assert(options: any): Promise<Record<string, unknown>> {
    const clientData = this.clientData("webauthn.get", options.publicKey.challenge);
    const authData = await this.authData(false);
    const signed = new Uint8Array([...authData, ...(await sha256(new Uint8Array(clientData)))]);
    const sig = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, this.pair.privateKey, signed));
    return {
      id: b64urlEncode(this.credId), rawId: b64urlEncode(this.credId), type: "public-key",
      response: { clientDataJSON: b64urlEncode(clientData), authenticatorData: b64urlEncode(authData), signature: b64urlEncode(toDer(sig)) },
    };
  }
}

export async function passkeyOptions(world: World, member: Member, body: Record<string, unknown>): Promise<any> {
  const res = await world.call("POST", "/v1/staff/passkey/options", body, member.token);
  if (res.status !== 200) throw new Error(`options ${JSON.stringify(body)}: ${res.status} ${JSON.stringify(res.data)}`);
  return res.data;
}

/** Makes `member` the owner (claim code + passkey) and confirms with the passkey. */
export async function makeOwner(world: World, member: Member): Promise<Authenticator> {
  const auth = await Authenticator.create();
  const options = await passkeyOptions(world, member, { purpose: "owner_claim", code: OWNER_CODE });
  const res = await world.call("POST", "/v1/owner/claim", { code: OWNER_CODE, challengeId: options.challengeId, credential: await auth.register(options) }, member.token);
  if (res.status !== 200) throw new Error(`claim: ${res.status} ${JSON.stringify(res.data)}`);
  (member as Member & { ownerRecoveryCode?: string }).ownerRecoveryCode = res.data.ownerRecoveryCode;
  await stepUp(world, member, auth);
  return auth;
}

export async function stepUpResult(world: World, member: Member, auth: Authenticator): Promise<{ status: number; data: any }> {
  const options = await passkeyOptions(world, member, { purpose: "assert" });
  return world.call("POST", "/v1/mod/step-up", { challengeId: options.challengeId, credential: await auth.assert(options) }, member.token);
}

export async function stepUp(world: World, member: Member, auth: Authenticator): Promise<void> {
  const res = await stepUpResult(world, member, auth);
  if (res.status !== 200) throw new Error(`step-up: ${res.status} ${JSON.stringify(res.data)}`);
}

/** Owner appoints a moderator, who enrolls a passkey with the enrollment code and confirms. */
export async function makeModerator(world: World, owner: Member, ownerAuth: Authenticator, member: Member): Promise<Authenticator> {
  await stepUp(world, owner, ownerAuth);
  const res = await world.call("PUT", `/v1/mod/members/${member.publicId}/role`, { role: "moderator" }, owner.token);
  if (res.status !== 200) throw new Error(`role: ${res.status} ${JSON.stringify(res.data)}`);
  const auth = await Authenticator.create();
  const options = await passkeyOptions(world, member, { purpose: "moderator_enroll", code: res.data.enrollmentCode });
  const enrolled = await world.call("POST", "/v1/staff/enroll", { code: res.data.enrollmentCode, challengeId: options.challengeId, credential: await auth.register(options) }, member.token);
  if (enrolled.status !== 200) throw new Error(`enroll: ${enrolled.status} ${JSON.stringify(enrolled.data)}`);
  await stepUp(world, member, auth);
  return auth;
}

export const DAY = 24 * 3_600_000;

/** Signs the member in again with their device (sessions last 12 hours). */
export async function relogin(world: World, ...members: Member[]): Promise<void> {
  for (const member of members) {
    const proof = await signed(world, member.device, "login");
    const res = await world.call("POST", "/v1/auth/login", { ...proof, deviceKey: member.device.spki });
    if (res.status !== 200) throw new Error(`login ${member.handle}: ${res.status}`);
    member.token = res.data.token;
  }
}


/** A test stand-in for a party WebSocket: records what it receives. */
export class FakeSocket implements PartySocket {
  presence: Presence = { status: "loading", behindS: 0 };
  windowStart = 0;
  count = 0;
  open = true;
  received: any[] = [];
  closedWith: number | null = null;
  readonly publicId: string;
  constructor(publicId: string) {
    this.publicId = publicId;
  }
  send(text: string): void {
    if (this.open) this.received.push(JSON.parse(text));
  }
  close(code: number): void {
    this.open = false;
    this.closedWith = code;
  }
  save(): void {}
  last(t: string): any {
    return [...this.received].reverse().find((m) => m.t === t);
  }
}

/** Connects a member to a party over a fake WebSocket. */
export function connect(world: World, partyRoomId: string, publicId: string): FakeSocket {
  const p = world.parties.get(partyRoomId)!;
  const socket = new FakeSocket(publicId);
  p.sockets.push(socket);
  p.hub.connected(socket);
  return socket;
}

export function send(world: World, partyRoomId: string, socket: FakeSocket, msg: Record<string, unknown>): void {
  world.parties.get(partyRoomId)!.hub.message(socket, JSON.stringify(msg));
}

/** Makes two members friends through the real friend-code flow. */
export async function befriend(world: World, a: Member, b: Member): Promise<void> {
  const code = (await world.call("GET", "/v1/friends", undefined, b.token)).data.code;
  const sent = await world.call("POST", "/v1/friends/requests", { code }, a.token);
  if (sent.status !== 201) throw new Error(`friend request: ${sent.status} ${JSON.stringify(sent.data)}`);
  if (sent.data.status === "friends") return;
  const req = (await world.call("GET", "/v1/friends", undefined, b.token)).data.incoming.find((r: any) => r.from.id === a.publicId);
  const ok = await world.call("POST", `/v1/friends/requests/${req.id}/accept`, undefined, b.token);
  if (ok.data?.status !== "friends") throw new Error(`accept: ${ok.status}`);
}

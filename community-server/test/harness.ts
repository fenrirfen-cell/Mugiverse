// Local test harness: the real API handler over in-process Directory/Room objects backed by
// node:sqlite, a controllable clock and fictional users with real ECDSA P-256 device keys.

import { DatabaseSync } from "node:sqlite";
import { type Backend, handleApi } from "../src/api.ts";
import { MemoryCheckpointStore } from "../src/audit.ts";
import { Directory } from "../src/directory.ts";
import { ApiError, type Clock, DEFAULT_CONFIG, type Sql } from "../src/lib/core.ts";
import { b64urlEncode, challengeMessage, sha256Hex, utf8 } from "../src/lib/crypto.ts";
import { Room } from "../src/room.ts";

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
  call(method: string, path: string, body?: unknown, token?: string | null): Promise<{ status: number; data: any }>;
  turnstileOk: boolean;
}

export const OWNER_CODE = "claim-code-for-tests-only";
export const TEST_AUDIT_KEY = "test-audit-key-test-audit-key-test-audit-key";

export async function makeWorld(): Promise<World> {
  const clock = new TestClock();
  const checkpoints = new MemoryCheckpointStore();
  const directory = new Directory(memorySql(), clock, {
    recoveryPepper: "test-pepper",
    auditKeys: { keys: { k1: TEST_AUDIT_KEY }, currentId: "k1" },
    ownerClaimHash: await sha256Hex(OWNER_CODE),
  }, checkpoints);
  const rooms = new Map<string, Room>();
  const roomFor = (id: string) => {
    let r = rooms.get(id);
    if (!r) {
      r = new Room(memorySql(), clock);
      rooms.set(id, r);
    }
    return r;
  };
  const world: World = {
    clock,
    directory,
    rooms,
    turnstileOk: true,
    async call(method, path, body, token) {
      const headers: Record<string, string> = { "content-type": "application/json" };
      if (token) headers.authorization = `Bearer ${token}`;
      const response = await handleApi(
        new Request(`https://community.test${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) }),
        backend,
      );
      const text = await response.text();
      return { status: response.status, data: text ? JSON.parse(text) : null };
    },
  };
  const backend: Backend = {
    config: DEFAULT_CONFIG,
    dir: (async (method: string, ...args: unknown[]) => {
      try {
        return wire(await (directory as any)[method](...wire(args)));
      } catch (e) {
        if (e instanceof ApiError) throw e;
        throw e;
      }
    }) as Backend["dir"],
    room: (async (roomId: string, method: string, ...args: unknown[]) => wire(await (roomFor(roomId) as any)[method](...wire(args)))) as Backend["room"],
    closeLive: async () => {},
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

/** Makes `member` the owner and returns an elevated session token. */
export async function makeOwner(world: World, member: Member): Promise<Device> {
  const stepUpKey = await newDevice();
  const proof = await signed(world, stepUpKey, "owner_claim");
  const res = await world.call("POST", "/v1/owner/claim", { code: OWNER_CODE, stepUpKey: stepUpKey.spki, ...proof }, member.token);
  if (res.status !== 200) throw new Error(`claim: ${res.status} ${JSON.stringify(res.data)}`);
  await stepUp(world, member, stepUpKey);
  return stepUpKey;
}

export async function stepUp(world: World, member: Member, key: Device): Promise<void> {
  const proof = await signed(world, key, "step_up");
  const res = await world.call("POST", "/v1/mod/step-up", proof, member.token);
  if (res.status !== 200) throw new Error(`step-up: ${res.status} ${JSON.stringify(res.data)}`);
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

import assert from "node:assert/strict";
import { test } from "node:test";
import { DEFAULT_CONFIG, isAdult } from "../src/lib/core.ts";
import { b64urlEncode, ecdsaDerToRaw, verifyDeviceSignature } from "../src/lib/crypto.ts";
import { handleKey, handleProblem } from "../src/lib/handles.ts";
import { parseSpoilerScope, validMediaKey } from "../src/lib/media.ts";
import { entropyToPhrase, phraseToEntropy } from "../src/lib/recovery.ts";
import { checkText, findContactInfo, findLink } from "../src/lib/text.ts";
import { newDevice } from "./harness.ts";

test("links are caught, including disguised ones", () => {
  const caught = [
    "watch it at https://example.com", "www.example.com", "example.com/free", "example . com", "example dot com",
    "example (dot) net", "discord.gg/abc", "d i s c o r d . g g / abc", "join t.me/somechannel", "bit.ly/x",
    "gооgle.com", "magnet:?xt=urn:btih:abc", "192.168.0.1", "visit mysite[dot]xyz", "EXAMPLE.COM",
  ];
  for (const text of caught) assert.equal(findLink(text), "link", text);
  const fine = [
    "e.g. the second season", "ok so that ending", "Mr. Smith was great", "Episode 1080 was wild", "I loved it.",
    "Season 2. Episode 5.", "what a twist... honestly", "rated 9.5/10", "chapter 1100.5 spoilers", "the end. so sad",
  ];
  for (const text of fine) assert.equal(findLink(text), null, text);
});

test("contact details are caught", () => {
  for (const text of ["mail me at someone@example.com", "someone (at) example (dot) com", "call +1 555 123 4567", "snap: coolname", "my insta @someone"]) {
    assert.equal(findContactInfo(text), "contact", text);
  }
  for (const text of ["episode 12 at 3:45", "I'm at chapter 210", "100% agree"]) assert.equal(findContactInfo(text), null, text);
});

test("owner filter terms: whole words, look-alikes and spaced-out spellings", () => {
  const terms = { block: ["badword"], review: ["iffy"] };
  assert.deepEqual(checkText("this has a b4dw0rd in it", terms).result, "block");
  assert.deepEqual(checkText("b a d w o r d", terms).result, "block");
  assert.deepEqual(checkText("somewhat iffy", terms).result, "review");
  assert.deepEqual(checkText("totally fine text", terms).result, "ok");
  assert.deepEqual(checkText("abadwordy", { block: ["word"], review: [] }).result, "ok"); // short terms never match inside words
});

test("recovery phrases follow BIP-0039", async () => {
  assert.equal(
    await entropyToPhrase(new Uint8Array(16)),
    "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about",
  );
  const entropy = crypto.getRandomValues(new Uint8Array(16));
  const phrase = await entropyToPhrase(entropy);
  assert.deepEqual(await phraseToEntropy(phrase), entropy);
  assert.deepEqual(await phraseToEntropy(`  ${phrase.toUpperCase()} `), entropy);
  // Checksum catches a typo (fixed example, so the test can't pass or fail by chance).
  assert.equal(await phraseToEntropy("abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon"), null);
  assert.equal(await phraseToEntropy("not a phrase"), null);
});

test("handles: format, case and look-alike uniqueness, reserved names", () => {
  assert.equal(handleKey("Silent_Nav1gator"), handleKey("silentnavlgator"));
  assert.equal(handleKey("NOVA"), handleKey("n0va"));
  assert.equal(handleProblem("ab"), "format");
  assert.equal(handleProblem("1abc"), "format");
  assert.equal(handleProblem("Admin"), "reserved");
  assert.equal(handleProblem("MugiVerse_Team"), "reserved");
  assert.equal(handleProblem("the_moderat0r"), "reserved");
  assert.equal(handleProblem("SilentNavigator"), null);
});

test("age question: adults only, conservative at the boundary, nothing kept", () => {
  const now = Date.UTC(2026, 11, 9);
  assert.equal(isAdult(1990, 5, now), true);
  assert.equal(isAdult(2008, 11, now), true); // turned 18 last month
  assert.equal(isAdult(2008, 12, now), false); // birthday this month: not counted yet
  assert.equal(isAdult(2009, 1, now), false);
  assert.equal(isAdult(1990, 13, now), false);
  assert.equal(isAdult(1800, 1, now), false);
});

test("spoiler scopes are structured; story rooms require one", () => {
  assert.throws(() => parseSpoilerScope(undefined, true));
  assert.deepEqual(parseSpoilerScope(undefined, false), { kind: "none" });
  assert.deepEqual(parseSpoilerScope({ kind: "episode", season: 2, episode: 5 }, true), { kind: "episode", season: 2, episode: 5 });
  assert.deepEqual(parseSpoilerScope({ kind: "chapter", chapter: 1100.5, volume: 107 }, true), { kind: "chapter", chapter: 1100.5, volume: 107 });
  assert.throws(() => parseSpoilerScope({ kind: "episode", season: -1, episode: 2 }, true));
  assert.throws(() => parseSpoilerScope({ kind: "chapter", chapter: 3, version: "<script>" }, true));
  assert.equal(validMediaKey("tmdb:tv:1399"), true);
  assert.equal(validMediaKey("anilist:21"), true);
  assert.equal(validMediaKey("tmdb:tv:1399; drop"), false);
  assert.equal(validMediaKey("Some Title"), false);
});

test("device signatures: WebCrypto raw and Android DER forms both verify", async () => {
  const device = await newDevice();
  const signature = await device.sign("hello");
  assert.equal(await verifyDeviceSignature(device.spki, "hello", signature), true);
  assert.equal(await verifyDeviceSignature(device.spki, "hellO", signature), false);
  // Build the DER form Android produces and check it converts back.
  const raw = Uint8Array.from(atob(signature.replace(/-/g, "+").replace(/_/g, "/") + "==".slice(0, (4 - (signature.length % 4)) % 4)), (c) => c.charCodeAt(0));
  const int = (bytes: Uint8Array) => {
    let b = bytes;
    while (b.length > 1 && b[0] === 0 && b[1] < 0x80) b = b.slice(1);
    if (b[0] & 0x80) b = Uint8Array.from([0, ...b]);
    return [0x02, b.length, ...b];
  };
  const body = [...int(raw.slice(0, 32)), ...int(raw.slice(32))];
  const der = Uint8Array.from([0x30, body.length, ...body]);
  assert.deepEqual(ecdsaDerToRaw(der), raw);
  assert.equal(await verifyDeviceSignature(device.spki, "hello", b64urlEncode(der)), true);
});

test("default config has the agreed ladder and urgent categories", () => {
  assert.deepEqual(DEFAULT_CONFIG.ladder.map((s) => s.action), ["warn", "mute", "suspend", "ban_review"]);
  for (const c of ["exploitation", "grooming", "threat", "doxxing"]) assert.ok(DEFAULT_CONFIG.urgentCategories.includes(c));
});

test("usage counters: writing them never re-enters and multiplies the batch", async () => {
  const { Directory } = await import("../src/directory.ts");
  const rows = new Map<string, number>();
  let dir: any = null;
  const sql = {
    exec(query: string, ...params: unknown[]) {
      if (query.startsWith("insert into usage")) {
        const key = `${params[0]}|${params[1]}`;
        rows.set(key, (rows.get(key) ?? 0) + (params[2] as number));
        dir?.count("rows_written", 1); // like the real store: every write is counted
      }
      return [];
    },
  };
  dir = Object.create(Directory.prototype);
  Object.assign(dir, { sql, clock: { now: () => Date.UTC(2026, 11, 19) }, pendingUsage: {}, pendingTotal: 0, flushingUsage: false });
  for (let i = 0; i < 50; i++) dir.count("object_requests");
  const total = [...rows.entries()].filter(([k]) => k.endsWith("|object_requests")).reduce((a, [, v]) => a + v, 0);
  assert.equal(total, 50);
});

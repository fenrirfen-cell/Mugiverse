// Only a known quality label passes; anything else about a source never does.
import assert from "node:assert/strict";
import { test } from "node:test";
import { apply, newState, sameCopy } from "../src/party-session.ts";

test("party: the quality is a known label or nothing", () => {
  const s = newState("h", 0, null);
  const quality = (q: unknown) => apply(s, "h", { t: "status", status: "playing", positionMs: 0, durationMs: 60_000, quality: q }, 0).presence?.quality;
  assert.equal(quality("1080p"), "1080p");
  assert.deepEqual([quality("Show.S01E01.1080p.mkv"), quality(1080), quality(undefined)], [null, null, null]);
});

test("party: only scrambled marks of the file pass, never a name or a link", () => {
  const s = newState("h", 0, null);
  const status = (extra: object) => apply(s, "h", { t: "status", status: "playing", positionMs: 0, durationMs: 60_000, ...extra }, 0).presence;
  assert.deepEqual(status({ copy: ["0123456789ab", "Show.S01E01.mkv", 7, "abcdefabcdef"], family: "ffffffffffff" })?.copy, ["0123456789ab"]);
  assert.equal(status({ family: "ffffffffffff" })?.family, "ffffffffffff");
  assert.equal(status({ family: "https://example.com" })?.family, null);
  assert.deepEqual(status({ copy: "0123456789ab" })?.copy, []);
});

test("party: the same file, another file, or nobody can tell", () => {
  assert.equal(sameCopy(["a", "b"], ["b"]), true);
  assert.equal(sameCopy(["a"], ["b"]), false);
  assert.equal(sameCopy([], ["b"]), null);
  assert.equal(sameCopy(["a"], undefined), null);
});

test("party: the sound marks come from the host only, and are nothing else", () => {
  const s = newState("h", 0, null);
  const seq = s.seq;
  const sound = (from: string, extra: object) => apply(s, from, { t: "sound", at: 1234.4, code: "q83v", ...extra }, 0);
  assert.deepEqual(sound("h", {}).broadcast, { t: "sound", at: 1234, code: "q83v" });
  assert.deepEqual(sound("g", {}), {});
  for (const bad of [{ code: "https://a.b" }, { code: "a".repeat(401) }, { code: 5 }, { at: -1 }]) assert.equal(sound("h", bad).broadcast, undefined);
  assert.equal(s.seq, seq);
});

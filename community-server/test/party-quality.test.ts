// Only a known quality label passes; anything else about a source never does.
import assert from "node:assert/strict";
import { test } from "node:test";
import { apply, newState } from "../src/party-session.ts";

test("party: the quality is a known label or nothing", () => {
  const s = newState("h", 0, null);
  const quality = (q: unknown) => apply(s, "h", { t: "status", status: "playing", positionMs: 0, durationMs: 60_000, quality: q }, 0).presence?.quality;
  assert.equal(quality("1080p"), "1080p");
  assert.deepEqual([quality("Show.S01E01.1080p.mkv"), quality(1080), quality(undefined)], [null, null, null]);
});

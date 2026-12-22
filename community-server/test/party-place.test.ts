// Changing a setting or the host in the middle of a video must not throw everyone back to where it last started.
import assert from "node:assert/strict";
import { test } from "node:test";
import { apply, newState, positionAt, transferHost } from "../src/party-session.ts";

test("party: settings and a new host keep the place", () => {
  const s = newState("h", 0, null);
  apply(s, "h", { t: "control", action: "play", positionMs: 60_000 }, 1_000);
  assert.equal(positionAt(s, 101_000), 160_000);
  apply(s, "h", { t: "settings", everyoneControls: true }, 101_000);
  assert.equal(positionAt(s, 111_000), 170_000);
  transferHost(s, "g", 121_000);
  assert.deepEqual([positionAt(s, 131_000), s.host, s.playing], [190_000, "g", true]);
});

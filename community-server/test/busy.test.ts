// Which of your own devices is playing with a debrid service.
import assert from "node:assert/strict";
import { test } from "node:test";
import { BUSY_LIMITS, busyName, connectionOf } from "../src/busy.ts";
import { makeWorld } from "./harness.ts";

const RD = "a".repeat(64), TB = "b".repeat(64);
const PHONE = "phone-0123456789abcdef", TV = "tv-0123456789abcdef00";
const HOME = "203.0.113.7", MOBILE = "198.51.100.9";

test("in use: another connection is told, the same home isn't blocked, and it ends by itself", async () => {
  const w = await makeWorld();
  const check = async (device: string, ip: string) => (await w.call("POST", "/v1/debrid/check", { device, ids: [RD, TB] }, null, ip)).data.services;
  assert.deepEqual((await check(PHONE, MOBILE))[RD], { away: null, here: null });
  assert.equal((await w.call("POST", "/v1/debrid/playing", { device: TV, id: RD, name: "Living room TV" }, null, HOME)).status, 200);
  assert.deepEqual(await check(PHONE, MOBILE), { [RD]: { away: "Living room TV", here: null }, [TB]: { away: null, here: null } });
  assert.deepEqual((await check(PHONE, HOME))[RD], { away: null, here: "Living room TV" });
  assert.deepEqual((await check(TV, HOME))[RD], { away: null, here: null }); // never itself
  w.clock.advance(BUSY_LIMITS.forMs - 1);
  await w.call("POST", "/v1/debrid/playing", { device: TV, id: RD, name: "Living room TV" }, null, HOME);
  w.clock.advance(BUSY_LIMITS.forMs - 1);
  assert.equal((await check(PHONE, MOBILE))[RD].away, "Living room TV"); // renewed
  w.clock.advance(2);
  assert.equal((await check(PHONE, MOBILE))[RD].away, null);
});

test("in use: stopping frees it, and whoever starts second is told", async () => {
  const w = await makeWorld();
  await w.call("POST", "/v1/debrid/playing", { device: TV, id: RD, name: "TV" }, null, HOME);
  const second = await w.call("POST", "/v1/debrid/playing", { device: PHONE, id: RD, name: "Phone" }, null, MOBILE);
  assert.equal(second.data.away, "TV");
  await w.call("POST", "/v1/debrid/stopped", { device: TV, id: RD }, null, HOME);
  assert.equal((await w.call("POST", "/v1/debrid/check", { device: PHONE, ids: [RD] }, null, MOBILE)).data.services[RD].away, null);
});

test("in use: only well-formed requests, and names are plain", async () => {
  const w = await makeWorld();
  for (const body of [{ device: PHONE, ids: ["realdebrid"] }, { device: PHONE, ids: [] }, { device: "x", ids: [RD] }, { device: PHONE, ids: [1, 2, 3, 4, 5].map((n) => String(n).repeat(64)) }]) {
    assert.equal((await w.call("POST", "/v1/debrid/check", body)).status, 400);
  }
  for (let i = 0; i < BUSY_LIMITS.devices; i++) await w.call("POST", "/v1/debrid/playing", { device: `device-number-${1000 + i}`, id: RD });
  assert.equal((await w.call("POST", "/v1/debrid/playing", { device: PHONE, id: RD })).status, 429);
  assert.equal(busyName("<b>Mia's\nTV</b> https://x.y"), "bMia'sTVb httpsx.y");
  assert.equal(busyName(""), "another device");
});

test("in use: one home is one connection", () => {
  assert.equal(connectionOf("203.0.113.7"), "203.0.113.7");
  assert.equal(connectionOf("2001:db8:1:2:aaaa::1"), connectionOf("2001:0db8:0001:0002:bbbb:1:2:3"));
  assert.notEqual(connectionOf("2001:db8:1:2::1"), connectionOf("2001:db8:1:3::1"));
  assert.equal(connectionOf("::ffff:203.0.113.7"), "203.0.113.7");
});

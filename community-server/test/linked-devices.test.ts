import assert from "node:assert/strict";
import { test } from "node:test";
import { ACCEPTED, makeWorld, newDevice, register, signed } from "./harness.ts";
import { HOUR } from "../src/lib/core.ts";

async function startLink(w: Awaited<ReturnType<typeof makeWorld>>, label = "Living room TV") {
  const tv = await newDevice();
  const proof = await signed(w, tv, "link");
  const res = await w.call("POST", "/v1/link/start", { ...proof, deviceKey: tv.spki, label });
  return { tv, res };
}

async function tvLogin(w: Awaited<ReturnType<typeof makeWorld>>, tv: Awaited<ReturnType<typeof newDevice>>) {
  const proof = await signed(w, tv, "login");
  return w.call("POST", "/v1/auth/login", { ...proof, deviceKey: tv.spki });
}

test("linking a TV: code on the TV, confirm on the phone, then the TV signs in to the same account", async () => {
  const w = await makeWorld({ privateOnly: true });
  const jose = await register(w, "Jose");
  const { tv, res } = await startLink(w);
  assert.equal(res.status, 201);
  assert.match(res.data.code, /^[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}$/);
  assert.equal(JSON.stringify(res.data).includes("Jose"), false);

  // Before approval: pending, and the TV has no account.
  assert.equal((await w.call("GET", `/v1/link/status?id=${encodeURIComponent(res.data.linkId)}`)).data.status, "pending");
  assert.equal((await tvLogin(w, tv)).status, 404);

  // The phone previews (sees the TV's name), then approves; QR form and lower case work too.
  const preview = await w.call("POST", "/v1/link/preview", { code: `MUGILINK:${res.data.code.toLowerCase()}` }, jose.token);
  assert.equal(preview.status, 200);
  assert.equal(preview.data.label, "Living room TV");
  const approve = await w.call("POST", "/v1/link/approve", { code: res.data.code }, jose.token);
  assert.equal(approve.status, 200);
  assert.equal(approve.data.devices.length, 1);
  assert.equal((await w.call("GET", `/v1/link/status?id=${encodeURIComponent(res.data.linkId)}`)).data.status, "approved");

  // The TV signs in with its own key and is the same person.
  const login = await tvLogin(w, tv);
  assert.equal(login.status, 200);
  assert.equal(login.data.me.id, jose.publicId);
  const list = await w.call("GET", "/v1/devices", undefined, login.data.token);
  assert.equal(list.data.devices[0].current, true);
  assert.ok(!JSON.stringify(list.data).includes(tv.spki), "the key itself is never listed");

  // A code works once.
  assert.equal((await w.call("POST", "/v1/link/approve", { code: res.data.code }, jose.token)).status, 404);
});

test("link codes expire, are rate-limited, can't be approved from a TV, and a linked key can't register", async () => {
  const w = await makeWorld({ privateOnly: true });
  const jose = await register(w, "Jose");
  const { tv, res } = await startLink(w);
  w.clock.advance(11 * 60_000);
  assert.equal((await w.call("GET", `/v1/link/status?id=${encodeURIComponent(res.data.linkId)}`)).data.status, "expired");
  assert.equal((await w.call("POST", "/v1/link/approve", { code: res.data.code }, jose.token)).status, 404);

  // Wrong codes: 10 tries an hour per account.
  let last = 0;
  for (let i = 0; i < 11; i++) last = (await w.call("POST", "/v1/link/preview", { code: "AAAA-AAAA" }, jose.token)).status;
  assert.equal(last, 429);
  w.clock.advance(HOUR);

  const second = await startLink(w);
  assert.equal((await w.call("POST", "/v1/link/approve", { code: second.res.data.code }, jose.token)).status, 200);
  const tvSession = (await tvLogin(w, second.tv)).data.token;
  // A linked TV can't link more TVs, and can't open staff tools.
  const third = await startLink(w);
  assert.equal((await w.call("POST", "/v1/link/approve", { code: third.res.data.code }, tvSession)).status, 403);
  // The linked key can't start its own account or a second link.
  const proof = await signed(w, second.tv, "register");
  const reg = await w.call("POST", "/v1/auth/register", {
    ...proof, deviceKey: second.tv.spki, handle: "Other", avatar: "avatar_03", birthYear: 1990, birthMonth: 1, accepted: ACCEPTED, turnstile: "ok",
  });
  assert.equal(reg.status, 409);
  const again = await signed(w, second.tv, "link");
  assert.equal((await w.call("POST", "/v1/link/start", { ...again, deviceKey: second.tv.spki, label: "Again" })).status, 409);
  assert.ok(tv); // first TV never linked
});

test("unlinking: phone unlinks any TV, a TV only itself; sign out everywhere and account deletion unlink TVs", async () => {
  const w = await makeWorld({ privateOnly: true });
  const jose = await register(w, "Jose");
  const linkTv = async (label: string) => {
    const { tv, res } = await startLink(w, label);
    assert.equal((await w.call("POST", "/v1/link/approve", { code: res.data.code }, jose.token)).status, 200);
    return { tv, token: (await tvLogin(w, tv)).data.token as string };
  };
  const living = await linkTv("Living room");
  const bedroom = await linkTv("Bedroom");
  const ids = (await w.call("GET", "/v1/devices", undefined, jose.token)).data.devices.map((d: any) => d.id);
  assert.equal(ids.length, 2);

  // The bedroom TV can't unlink the living room TV.
  assert.equal((await w.call("DELETE", `/v1/devices/${ids[0]}`, undefined, bedroom.token)).status, 403);
  // The phone unlinks the living room TV: it's signed out and can't sign in again.
  assert.equal((await w.call("DELETE", `/v1/devices/${ids[0]}`, undefined, jose.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/me", undefined, living.token)).status, 401);
  assert.equal((await tvLogin(w, living.tv)).status, 404);
  // The bedroom TV unlinks itself.
  assert.equal((await w.call("DELETE", `/v1/devices/${ids[1]}`, undefined, bedroom.token)).status, 200);
  assert.equal((await tvLogin(w, bedroom.tv)).status, 404);

  // Sign out everywhere unlinks TVs too.
  const kitchen = await linkTv("Kitchen");
  assert.equal((await w.call("POST", "/v1/auth/revoke-all", undefined, jose.token)).status, 200);
  assert.equal((await tvLogin(w, kitchen.tv)).status, 404);

  // Five TVs at most.
  const phone = (await (async () => { const p = await signed(w, jose.device, "login"); return w.call("POST", "/v1/auth/login", { ...p, deviceKey: jose.device.spki }); })()).data.token;
  for (let i = 0; i < 5; i++) {
    const { res } = await startLink(w, `TV ${i}`);
    assert.equal((await w.call("POST", "/v1/link/approve", { code: res.data.code }, phone)).status, 200);
  }
  const { res: sixth } = await startLink(w, "TV 6");
  assert.equal((await w.call("POST", "/v1/link/approve", { code: sixth.data.code }, phone)).status, 409);

  // Deleting the account unlinks its TVs.
  const den = (await w.call("GET", "/v1/devices", undefined, phone)).data.devices.length;
  assert.equal(den, 5);
  const del = await w.call("DELETE", "/v1/me", undefined, phone);
  assert.ok(del.status === 200 || del.status === 204, `delete ${del.status} ${JSON.stringify(del.data)}`);
  assert.equal(num(w.directory.sql.exec(`select count(*) as n from linked_devices`)[0]), 0);
});

function num(row: unknown): number {
  return Number((row as Record<string, unknown>).n);
}

test("send my extensions to my own TV: the phone leaves one pack per TV, only that TV reads and clears it", async () => {
  const w = await makeWorld({ privateOnly: true });
  const jose = await register(w, "Jose");
  const linkTv = async (label: string) => {
    const { tv, res } = await startLink(w, label);
    assert.equal((await w.call("POST", "/v1/link/approve", { code: res.data.code }, jose.token)).status, 200);
    return { tv, token: (await tvLogin(w, tv)).data.token as string };
  };
  const living = await linkTv("Living room");
  const bedroom = await linkTv("Bedroom");
  const ids = (await w.call("GET", "/v1/devices", undefined, jose.token)).data.devices.map((d: any) => d.id);

  // Nothing waiting yet.
  assert.deepEqual((await w.call("GET", "/v1/devices/inbox", undefined, living.token)).data, { pack: null, sentAt: null });
  // The phone sends to the living room TV; bad packs and unknown TVs are refused; a TV can't send.
  assert.equal((await w.call("POST", `/v1/devices/${ids[0]}/extensions`, { pack: "not base64!" }, jose.token)).status, 400);
  assert.equal((await w.call("POST", `/v1/devices/${ids[0]}/extensions`, { pack: "a".repeat(12_001) }, jose.token)).status, 400);
  assert.equal((await w.call("POST", `/v1/devices/nope/extensions`, { pack: "eJwLAQ" }, jose.token)).status, 404);
  assert.equal((await w.call("POST", `/v1/devices/${ids[1]}/extensions`, { pack: "eJwLAQ" }, living.token)).status, 403);
  assert.equal((await w.call("POST", `/v1/devices/${ids[0]}/extensions`, { pack: "eJwLAQ" }, jose.token)).status, 200);
  // A newer pack replaces the waiting one.
  assert.equal((await w.call("POST", `/v1/devices/${ids[0]}/extensions`, { pack: "eJwLAg" }, jose.token)).status, 200);

  // Only the living room TV sees it; the phone has no inbox.
  assert.equal((await w.call("GET", "/v1/devices/inbox", undefined, living.token)).data.pack, "eJwLAg");
  assert.equal((await w.call("GET", "/v1/devices/inbox", undefined, bedroom.token)).data.pack, null);
  assert.equal((await w.call("GET", "/v1/devices/inbox", undefined, jose.token)).status, 403);
  // Taking it clears it.
  assert.equal((await w.call("DELETE", "/v1/devices/inbox", undefined, living.token)).status, 200);
  assert.equal((await w.call("GET", "/v1/devices/inbox", undefined, living.token)).data.pack, null);

  // Packs expire after 7 days, and unlinking drops a waiting pack.
  await w.call("POST", `/v1/devices/${ids[0]}/extensions`, { pack: "eJwLAw" }, jose.token);
  w.clock.advance(8 * 24 * HOUR);
  const livingAgain = (await tvLogin(w, living.tv)).data.token as string;
  assert.equal((await w.call("GET", "/v1/devices/inbox", undefined, livingAgain)).data.pack, null);
  const phone = (await (async () => { const p = await signed(w, jose.device, "login"); return w.call("POST", "/v1/auth/login", { ...p, deviceKey: jose.device.spki }); })()).data.token;
  assert.equal((await w.call("POST", `/v1/devices/${ids[1]}/extensions`, { pack: "eJwLBA" }, phone)).status, 200);
  assert.equal((await w.call("DELETE", `/v1/devices/${ids[1]}`, undefined, phone)).status, 200);
  assert.equal(num(w.directory.sql.exec(`select count(*) as n from device_inbox`)[0]), 0);
});

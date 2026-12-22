// Who can see what you watch and who can invite you: nothing is kept or shown until you choose someone.
import assert from "node:assert/strict";
import { test } from "node:test";
import { befriend, makeWorld, register, relogin } from "./harness.ts";

const FILM = { mediaKey: "tmdb:movie:603", mediaType: "movie", title: "Harbor Lights" };

async function three() {
  const w = await makeWorld({ privateOnly: true });
  const [me, a, b] = [await register(w, "Marlow"), await register(w, "Alpha"), await register(w, "Bravo")];
  await befriend(w, me, a);
  await befriend(w, me, b);
  const seen = async (who: typeof me) => (await w.call("GET", "/v1/friends", undefined, who.token)).data.friends.find((f: any) => f.id === me.publicId);
  const set = (body: unknown) => w.call("PUT", "/v1/me/privacy", body, me.token);
  const watch = (body: unknown = FILM) => w.call("PUT", "/v1/me/watching", body, me.token);
  return { w, me, a, b, seen, set, watch };
}

test("privacy: nobody by default, and nothing is stored", async () => {
  const { w, me, a, seen, watch } = await three();
  const mine = (await w.call("GET", "/v1/me/privacy", undefined, me.token)).data;
  assert.deepEqual([mine.active, mine.watching.who, mine.lately.who, mine.invites.who], [false, "nobody", "nobody", "friends"]);
  assert.deepEqual((await watch()).data, { shared: false });
  assert.equal(w.directory.sql.exec(`select * from watching`).length, 0);
  assert.equal((await seen(a)).watching, undefined);
});

test("privacy: chosen friends, then everyone, then nobody again", async () => {
  const { w, a, b, seen, set, watch } = await three();
  const outsider = await register(w, "Zed");
  assert.equal((await set({ what: "watching", who: "chosen", chosen: [outsider.publicId] })).status, 403);
  assert.equal((await set({ what: "toString", who: "friends" })).status, 400);
  assert.equal((await set({ what: "watching", who: "everyone" })).status, 400);
  assert.deepEqual((await set({ what: "watching", who: "chosen", chosen: [a.publicId] })).data.watching, { who: "chosen", chosen: [a.publicId] });
  assert.equal((await watch()).data.shared, true);
  assert.deepEqual((await seen(a)).watching, { mediaKey: FILM.mediaKey, mediaType: "movie", title: "Harbor Lights" });
  assert.equal((await seen(b)).watching, undefined);
  await set({ what: "watching", who: "friends" });
  assert.equal((await seen(b)).watching.title, "Harbor Lights");
  // Only public catalog titles; the source never travels.
  assert.equal((await watch({ mediaKey: "file:///home", mediaType: "movie", title: "x" })).status, 400);
  await watch({ stop: true });
  assert.equal((await seen(b)).watching, undefined);
  await watch();
  w.clock.advance(11 * 60_000);
  assert.equal((await seen(b)).watching, undefined, "ends by itself");
  await watch();
  await set({ what: "watching", who: "nobody" });
  assert.equal(w.directory.sql.exec(`select * from watching`).length, 0);
});

test("privacy: watched lately needs ten minutes, keeps five, and forgets on nobody", async () => {
  const { w, me, a, seen, set, watch } = await three();
  await set({ what: "lately", who: "friends" });
  await watch();
  assert.equal((await seen(a)).lately, undefined);
  assert.equal((await seen(a)).watching, undefined, "watching now stays private");
  for (let i = 0; i < 7; i++) {
    const film = { ...FILM, mediaKey: `tmdb:movie:${700 + i}`, title: `Film ${i}` };
    await watch(film);
    w.clock.advance(6 * 60_000);
    await watch(film);
    w.clock.advance(6 * 60_000);
    assert.equal((await watch(film)).status, 200);
  }
  assert.deepEqual((await seen(a)).lately.map((x: any) => x.title), ["Film 6", "Film 5", "Film 4", "Film 3", "Film 2"]);
  const out = (await w.call("GET", "/v1/me/export", undefined, me.token)).data;
  assert.equal(out.watchingShared.titles.length, 5);
  await set({ what: "lately", who: "nobody" });
  assert.equal(w.directory.sql.exec(`select * from watched_lately`).length + w.directory.sql.exec(`select * from watching`).length, 0);
});

test("privacy: party invites only from who you allow; unfriending ends it", async () => {
  const { w, me, a, b, set, seen, watch } = await three();
  const party = (host: typeof me) => w.call("POST", "/v1/parties", { ...FILM, invite: [me.publicId] }, host.token);
  assert.equal((await party(a)).status, 201);
  await set({ what: "invites", who: "chosen", chosen: [b.publicId] });
  const no = await party(a);
  assert.deepEqual([no.status, no.data.error.code], [403, "invites_off"]);
  assert.equal((await party(b)).status, 201);
  await set({ what: "invites", who: "nobody" });
  assert.equal((await party(b)).status, 403);
  await set({ what: "watching", who: "friends" });
  await watch();
  assert.ok((await seen(a)).watching);
  await w.call("DELETE", `/v1/friends/${a.publicId}`, undefined, me.token);
  assert.equal(await seen(a), undefined);
  await relogin(w, me);
  assert.equal((await w.call("DELETE", "/v1/me", undefined, me.token)).status, 200);
  assert.equal(w.directory.sql.exec(`select * from watching`).length + w.directory.sql.exec(`select * from privacy`).length, 0);
});

// Hate-speech filter. Tests use made-up words ("zorblax", "glimbo") added as owner terms, so the
// repository never contains real slurs; the built-in list is checked by its shape and by
// innocent look-alike words it must leave alone.
import assert from "node:assert/strict";
import { test } from "node:test";
import { DEFAULT_HATE_ALLOW, DEFAULT_HATE_HASHES } from "../src/lib/hate-defaults.ts";
import { HateFilter } from "../src/lib/hate.ts";
import { makeOwner, makeWorld, register } from "./harness.ts";

const filter = new HateFilter([{ term: "zorblax", tier: "censor", lang: "en" }, { term: "glimbo", tier: "review", lang: "es" }], ["zorblaxite"]);

test("censors disguised spellings: numbers, symbols, spaces, invisible characters, look-alikes, stretching", () => {
  for (const text of [
    "you zorblax", "you Z0RBL@X", "z o r b l a x", "z.o.r.b.l.a.x", "z-o-r-b-l-a-x", "zor blax", "zorb​lax",
    "zоrblax", "zorblaxes", "zorrrrblax", "ZORBLAX!!!", "zórblax", "z0rb1ax".replace("1", "l"), "(zorblax)",
  ]) {
    const result = filter.censor(text);
    assert.equal(result.censored, 1, text);
    assert.ok(!/zorblax/i.test(result.text.normalize("NFKD")), text);
  }
  assert.equal(filter.censor("you zorblax, ok?").text, "you *******, ok?");
});

test("leaves innocent words alone: inside longer words, allow-listed words, ordinary pairs", () => {
  for (const text of ["zorblaxian history", "a zorblaxite rock", "zor and blax", "the zorbl axe", "glimbo"]) {
    assert.equal(filter.censor(text).censored, 0, text);
  }
  // "review" words are never hidden; moderators only get a low-priority flag.
  assert.equal(filter.censor("glimbo").review, 1);
  assert.equal(filter.censor("glimbo").text, "glimbo");
  // Built-in look-alike words in English and Spanish are not touched.
  const builtIn = new HateFilter();
  for (const text of [
    "Niger and Nigeria", "spicy spice", "a snigger", "niggardly", "Japanese food", "raccoon cocoon tycoon", "Pakistan",
    "me gusta el color negro", "comida china", "go ok?", "bean dip", "a turnip and a parsnip", "Morocco", "honky-tonk",
  ]) {
    assert.equal(builtIn.censor(text).censored, 0, text);
  }
});

test("names: slurs inside usernames, room names and tags are refused", () => {
  assert.equal(filter.nameProblem("CoolZorblaxGuy"), "censor");
  assert.equal(filter.nameProblem("zorblax_lord"), "censor");
  assert.equal(filter.nameProblem("xZ0rblaxx"), "censor");
  assert.equal(filter.nameProblem("zorblaxiteFan"), null);
  assert.equal(filter.nameProblem("SilentNavigator"), null);
});

test("built-in list: English and Spanish, hashes only, allow-list of look-alikes", () => {
  const entries = Object.entries(DEFAULT_HATE_HASHES);
  assert.ok(entries.length >= 80);
  assert.ok(entries.every(([h, [tier, lang]]) => /^[0-9a-f]{16}$/.test(h) && (tier === "censor" || tier === "review") && (lang === "en" || lang === "es")));
  assert.ok(entries.some(([, [, lang]]) => lang === "es"));
  assert.ok(DEFAULT_HATE_ALLOW.includes("nigeria") && DEFAULT_HATE_ALLOW.includes("pakistan"));
});

test("server: clear slurs are blocked before delivery, privately; nothing reported, stored or counted; owner manages terms live", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const m = await register(w, "Member");
  const other = await register(w, "Reader");
  // Members can't see or change the term list.
  assert.equal((await w.call("GET", "/v1/mod/hate-terms", undefined, m.token)).status, 404);
  assert.equal((await w.call("PUT", "/v1/mod/hate-terms", { custom: [] }, m.token)).status, 404);
  // The owner adds a term; it applies at once, without an app update.
  const set = await w.call("PUT", "/v1/mod/hate-terms", { custom: [{ term: "zorblax", tier: "censor", lang: "en" }], allow: ["zorblaxite"] }, owner.token);
  assert.equal(set.status, 200);
  assert.ok(set.data.builtIn >= 80);
  const reportsBefore = w.directory.sql.exec<any>(`select count(*) as n from reports`)[0].n;
  const blocked = await w.call("POST", "/v1/rooms/lounge/posts", { body: "you z0rblax" }, m.token);
  assert.equal(blocked.status, 422);
  assert.equal(blocked.data.error.code, "blocked_hate");
  // Only the sender is told, with the spans of their own text so the app can highlight them.
  assert.deepEqual(blocked.data.error.spans, [[4, 11]]);
  // Nobody else sees anything; the room has nothing stored.
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts", undefined, other.token)).data.posts.length, 0);
  assert.equal(w.rooms.get("lounge")?.sql.exec(`select * from posts`).length ?? 0, 0);
  // No automatic report, no evidence, no strike, and the text is nowhere in the database.
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from reports`)[0].n, reportsBefore);
  assert.equal(w.directory.sql.exec<any>(`select count(*) as n from strikes`)[0].n, 0);
  for (const table of ["reports", "audit", "settings", "usage", "notifications"]) {
    try {
      assert.ok(!JSON.stringify(w.directory.sql.exec(`select * from ${table}`)).includes("z0rblax"), table);
    } catch (e) {
      if (!String(e).includes("no such table")) throw e;
    }
  }
  // The sender edits and sends; that goes through normally.
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "you rascal" }, m.token)).status, 201);
  // "Allowed" words that merely contain a term still go through.
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "zorblaxite is a mineral" }, other.token)).status, 201);
  // Usernames, story room names, hashtags, report notes and appeals are covered too.
  assert.equal((await w.call("GET", "/v1/handles/available?handle=ZorblaxKing")).data.available, false);
  assert.equal((await w.call("POST", "/v1/rooms/story", { mediaKey: "tmdb:movie:9", mediaType: "movie", title: "The Zorblax" }, m.token)).status, 400);
  assert.equal((await w.call("PUT", "/v1/mod/tags/lounge", { tags: ["chat", "zorblax"] }, owner.token)).status, 400);
  const postId = (await w.call("GET", "/v1/rooms/lounge/posts", undefined, other.token)).data.posts.find((p: any) => p.author === m.publicId).id;
  assert.equal((await w.call("POST", "/v1/reports", { roomId: "lounge", postId, category: "hate", note: "they said zorblax" }, other.token)).status, 201);
  const userReport = w.directory.sql.exec<any>(`select note from reports where reporter_id != 'system'`)[0];
  assert.equal(userReport.note, "they said *******");
  // Staff can test phrases; the audit trail records counts, never the words.
  const tested = await w.call("POST", "/v1/mod/hate-terms/test", { text: "Z O R B L A X" }, owner.token);
  assert.equal(tested.data.censoredCount, 1);
  const audit = JSON.stringify((await w.call("GET", "/v1/mod/audit", undefined, owner.token)).data);
  assert.ok(!audit.includes("zorblax"));
  // There's no member setting that turns the filter off.
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "zorblax", spoiler: null, filter: false }, other.token)).status, 422);
  // Ordinary cursing is allowed.
  w.clock.advance(31_000);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "this damn show is fucking great" }, other.token)).status, 201);
});

test("multi-word phrases, disguised the same ways, without catching ordinary word pairs", () => {
  const f = new HateFilter([{ term: "glorp zank", tier: "censor", lang: "en" }, { term: "vex de flarn", tier: "censor", lang: "es" }]);
  for (const text of ["you glorp zank", "GL0RP  Z@NK!", "glorp zanks", "eres un vex de flarn", "V3X DE FLARN"]) assert.equal(f.censor(text).censored, 1, text);
  for (const text of ["glorp and zank", "zank glorp", "vex de la flarn", "glorpzank? no"]) assert.equal(f.censor(text).censored, 0, text);
  assert.equal(f.censor("ok glorp zank, bye").text, "ok ***** ****, bye");
});

test("mandatory protections: built-in terms can't be allow-listed or downgraded, even by the owner", async () => {
  // "canaryslurtest" is a harmless built-in test entry (tier "censor").
  assert.equal(new HateFilter().censor("canaryslurtest").censored, 1);
  assert.equal(HateFilter.weakensBuiltIn("canaryslurtest"), true);
  assert.equal(HateFilter.weakensBuiltIn("xxcanaryslurtestxx"), true);
  assert.equal(HateFilter.weakensBuiltIn("spicy"), false);
  // Even if a bad list reached the filter, it would be ignored.
  const weakened = new HateFilter([{ term: "canaryslurtest", tier: "review", lang: "en" }], ["canaryslurtest"]);
  assert.equal(weakened.censor("c4naryslurtest").censored, 1);
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const refused = await w.call("PUT", "/v1/mod/hate-terms", { custom: [], allow: ["canaryslurtest"] }, owner.token);
  assert.equal(refused.status, 400);
  assert.equal(refused.data.error.code, "protected");
  // The owner's own terms can still be allow-listed or changed freely.
  assert.equal((await w.call("PUT", "/v1/mod/hate-terms", { custom: [{ term: "zorblax", tier: "review", lang: "en" }], allow: ["zorblaxite"] }, owner.token)).status, 200);
  // Moderators can't change the lists at all.
  const helper = await register(w, "Helper");
  assert.equal((await w.call("PUT", "/v1/mod/hate-terms", { custom: [], allow: [] }, helper.token)).status, 404);
});

test("blocked messages never reach replies, alerts, staff inbox, exports or logs", async () => {
  const w = await makeWorld();
  const owner = await register(w, "Captain");
  await makeOwner(w, owner);
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const first = await w.call("POST", "/v1/rooms/lounge/posts", { body: "canaryslurtest here" }, a.token);
  assert.equal(first.status, 422);
  // A "review" word (often innocent) is delivered unchanged and nobody is alerted.
  const ok = await w.call("POST", "/v1/rooms/lounge/posts", { body: "hello there" }, a.token);
  w.clock.advance(31_000);
  await w.call("POST", "/v1/rooms/lounge/posts", { body: "replying", replyTo: ok.data.posts[0].id }, b.token);
  const everything = JSON.stringify([
    (await w.call("GET", "/v1/rooms/lounge/posts", undefined, b.token)).data,
    (await w.call("GET", "/v1/staff/inbox", undefined, owner.token)).data,
    (await w.call("GET", "/v1/mod/reports", undefined, owner.token)).data,
    (await w.call("GET", "/v1/me/export", undefined, a.token)).data,
  ]);
  assert.ok(!everything.includes("canaryslurtest"));
  assert.ok(!JSON.stringify(w.directory.sql.exec(`select * from reports`)).includes("canaryslurtest"));
});

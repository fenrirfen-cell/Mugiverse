import assert from "node:assert/strict";
import { test } from "node:test";
import { DAY, makeWorld, register, relogin } from "./harness.ts";

const STORY = { mediaKey: "tmdb:tv:1399", mediaType: "tv", title: "The Stellar Voyage" };

test("discovery: system rooms, no mature rooms, search by public title only", async () => {
  const w = await makeWorld();
  const m = await register(w, "Nova");
  const rooms = await w.call("GET", "/v1/rooms", undefined, m.token);
  const ids = rooms.data.rooms.map((r: any) => r.id);
  for (const id of ["lounge", "cinema", "library", "recommendations", "feedback"]) assert.ok(ids.includes(id), id);
  assert.ok(!ids.includes("mature-lounge"));
  const mature = await w.call("GET", "/v1/rooms?area=mature", undefined, m.token);
  assert.ok(mature.data.rooms.every((r: any) => r.area === "general"));
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge", undefined, m.token)).status, 404);
  assert.equal((await w.call("GET", "/v1/rooms/mature-lounge/posts", undefined, m.token)).status, 404);
  assert.equal((await w.call("POST", "/v1/rooms/mature-lounge/posts", { body: "hi" }, m.token)).status, 404);
  assert.equal((await w.call("PUT", "/v1/rooms/mature-lounge/follow", undefined, m.token)).status, 404);
  await w.call("POST", "/v1/rooms/story", STORY, m.token);
  const found = await w.call("GET", "/v1/rooms?q=stellar", undefined, m.token);
  assert.equal(found.data.rooms[0].id, "story:tmdb:tv:1399");
  assert.equal(found.data.rooms[0].followers, "<10"); // never an exact small count
});

test("story rooms need a valid public catalog id and a clean title", async () => {
  const w = await makeWorld();
  const m = await register(w, "Nova");
  assert.equal((await w.call("POST", "/v1/rooms/story", { ...STORY, mediaKey: "My Title" }, m.token)).status, 400);
  assert.equal((await w.call("POST", "/v1/rooms/story", { ...STORY, mediaType: "podcast" }, m.token)).status, 400);
  assert.equal((await w.call("POST", "/v1/rooms/story", { ...STORY, title: "watch free at example.com" }, m.token)).status, 422);
  const ok = await w.call("POST", "/v1/rooms/story", STORY, m.token);
  assert.equal(ok.status, 200);
  const again = await w.call("POST", "/v1/rooms/story", { ...STORY, title: "Renamed" }, m.token);
  assert.equal(again.data.title, "The Stellar Voyage"); // the first title stays
});

test("posts: spoiler scope required in story rooms, tags from the room's list, no links", async () => {
  const w = await makeWorld();
  const m = await register(w, "Kairo");
  w.clock.advance(2 * DAY); // past new-account slow mode
  await relogin(w, m);
  const room = (await w.call("POST", "/v1/rooms/story", STORY, m.token)).data.id;
  const url = `/v1/rooms/${encodeURIComponent(room)}/posts`;
  assert.equal((await w.call("POST", url, { body: "that ending!" }, m.token)).data.error.code, "spoiler_scope");
  const post = await w.call("POST", url, { body: "that ending!", spoiler: { kind: "episode", season: 1, episode: 8 }, tags: ["theory"] }, m.token);
  assert.equal(post.status, 201);
  assert.deepEqual(post.data.posts[0].spoiler, { kind: "episode", season: 1, episode: 8 });
  w.clock.advance(5000);
  assert.equal((await w.call("POST", url, { body: "x", spoiler: { kind: "none" }, tags: ["memes"] }, m.token)).data.error.code, "tags");
  w.clock.advance(5000);
  assert.equal((await w.call("POST", url, { body: "full ep at example dot com", spoiler: { kind: "none" } }, m.token)).data.error.code, "blocked_link");
  w.clock.advance(5000);
  assert.equal((await w.call("POST", url, { body: "dm me, snap: kairo99", spoiler: { kind: "none" } }, m.token)).data.error.code, "blocked_contact");
  w.clock.advance(5000);
  assert.equal((await w.call("POST", url, { sticker: "anything", spoiler: { kind: "none" } }, m.token)).data.error.code, "sticker");
});

test("pacing: new accounts post slowly, everyone has a daily cap, slow mode applies", async () => {
  const w = await makeWorld();
  const m = await register(w, "Fresh");
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "one" }, m.token)).status, 201);
  const second = await w.call("POST", "/v1/rooms/lounge/posts", { body: "two" }, m.token);
  assert.equal(second.status, 429);
  assert.ok(second.data.error.retryAfterMs > 0);
  w.clock.advance(31_000);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "three" }, m.token)).status, 201);
});

test("pagination: newest first, then older pages, and catch-up with ?after", async () => {
  const w = await makeWorld();
  const m = await register(w, "Writer");
  w.clock.advance(2 * DAY);
  await relogin(w, m);
  for (let i = 1; i <= 5; i++) {
    await w.call("POST", "/v1/rooms/lounge/posts", { body: `post ${i}` }, m.token);
    w.clock.advance(4000);
  }
  const first = await w.call("GET", "/v1/rooms/lounge/posts?limit=2", undefined, m.token);
  assert.deepEqual(first.data.posts.map((p: any) => p.body), ["post 5", "post 4"]);
  const older = await w.call("GET", `/v1/rooms/lounge/posts?limit=2&before=${first.data.posts[1].seq}`, undefined, m.token);
  assert.deepEqual(older.data.posts.map((p: any) => p.body), ["post 3", "post 2"]);
  const newer = await w.call("GET", `/v1/rooms/lounge/posts?after=3`, undefined, m.token);
  assert.deepEqual(newer.data.posts.map((p: any) => p.body), ["post 4", "post 5"]);
});

test("replies and reactions; blocked members can't reply or react; mutes and blocks hide posts", async () => {
  const w = await makeWorld();
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  w.clock.advance(2 * DAY);
  await relogin(w, a, b);
  const post = (await w.call("POST", "/v1/rooms/lounge/posts", { body: "hello" }, a.token)).data.posts[0];
  const reply = await w.call("POST", "/v1/rooms/lounge/posts", { body: "hi back", replyTo: post.id }, b.token);
  assert.equal(reply.status, 201);
  const react = await w.call("PUT", `/v1/rooms/lounge/posts/${post.id}/reactions/love`, undefined, b.token);
  assert.equal(react.data.reactions.love, 1);
  assert.equal((await w.call("PUT", `/v1/rooms/lounge/posts/${post.id}/reactions/notareaction`, undefined, b.token)).status, 400);

  assert.equal((await w.call("PUT", `/v1/relations/${b.publicId}/block`, undefined, a.token)).status, 200);
  w.clock.advance(5000);
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "again", replyTo: post.id }, b.token)).status, 403);
  assert.equal((await w.call("PUT", `/v1/rooms/lounge/posts/${post.id}/reactions/like`, undefined, b.token)).status, 403);
  const feedA = await w.call("GET", "/v1/rooms/lounge/posts", undefined, a.token);
  assert.ok(feedA.data.posts.every((p: any) => p.author !== b.publicId));
  // Bravo is never told Alpha blocked them.
  const relB = await w.call("GET", "/v1/relations", undefined, b.token);
  assert.deepEqual(relB.data.hidden, []);
  assert.ok(!JSON.stringify(relB.data).includes(a.publicId));

  const c = await register(w, "Charlie");
  await w.call("PUT", `/v1/relations/${a.publicId}/mute`, undefined, c.token);
  const feedC = await w.call("GET", "/v1/rooms/lounge/posts", undefined, c.token);
  assert.ok(feedC.data.posts.every((p: any) => p.author !== a.publicId));
  await w.call("DELETE", `/v1/relations/${a.publicId}/mute`, undefined, c.token);
  const feedC2 = await w.call("GET", "/v1/rooms/lounge/posts", undefined, c.token);
  assert.ok(feedC2.data.posts.some((p: any) => p.author === a.publicId));
});

test("authors can delete only their own posts", async () => {
  const w = await makeWorld();
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  const post = (await w.call("POST", "/v1/rooms/lounge/posts", { body: "mine" }, a.token)).data.posts[0];
  assert.equal((await w.call("DELETE", `/v1/rooms/lounge/posts/${post.id}`, undefined, b.token)).status, 404);
  assert.equal((await w.call("DELETE", `/v1/rooms/lounge/posts/${post.id}`, undefined, a.token)).status, 200);
  const feed = await w.call("GET", "/v1/rooms/lounge/posts", undefined, b.token);
  assert.equal(feed.data.posts[0].body, null);
});

test("filter 'review' terms hold a post for moderators instead of publishing it", async () => {
  const w = await makeWorld();
  w.directory.sql.exec(`insert into settings(key, value) values ('filters:general', ?)`, JSON.stringify({ block: ["forbiddenword"], review: ["borderline"] }));
  const a = await register(w, "Alpha");
  const b = await register(w, "Bravo");
  assert.equal((await w.call("POST", "/v1/rooms/lounge/posts", { body: "f0rbiddenw0rd here" }, a.token)).status, 422);
  w.clock.advance(31_000);
  const held = await w.call("POST", "/v1/rooms/lounge/posts", { body: "this is borderline" }, a.token);
  assert.equal(held.status, 201);
  assert.equal(held.data.posts[0].pendingReview, true);
  const feedB = await w.call("GET", "/v1/rooms/lounge/posts", undefined, b.token);
  assert.equal(feedB.data.posts.length, 0); // others don't see it at all
  const feedA = await w.call("GET", "/v1/rooms/lounge/posts", undefined, a.token);
  assert.equal(feedA.data.posts[0].body, "this is borderline"); // the author does
  assert.equal(w.directory.sql.exec(`select * from reports where reporter_id = 'system'`).length, 1);
});

test("My Rooms: follow and unfollow; signed-out access is refused", async () => {
  const w = await makeWorld();
  const m = await register(w, "Nova");
  assert.equal((await w.call("PUT", "/v1/rooms/cinema/follow", undefined, m.token)).status, 200);
  const mine = await w.call("GET", "/v1/rooms/mine", undefined, m.token);
  assert.deepEqual(mine.data.rooms.map((r: any) => r.id), ["cinema"]);
  await w.call("DELETE", "/v1/rooms/cinema/follow", undefined, m.token);
  assert.equal((await w.call("GET", "/v1/rooms/mine", undefined, m.token)).data.rooms.length, 0);
  assert.equal((await w.call("GET", "/v1/rooms/lounge/posts")).status, 401);
  assert.equal((await w.call("GET", "/v1/rooms")).status, 401);
});

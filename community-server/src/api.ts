// HTTP API. The same handler runs on Cloudflare (Directory and Rooms are Durable Objects) and in
// local tests (in-process objects on SQLite). Every rule is enforced here or in the objects,
// never only in the app.

import type { Directory, PublicProfile, RoomInfo, Session } from "./directory.ts";
import { ApiError, type CommunityConfig, DEFAULT_CONFIG, isPrivateChat } from "./lib/core.ts";
import { parseSpoilerScope } from "./lib/media.ts";
import type { EvidenceItem, NewPost, PostView, Room } from "./room.ts";
import type { PartyHub } from "./party.ts";
import type { ShareHub } from "./share.ts";
import { BUSY_LIMITS, type BusyHub, busyDevice, busyId, busyName, connectionOf } from "./busy.ts";
import { sha256Hex } from "./lib/crypto.ts";

type Methods<T> = { [K in keyof T]: T[K] extends (...args: infer A) => infer R ? (...args: A) => R : never };

/** How the API reaches the Directory and Rooms. Calls may cross into Durable Objects. */
export interface Backend {
  dir<K extends keyof Directory>(method: K, ...args: Parameters<Methods<Directory>[K]>): Promise<Awaited<ReturnType<Methods<Directory>[K]>>>;
  room<K extends keyof Room>(roomId: string, method: K, ...args: Parameters<Methods<Room>[K]>): Promise<Awaited<ReturnType<Methods<Room>[K]>>>;
  /** Party hub calls on "party:<id>" objects (playback state and live connections). */
  room<K extends keyof PartyHub & `party${string}`>(roomId: string, method: K, ...args: Parameters<Methods<PartyHub>[K]>): Promise<Awaited<ReturnType<Methods<PartyHub>[K]>>>;
  /** Screen sharing in private chats. */
  room<K extends keyof ShareHub & `share${"Now" | "Start" | "Posted" | "Stop"}`>(roomId: string, method: K, ...args: Parameters<Methods<ShareHub>[K]>): Promise<Awaited<ReturnType<Methods<ShareHub>[K]>>>;
  /** Which of your own devices is using a debrid service ("busy:<fingerprint>" objects). */
  room<K extends keyof BusyHub & `busy${string}`>(roomId: string, method: K, ...args: Parameters<Methods<BusyHub>[K]>): Promise<Awaited<ReturnType<Methods<BusyHub>[K]>>>;
  closeLive(roomId: string): Promise<void>;
  /** Closes one member's live connections in a room (account deleted or suspended). */
  closeLiveFor?(roomId: string, publicId: string): Promise<void>;
  verifyTurnstile(token: unknown): Promise<boolean>;
  /** Work the answer doesn't have to wait for. */
  later(work: Promise<unknown>): void;
  config: CommunityConfig;
}

const MAX_BODY = 16 * 1024;

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" },
  });
}

async function readBody(request: Request): Promise<Record<string, unknown>> {
  const text = await request.text();
  if (text.length > MAX_BODY) throw new ApiError(413, "too_large", "That request is too large.");
  if (!text) return {};
  try {
    const parsed = JSON.parse(text);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) throw new Error();
    return parsed as Record<string, unknown>;
  } catch {
    throw new ApiError(400, "bad_json", "Bad request.");
  }
}

function bearer(request: Request): string | null {
  const header = request.headers.get("authorization");
  return header && header.startsWith("Bearer ") ? header.slice(7).trim() : null;
}

async function withAuthors(backend: Backend, posts: PostView[]): Promise<{ posts: PostView[]; authors: PublicProfile[] }> {
  const authors = await backend.dir("publicProfiles", posts.map((p) => p.author));
  return { posts, authors };
}

async function openRoom(backend: Backend, session: Session, roomId: string): Promise<RoomInfo> {
  // Party chats ("party:<id>") are open to their members only.
  return backend.dir("openRoom", session, roomId);
}

function decodeSegment(segment: string): string {
  try {
    return decodeURIComponent(segment);
  } catch {
    throw new ApiError(400, "bad_path", "Bad request.");
  }
}

export async function handleApi(request: Request, backend: Backend): Promise<Response> {
  try {
    return await route(request, backend);
  } catch (error) {
    if (error instanceof ApiError) return json({ error: { code: error.code, message: error.message, ...(error.detail ?? {}) } }, error.status);
    // Never echo internal errors (they could contain private data).
    return json({ error: { code: "server", message: "Something went wrong. Please try again." } }, 500);
  }
}

async function route(request: Request, backend: Backend): Promise<Response> {
  const url = new URL(request.url);
  const parts = url.pathname.split("/").filter(Boolean).map(decodeSegment);
  const method = request.method;
  if (parts[0] !== "v1") throw new ApiError(404, "not_found", "Not found.");
  const path = parts.slice(1);
  const at = (...segments: string[]) => segments.length === path.length && segments.every((s, i) => s === "*" || s === path[i]);
  const config = backend.config;

  // ---------------------------------------------------------------- public (no account needed)
  if (method === "GET" && at("status")) return json({ ok: true, ...(await backend.dir("publicStatus")) });
  if (method === "GET" && at("config")) {
    const live = await backend.dir("publicConfig");
    return json({
      contact: config.contact,
      versions: config.versions, avatars: config.avatars, reactions: config.reactions, stickers: config.stickers,
      tags: live.tags, inviteOnly: live.inviteOnly, load: live.load, ageAssurance: live.ageAssurance, reportCategories: config.reportCategories,
      privateOnly: config.privateOnly, features: live.features, memberInvites: live.memberInvites,
      turnstileSiteKey: config.turnstileSiteKey,
      limits: { postChars: config.limits.postChars, noteChars: config.limits.noteChars, appealChars: config.limits.appealChars },
    });
  }
  if (method === "POST" && at("auth", "challenge")) {
    const body = await readBody(request);
    return json(await backend.dir("issueChallenge", String(body.purpose ?? "")));
  }
  if (method === "POST" && at("auth", "register")) {
    const body = await readBody(request);
    if (!(await backend.verifyTurnstile(body.turnstile))) throw new ApiError(403, "turnstile", "Please complete the check and try again.");
    return json(await backend.dir("register", body), 201);
  }
  if (method === "POST" && at("auth", "login")) return json(await backend.dir("login", await readBody(request)));
  if (method === "POST" && at("auth", "recover")) {
    const body = await readBody(request);
    if (!(await backend.verifyTurnstile(body.turnstile))) throw new ApiError(403, "turnstile", "Please complete the check and try again.");
    return json(await backend.dir("recover", body));
  }
  // Linked devices, TV side (not signed in yet): show a code, wait for the phone, then sign in.
  if (method === "POST" && at("link", "start")) return json(await backend.dir("startLink", await readBody(request)), 201);
  if (method === "GET" && at("link", "status")) return json(await backend.dir("linkStatus", url.searchParams.get("id") ?? ""));
  if (method === "GET" && at("handles", "available")) {
    return json(await backend.dir("handleAvailable", url.searchParams.get("handle") ?? ""));
  }

  // Your own devices sharing "this debrid service is in use". No account needed: the fingerprint is only known to them.
  if (method === "POST" && path[0] === "debrid" && path.length === 2) {
    const body = await readBody(request);
    const device = busyDevice(body.device);
    const ip = connectionOf(request.headers.get("cf-connecting-ip"));
    // the address itself is never kept: only a short mark that differs per service
    const net = async (id: string) => (await sha256Hex(`${id}|${ip}`)).slice(0, 16);
    if (path[1] === "check") {
      const ids = Array.isArray(body.ids) ? [...new Set(body.ids.map(busyId))] : [];
      if (!ids.length || ids.length > BUSY_LIMITS.ids) throw new ApiError(400, "bad_id", "Bad request.");
      return json({ services: Object.fromEntries(await Promise.all(ids.map(async (id) => [id, await backend.room(`busy:${id}`, "busyCheck", device, await net(id))]))) });
    }
    const id = busyId(body.id);
    if (path[1] === "playing") return json(await backend.room(`busy:${id}`, "busyPlaying", device, busyName(body.name), await net(id)));
    if (path[1] === "stopped") return json(await backend.room(`busy:${id}`, "busyStopped", device));
  }

  // ---------------------------------------------------------------- room content (one Directory call)
  const token = bearer(request);
  if (path[0] === "rooms" && path.length >= 3 && path[1] !== "story" && path[1] !== "mine") {
    return roomRoute(request, backend, url, path, method, token);
  }

  // ---------------------------------------------------------------- signed in
  const session = await backend.dir("authenticate", token);

  if (method === "POST" && at("auth", "logout")) {
    await backend.dir("logout", token!);
    return json({ ok: true });
  }
  if (method === "POST" && at("auth", "revoke-all")) {
    await backend.dir("revokeAll", session.accountId);
    return json({ ok: true });
  }
  if (method === "GET" && at("me")) return json(await backend.dir("me", session.accountId));
  // Linked devices, phone side: confirm and link a TV's code; list and unlink TVs.
  if (method === "POST" && at("link", "preview")) return json(await backend.dir("previewLink", session, (await readBody(request)).code));
  if (method === "POST" && at("link", "approve")) return json(await backend.dir("approveLink", session, (await readBody(request)).code));
  if (method === "GET" && at("devices")) return json(await backend.dir("devices", session));
  // "Send my extensions" to your own TV: the phone leaves a pack, the TV picks it up.
  if (method === "GET" && at("devices", "inbox")) return json(await backend.dir("deviceInbox", session));
  if (method === "DELETE" && at("devices", "inbox")) return json(await backend.dir("clearDeviceInbox", session));
  if (method === "POST" && at("devices", "*", "extensions")) {
    return json(await backend.dir("sendToDevice", session, path[1], (await readBody(request)).pack));
  }
  if (method === "DELETE" && at("devices", "*")) return json(await backend.dir("unlinkDevice", session, path[1]));
  if (method === "PATCH" && at("me")) {
    const body = await readBody(request);
    if (body.handle !== undefined) await backend.dir("rename", session, body.handle);
    if (body.avatar !== undefined) await backend.dir("setAvatar", session, body.avatar);
    return json(await backend.dir("me", session.accountId));
  }
  if (method === "POST" && at("me", "terms")) return json(await backend.dir("acceptTerms", session, (await readBody(request)).accepted));
  if (method === "DELETE" && at("me")) {
    const { rooms, wipe } = await backend.dir("deleteAccount", session);
    for (const roomId of wipe) await backend.room(roomId, "wipe");
    for (const roomId of rooms) {
      await backend.room(roomId, "purgeAuthor", session.publicId);
      await backend.closeLiveFor?.(roomId, session.publicId);
    }
    return json({ ok: true });
  }
  if (method === "GET" && at("me", "export")) {
    const data = await backend.dir("exportData", session);
    const messages: unknown[] = [];
    for (const roomId of (data.roomsPostedIn as string[]).slice(0, 100)) {
      messages.push({ room: roomId, ...(await backend.room(roomId, "exportAuthor", session.publicId)) });
    }
    return json({ ...data, messages });
  }
  if (method === "POST" && at("me", "mature")) return json(await backend.dir("confirmMature", session, await readBody(request)));
  if (method === "DELETE" && at("me", "mature")) return json(await backend.dir("leaveMature", session));
  if (method === "GET" && at("me", "actions")) return json({ actions: await backend.dir("myActions", session) });
  if (method === "POST" && at("appeals")) {
    const body = await readBody(request);
    await backend.dir("fileAppeal", session, body.actionId, body.text);
    return json({ ok: true }, 201);
  }

  // Rooms
  if (method === "GET" && at("rooms")) {
    const q = { kind: url.searchParams.get("kind") ?? undefined, q: url.searchParams.get("q") ?? undefined, area: url.searchParams.get("area") ?? undefined };
    return json({ rooms: await backend.dir("listRooms", session, q) });
  }
  if (method === "GET" && at("rooms", "mine")) return json({ rooms: await backend.dir("myRooms", session) });
  if (method === "POST" && at("rooms", "story")) return json(await backend.dir("ensureStoryRoom", session, await readBody(request)));
  if (method === "GET" && at("rooms", "*")) return json(await openRoom(backend, session, path[1]));
  // Watch Party (private, invite-only). Chat uses /v1/rooms/party:<id>/posts like any room.
  if (method === "POST" && at("parties")) {
    const created = await backend.dir("createParty", session, await readBody(request));
    const state = await backend.room(created.party.roomId as string, "partyInit", session.publicId, created.episode);
    return json({ party: created.party, code: created.code, state }, 201);
  }
  if (method === "POST" && at("parties", "join")) return json({ party: await backend.dir("joinParty", session, (await readBody(request)).code) });
  if (method === "GET" && at("parties")) return json({ parties: await backend.dir("myParties", session) });
  if (method === "GET" && at("parties", "invitations")) return json({ invitations: await backend.dir("partyInvitations", session) });
  if (method === "GET" && at("parties", "status")) return json({ parties: await backend.dir("partyStatuses", session, (url.searchParams.get("ids") ?? "").split(",").filter(Boolean)) });
  if (method === "POST" && at("parties", "*", "invite")) return json({ party: await backend.dir("inviteToParty", session, path[1], (await readBody(request)).members) });
  if (method === "POST" && at("parties", "*", "accept")) return json({ party: await backend.dir("answerPartyInvite", session, path[1], true) });
  if (method === "POST" && at("parties", "*", "decline")) return json(await backend.dir("answerPartyInvite", session, path[1], false));
  if (method === "GET" && at("parties", "*")) {
    const party = await backend.dir("partyInfo", session, path[1]);
    return json({ party, snapshot: await backend.room(party.roomId as string, "partySnapshot") });
  }
  if (method === "POST" && at("parties", "*", "leave")) {
    const result = await backend.dir("leaveParty", session, path[1]);
    const roomId = `party:${path[1]}`;
    await backend.room(roomId, "partyKick", session.publicId); // closes this member's live connections
    if (result.newHost) await backend.room(roomId, "partySetHost", result.newHost);
    if (result.ended) await backend.room(roomId, "partyEnd");
    return json({ ok: true });
  }
  if (method === "POST" && at("parties", "*", "host")) {
    const result = await backend.dir("partyHostAction", session, path[1], await readBody(request));
    const roomId = `party:${path[1]}`;
    if (typeof result.kicked === "string") await backend.room(roomId, "partyKick", result.kicked);
    if (typeof result.newHost === "string") await backend.room(roomId, "partySetHost", result.newHost);
    if (result.ended === true) await backend.room(roomId, "partyEnd");
    return json(result);
  }
  // Reports, blocks and mutes
  if (method === "POST" && (at("reports") || at("reports", "preview"))) {
    const body = await readBody(request);
    let target = typeof body.targetPublicId === "string" ? body.targetPublicId : null;
    let excerpt: string | null = null;
    let evidence: EvidenceItem[] | null = null;
    const roomId = typeof body.roomId === "string" ? body.roomId : null;
    const postId = typeof body.postId === "string" ? body.postId : null;
    if (roomId && postId) {
      // Members only; the server reads the messages itself (the reporter never supplies text).
      const context = await backend.dir("reportContext", session, roomId);
      const extra = Array.isArray(body.extra) ? body.extra.filter((x): x is string => typeof x === "string").slice(0, 9) : [];
      const snap = body.snapshot as Record<string, unknown> | undefined;
      // A run of messages is only included when the reporter explicitly authorized it.
      const snapshot = snap && snap.authorized === true && typeof snap.from === "string" && typeof snap.to === "string" ? { from: snap.from, to: snap.to } : null;
      evidence = await backend.room(roomId, "evidence", context.viewer, postId, extra, snapshot, 30);
      const reported = evidence.find((e) => e.reported);
      if (!reported) throw new ApiError(404, "post", "Message not found.");
      target = reported.author; // the author is taken from the server, not from the reporter
      excerpt = reported.text;
    }
    if (at("reports", "preview")) {
      // Exactly what moderators would receive. Nothing is stored.
      return json({ evidence: evidence ?? [], authors: evidence ? await backend.dir("publicProfiles", [...new Set(evidence.map((e) => e.author))]) : [] });
    }
    const result = await backend.dir("fileReport", session, { targetPublicId: target, roomId, postId, category: body.category, note: body.note }, excerpt, evidence);
    if (result.hideContent && roomId && postId) await backend.room(roomId, "holdForReview", postId);
    return json({ id: result.id }, 201);
  }
  if (method === "GET" && at("relations")) {
    const relations = await backend.dir("relations", session);
    // Only what this member chose themselves. Who blocked them is never revealed.
    return json({ hidden: await backend.dir("publicProfiles", relations.hidden), blocked: relations.blocked });
  }
  if ((method === "PUT" || method === "DELETE") && at("relations", "*", "*")) {
    await backend.dir("setBlock", session, path[1], path[2], method === "PUT");
    return json({ ok: true });
  }

  // ---------------------------------------------------------------- friends (private; checked on the server)
  if (method === "GET" && at("friends")) return json(await backend.dir("friendsOverview", session));
  if (method === "POST" && at("friends", "code")) return json(await backend.dir("rotateFriendCode", session));
  if (method === "POST" && at("friends", "lookup")) return json(await backend.dir("lookupFriendCode", session, (await readBody(request)).code));
  if (method === "POST" && at("friends", "requests")) return json(await backend.dir("sendFriendRequest", session, (await readBody(request)).code), 201);
  if (method === "POST" && at("friends", "requests", "*", "accept")) return json(await backend.dir("answerFriendRequest", session, path[2], true));
  if (method === "POST" && at("friends", "requests", "*", "decline")) return json(await backend.dir("answerFriendRequest", session, path[2], false));
  if (method === "DELETE" && at("friends", "requests", "*")) {
    await backend.dir("cancelFriendRequest", session, path[2]);
    return json({ ok: true });
  }
  if (method === "DELETE" && at("friends", "*")) {
    await backend.dir("removeFriend", session, path[1]);
    return json({ ok: true });
  }
  if (method === "GET" && at("me", "privacy")) return json(await backend.dir("privacySettings", session));
  if (method === "PUT" && at("me", "privacy")) return json(await backend.dir("setPrivacy", session, await readBody(request)));
  if (method === "PUT" && at("me", "watching")) return json(await backend.dir("setWatching", session, await readBody(request)));
  if (method === "PUT" && at("me", "presence")) return json(await backend.dir("setPresence", session, (await readBody(request)).visible));
  // Notifications while the app is closed: the server's public key, this phone's address, and forgetting it again.
  if (method === "GET" && at("push")) return json(await backend.dir("pushKey"));
  if (method === "PUT" && at("push")) return json(await backend.dir("savePush", session, await readBody(request)));
  if (method === "DELETE" && at("push")) return json(await backend.dir("dropPush", session, (await readBody(request)).endpoint));
  if (method === "GET" && at("unread")) return json(await backend.dir("socialUnread", session));

  // ---------------------------------------------------------------- private conversations
  if (method === "GET" && at("conversations")) return json({ conversations: await backend.dir("listConversations", session) });
  if (method === "POST" && at("conversations")) return json(await backend.dir("createConversation", session, await readBody(request)), 201);
  if (path[0] === "conversations" && path.length >= 2) {
    const id = path[1];
    if (method === "GET" && at("conversations", "*")) return json(await backend.dir("conversationInfo", session, id));
    if (method === "PATCH" && at("conversations", "*")) return json(await backend.dir("updateConversation", session, id, await readBody(request)));
    if ((method === "DELETE" && at("conversations", "*")) || (method === "POST" && at("conversations", "*", "leave"))) {
      const result = method === "DELETE" ? await backend.dir("deleteConversation", session, id) : await backend.dir("leaveConversation", session, id);
      if (result.deleted) await backend.room(id, "wipe");
      else await backend.closeLiveFor?.(id, session.publicId);
      return json({ ok: true, deleted: result.deleted });
    }
    if (method === "POST" && at("conversations", "*", "members")) return json(await backend.dir("addConversationMembers", session, id, (await readBody(request)).members));
    if (method === "DELETE" && at("conversations", "*", "members", "*")) {
      const info = await backend.dir("removeConversationMember", session, id, path[3]);
      await backend.closeLiveFor?.(id, path[3]); // their live updates stop at once
      return json(info);
    }
    if (method === "PUT" && at("conversations", "*", "members", "*", "role")) return json(await backend.dir("setConversationRole", session, id, path[3], (await readBody(request)).role));
    if (method === "PUT" && at("conversations", "*", "read")) {
      await backend.dir("markConversationRead", session, id);
      return json({ ok: true });
    }
    if (method === "PUT" && at("conversations", "*", "mute")) {
      await backend.dir("muteConversation", session, id, (await readBody(request)).on);
      return json({ ok: true });
    }
    if ((method === "PUT" || method === "DELETE") && at("conversations", "*", "pins", "*")) {
      if (method === "PUT") {
        const { viewer } = await backend.dir("roomContext", token, id);
        const found = await backend.room(id, "pick", viewer, [path[3]]);
        if (!found.length || found[0].removed) throw new ApiError(404, "post", "Message not found.");
      }
      return json({ pins: await backend.dir("setPin", session, id, path[3], method === "PUT") });
    }
    if (method === "PUT" && at("conversations", "*", "reading")) return json(await backend.dir("setReadingStatus", session, id, await readBody(request)));
    if (method === "POST" && at("conversations", "*", "reading")) return json(await backend.dir("readingControl", session, id, (await readBody(request)).action));
  }

  // ---------------------------------------------------------------- staff security (passkeys verified by the server)
  if (method === "POST" && at("staff", "passkey", "options")) return json(await backend.dir("passkeyOptions", session, await readBody(request)));
  if (method === "POST" && at("owner", "claim")) return json(await backend.dir("claimOwner", session, await readBody(request)));
  if (method === "POST" && at("staff", "enroll")) {
    await backend.dir("enrollModerator", session, await readBody(request));
    return json({ ok: true });
  }
  if (method === "GET" && at("staff", "passkeys")) return json({ passkeys: await backend.dir("listPasskeys", session) });
  if (method === "POST" && at("staff", "passkeys")) return json({ passkeys: await backend.dir("addPasskey", session, await readBody(request)) });
  if (method === "DELETE" && at("staff", "passkeys", "*")) return json({ passkeys: await backend.dir("removePasskey", session, path[2]) });
  if (method === "POST" && at("mod", "step-up")) return json(await backend.dir("stepUp", session, token!, await readBody(request)));
  if (method === "GET" && at("staff", "inbox")) return json(await backend.dir("inbox", session));
  if (method === "POST" && at("staff", "inbox", "read")) {
    await backend.dir("markInboxRead", session, (await readBody(request)).ids);
    return json({ ok: true });
  }
  if (method === "PUT" && at("staff", "inbox", "prefs")) return json({ prefs: await backend.dir("setNotifyPrefs", session, await readBody(request)) });
  // Owner recovery: start (any account, with the offline code), status, finish after the wait, cancel.
  if (method === "POST" && at("owner", "recovery")) return json(await backend.dir("startOwnerRecovery", session, (await readBody(request)).code), 202);
  if (method === "GET" && at("owner", "recovery")) return json(await backend.dir("ownerRecoveryStatus", session));
  if (method === "POST" && at("owner", "recovery", "complete")) return json(await backend.dir("completeOwnerRecovery", session, await readBody(request)));
  if (method === "DELETE" && at("owner", "recovery")) {
    await backend.dir("cancelOwnerRecoveryByOwner", session);
    return json({ ok: true });
  }
  if (method === "POST" && at("owner", "recovery-code")) return json({ ownerRecoveryCode: await backend.dir("regenerateOwnerRecoveryCode", session) });
  if (path[0] === "mod") {
    if (method === "GET" && at("mod", "overview")) return json(await backend.dir("overview", session));
    if (method === "GET" && at("mod", "reports")) return json({ reports: await backend.dir("listReports", session, url.searchParams.get("status") ?? "open") });
    if (method === "GET" && at("mod", "reports", "*")) return json(await backend.dir("reportDetail", session, path[2]));
    if (method === "POST" && at("mod", "reports", "*", "decision")) {
      const result = await backend.dir("decideReport", session, path[2], await readBody(request));
      if (result.removePost && result.roomId && result.postId) {
        await backend.room(result.roomId as string, "remove", result.postId as string, "Community rules");
      }
      return json({ ok: true, actionId: result.actionId ?? null, escalated: result.escalated === true });
    }
    if (method === "GET" && at("mod", "members")) return json({ members: await backend.dir("memberSearch", session, url.searchParams.get("q")) });
    if (method === "GET" && at("mod", "members", "*")) return json(await backend.dir("memberDetail", session, path[2]));
    if (method === "POST" && at("mod", "members", "*", "action")) return json(await backend.dir("actOnMember", session, path[2], await readBody(request)));
    if (method === "PUT" && at("mod", "members", "*", "role")) {
      const body = await readBody(request);
      return json(await backend.dir("setRole", session, path[2], body.role, typeof body.reason === "string" ? body.reason : undefined));
    }
    if (method === "DELETE" && at("mod", "members", "*", "passkeys")) return json(await backend.dir("resetPasskeys", session, path[2]));
    if (method === "POST" && at("mod", "members", "*", "hold")) {
      await backend.dir("placeHold", session, path[2], await readBody(request));
      return json({ ok: true }, 201);
    }
    if (method === "GET" && at("mod", "holds")) return json({ holds: await backend.dir("listHolds", session) });
    if (method === "DELETE" && at("mod", "holds", "*")) {
      await backend.dir("releaseHold", session, path[2]);
      return json({ ok: true });
    }
    if (method === "GET" && at("mod", "staff")) return json({ staff: await backend.dir("staffList", session) });
    if (method === "GET" && at("mod", "invites")) return json({ invites: await backend.dir("listInvites", session) });
    if (method === "POST" && at("mod", "invites")) return json(await backend.dir("createInvite", session, await readBody(request)), 201);
    if (method === "DELETE" && at("mod", "invites", "*")) {
      await backend.dir("revokeInvite", session, path[2]);
      return json({ ok: true });
    }
    if (method === "PUT" && at("mod", "invite-only")) {
      await backend.dir("setInviteOnly", session, (await readBody(request)).on);
      return json({ ok: true });
    }
    if (method === "GET" && at("mod", "tags")) {
      await backend.dir("requireModerator", session);
      return json({ tags: await backend.dir("allTags") });
    }
    if (method === "PUT" && at("mod", "tags", "*")) return json({ tags: await backend.dir("setTags", session, path[2], (await readBody(request)).tags) });
    if (method === "PUT" && at("mod", "age-assurance")) return json(await backend.dir("setAgeAssurance", session, await readBody(request)));
    if (method === "POST" && at("mod", "parties", "*", "end")) {
      const reason = (await readBody(request)).reason;
      await backend.dir("staffEndParty", session, path[2], typeof reason === "string" ? reason : undefined);
      await backend.room(`party:${path[2]}`, "partyEnd");
      return json({ ok: true });
    }
    if (method === "GET" && at("mod", "hate-terms")) return json(await backend.dir("getHateTerms", session));
    if (method === "PUT" && at("mod", "hate-terms")) return json(await backend.dir("setHateTerms", session, await readBody(request)));
    if (method === "POST" && at("mod", "hate-terms", "test")) return json(await backend.dir("testHate", session, (await readBody(request)).text));
    if (method === "GET" && at("mod", "infrastructure")) return json(await backend.dir("infrastructure", session));
    if (method === "PUT" && at("mod", "capacity")) {
      const mode = (await readBody(request)).mode;
      await backend.dir("setLoadOverride", session, mode === undefined ? null : mode);
      return json({ ok: true });
    }
    if (method === "GET" && at("mod", "appeals")) return json({ appeals: await backend.dir("listAppeals", session) });
    if (method === "POST" && at("mod", "appeals", "*", "decision")) {
      await backend.dir("decideAppeal", session, path[2], await readBody(request));
      return json({ ok: true });
    }
    if (method === "GET" && at("mod", "filters")) return json(await backend.dir("getFilters", session));
    if (method === "PUT" && at("mod", "filters", "*")) {
      await backend.dir("setFilters", session, path[2], await readBody(request));
      return json({ ok: true });
    }
    if (method === "PUT" && at("mod", "features")) return json({ features: await backend.dir("setFeatures", session, await readBody(request)) });
    if (method === "PUT" && at("mod", "member-invites")) return json({ memberInvites: await backend.dir("setMemberInvites", session, (await readBody(request)).count) });
    // Public-room tools: never for private chats (404, not just a hidden button).
    if (at("mod", "rooms", "*") || at("mod", "rooms", "*", "posts", "*", "approve") || at("mod", "rooms", "*", "posts", "*", "remove")) {
      if (isPrivateChat(path[2])) throw new ApiError(404, "not_found", "Not found.");
      await backend.dir("room", path[2]);
    }
    if (method === "PUT" && at("mod", "rooms", "*")) return json(await backend.dir("setRoomControls", session, path[2], await readBody(request)));
    if (method === "POST" && at("mod", "rooms", "*", "posts", "*", "approve")) {
      await backend.dir("requireModerator", session);
      await backend.room(path[2], "approve", path[4]);
      await backend.dir("audit", await backend.dir("actorOf", session), "post:approve", `${path[2]}/${path[4]}`, "Held post approved");
      return json({ ok: true });
    }
    if (method === "POST" && at("mod", "rooms", "*", "posts", "*", "remove")) {
      await backend.dir("requireModerator", session);
      const body = await readBody(request);
      await backend.room(path[2], "remove", path[4], typeof body.reason === "string" ? body.reason : "Community rules");
      await backend.dir("audit", await backend.dir("actorOf", session), "post:remove", `${path[2]}/${path[4]}`, typeof body.reason === "string" ? body.reason : "Community rules");
      return json({ ok: true });
    }
    if (method === "POST" && at("mod", "emergency")) {
      const body = await readBody(request);
      const rooms = body.on === true ? await backend.dir("recentRoomIds") : [];
      await backend.dir("setEmergency", session, body.on, body.confirm, typeof body.reason === "string" ? body.reason : undefined);
      for (const roomId of rooms) await backend.closeLive(roomId);
      return json({ ok: true });
    }
    if (method === "GET" && at("mod", "audit")) return json({ entries: await backend.dir("auditEntries", session, url.searchParams.get("target") ?? undefined) });
    if (method === "GET" && at("mod", "audit", "verify")) {
      const from = Number(url.searchParams.get("from") ?? "1");
      const limit = Number(url.searchParams.get("limit") ?? "300");
      return json(await backend.dir("verifyAudit", session, Number.isFinite(from) ? from : 1, Number.isFinite(limit) ? limit : 300));
    }
  }
  throw new ApiError(404, "not_found", "Not found.");
}

async function roomRoute(request: Request, backend: Backend, url: URL, path: string[], method: string, token: string | null): Promise<Response> {
  const at = (...segments: string[]) => segments.length === path.length && segments.every((s, i) => s === "*" || s === path[i]);
  const config = backend.config;
  if ((method === "PUT" || method === "DELETE") && at("rooms", "*", "follow")) {
    const session = await backend.dir("authenticate", token);
    await backend.dir("follow", session, path[1], method === "PUT");
    return json({ ok: true });
  }
  const { session, room, viewer } = await backend.dir("roomContext", token, path[1]);
  if (method === "GET" && at("rooms", "*", "posts")) {
    const ids = url.searchParams.get("ids");
    if (ids) return json(await withAuthors(backend, await backend.room(room.id, "pick", viewer, ids.split(",").slice(0, 30))));
    const num = (k: string) => (url.searchParams.get(k) ? Number(url.searchParams.get(k)) : undefined);
    const posts = await backend.room(room.id, "list", viewer, { before: num("before"), after: num("after"), limit: num("limit") ?? config.limits.pageSize });
    return json(await withAuthors(backend, posts));
  }
  // Screen sharing (private chats only): the server announces it and introduces the phones; it never carries the picture.
  if (path.length === 3 && path[2] === "share") {
    if (!room.id.startsWith("conv:")) throw new ApiError(404, "not_found", "Not found.");
    if (method === "GET") return json({ share: await backend.room(room.id, "shareNow") });
    if (method === "POST") {
      const body = await readBody(request);
      const sound = body.sound === true;
      const spoiler = parseSpoilerScope({ kind: "none" }, room.kind === "story");
      const show = body.show === undefined || body.show === null ? null : await backend.dir("shareCard", session, body.show);
      const prepared = await backend.dir("preparePost", session, room, "", true, []);
      const started = await backend.room(room.id, "shareStart", session.publicId, sound);
      if (started.replaced) await backend.room(room.id, "finishShare", started.replaced.postId, started.replaced.minutes);
      // which show it is, when one was picked first (checked like every shared title: public facts only)
      const card = { kind: "screen" as const, titles: show?.titles ?? [], ...(show?.place ?? {}), shareId: started.id, sound };
      const post: NewPost = { author: session.publicId, body: "", replyTo: null, tags: [], spoiler, sticker: null, review: false, card };
      const created = await backend.room(room.id, "create", viewer, post);
      await backend.room(room.id, "sharePosted", started.id, created.id);
      backend.later(backend.dir("pushPost", session, room.id, { id: created.id, text: "", sticker: false, spoiler: false, card: { kind: "screen", title: card.titles[0]?.title ?? null } }));
      return json({ id: started.id, posts: [created], authors: [prepared.me] }, 201);
    }
    if (method === "DELETE") {
      const over = await backend.room(room.id, "shareStop", session.publicId, url.searchParams.get("id") ?? "");
      if (over) await backend.room(room.id, "finishShare", over.postId, over.minutes);
      return json({ ok: true });
    }
  }
  if (method === "POST" && at("rooms", "*", "posts")) {
    const body = await readBody(request);
    const sticker = body.sticker ?? null;
    if (sticker !== null && !(typeof sticker === "string" && config.stickers.includes(sticker))) throw new ApiError(400, "sticker", "That sticker isn't available.");
    const spoiler = parseSpoilerScope(body.spoiler, room.kind === "story");
    // Title cards: private chats only, metadata only.
    const card = body.card !== undefined && body.card !== null
      ? (isPrivateChat(room.id) ? await backend.dir("titleCard", session, body.card) : (() => { throw new ApiError(400, "card", "Titles can be shared in private chats."); })())
      : null;
    const prepared = await backend.dir("preparePost", session, room, body.body, sticker !== null || card !== null, body.tags ?? []);
    const post: NewPost = {
      author: session.publicId, body: prepared.text, replyTo: typeof body.replyTo === "string" ? body.replyTo : null,
      tags: prepared.tags, spoiler, sticker: sticker as string | null, review: prepared.review, card,
    };
    const created = await backend.room(room.id, "create", viewer, post);
    if (prepared.review) await backend.dir("systemReport", room.id, created.id, session.publicId, "filter term", prepared.text);
    // an invitation to a party already told them by itself
    if (room.id.startsWith("conv:") && card?.kind !== "party") {
      backend.later(backend.dir("pushPost", session, room.id, { id: created.id, text: prepared.text, sticker: sticker !== null, spoiler: spoiler.kind !== "none", card: card ? { kind: card.kind, title: card.titles[0]?.title ?? null } : null }));
    }
    return json({ posts: [created], authors: [prepared.me] }, 201);
  }
  if ((method === "PUT" || method === "DELETE") && at("rooms", "*", "posts", "*", "reactions", "*")) {
    await backend.dir("requireWritable", session);
    if (!config.reactions.includes(path[5])) throw new ApiError(400, "reaction", "Unknown reaction.");
    return json(await backend.room(room.id, "react", viewer, path[3], path[5], method === "PUT"));
  }
  if (method === "DELETE" && at("rooms", "*", "posts", "*")) {
    await backend.room(room.id, "deleteOwn", viewer, path[3]);
    return json({ ok: true });
  }
  throw new ApiError(404, "not_found", "Not found.");
}

export { DEFAULT_CONFIG };

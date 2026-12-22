// One Room object per room: its posts, replies and reactions. Authors are stored only as
// random public ids; handles are looked up at read time, so a rename never reveals an old name.
// The Worker has already authenticated the caller and checked access before calling in here.

import { ApiError, type Clock, type Sql } from "./lib/core.ts";
import { randomId } from "./lib/crypto.ts";
import type { SpoilerScope } from "./lib/media.ts";
import { ROOM_SCHEMA } from "./schema.ts";

type Row = Record<string, unknown>;

export interface Viewer {
  publicId: string | null;
  /** Members this viewer blocked or muted: their posts are left out for this viewer. */
  hidden: string[];
  /** Members who blocked this viewer: the viewer can't reply to or react to them. */
  blockedBy: string[];
  moderator: boolean;
}

export interface PostView {
  id: string;
  seq: number;
  author: string;
  body: string | null;
  replyTo: string | null;
  tags: string[];
  spoiler: SpoilerScope;
  sticker: string | null;
  createdAt: number;
  reactions: Record<string, number>;
  mine: string[];
  /** Set when removed: the text is gone and only the reason shows. */
  removed: string | null;
  /** Held for moderator review: only the author and moderators see the text. */
  pendingReview: boolean;
  /** Shared titles (metadata only: no links, files or sources). */
  card: TitleCard | null;
}

/** A shared or recommended title (or several). Artwork is looked up by each app from public catalogs. */
export interface TitleCard {
  kind: "share" | "recommend" | "extensions" | "party" | "screen";
  titles: { format: string; title: string; author: string | null; year: number | null; mediaKey: string | null }[];
  /** kind "extensions" only: a friend's extension list, packed on their phone (repository addresses and plugin names). */
  pack?: string;
  /** kind "screen" only: a screen share in this chat; [minutes] once it's over. */
  shareId?: string;
  sound?: boolean;
  minutes?: number;
  /** kind "party" only: an invitation to the sender's Watch Party (the title is the party's). */
  partyId?: string;
  season?: number;
  episode?: number;
  scheduledAt?: number | null;
}

/** One message exactly as the reporter could see it, copied into a report. */
export interface EvidenceItem {
  id: string;
  seq: number;
  author: string;
  at: number;
  text: string | null;
  sticker: string | null;
  replyTo: string | null;
  spoiler: SpoilerScope;
  removed: string | null;
  /** The message the report is about (the rest are extra context the reporter chose). */
  reported: boolean;
}

export interface NewPost {
  author: string;
  body: string;
  replyTo: string | null;
  tags: string[];
  spoiler: SpoilerScope;
  sticker: string | null;
  review: boolean;
  card?: TitleCard | null;
}

export class Room {
  readonly sql: Sql;
  readonly clock: Clock;

  constructor(sql: Sql, clock: Clock) {
    this.sql = sql;
    this.clock = clock;
    for (const statement of ROOM_SCHEMA) this.sql.exec(statement);
  }

  private nextSeq(): number {
    const row = this.sql.exec<Row>(`select coalesce(max(seq), 0) + 1 as n from posts`)[0];
    return Number(row.n);
  }

  private view(r: Row, viewer: Viewer): PostView {
    const id = r.id as string;
    const counts = this.sql.exec<Row>(`select reaction, count(*) as n from reactions where post_id = ? group by reaction`, id);
    const mine = viewer.publicId
      ? this.sql.exec<Row>(`select reaction from reactions where post_id = ? and public_id = ?`, id, viewer.publicId).map((x) => x.reaction as string)
      : [];
    const removed = (r.removed as string | null) ?? null;
    const pending = Number(r.pending_review) === 1;
    const canSeePending = viewer.moderator || viewer.publicId === r.author;
    return {
      id,
      seq: Number(r.seq),
      author: r.author as string,
      body: removed || (pending && !canSeePending) ? null : (r.body as string),
      replyTo: (r.reply_to as string | null) ?? null,
      tags: JSON.parse(r.tags as string) as string[],
      spoiler: JSON.parse(r.spoiler as string) as SpoilerScope,
      sticker: (r.sticker as string | null) ?? null,
      createdAt: Number(r.created_at),
      reactions: Object.fromEntries(counts.map((c) => [c.reaction as string, Number(c.n)])),
      mine,
      removed,
      pendingReview: pending,
      card: removed || (pending && !canSeePending) || r.card == null ? null : (JSON.parse(r.card as string) as TitleCard),
    };
  }

  /** Newest first. `before` pages backwards; `after` fetches anything newer (catch-up after reconnect). */
  list(viewer: Viewer, opts: { before?: number; after?: number; limit: number }): PostView[] {
    const limit = Math.max(1, Math.min(opts.limit, 100));
    const hidden = viewer.hidden.length ? ` and author not in (${viewer.hidden.map(() => "?").join(",")})` : "";
    // Posts held for review stay out of everyone else's feed entirely.
    const pending = viewer.moderator ? "" : ` and (pending_review = 0 or author = ?)`;
    const params: unknown[] = [...viewer.hidden];
    if (!viewer.moderator) params.push(viewer.publicId ?? "");
    let range = "";
    if (opts.after !== undefined) {
      range = ` and seq > ?`;
      params.push(opts.after);
    } else if (opts.before !== undefined) {
      range = ` and seq < ?`;
      params.push(opts.before);
    }
    const order = opts.after !== undefined ? "asc" : "desc";
    const rows = this.sql.exec<Row>(`select * from posts where 1 = 1${hidden}${pending}${range} order by seq ${order} limit ${limit}`, ...params);
    return rows.map((r) => this.view(r, viewer));
  }

  /** Specific messages (pins, reply targets), with the same filters as the feed. */
  pick(viewer: Viewer, ids: string[]): PostView[] {
    const out: PostView[] = [];
    for (const id of ids.slice(0, 30)) {
      const r = this.get(id);
      if (!r || viewer.hidden.includes(r.author as string)) continue;
      if (Number(r.pending_review) === 1 && !viewer.moderator && r.author !== viewer.publicId) continue;
      out.push(this.view(r, viewer));
    }
    return out;
  }

  /** Newest message time (null when empty). */
  newest(): number | null {
    const row = this.sql.exec<Row>(`select max(created_at) as t from posts`)[0];
    return row && row.t != null ? Number(row.t) : null;
  }

  /** Deletes everything in this chat (chat deleted, or a Story Room idle for a year). */
  wipe(): void {
    this.sql.exec(`delete from reactions`);
    this.sql.exec(`delete from posts`);
  }

  get(postId: string): Row | undefined {
    return this.sql.exec<Row>(`select * from posts where id = ?`, postId)[0];
  }

  create(viewer: Viewer, post: NewPost): PostView {
    if (post.replyTo) {
      const parent = this.get(post.replyTo);
      if (!parent || parent.removed) throw new ApiError(404, "reply", "That message is no longer available.");
      if (viewer.blockedBy.includes(parent.author as string)) throw new ApiError(403, "blocked", "You can't reply to this member.");
    }
    const id = randomId();
    this.sql.exec(
      `insert into posts(id, seq, author, body, reply_to, tags, spoiler, sticker, created_at, pending_review, card) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id, this.nextSeq(), post.author, post.body, post.replyTo, JSON.stringify(post.tags), JSON.stringify(post.spoiler), post.sticker,
      this.clock.now(), post.review ? 1 : 0, post.card ? JSON.stringify(post.card) : null,
    );
    return this.view(this.get(id)!, viewer);
  }

  /** A screen share is over: its card says how long it ran. */
  finishShare(postId: string, minutes: number): void {
    const row = this.get(postId);
    if (!row || row.card == null) return;
    const card = JSON.parse(row.card as string) as TitleCard;
    if (card.kind === "screen") this.sql.exec(`update posts set card = ? where id = ?`, JSON.stringify({ ...card, minutes }), postId);
  }

  react(viewer: Viewer, postId: string, reaction: string, on: boolean): PostView {
    const post = this.get(postId);
    if (!post || post.removed) throw new ApiError(404, "post", "That message is no longer available.");
    if (viewer.blockedBy.includes(post.author as string)) throw new ApiError(403, "blocked", "You can't react to this member.");
    if (on) this.sql.exec(`insert or ignore into reactions(post_id, public_id, reaction) values (?, ?, ?)`, postId, viewer.publicId, reaction);
    else this.sql.exec(`delete from reactions where post_id = ? and public_id = ? and reaction = ?`, postId, viewer.publicId, reaction);
    return this.view(this.get(postId)!, viewer);
  }

  /** The author removes their own post. */
  deleteOwn(viewer: Viewer, postId: string): void {
    const post = this.get(postId);
    if (!post || post.author !== viewer.publicId) throw new ApiError(404, "post", "Message not found.");
    this.sql.exec(`update posts set body = null, removed = 'deleted by author' where id = ?`, postId);
    this.sql.exec(`delete from reactions where post_id = ?`, postId);
  }

  /** Moderator removal: text deleted, only the reason remains. */
  remove(postId: string, reason: string): void {
    this.sql.exec(`update posts set body = null, removed = ? where id = ?`, `removed: ${reason.slice(0, 80)}`, postId);
    this.sql.exec(`delete from reactions where post_id = ?`, postId);
  }

  holdForReview(postId: string): void {
    this.sql.exec(`update posts set pending_review = 1 where id = ? and removed is null`, postId);
  }

  approve(postId: string): void {
    this.sql.exec(`update posts set pending_review = 0 where id = ?`, postId);
  }

  /** Account deletion: every post by this author loses its text; their reactions disappear. */
  purgeAuthor(publicId: string): void {
    this.sql.exec(`update posts set body = null, removed = 'deleted account' where author = ?`, publicId);
    this.sql.exec(`delete from reactions where public_id = ?`, publicId);
  }

  /** Retention: removes messages (and their reactions) older than the cutoff. Returns how many. */
  prune(before: number, max = 1000): { removed: number; more: boolean } {
    const ids = this.sql.exec<Row>(`select id from posts where created_at < ? order by created_at asc limit ?`, before, max + 1).map((r) => r.id as string);
    const chunk = ids.slice(0, max);
    for (const id of chunk) {
      this.sql.exec(`delete from reactions where post_id = ?`, id);
      this.sql.exec(`delete from posts where id = ?`, id);
    }
    return { removed: chunk.length, more: ids.length > max };
  }

  /** Oldest remaining message time (null when empty): used to schedule the next cleanup. */
  oldest(): number | null {
    const row = this.sql.exec<Row>(`select min(created_at) as t from posts`)[0];
    return row && row.t != null ? Number(row.t) : null;
  }

  /** The member's own messages and reactions in this room, for their data export. */
  exportAuthor(publicId: string): { posts: Record<string, unknown>[]; reactions: Record<string, unknown>[] } {
    const posts = this.sql.exec<Row>(`select id, body, reply_to, tags, spoiler, sticker, card, created_at, removed from posts where author = ? order by seq asc limit 5000`, publicId);
    const reactions = this.sql.exec<Row>(`select post_id, reaction from reactions where public_id = ? limit 5000`, publicId);
    return {
      posts: posts.map((r) => ({
        id: r.id, at: r.created_at, text: r.body ?? null, replyTo: r.reply_to ?? null, tags: JSON.parse(r.tags as string),
        spoiler: JSON.parse(r.spoiler as string), sticker: r.sticker ?? null, card: r.card ? JSON.parse(r.card as string) : null, removed: r.removed ?? null,
      })),
      reactions: reactions.map((r) => ({ post: r.post_id, reaction: r.reaction })),
    };
  }

  /**
   * Evidence for a report, read by the server (the reporter can't supply text): the reported
   * message, any extra messages the reporter picked, and (only when the reporter explicitly
   * authorized it) a capped run of messages between two they chose. Nothing around them is added.
   */
  evidence(viewer: Viewer, reportedId: string, extra: string[], snapshot: { from: string; to: string } | null, cap: number): EvidenceItem[] {
    // Messages the reporter picked by id were delivered to them (ids are random and only reach
    // people who received the message), even if they later muted the author or it was held.
    // A snapshot range only includes what was in the reporter's own feed.
    const visible = (r: Row | undefined): r is Row =>
      !!r && !viewer.hidden.includes(r.author as string) && (Number(r.pending_review) === 0 || r.author === viewer.publicId);
    const picked = new Map<string, Row>();
    const reported = this.get(reportedId);
    if (!reported) return [];
    picked.set(reportedId, reported);
    for (const id of extra) {
      const r = this.get(id);
      if (r) picked.set(id, r);
    }
    if (snapshot) {
      const a = this.get(snapshot.from);
      const b = this.get(snapshot.to);
      if (a && b) {
        const lo = Math.min(Number(a.seq), Number(b.seq));
        const hi = Math.max(Number(a.seq), Number(b.seq));
        for (const r of this.sql.exec<Row>(`select * from posts where seq >= ? and seq <= ? order by seq asc limit ?`, lo, hi, cap)) {
          if (visible(r)) picked.set(r.id as string, r);
        }
      }
    }
    return [...picked.values()]
      .sort((x, y) => Number(x.seq) - Number(y.seq))
      .map((r) => {
        const removed = (r.removed as string | null) ?? null;
        return {
          id: r.id as string, seq: Number(r.seq), author: r.author as string, at: Number(r.created_at),
          text: removed ? null : ((r.body as string | null) ?? null), sticker: (r.sticker as string | null) ?? null,
          replyTo: (r.reply_to as string | null) ?? null, spoiler: JSON.parse(r.spoiler as string) as SpoilerScope,
          removed, reported: r.id === reportedId,
        };
      });
  }

  /** Text excerpt for a report, captured by the server (the reporter can't supply it). */
  excerpt(postId: string): { author: string; text: string | null } | null {
    const post = this.get(postId);
    return post ? { author: post.author as string, text: (post.body as string | null) ?? null } : null;
  }
}

// "Real-Debrid is playing on Living room TV" (owner decision, Dec 22): your own devices tell each other which debrid
// service is in use, so a second device picks another one. The id is a fingerprint the devices work out themselves;
// no key, title, address or account is sent or kept. A note lasts a few minutes unless the player renews it.

import { ApiError, type Clock, type Sql } from "./lib/core.ts";

export const BUSY_LIMITS = { forMs: 150_000, devices: 12, nameChars: 40, ids: 4 };

export interface BusyView {
  /** A device on another internet connection is playing with it. */
  away: string | null;
  /** A device on the same internet connection is (allowed by every service). */
  here: string | null;
}

type Row = { name: string; net: string };

export class BusyHub {
  private sql: Sql;
  private clock: Clock;

  constructor(sql: Sql, clock: Clock) {
    this.sql = sql;
    this.clock = clock;
  }

  private tidy(): void {
    this.sql.exec(`create table if not exists busy(device text primary key, name text not null, net text not null, until integer not null)`);
    this.sql.exec(`delete from busy where until <= ?`, this.clock.now());
  }

  busyCheck(device: string, net: string): BusyView {
    this.tidy();
    const rows = this.sql.exec<Row>(`select name, net from busy where device <> ? order by until desc`, device);
    return { away: rows.find((r) => r.net !== net)?.name ?? null, here: rows.find((r) => r.net === net)?.name ?? null };
  }

  busyPlaying(device: string, name: string, net: string): BusyView {
    this.tidy();
    const known = this.sql.exec(`select 1 from busy where device = ?`, device).length > 0;
    const count = Number(this.sql.exec<{ n: number }>(`select count(*) as n from busy`)[0].n);
    if (!known && count >= BUSY_LIMITS.devices) throw new ApiError(429, "slow_down", "Too many devices.");
    this.sql.exec(`insert into busy(device, name, net, until) values(?, ?, ?, ?) on conflict(device) do update set name = excluded.name, net = excluded.net, until = excluded.until`,
      device, name, net, this.clock.now() + BUSY_LIMITS.forMs);
    return this.busyCheck(device, net);
  }

  busyStopped(device: string): { ok: true } {
    this.tidy();
    this.sql.exec(`delete from busy where device = ?`, device);
    return { ok: true };
  }
}

export const BUSY_METHODS = ["busyCheck", "busyPlaying", "busyStopped"];

export const busyId = (v: unknown): string => {
  if (typeof v !== "string" || !/^[0-9a-f]{64}$/.test(v)) throw new ApiError(400, "bad_id", "Bad request.");
  return v;
};
export const busyDevice = (v: unknown): string => {
  if (typeof v !== "string" || !/^[A-Za-z0-9_-]{16,96}$/.test(v)) throw new ApiError(400, "bad_device", "Bad request.");
  return v;
};
/** A device's own label: plain letters and common signs, or just "another device". */
export const busyName = (v: unknown): string =>
  (typeof v === "string" ? v.replace(/[^\p{L}\p{N} .,'’()&+-]/gu, "").replace(/\s+/g, " ").trim().slice(0, BUSY_LIMITS.nameChars).trim() : "") || "another device";

/** One home connection: the whole IPv4 address, or the first half of an IPv6 one (each device has its own second half). */
export function connectionOf(ip: string | null): string {
  if (!ip) return "none";
  if (!ip.includes(":")) return ip;
  const mapped = ip.match(/^::ffff:(\d+\.\d+\.\d+\.\d+)$/i);
  if (mapped) return mapped[1];
  const [head, tail] = ip.toLowerCase().split("::");
  const left = head ? head.split(":") : [];
  const right = tail ? tail.split(":") : [];
  const all = ip.includes("::") ? [...left, ...Array(Math.max(0, 8 - left.length - right.length)).fill("0"), ...right] : left;
  return all.slice(0, 4).map((p) => p.replace(/^0+(?=.)/, "")).join(":");
}

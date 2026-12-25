// Database layout. Private tables (accounts, sessions, recovery, moderation) live only in the
// Directory object; room messages live in one Room object per room. Nothing here stores
// IP addresses, birth dates, emails, device identifiers, local profile data or progress.

export const DIRECTORY_SCHEMA: string[] = [
  `create table if not exists accounts(
    id text primary key,
    public_id text not null unique,
    device_key text,
    device_key_hash text not null unique,
    recovery_hash text unique,
    handle text not null,
    handle_key text not null unique,
    avatar text not null,
    adult_declared integer not null default 0,
    mature_confirmed_at integer,
    terms_version text not null,
    guidelines_version text not null,
    privacy_version text not null,
    accepted_at integer not null,
    role text not null default 'member',
    status text not null default 'active',
    status_until integer,
    status_reason text,
    created_at integer not null,
    last_rename_at integer,
    day_key text,
    day_posts integer not null default 0,
    day_reports integer not null default 0,
    last_post_at integer not null default 0,
    last_seen_at integer not null default 0,
    invite_id text,
    staff_alias text unique,
    deleted_at integer,
    enforcement text
  )`,
  `create index if not exists accounts_seen on accounts(status, last_seen_at)`,
  `create table if not exists sessions(
    token_hash text primary key,
    account_id text not null,
    expires_at integer not null,
    elevated_until integer not null default 0,
    fresh_until integer not null default 0,
    created_at integer not null
  )`,
  `create index if not exists sessions_account on sessions(account_id)`,
  // Linked devices (a TV signed in to the same account as the phone). Only key hashes and the
  // public key are kept, plus a name the member chose ("Living room TV"); no device identifiers.
  `create table if not exists linked_devices(
    key_hash text primary key,
    account_id text not null,
    device_key text not null,
    label text not null,
    created_at integer not null,
    last_seen_at integer not null
  )`,
  `create index if not exists linked_devices_account on linked_devices(account_id)`,
  `create table if not exists link_requests(
    id text primary key,
    code_hash text not null unique,
    key_hash text not null,
    device_key text not null,
    label text not null,
    account_id text,
    status text not null default 'pending',
    expires_at integer not null,
    created_at integer not null
  )`,
  // Which sessions belong to a linked device, so unlinking signs that device out.
  `create table if not exists device_sessions(token_hash text primary key, key_hash text not null)`,
  `create table if not exists challenges(id text primary key, nonce text not null, purpose text not null, account_id text, expires_at integer not null)`,
  `create table if not exists age_locks(key_hash text primary key, until integer not null)`,
  `create table if not exists handle_reservations(handle_key text primary key, account_id text not null, until integer not null)`,
  `create table if not exists rooms(
    id text primary key,
    kind text not null,
    area text not null,
    media_key text,
    media_type text,
    title text not null,
    created_at integer not null,
    last_activity integer not null,
    locked integer not null default 0,
    slow_mode_ms integer not null default 0,
    system integer not null default 0
  )`,
  `create index if not exists rooms_activity on rooms(area, last_activity)`,
  `create table if not exists follows(account_id text not null, room_id text not null, created_at integer not null, primary key(account_id, room_id))`,
  `create index if not exists follows_room on follows(room_id)`,
  `create table if not exists account_rooms(account_id text not null, room_id text not null, primary key(account_id, room_id))`,
  `create table if not exists blocks(account_id text not null, target_public_id text not null, kind text not null, created_at integer not null, primary key(account_id, target_public_id, kind))`,
  `create index if not exists blocks_target on blocks(target_public_id, kind)`,
  `create table if not exists reports(
    id text primary key,
    reporter_id text not null,
    target_account_id text,
    room_id text,
    post_id text,
    category text not null,
    note text,
    excerpt text,
    evidence text,
    evidence_mac text,
    status text not null default 'open',
    priority integer not null,
    created_at integer not null,
    resolved_at integer,
    resolution text,
    resolved_by text,
    serious integer not null default 0
  )`,
  `create index if not exists reports_open on reports(status, priority, created_at)`,
  `create unique index if not exists reports_once on reports(reporter_id, coalesce(post_id, ''), coalesce(target_account_id, ''), category)`,
  `create table if not exists strikes(
    id text primary key,
    account_id text not null,
    incident text not null,
    severity text not null,
    rule text not null,
    created_at integer not null,
    expires_at integer,
    reversed integer not null default 0,
    unique(account_id, incident)
  )`,
  `create table if not exists actions(
    id text primary key,
    account_id text not null,
    kind text not null,
    reason text not null,
    rule text,
    created_at integer not null,
    until integer,
    actor_public_id text not null,
    report_id text,
    reversed integer not null default 0
  )`,
  `create index if not exists actions_account on actions(account_id, created_at)`,
  `create table if not exists appeals(
    id text primary key,
    account_id text not null,
    action_id text not null unique,
    text text not null,
    status text not null default 'open',
    created_at integer not null,
    decided_at integer,
    decision text,
    decided_by text
  )`,
  `create table if not exists settings(key text primary key, value text not null)`,
  // Staff passkeys (WebAuthn). Public keys only; private keys never leave the person's devices.
  `create table if not exists passkeys(
    id text primary key,
    account_id text not null,
    public_key text not null,
    sign_count integer not null default 0,
    label text not null,
    backup_eligible integer not null default 0,
    created_at integer not null,
    last_used_at integer
  )`,
  `create index if not exists passkeys_account on passkeys(account_id)`,
  // One-time codes the owner gives a new moderator to enroll their first passkey.
  `create table if not exists enrollments(code_hash text primary key, account_id text not null, expires_at integer not null)`,
  `create table if not exists owner_recovery(id text primary key, account_id text not null, requested_at integer not null, ready_at integer not null, status text not null)`,
  // Invite-only testing. Only hashes of codes are stored.
  `create table if not exists invites(
    id text primary key,
    code_hash text not null unique,
    created_by text not null,
    created_at integer not null,
    expires_at integer not null,
    uses_left integer not null,
    revoked integer not null default 0
  )`,
  // Device keys of accounts deleted while restricted, until the restriction would have ended.
  `create table if not exists restricted_keys(key_hash text primary key, until integer not null)`,
  `create table if not exists notifications(
    id text primary key,
    account_id text not null,
    kind text not null,
    group_key text not null,
    title text not null,
    count integer not null default 1,
    created_at integer not null,
    updated_at integer not null,
    read_at integer,
    unique(account_id, group_key)
  )`,
  `create index if not exists notifications_account on notifications(account_id, updated_at)`,
  // Legal holds pause automatic deletion for one account's records (owner only, audited).
  `create table if not exists holds(id text primary key, account_id text not null, reason text not null, created_at integer not null, until integer not null)`,
  `create table if not exists usage(day text not null, metric text not null, value integer not null, primary key(day, metric))`,
  // Watch Parties (private, invite-only). Only public media ids and titles; never sources or files.
  `create table if not exists parties(
    id text primary key,
    host_account_id text not null,
    code_hash text not null unique,
    area text not null,
    media_key text not null,
    media_type text not null,
    title text not null,
    locked integer not null default 0,
    created_at integer not null,
    scheduled_at integer,
    ended_at integer
  )`,
  `create table if not exists party_invites(party_id text not null, account_id text not null, invited_by text not null, created_at integer not null, primary key(party_id, account_id))`,
  `create index if not exists party_invites_account on party_invites(account_id)`,
  `create table if not exists party_members(
    party_id text not null,
    account_id text not null,
    joined_at integer not null,
    left_at integer,
    kicked integer not null default 0,
    primary key(party_id, account_id)
  )`,
  `create index if not exists party_members_account on party_members(account_id)`,
  `create table if not exists room_stats(room_id text primary key, bytes integer not null, live integer not null, updated_at integer not null)`,
  `create table if not exists rate(key text primary key, window_start integer not null, count integer not null)`,
  // Where to notify a phone whose app is closed: the address Google gave it and the keys only that phone can read with.
  // Removed on sign-out, unlinking, account deletion, or when Google says the app is gone.
  `create table if not exists push_targets(endpoint text primary key, account_id text not null, p256dh text not null, auth text not null, device text, updated_at integer not null)`,
  `create index if not exists push_targets_account on push_targets(account_id)`,
  // "Send my extensions" phone → own TV: one waiting pack per linked TV (opaque to the server: repository addresses
  // and plugin names, packed by the phone). Removed when the TV takes it, after 7 days, or when the TV is unlinked.
  `create table if not exists device_inbox(key_hash text primary key, pack text not null, sent_at integer not null)`,
];

export const ROOM_SCHEMA: string[] = [
  `create table if not exists posts(
    id text primary key,
    seq integer not null unique,
    author text not null,
    body text,
    reply_to text,
    tags text not null default '[]',
    spoiler text not null,
    sticker text,
    created_at integer not null,
    removed text,
    pending_review integer not null default 0,
    card text
  )`,
  `create index if not exists posts_author on posts(author)`,
  `create index if not exists posts_created on posts(created_at)`,
  `create table if not exists reactions(post_id text not null, public_id text not null, reaction text not null, primary key(post_id, public_id, reaction))`,
  `create table if not exists meta(key text primary key, value text not null)`,
];

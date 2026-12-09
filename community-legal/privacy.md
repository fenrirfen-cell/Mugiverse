# MugiVerse Community Privacy Policy

Version 2026-12-draft2 · Effective {{EFFECTIVE_DATE}} · DRAFT, not legal advice

This policy explains what information MugiVerse Community and Watch Party ("Community") use, why, for
how long, and your choices. It covers Community only. Community is run by MugiVerse Project
({{CONTACT_EMAIL}}), a free, noncommercial project distributed only through GitHub.

## The short version

- Accounts are pseudonymous: an anonymous public username and a preset avatar. We don't ask for
  your email, phone number, real name, ID, photo or biometrics.
- Your birth year and month are checked once at sign-up and not stored.
- Your MugiVerse profiles, libraries, watching and reading history, sources and Secret Library never
  reach Community. Spoiler Shield progress stays on your phone.
- No ads, no selling information, no trackers or analytics in Community.
- But anything you choose to write can contain personal information, and so can reports and emails
  you send us. Please don't share personal details.

## What Community stores on our server

| Information | Why | How long |
|---|---|---|
| Username, preset avatar id, random public id | So others can see who wrote a message | Until your account is deleted |
| Public half of your phone's sign-in key | To sign you in without a password | Until deletion or recovery to a new phone |
| A protected fingerprint of your recovery phrase (never the phrase) | Account recovery | Until deletion; replaced on each recovery |
| That you declared you're an adult (not your birth date), and the question version | Adults-only rule | Until deletion |
| When you confirmed Mature Community (18+) | Mature access | Until you leave Mature or delete your account |
| Which Terms, Guidelines and Privacy versions you accepted, and when | Proof of agreement | Until deletion |
| Your messages, replies, reactions, spoiler marks and hashtags | To run Community | 90 days, or sooner if you or a moderator delete them |
| Rooms you follow; members you block or mute | Your settings | Until you change them or delete your account |
| Whether you joined with an invite, and which (invites are created by staff for named testers) | Invite-only testing; spotting ban evasion | Until deletion |
| Sign-in sessions (protected fingerprints) | Keeping you signed in | 12 hours |
| Posting and request counters | Spam and free-limit protection | Reset daily; daily totals kept 35 days, without account details |
| Reports you make or receive, including a copy of the reported text | Safety | Closed reports 6 months; serious cases up to 2 years where justified |
| Automatic hate-speech flags, including the uncensored text of the flagged message | So a moderator can review it | As reports (above). The uncensored text is never shown to members |
| Moderation decisions, strikes and appeals | Fairness and appeals | Strikes count for 90 days; ordinary history removed after 6 months; serious cases up to 2 years |
| Moderation audit trail (staff alias, action, reason, time, ids) | Accountability | 2 years where justified |
| Watch Parties: title id, host, members, a hash of the invitation code, and the shared play/pause/position/episode state | To run the party | Until a day after the party ends (it ends when the host ends it, or after 12 hours with nobody connected) |
| Watch Party chat | To run the party | Deleted a day after the party ends (reported messages follow report retention) |
| Fingerprint of a phone key that answered the age question as under 18 | Stop repeated guessing | 1 year |
| Your previous username after a change | Prevent impersonation; never shown to others | 90 days |
| If you delete your account while restricted: the restriction and your phone key's fingerprint | Deletion can't be used to evade a restriction | Until the restriction would have ended (bans: 2 years) |

Accounts not used for 24 months are deleted automatically. Records can be kept longer only under a
legal hold (when the law requires preserving them), and are deleted when it ends.

## Staff accounts (owner and moderators)

Staff confirm their identity with passkeys. Passkeys are created and kept by the staff member's own
phone or password manager (for example Google Password Manager through Android). Our server stores only
each passkey's public key, a label and when it was last used. Staff actions are recorded under a
staff alias, never their username. Staff receive in-app alerts that contain no reported text.

## What we don't collect

Real names, emails, phone numbers, postal addresses, birth dates, government IDs, selfies or other
biometrics, contacts, precise location, advertising or device identifiers. No viewing, reading or
library history, sources, add-ons, file names, credentials or Secret Library information.

## Information you choose to share

Anything you post, report or write in an appeal may contain personal information if you include it.
If you email {{CONTACT_EMAIL}}, we receive your email address and whatever you write; we use it only to
answer you and keep it no longer than needed (target: 12 months).

## Service providers and network information

Community runs on Cloudflare (Workers and Durable Objects). Sign-up and recovery use Cloudflare
Turnstile to block bots. To deliver Community, Cloudflare processes connection information such as
your IP address, and Turnstile processes technical signals from your device for the bot check. We don't
store IP addresses in Community's database, we keep Community's request logs off, and we don't send
your IP address to Turnstile ourselves. Cloudflare's own privacy policy describes its handling. We
can't promise total anonymity: Cloudflare, or authorities with a lawful order, may have access to
connection information. Live chat uses an encrypted connection that only carries "something changed"
signals; your app then fetches messages the normal way.

In a Watch Party, your app sends the server your playback status and position so the party stays
in step. Other members see only your status and a rounded "behind by" figure, never your exact
position, your source, links, files or anything about your device.

## Who can see what

- **Other members:** your username, avatar, public id, messages and reactions, and rounded room
  counts. Never your follows, blocks, reports, strikes, age answer, Mature status or recovery
  information.
- **Moderators:** reported messages, flagged messages (including the uncensored text), your username
  and enforcement history. They don't see keys or recovery fingerprints, and don't monitor members.
- **The law:** we may disclose information when the law requires it, or to protect someone from
  serious harm, including reporting child sexual exploitation.

## Your choices

- Change your username (every 30 days) and avatar; follow, block and mute.
- **Download your data** from your Community profile (up to 3 times a day): your account details,
  posts, reactions, follows, blocks, the reports you sent and decisions about you.
- Delete messages, sign out everywhere, or delete your account (see Account Deletion).
- Because there's no email or name on accounts, requests about an account must come from inside it.
  Where privacy laws give you rights (access, correction, deletion, objection), use the in-app tools
  or contact {{CONTACT_EMAIL}}.

## Children

Community is for adults (18+). We rely on members' age declarations and don't knowingly allow
anyone under 18. If we learn an account belongs to someone under 18, we close it and delete its
information, except what we must keep for safety or legal reasons.

## Security

Sign-in keys stay in your phone's secure hardware; we store only public keys and protected
fingerprints of secrets. Moderation actions need a passkey that the server verifies, and are recorded
in a tamper-evident audit trail. Connections are encrypted. No system is perfectly secure; if a breach
affects you, we'll tell you as the law requires (see our incident response procedure).

## Changes

We'll show the new version in the app and ask you to accept material changes before posting. We'll
update this policy whenever a feature changes what we collect (for example keyboard GIFs, which aren't
available yet).

## Contact

MugiVerse Project · {{CONTACT_EMAIL}}

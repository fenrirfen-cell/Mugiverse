# MugiVerse Friends Privacy Policy

Version 2026-12-draft3 · Effective {{EFFECTIVE_DATE}} · DRAFT, not legal advice

This policy explains what information MugiVerse Friends ("Friends") uses, why, for how long, and
your choices. Friends is MugiVerse's optional, private social feature: friends, private messages,
group chats, Story Rooms, Reading Together and Watch Party. It covers Friends only. Friends is run by
MugiVerse Project ({{CONTACT_EMAIL}}), a free, noncommercial project distributed only through GitHub.

## The short version

- Accounts are pseudonymous: a username and a preset avatar. We don't ask for your email, phone
  number, real name, ID, photo or biometrics. Your birth month and year are checked once at sign-up
  to confirm you're 18 or older, and aren't stored.
- There are no public profiles, public rooms or public parties. Only people you add as friends can
  message you, and only members of a chat can read it.
- **Messages are not end-to-end encrypted.** They're stored and processed on our server so the rules
  (such as blocking slurs) can be applied. Our app and server give staff no way to browse your chats:
  staff see a message only if a member of that chat reports it, and only what the reporter chose to
  send. That's enforced by software, not encryption (see "Limits" below).
- Your MugiVerse profiles, libraries, history, sources, plugins, Debrid accounts and Secret Library
  never reach Friends. Spoiler Shield progress stays on your phone.
- No ads, no selling information, no trackers, no Firebase, no social media connections.

## What Friends stores on our server

| Information | Why | How long |
|---|---|---|
| Username, preset avatar id, random public id | So friends can see who wrote a message | Until your account is deleted |
| Public half of your phone's sign-in key; a protected fingerprint of your recovery phrase | Sign-in and recovery without passwords | Until deletion (the fingerprint is replaced on recovery) |
| That you declared you're 18 or older (not your birth date) | Adults-only rule | Until deletion |
| Accepted Terms, Guidelines and Privacy versions | Proof of agreement | Until deletion |
| Your friend code; your friends; pending friend requests; blocks and mutes | To run Friends | Until you change them or delete your account |
| "Show when I'm active" (off by default) and, if on, when you were last active | Friends see only "active recently" | Until you turn it off or delete your account |
| Chats you're in, your role (owner, admin, member), mute setting, when you last read | To run chats and unread counts | While you're in the chat |
| Messages, replies, reactions, pins, spoiler marks and shared-title cards | To run chats | Direct messages and groups: 90 days. Story Rooms: while active, deleted after 12 months without messages (with a month's notice). Watch Party chat: 24 hours after the party ends. Reading Together: 90 days |
| Story identity for Story Rooms and shared titles (format, title, optional author, year, public catalog id) | To show the story | With the chat or message |
| Reading goals; your chapter or volume number only if you choose to share it; ready answers | Reading Together | With the chat; unshared progress isn't stored |
| Watch Parties: title id, host, members, invitations, schedule, a hash of the invitation code, and shared play/pause/position/episode state | To run the party | Until a day after the party ends |
| Watch Party sync: your playback status, position and video length (rounded) | Keeping the party in step | Held only while you're connected to the party; others see only a status, a rounded "behind by" and "same/different version" |
| Watch Party matching: a few scrambled marks of the host's file, its quality, and while the host plays, scrambled marks of when the show is loud or quiet | So friends' phones can find the same copy among their own sources, and line up two different copies | Passed on to the people in the party, not kept. No name, link or sound can be made from them |
| Sharing a show in a chat: who shares, when, for how long, and the title if it is a public one | The card in the chat and the notification | With the chat's messages. The picture and sound go from phone to phone, encrypted, and never pass our server |
| Reports: category, note, and a sealed copy of the messages the reporter chose to send | Safety | Closed reports 6 months; serious cases up to 2 years where justified |
| Moderation decisions, strikes and appeals | Fairness and appeals | Strikes count 90 days; ordinary history 6 months; serious cases up to 2 years |
| Audit trail of staff actions, including each time staff open a report | Accountability | 2 years where justified |
| Sign-in sessions (protected fingerprints) | Keeping you signed in | 12 hours |
| Fingerprint of a phone key whose age answer was under 18 | Stop repeated guessing | 1 year |
| Counters (rate limits, free-plan usage) | Spam and free-limit protection | Daily totals 35 days, without account details |
| If you delete your account while restricted: the restriction and your phone key's fingerprint | Deletion can't be used to evade a restriction | Until the restriction would have ended (bans: 2 years) |

Accounts not used for 24 months are deleted automatically. Records can be kept longer only under a
legal hold, and are deleted when it ends.

## Messages that are blocked

Messages containing clear slurs are refused by the server before anyone receives them. Only you are
told, so you can edit the message. Blocked messages are **not** stored, logged, reported or shown to
staff. Automatic blocking doesn't create a moderation strike.

## What we don't collect

Real names, emails, phone numbers, addresses, stored birth dates, government IDs, selfies or other
biometrics, contacts or address books, social media accounts, precise location, advertising or device
identifiers. No viewing, reading or library history, sources, plugins, add-ons, extensions, Debrid
accounts or tokens, stream links, request headers, torrent hashes, file names or Secret Library
information. Watch Party decides on your phone whether your source can be synced; the server only
learns "can't be synced".

## Who can see what

- **Your friends:** your username, avatar and (only if you turn it on) "active recently".
- **Members of a chat:** the messages, reactions, pins and shared titles in it, the members' usernames
  and roles, and reading progress of members who chose to share it.
- **Anyone else:** nothing. There are no public profiles or links. Your friend code works only inside
  MugiVerse; share it only with people you know.
- **Staff (owner and moderators):** only reports: the category, the reporter's note and the messages
  the reporter chose to send, with your username and enforcement history. Each time staff open a
  report, it's recorded. Staff have no tool to read chats, and this is enforced on the server.
- **The law:** we may disclose information when the law requires it, or to protect someone from
  serious harm, including reporting child sexual exploitation.

## Reporting

When you report a message, only that message is sent by default. You can add other messages you
pick, or (with your explicit agreement) a run of messages from the chat. You see exactly what will be
sent before sending. Staff get nothing else from the chat, then or later.

## Limits

- **Message privacy:** messages aren't end-to-end encrypted. Anyone with direct access to the stored
  data (the operator, Cloudflare as our host, or authorities with a lawful order) could technically
  read stored messages. We've built no tool for browsing chats, keep logs off and delete messages on
  the schedule above, but we can't promise more than that.
- **Automatic filtering:** the slur, link and contact filters are automatic. They can miss disguised
  or new wording and languages they don't cover, and can occasionally block an innocent word.
- **Watch Party source checks:** whether a source can be synced is decided on your phone from what the
  plugin, the catalog and the stream address show. Plugins describe themselves (some have no adult
  flag), file-sharing services can be reached through other addresses, and a modified app can skip
  the checks. They reduce misuse; they aren't complete protection.

## Service providers and network information

Friends runs on Cloudflare's free plan (Workers and Durable Objects). Sign-up and recovery use
Cloudflare Turnstile to block bots. Cloudflare processes connection information such as your IP
address to deliver the service. We don't store IP addresses, we keep request logs off, and message
text is never written to logs. We can't promise total anonymity.

## Notifications

Notifications for private chats, friend requests and Watch Party invitations show the sender's name and
the message or title. Spoiler-marked messages stay covered, and your phone's lock screen settings decide
what shows while it's locked. To arrive while the app is closed, they travel through Google's delivery
service (Firebase Cloud Messaging). Each one is encrypted for your phone, so Google can't read it; Google
does see that a notification was sent to your phone, and when. For this we store the delivery address
Google gave your phone and the keys it reads with, and remove them when you sign out, switch Friends off
or delete your account. Phones without Google check for changes in the background instead. Turn
notifications off in Android's settings, or mute a chat. Scheduled Watch Party reminders are set on your phone.

## Your choices

- Change your username (every 30 days) and avatar; turn activity on or off; rotate your friend code.
- Remove, block, mute or report anyone; leave or mute any chat; owners can delete chats.
- **Download your data** as a file saved on your phone (no sharing to other apps): account details,
  friends, chats you're in, your messages and reactions, reports you sent and decisions about you.
- Delete your account (see Account Deletion). Where privacy laws give you rights, use the in-app tools
  or contact {{CONTACT_EMAIL}}.

## Children

Friends is for adults (18+), by declaration. We don't knowingly allow anyone under 18. If we learn an
account belongs to someone under 18, we close it and delete its information, except what we must keep
for safety or legal reasons.

## Security

Sign-in keys stay in your phone's secure hardware. Moderation actions need a passkey the server
verifies, and are recorded in a tamper-evident audit trail. Report evidence is sealed so changes show.
Connections are encrypted in transit, but messages are not end-to-end encrypted. No system is
perfectly secure; if a breach affects you, we'll tell you as the law requires.

## Changes

We'll show new versions in the app and ask you to accept material changes. We update this policy
whenever a feature changes what we collect.

## Contact

MugiVerse Project · {{CONTACT_EMAIL}}

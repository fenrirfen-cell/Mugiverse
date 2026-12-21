# MugiVerse Community: Security Incident Response Procedure

Version 2026-12-draft3 · DRAFT, internal, not legal advice

For the owner (and any moderator the owner involves). Use it if the Community backend, a staff
account, the Cloudflare account, a server secret or the repository may be compromised.

## 0. Ground rules

- Act calmly, write down what you see and when (UTC), and keep it private.
- Don't delete evidence: no wiping databases, logs or the repository history until step 5.
- Never post secrets, member data or the incident details in public issues, chats or commits.
- Nothing here needs paid services. The rest of MugiVerse keeps working while Community is down.

## 1. Contain (first hour)

1. **Emergency switch:** Moderation Center → Emergency lockdown (signs everyone else out, stops posting).
   If the Moderation Center itself is suspect, remove or disable the Worker route in the Cloudflare
   dashboard. The app then shows Community as "resting".
2. **Cloudflare account:** change its password, check two-factor authentication and its recovery
   options, review its members and API tokens, and revoke any token you didn't create.
3. **GitHub:** check recent commits, workflow runs, deploy keys and repository secrets on
   `feature/community`; revoke anything unexpected.

## 2. Rotate secrets

| Secret | How | Effect |
|---|---|---|
| `AUDIT_KEYS` / `AUDIT_KEY_ID` | Add a new key ("k2"), switch `AUDIT_KEY_ID` to it, keep old keys for verification | New records use the new key; old records still verify |
| `OWNER_CLAIM_HASH` | Remove it (the claim is one-time anyway) | No new claims possible |
| Owner recovery code | Moderation Center → Replace owner recovery code | Old code stops working |
| Staff passkeys | Remove unknown passkeys; owner resets moderators' passkeys and issues new enrollment codes | Only trusted passkeys remain |
| `TURNSTILE_SECRET` | Rotate the secret in the Turnstile dashboard, then update the secret | Old secret stops working |
| `RECOVERY_PEPPER` | **Don't rotate casually.** Rotating it breaks every member's recovery phrase. Only rotate if it leaked, and then tell members to sign in on their phone and re-save a new phrase (future feature) | |

## 3. Assess

- **Audit trail:** Moderation Center → Enforcement history → "Check the audit trail hasn't been
  altered". Note any problem it reports (edited, missing or out-of-order records, a forged anchor or
  checkpoint).
- **Staff:** check Settings → Staff for unknown moderators and passkey counts; review Alerts for
  sign-in, recovery and passkey notices.
- **Owner recovery:** check for pending recovery requests; cancel any you didn't start.
- **Scope:** what could have been reached? The server holds usernames, public keys, protected
  fingerprints, friend lists and codes, private chat messages (not end-to-end encrypted: DMs and groups ≤90 days, Story Rooms while active), reports with their evidence copies, moderation records and staff passkey public keys. It
  holds no emails, names, birth dates, IP addresses, passwords or payment data.

## 4. Notify

- **Members:** post an in-app notice (and on the rules site) explaining what happened, what data was
  involved, what we did and what they should do (for example "sign out on all phones"). Community
  accounts have no emails, so the notice is how we reach people.
- **Pennsylvania and other state breach laws:** Pennsylvania's Breach of Personal Information
  Notification Act and other states' laws apply to specific "personal information" (for example a name
  combined with ID numbers, or account credentials in some states). Community doesn't store most of
  these, but get legal advice promptly. Where notice is required, give it without unreasonable delay.
  Without emails or addresses, the substitute notice those laws allow (a website notice and media
  notice) may apply. [Legal review]
- **Child safety:** if the incident involves child sexual exploitation material, report it to the
  NCMEC CyberTipline as US law requires, and preserve it only as the law directs.
- **Law enforcement:** for threats to someone's safety, contact the authorities.
- **Cloudflare:** report abuse of their platform through their abuse or support channels.

## 5. Recover

1. Fix the cause (code fix on `feature/community`, reviewed; no direct changes to other branches).
2. Run the server tests and the audit check.
3. Turn the emergency switch off.
4. Keep the incident notes for 2 years (they may contain no member messages beyond what's needed).

## 6. Afterwards

Within 2 weeks, write a short private review: what happened, how it was found, what changed. Update
this procedure and the Privacy Policy if anything about data handling changed.

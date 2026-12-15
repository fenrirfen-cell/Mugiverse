# MugiVerse Friends: legal drafts (version 2026-12-draft3)

Working drafts approved for development only. **Not published, not in force, not legal advice, not
reviewed by a lawyer.** A qualified lawyer should review them before any public launch. Keep them
marked as drafts until then.

Written from scratch for MugiVerse (no third-party templates). Every statement about data, retention
and features matches the code on `feature/community` as of this version. When a feature changes what
is collected (keyboard GIFs, Watch Party, public sign-up), update these documents in the same change.

| File | Purpose |
|---|---|
| `terms.md` | Terms of Service |
| `guidelines.md` | Friends Guidelines (allowed and prohibited content, blocked messages vs confirmed violations) |
| `privacy.md` | Privacy Policy |
| `disclaimer.md` | Liability disclaimer, scoped to Friends |
| `account-deletion.md` | Export and deletion: what is removed and what is kept |
| `incident-response.md` | Internal security incident procedure (not for publication) |

## Decisions recorded

| Item | Value | Status |
|---|---|---|
| Operator | MugiVerse Project | Subject to legal review (how it's identified without exposing personal details) |
| Governing law | Pennsylvania, United States | Subject to legal review |
| Effective date | Public launch date | `{{EFFECTIVE_DATE}}` until then |
| Contact email | Configurable (server setting `CONTACT_EMAIL`) | `{{CONTACT_EMAIL}}` until a dedicated address exists |
| Legal website | Free Cloudflare Pages (server setting `RULES_URL`) | Not deployed (needs approval) |
| Copyright agent | Not registered (costs money) | `{{COPYRIGHT_AGENT}}`; DMCA safe harbor may not apply until registered |
| Age assurance | 18+ by declaration through the approved neutral age question (birth month/year checked once, not stored; no IDs, selfies, biometrics or real names) | Stronger checks configurable on the server |
| Encryption | Not end-to-end encrypted; disclosed in Terms and Privacy | Messages processed server-side for slur blocking and retention |
| Retention (Friends) | DMs and groups 90 days; Story Rooms kept while active, deleted after 12 months idle with notice; party chat 24 h after the end; Reading Together 90 days | Implemented on the server |
| External sharing | None: no social media, share sheet, links, contact import; export saved as a local file | Section 15 of the requirements |
| Access | Invite-only adult testers in approved US locations | Public sign-up locked on the server (`ALLOW_PUBLIC_SIGNUP` unset) |
| Retention (records) | Closed reports 6 months; serious cases and audit 2 years where justified; inactive accounts 24 months; strikes count 90 days | Implemented with automatic daily cleanup and legal holds |
| Liability cap | US $50 | Placeholder for legal review |

Version strings: the app shows and the server checks `2026-12-draft3`. When an approved version is
published, bump `versions` in `community-server/src/lib/core.ts`; members must accept it before posting.

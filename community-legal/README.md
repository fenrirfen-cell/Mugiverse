# MugiVerse Community: legal drafts (version 2026-12-draft2)

Working drafts approved for development only. **Not published, not in force, not legal advice, not
reviewed by a lawyer.** A qualified lawyer should review them before any public launch. Keep them
marked as drafts until then.

Written from scratch for MugiVerse (no third-party templates). Every statement about data, retention
and features matches the code on `feature/community` as of this version. When a feature changes what
is collected (keyboard GIFs, Watch Party, public sign-up), update these documents in the same change.

| File | Purpose |
|---|---|
| `terms.md` | Terms of Service |
| `guidelines.md` | Community Guidelines (General and Mature, automatic filters vs confirmed violations) |
| `privacy.md` | Privacy Policy |
| `disclaimer.md` | Liability disclaimer, scoped to Community |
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
| Age assurance | Declaration: neutral age question; Mature adds an 18+ confirmation, 7-day account age, no restrictions | Stronger checks configurable on the server |
| Access | Invite-only adult testers in approved US locations | Public sign-up locked on the server (`ALLOW_PUBLIC_SIGNUP` unset) |
| Retention | Messages 90 days; closed reports 6 months; serious cases and audit 2 years where justified; inactive accounts 24 months; strikes count 90 days | Implemented with automatic daily cleanup and legal holds |
| Liability cap | US $50 | Placeholder for legal review |

Version strings: the app shows and the server checks `2026-12-draft2`. When an approved version is
published, bump `versions` in `community-server/src/lib/core.ts`; members must accept it before posting.

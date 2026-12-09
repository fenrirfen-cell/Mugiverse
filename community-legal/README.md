# MugiVerse Community: legal drafts (version 2026-12-draft1)

DRAFTS for Jose's review. Not published, not legal advice, not reviewed by a lawyer.
A qualified lawyer should review them before any public launch.

Written from scratch for MugiVerse (no third-party templates, so no licence or attribution
obligations). Every statement about data and limits matches what the code actually does on
`feature/community`; if the code changes, these must change with it.

| File | Purpose |
|---|---|
| `terms.md` | Terms of Service: the agreement accepted before creating a Community account |
| `guidelines.md` | Community Guidelines: plain-language rules for General and Mature areas |
| `privacy.md` | Privacy Policy: what is collected, why, how long, and your choices |
| `disclaimer.md` | Liability disclaimer (where the law allows) |
| `account-deletion.md` | How to delete a Community account and what is removed or kept |

## Placeholders to fill before publishing

| Placeholder | Meaning | Status |
|---|---|---|
| `{{OPERATOR_NAME}}` | Who runs Community (a project name is fine, but there must be a reachable contact) | Jose to decide |
| `{{CONTACT_EMAIL}}` | Dedicated appeals/legal address (not a personal email); also set as server setting `CONTACT_EMAIL` | Jose to provide |
| `{{RULES_URL}}` | Where these pages are published (proposed: a free Cloudflare Pages address); server setting `RULES_URL` | after approval |
| `{{EFFECTIVE_DATE}}` | Date the approved version takes effect | at publication |
| `{{GOVERNING_LAW}}` | Law and courts for disputes (e.g. the operator's US state) | Jose / lawyer |
| `{{COPYRIGHT_AGENT}}` | DMCA designated agent (US Copyright Office, $6 every 3 years) or "not registered" | Jose to decide; not authorized yet |
| `{{SERIOUS_RETENTION}}` | How long records of serious cases are kept | proposed: 2 years |
| `{{REPORT_RETENTION}}` | How long closed reports are kept | proposed: 12 months |
| `{{AUDIT_RETENTION}}` | How long the moderation audit trail is kept | proposed: 2 years |
| `{{INACTIVE_DELETION}}` | Automatic deletion of unused accounts | proposed: 24 months |

Version strings: the app shows and the server checks `2026-12-draft1`. When the approved text is
published, bump `versions` in `community-server/src/lib/core.ts`; members are asked to accept again
before posting.

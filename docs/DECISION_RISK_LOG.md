# PostPrep AI: Decision and Risk Log

Update every Sunday. Keep it to one page. Last updated: 19 Dec 2026.

## Locked decisions

| # | Decision | Date |
|---|---|---|
| 1 | v1 = Google login (allowlist under 25), tracks + Circle, English/Hindi first, question difficulty (1–3) separate from student reading level (`simple`, `standard`, `advanced`), practice and mocks with per-option explanations and citations, report button | 19 Dec 2026 |
| 2 | Java 21, Maven, Spring Boot modular monolith, Postgres + pgvector, React | 19 Dec 2026 |
| 3 | Not in v1: RabbitMQ, Redis, MinIO, vault, community pool, offline AI, microservices | 19 Dec 2026 |
| 4 | Code stays private; open-source tools only | 19 Dec 2026 |
| 5 | Shared bank = original notes/questions written from official sources (students see only document, clause, page, and link—never stored chunk text); user uploads stay private (not in v1) | 19 Dec 2026 |
| 6 | VERIFIED = exactly 4 options, 1 correct, all 4 approved, checked against an official clause by two different checkers who quote the clause; rejected by either checker = REJECTED | 19 Dec 2026 |
| 7 | New rules enter only from official announcements, stored as rule records verified by two checkers; linked questions re-verified | 19 Dec 2026 |
| 8 | Private git from day one; keys only in environment variables | 19 Dec 2026 |
| 9 | Pass bar before skeleton exit: 95% correct with right clause (48 of 50), under 20% rejected at draft; at least 15 of 50 written by a person from own PYQs | 19 Dec 2026 |
| 10 | Go-public bar (set now, adjust only with a written reason): about 80% weekly use for a month and 95% correct on the test set | 19 Dec 2026 |

## Risks

| # | Risk | Likelihood | Impact | Mitigation | Owner | Status |
|---|---|---|---|---|---|---|
| 1 | Wrong answers from outdated rules | High | High | Rule ID on every question; re-verify on rule change; report button | Project Lead (You) | Open |
| 2 | Checkers too slow | High | Medium | Publish only what is verified; measure speed on first 50 items | Project Lead (You) | Open |
| 3 | Regional-language quality unproven | Medium | High | Native speaker reviews 20 items per language before launch | Project Lead (You) | Open |
| 4 | Document permission challenged | Medium | High | India Post's site terms require prior approval for reproduction; publish original notes only, never serve chunk text/PDFs, and save permission reply in a private folder outside repo | Project Lead (You) | Open |
| 5 | API cost/quota limits and hosting downtime | Medium | Medium | Daily per-user cap; pre-generate content; invite-only | Project Lead (You) | Open |
| 6 | Scope creep from testers | High | Medium | No new feature until skeleton passes | Project Lead (You) | Open |

## Open items

| Item | Needed from | Due | Done? |
|---|---|---|---|
| Pattern table filled from notifications | Testers | | |
| Local language per Circle (Annexure E) | Testers | | |
| Paid Gemini key and data terms read | You | | |
| Save the permission reply in a private folder (outside repo) | You | | |
| Skeleton source PDF chosen, text copy test done | You | | |
| Levels 1-3 settled on 30 PYQs | You + friend | | |
| Whether IPGX/DIGIPIN are in the syllabus | Notifications | | |

## Sunday review template

**Week of:** ____

- Items drafted: ___  Verified: ___  Rejected: ___  Rejection rate: ___%
- Items checked per checker this week: ___ (use this to cap next week's drafts)
- Reports received from testers: ___  Resolved: ___
- Rules changed this week (with source link and date): ___
- Questions re-verified because of a rule change: ___
- Testers active this week: ___ of ___
- New risks: ___
- Decisions made: ___
- Next week's cap on new items: ___

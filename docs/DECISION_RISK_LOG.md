# DakPrep (PostPrep AI): Decision and Risk Log

Update every Sunday. Keep it concise. Last updated: 22 Dec 2026.

## Locked decisions

| # | Decision | Date |
|---|---|---|
| 1 | v1 = Google login (allowlist under 25), tracks + Circle, English/Hindi first, question difficulty (1-3) separate from student reading level (`simple`, `standard`, `advanced`), practice and mocks with per-option explanations and citations, report button | 19 Dec 2026 |
| 2 | Java 21, Maven, Spring Boot modular monolith, Postgres + pgvector, React | 19 Dec 2026 |
| 3 | Not in v1: RabbitMQ, Redis, MinIO, vault, community pool, offline AI, microservices | 19 Dec 2026 |
| 4 | Code stays private; open-source tools only | 19 Dec 2026 |
| 5 | Shared bank = original notes/questions written from official sources (students see only document, clause, page, and link--never stored chunk text); user uploads stay private (not in v1) | 19 Dec 2026 |
| 6 | VERIFIED = exactly 4 options, 1 correct, all 4 approved individually, checked against an official clause by two different checkers who quote the clause; rejected by either checker = REJECTED | 19 Dec 2026 |
| 7 | New rules enter only from official announcements, stored as rule records verified by two checkers; linked questions re-verified | 19 Dec 2026 |
| 8 | Private git from day one; keys only in environment variables; `/api/dev/**` guarded with `@Profile("!prod")` and backend bound to `127.0.0.1` until Phase 4 Spring Security | 22 Dec 2026 |
| 9 | Pass bar before skeleton exit: 95% correct with right clause (48 of 50), under 20% rejected at draft; at least 15 of 50 written by a person from own PYQs | 19 Dec 2026 |
| 10 | Go-public bar (set now, adjust only with a written reason): about 80% weekly use for a month and 95% correct on the test set | 19 Dec 2026 |
| 11 | **Embedding model locked:** `gemini-embedding-001`, dimensions `768`, version `v1` (`V2__lock_embedding_vector_768.sql`); 12/12 EN and 12/12 HI Top-5 retrieval hit rate on `cbs2026 Part-I.pdf`. Standardize `EMBEDDING_MODEL_VERSION=v1` across `.env`, `.env.example`, and `application.yml`. | 22 Dec 2026 |
| 12 | **Active chat model locked for Phase 2 dry runs:** `gemini-3.5-flash-lite` (Google GenAI API returned HTTP 404 on `gemini-2.5-flash` for this key). Local Ollama `gemma3:4b` remains optional fallback pending local server check. | 22 Dec 2026 |
| 13 | **Active skeleton source verified:** `cbs2026 Part-I.pdf` (`POSB CBS Manual, 2026 Part-I`), SHA-256 verified, PDFBox 3.0.8 text extraction confirmed (`387 / 389` pages, `941,657` chars). Unregistered `sources/po guide.txt` deleted. | 22 Dec 2026 |

## Phase 3 Blockers (Must Resolve Before Scaling / Golden Set)

| # | Blocker | Evidence | Required Action |
|---|---|---|---|
| B1 | **`DRY-03` prompt/JSON reliability failure** | `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json` (`v1.2-grounded-mcq`): `1/5` (`20.0%`) rejected -- fails `< 20%` bar. `DRY-03` emitted malformed JSON (`Unexpected character ']'`) with `finishReason: STOP`. Also `DRY-05` paired `citedChunkId: 273` (`p.259`) with clause `"155. Deposits"` (expected `[260]`). | Tune prompt/JSON schema handling in Phase 3 (deliberately deferred from Phase 2 cleanup), verify clause-to-page integrity, and re-run benchmark + Ollama comparison leg. |
| B2 | **Missing official baseline PDFs (Post Office Act 2023 / Rules 2024 / Regulations 2024)** | Effective dates: Act 2023 (`2024-06-18`, `S.O. 2352(E)`), Rules 2024 (`2024-12-16`, `G.S.R. 767(E)`), Regulations 2024 (`2024-12-16`, `S.O. 5440(E)`). | Manually download official PDFs from `egazette.gov.in` / `indiapost.gov.in`, compute SHA-256, add to `sources_manifest.csv`, and run PDFBox copy test. Never scrape unofficial blogs. |
| B3 | **Live DB `embedding_model_version` verification** | **RESOLVED (22 Dec 2026):** Live Postgres `SELECT DISTINCT embedding_model_version FROM chunks` verified as `v1` (`396` rows, `768d`, `gemini-embedding-001`). | None. Keep `EMBEDDING_MODEL_VERSION=v1` aligned across `.env`, `.env.example`, and `application.yml`. |

## Risks

| # | Risk | Likelihood | Impact | Mitigation | Owner | Status |
|---|---|---|---|---|---|---|
| 1 | Wrong answers from outdated rules | High | High | Rule ID + `PyqIngestionPolicyValidator` staleness cutoffs; re-verify on rule change; report button | Project Lead (You) | Open |
| 2 | Checkers too slow | High | Medium | Publish only what is verified; no CSV bulk auto-approval; measure speed on first 50 items | Project Lead (You) | Open |
| 3 | Regional-language quality unproven | Medium | High | Native speaker reviews 20 items per language; Indic OCR floor set to `0.95` | Project Lead (You) | Open |
| 4 | Document permission challenged | Medium | High | India Post's site terms require prior approval for reproduction & external hyperlinking; publish original notes only, never serve chunk text/PDFs, and save WIM permission reply outside repo | Project Lead (You) | Open |
| 5 | API cost/quota limits (Free Tier observed: 30,000 embed tokens/min) and hosting downtime | Medium | Medium | Upgrade billing before scaling; daily per-user cap; pre-generate content; invite-only | Project Lead (You) | Open |
| 6 | Scope creep from testers | High | Medium | No new feature until skeleton passes | Project Lead (You) | Open |
| 7 | Cross-chunk clause mismatch (`DRY-05`) & malformed JSON (`DRY-03`) | High | Medium | Tracked as Phase 3 Blocker B1; keep `resolveClause` in-chunk matching until tuned | Project Lead (You) | Open |

## Open items

| Item | Needed from | Due | Done? |
|---|---|---|---|
| Pattern table filled from notifications | Testers | | |
| Local language per Circle (Annexure E) | Testers | | |
| Gemini API billing tier verified (Free Tier 30k embed tokens/min observed; paid billing review pending) | You | | Partial |
| Save the India Post WIM permission reply in a private folder (outside repo) | You | | |
| Skeleton source PDF chosen, text copy test done (`cbs2026 Part-I.pdf`, PDFBox 387/389 pages) | You | 22 Dec 2026 | YES |
| Manual download of Post Office Act 2023 / Rules 2024 / Regulations 2024 official PDFs | You | Phase 3 | No |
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

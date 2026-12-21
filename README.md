# PostPrep AI — Phase 0–2 Documentation Pack

**Status:** Documentation only — no runnable code yet.  
Private-beta India Post LDCE study platform (MTS, Postman/Mail Guard, PA/SA). Phase 3 design docs and Phase 4 web/security modules are intentionally held until the 50-question walking skeleton passes.

## What Is in This Pack
- `docs/01_PROJECT_CONTEXT.md` — Locked v1 scope, exclusions, design decisions, and Phases 0–6 plan.
- `docs/CONTENT_RULES.md` — Source tiers, `VERIFIED` and `REJECTED` rules, chunk-visibility rule, and no auto-update rule.
- `docs/DECISION_RISK_LOG.md` — One-page Sunday review log, locked decisions, and 6 risks.
- `docs/OFFICIAL_EXAM_PATTERN_TABLE.md` — Empty-until-sourced MTS, Postman/MG, PA/SA, and Annexure E table.
- `docs/CONTENT_AUDIT_AND_LEVELS.md` — Source audit sheet, IPGX record, and 30-PYQ Level 1–3 calibration.
- `docs/WALKING_SKELETON_EVAL_SPEC.md` — 50-question evaluation spec (drafting quality vs. golden-set accuracy; Gemini vs. Gemma).
- `docs/PRIVACY_AND_TERMS_BETA.md` — First-login privacy notice and private-beta terms.
- `docs/checker_review_template.csv` — Phase 2 two-checker spreadsheet template (open in Google Sheets for Hindi).
- `sources_manifest.csv` — Committed list of official source PDFs (URL, date, version, SHA-256 hash).
- `ai-team/main.md` — Master coding guardrails for VS Code and IntelliJ IDEA.

## Build-Time Checklist (Verify Only When Phase 2 Coding Starts)
- **Versions:** Confirm exact Spring Boot and Spring AI BOM versions on Maven Central.
- **Provider switch:** Verify Spring profile switching (`gemini` vs. `ollama`) with identical prompts and settings.
- **`.env` handling:** Confirm local `.env` loading works without committing secrets.
- **Manual-eval command:** Confirm `@Tag("manual-eval")` stays excluded from routine `mvn test` and runs on demand.
- **Docker port binding:** Confirm PostgreSQL 16 + `pgvector` binds cleanly on `localhost:5432`.
- **Hindi in CSV files:** Always import `checker_review_template.csv` into **Google Sheets** (UTF-8) rather than opening directly in Excel, so Devanagari/Indic characters do not garble.

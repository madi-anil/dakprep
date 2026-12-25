# DakPrep

Free, independent India Post LDCE study platform (MTS, Postman/Mail Guard, PA/SA) grounded in official Department of Posts / eGazette documents, with two-checker human verification before any question appears in Student Practice.

*Not affiliated with the Department of Posts. Verify rules directly on `indiapost.gov.in` / `egazette.gov.in`.*

## Stack
- **Backend:** Java 21, Spring Boot 3.5 (`3.5.16`), Spring AI (`1.1.8`, `gemini` / `ollama` profiles), Spring Data JPA, Flyway, Apache PDFBox (`3.0.8`)
- **Database:** PostgreSQL 16 + `pgvector` (768-dim embeddings, `docker-compose.yml`)
- **Frontend:** React 19, TypeScript 5.7, Vite 6.2, Vitest 3 (`Home`, `Practice`, `Profile`, answer-report flow, and dev-only Checker Workbench)

## Official Sources (`sources_manifest.csv`)
Source PDFs are never committed (`sources/` and `*.pdf` are ignored in `.gitignore`). [`sources_manifest.csv`](sources_manifest.csv) records URLs, issue dates, versions, SHA-256 hashes, and PDFBox copy-test status for **7 active official DoP/eGazette PDFs** plus **1 historical 1985 base edition** (8 entries total):

- **Active (7):**
  - `cbs2026 Part-I.pdf` — POSB CBS Manual, 2026 Part-I (`17-11-2026`)
  - `250875.pdf` — The Post Office Act, 2023 (`24-12-2023`, eff. `18-06-2024` via S.O. 2352(E))
  - `259441.pdf` — Post Office Rules, 2024 (`16-12-2024`, G.S.R. 767(E))
  - `PORegulationAct2024.pdf` — Post Office Regulations, 2024 (`16-12-2024`, S.O. 5440(E))
  - `274848.pdf` — Post Office (Fifth Amendment) Regulations, 2026 (`27-07-2026`, eff. `01-08-2026`)
  - `278989.pdf` — Post Office (Eighth Amendment) Regulations, 2026 (`21-12-2026`, S.O. 6905(E))
  - `Postal Manual Vol. VII.pdf` — Postal Manual Volume VII, Ninth Edition (`27-09-2025`)
- **Historical base edition (1):**
  - `po guide 1.pdf` — Post Office Guide Part I (`01-07-1985`; cross-check limits/rates against post-2023 rules)

## Verification & Safety Guardrails
- **Citation-lint guard (`CheckerCsvService`):** Blocks promotion to `VERIFIED` (keeps current status and logs an `errors` entry) if either checker's quoted clause is blank or if any `citation_a..d` is blank or equals/ends with generic `PART II` / `UNSPECIFIED` (case-insensitive, including the clause slot of exported 4-part citations).
- **PYQ policy validator (`PyqIngestionPolicyValidator`):** Enforces HTTPS `.gov.in` / `.nic.in` allowlist, manifest membership, copy-test pass, SHA-256 verification, mojibake/OCR gates, Act 2023 commencement-date resolution (`eff. 18-06-2024`), confirmed eGazette/IndiaPost IPGX (`278989.pdf`, `issue_date >= 2026-12-21`), and pre-cutoff PYQ quarantine (`ERR_RULE_RECHECK_REQUIRED` / `ERR_UNCONFIRMED_PRODUCT_RULE`).
- **Idempotent 2-checker CSV review:** UTF-8 (with BOM) export/import matching [`docs/checker_review_template.csv`](docs/checker_review_template.csv) (31-column base and 35-column extended with per-option `approval_a..d`). Never bulk-approves unreviewed options; skips already-`VERIFIED` rows and existing `(question_id, checker_name)` reviews on cumulative re-imports while still rejecting same-row duplicate checkers; captures per-row policy failures into `errors` instead of aborting the import. Always import CSVs into **Google Sheets** (UTF-8) so Devanagari renders cleanly.

## Quick Start
```bash
cp .env.example .env            # set DB_USER, DB_PASS, and GEMINI_API_KEY (or AI_PROVIDER=ollama)
docker compose up -d            # PostgreSQL 16 + pgvector on localhost:5432
mvn -o -f backend/pom.xml spring-boot:run
npm --prefix frontend install
npm --prefix frontend run dev
```

## Tests & Build
- **Backend:** `mvn -o -f backend/pom.xml test` — **92 tests passed, 0 failures** (`@Tag("manual-eval")` excluded by default)
- **Frontend tests:** `npm --prefix frontend test -- --run` — **28 tests passed, 0 failures** (6 test files)
- **Frontend build:** `npm --prefix frontend run build` — TypeScript (`tsc -b`) + Vite production bundle

## Repository Layout
- `backend/` — Spring Boot API, Flyway migrations, PDF ingestion, drafting, policy validation, and CSV review
- `frontend/` — React/Vite student app and dev-only checker workbench
- `docs/` — Project context, content rules, evaluation specs, and `checker_review_template.csv`
- `scripts/` — Local operational helpers
- `sources_manifest.csv` — Committed provenance manifest for official PDFs

## License
Released under the [MIT License](LICENSE) © 2026 Madikonda Anil.

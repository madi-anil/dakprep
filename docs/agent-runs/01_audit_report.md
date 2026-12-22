BROKEN — 4 P0 blockers found (embedding version mismatch breaks retrieval, stale backend JAR misses `citationChunkId` refactor, `v1.2` dry run still fails `< 20%` rejection bar & allows cross-chunk clause text, and unauthenticated `/api/dev/**` binds to `0.0.0.0:8080`). No real secrets leaked in tracked files or git history.

# Agent 1 — Repo, Config & Security Audit Report (DakPrep)

- **Repo:** `C:\student-tribe-java\final-projects\dakprep`
- **Branch / HEAD:** `main` @ `e3dd460` (ahead of `origin/main` by 3 commits; working tree dirty: `M sources_manifest.csv`)
- **Audit Mode:** Read-only (no existing files modified; only this report created)
- **Date:** 2026-12-22

---

## Executive Verdict by Task

| # | Audit Area | Verdict | Headline |
|---|---|---|---|
| 1 | `.env` loading, active model/embedding config, `/api/health` | **BROKEN (P0)** | Spring Boot *does* import `.env` via `spring.config.import`, but `.env:20` sets `EMBEDDING_MODEL_VERSION=001` while all 396 chunks were embedded as `v1` (`VectorSearchService` does exact match). `/api/health` leaks no secrets, but omits model/embedding fields so it reports `UP` despite the mismatch. |
| 2 | Build drift (`src` vs JAR / `dist`) & stray artifacts | **BROKEN (P0)** | `dakprep-backend-0.1.0-SNAPSHOT.jar` (`02:29:45`) predates commit `58c1dfd` (`09:06:04–09:06:57`). `backend/target/` also holds 18 stray smoke-test logs. `frontend/dist` (`09:51:28`) is up to date. |
| 3 | Secret scan (repo + git history) & `.gitignore` | **PASS (with P1 gaps)** | Zero leaked API keys, passwords, tokens, private emails, or `.env`/PDF commits across all 4 commits. `.gitignore` lacks rules for ad-hoc CSV exports (must keep `!sources_manifest.csv` and `!docs/checker_review_template.csv`), raw dumps, and `*.tmp` outside `eval-results/`. |
| 4 | 4 Phase 1 docs + `sources_manifest.csv` | **INCOMPLETE (P1)** | `sources_manifest.csv` has `PENDING_COPY_TEST`, unedited placeholder note, invalid cp1252 `0x97` byte, and omits `sources/po guide.txt`. All 3 audited docs remain stale/placeholder-filled. |
| 5 | Other config/security/migration/port defects | **WARN (P0/P1)** | Unauthenticated `/api/dev/**` on `0.0.0.0:8080`, CSV formula injection in `CheckerCsvService`, `@Transactional` wrapping external HTTP calls in `McqDraftService`, no CORS config, `DB_NAME` mismatch in `docker-compose.yml`, stale `v1.2` eval report. |

---

## P0 Blockers

### P0-1: `EMBEDDING_MODEL_VERSION` mismatch (`001` vs `v1`) breaks retrieval & triggers full re-embed
- **Evidence:**
  - `.env:19-22` (non-secret values only; secret keys redacted):
    ```text
    DB_URL=jdbc:postgresql://localhost:5432/postprep
    DB_USER=postprep
    DB_PASS=<REDACTED:len=19>
    AI_PROVIDER=gemini
    GEMINI_API_KEY=<REDACTED:len=53>
    OLLAMA_BASE_URL=http://localhost:11434
    OLLAMA_CHAT_MODEL=gemma3:4b
    EMBEDDING_MODEL=gemini-embedding-001
    EMBEDDING_MODEL_VERSION=001
    EMBEDDING_DIMENSIONS=768
    GEMINI_CHAT_MODEL=gemini-3.5-flash-lite
    ```
  - `eval-results/2026-12-21_195056_gemini-embedding-001_768d_retrieval.json:5-7`:
    ```json
    "embeddingModel" : "gemini-embedding-001",
    "embeddingModelVersion" : "v1",
    "outputDimensionality" : 768,
    ```
  - `backend/src/test/java/com/dakprep/embedding/BilingualRetrievalEvalTest.java:74` defaults `EMBEDDING_MODEL_VERSION` to `"v1"`.
  - `backend/src/test/java/com/dakprep/eval/DualModelEvalTest.java:112` defaults `EMBEDDING_MODEL_VERSION` to `"v1"`.
  - `backend/src/main/java/com/dakprep/embedding/GeminiChunkEmbeddingClient.java:42` defaults blank `modelVersion` to `"v1"`.
  - `backend/src/main/java/com/dakprep/embedding/VectorSearchService.java:69` and `:145` perform exact matching:
    ```sql
    -- searchTopK (line 145)
    AND embedding_model = ?
    AND embedding_model_version = ?
    AND vector_dims(embedding) = ?
    ```
- **Verification note:** Direct `docker exec dakprep-postgres psql ...` was denied inside the sandbox (`permission denied while trying to connect to the docker API at npipe:////./pipe/docker_engine`), so stored DB version (`v1` across 396 chunks) is evidenced from `eval-results/2026-12-21_195056_gemini-embedding-001_768d_retrieval.json:6` and `eval-results/OVERNIGHT_RUN_REPORT.md:32`.
- **Impact:** Running Spring Boot with `.env` causes `McqDraftService.generateDraft()` to query `embedding_model_version = '001'`, match 0 of 396 chunks, and fail with `IllegalStateException("No embedded chunks available for retrieval")` (`McqDraftService.java:106`). Running `embedPendingChunks()` matches `IS DISTINCT FROM '001'` (`VectorSearchService.java:69`) and re-embeds all 396 chunks (~670s + quota burn).

### P0-2: Executable backend JAR is stale relative to `backend/src`
- **Evidence:**
  - `backend/target/dakprep-backend-0.1.0-SNAPSHOT.jar`: `LastWriteTime = 2026-12-22 02:29:45`, `Size = 84,289,548` bytes.
  - `backend/target/dakprep-backend-0.1.0-SNAPSHOT.jar.original`: `LastWriteTime = 2026-12-22 02:29:44`, `Size = 126,627` bytes.
  - Inside JAR (`BOOT-INF/classes/`):
    - `com/dakprep/draft/McqDraftValidator.class`: `2026-12-22 02:29:26`, `6,927` bytes (vs `target/classes/.../McqDraftValidator.class`: `09:22:40`, `9,096` bytes).
    - `com/dakprep/draft/McqDraftPromptBuilder.class`: `2026-12-22 02:29:26`, `5,318` bytes (vs `target/classes/...`: `09:22:40`, `5,732` bytes).
    - `com/dakprep/draft/GeneratedMcqPayload.class`: `2026-12-22 02:29:26`, `2,991` bytes (vs `target/classes/...`: `09:22:40`, `2,870` bytes).
  - Source files newer than JAR (commit `58c1dfd`, `Resolve MCQ citations server-side via citationChunkId`, `2026-12-22 09:10:56`):
    - `backend/src/main/java/com/dakprep/draft/GeneratedMcqPayload.java` (`09:06:04`)
    - `backend/src/main/java/com/dakprep/draft/McqDraftPromptBuilder.java` (`09:06:04`)
    - `backend/src/main/java/com/dakprep/draft/McqDraftValidator.java` (`09:06:57`)
    - `backend/src/test/java/com/dakprep/draft/McqDraftValidatorTest.java` (`09:06:22`)
    - `backend/src/test/java/com/dakprep/eval/DualModelEvalTest.java` (`09:06:04`)
  - Frontend comparison: `frontend/dist/index.html` is `2026-12-22 09:51:28`; **0** files under `frontend/src/` are newer than `dist`.
- **Impact:** Running `java -jar backend/target/dakprep-backend-0.1.0-SNAPSHOT.jar` runs pre-`58c1dfd` bytecode (`v1.0-grounded-mcq`, no `citationChunkId` server-side resolution).

### P0-3: Latest `v1.2-grounded-mcq` dry run still fails `< 20%` rejection bar & lets cross-chunk clause text pass
- **Evidence:**
  - `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json` (newer than `eval-results/OVERNIGHT_RUN_REPORT.md`!):
    - `promptVersion`: `"v1.2-grounded-mcq"`, `model`: `"gemini-3.5-flash-lite"`
    - `draftRejectionRatePct`: **`20.0`** (`1/5` failed — target `< 20%`). `DRY-03` failed with `Malformed MCQ JSON output from model: Unexpected character (']' (code 93))` despite `finishReason: "STOP"` and `rawOutputLength: 1056`.
    - `exactClauseAccuracyPct`: **`60.0`** (`3/5`). `DRY-05` passed validation with `citedChunkId: 273`, `citedPage: 259`, `citedClause: "155. Deposits"`, `expectedPages: [260]`, `pageMatch: false`.
    - `ollama`: `"SKIPPED_UNREACHABLE"` (`http://localhost:11434`).
  - Root cause for `DRY-05` in `backend/src/main/java/com/dakprep/draft/McqDraftValidator.java:140-143`:
    ```java
    if (chunkClauseLower.contains(claimedLower) || chunkTextLower.contains(claimedLower)) {
        return normalizedClaimed;
    }
    ```
    Any clause heading mentioned anywhere in the body text of chunk `273` (`p.259`, header `153. Salient Features`) is accepted as `citationClause`, pairing `p.259` with `"155. Deposits"`.
- **Impact:** Even with `citationChunkId`, `v1.2` does not guarantee clause-to-page integrity when a chunk body mentions an adjacent heading, and malformed JSON still occurs under `responseMimeType: application/json`. No Ollama comparison has ever run.

### P0-4: Unauthenticated `/api/dev/**` endpoints bound to all interfaces (`0.0.0.0:8080`)
- **Evidence:**
  - `backend/src/main/java/com/dakprep/ingest/DevIngestController.java:16-18` — no `@Profile` guard.
  - `backend/src/main/java/com/dakprep/draft/DevMcqDraftController.java:11-13` — no `@Profile` guard.
  - `backend/src/main/java/com/dakprep/review/DevReviewCsvController.java:18-20` — no `@Profile` guard.
  - `backend/pom.xml:40` — Spring Security intentionally deferred until Phase 4.
  - `backend/src/main/resources/application.yml:32-33` — sets `server.port: ${SERVER_PORT:8080}` with no `server.address: 127.0.0.1`.
- **Impact:** While Spring Boot runs, any reachable host can trigger paid Gemini drafting (`POST /api/dev/questions/draft`), re-ingestion (`POST /api/dev/ingest`), CSV export (`GET /api/dev/review/export-csv`), or promote arbitrary questions to `VERIFIED` via forged distinct checker names (`POST /api/dev/review/import-csv`).

---

## P1 Drift & Security Risks

### P1-1: `.env` loading works only from repo root or `backend/`, and config files are out of sync
- **Does Spring Boot load `.env`?** **YES** — `backend/src/main/resources/application.yml:4-7` uses:
  ```yaml
  spring:
    config:
      import:
        - optional:file:../.env[.properties]
        - optional:file:.env[.properties]
    profiles:
      active: ${AI_PROVIDER:gemini}
  ```
  There is no `dotenv` dependency in `backend/pom.xml`.
- **Fragility / Drift found:**
  1. `optional:` silently swallows a missing `.env` when launched from any cwd other than repo root or `backend/` (e.g., `backend/target/` or misconfigured IDE run config).
  2. `.env.example:19-20` still contains `EMBEDDING_MODEL=TBD_AFTER_PHASE2_RETRIEVAL_TEST` and `EMBEDDING_MODEL_VERSION=TBD`, and omits `EMBEDDING_DIMENSIONS` and `GEMINI_CHAT_MODEL`.
  3. `backend/src/main/resources/application.yml:39-41` retains stale comment `# Do NOT lock permanently in .env until Step 5 bilingual retrieval results are approved.` and defaults to `TBD_AFTER_PHASE2_RETRIEVAL_TEST` / `TBD`.
  4. `docker-compose.yml:9,15` uses `${DB_NAME:-postprep}`, which is absent from both `.env` and `.env.example` (only `DB_URL` is defined). Changing the database name in `DB_URL` will silently diverge from Docker's `POSTGRES_DB`.
  5. `.env` has non-ASCII UTF-8 bytes on comment-only lines 11 and 18 (em-dashes; keys/values are pure ASCII). Line endings are LF (no CRLF, no BOM).
  6. `backend/src/main/resources/application-gemini.yml:10-12` and `.env:22` both use `GEMINI_CHAT_MODEL=gemini-3.5-flash-lite` (matching `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json:19`). While `gemini-3.5-flash-lite` succeeds against the current key (`application-gemini.yml:10-11` documents HTTP 404 on `gemini-2.5-flash`), `.env:11` / `.env.example:11` claim `"Paid Gemini API Key (Google AI Studio — billing enabled)"`, contradicting `eval-results/OVERNIGHT_RUN_REPORT.md:114` which hit the **Free Tier** `30,000 embed tokens/min` limit.

### P1-2: `/api/health` omits active chat/embedding model config
- **Evidence:** `backend/src/main/java/com/dakprep/health/HealthController.java:52-57` and `HealthResponse.java:3-8`.
- **Leak check:** PASS — no API keys, passwords, or JDBC URLs exposed (only `status`, `database.status/name`, `pgvector.status/version`, `aiProvider`).
- **Blind spot:** Omits `chatModel`, `embeddingModel`, `embeddingModelVersion`, `embeddingDimensions`, and `geminiKeyConfigured` (boolean). Consequently, `/api/health` reports `HTTP 200 UP` even when `EMBEDDING_MODEL_VERSION=001` breaks vector search or `EMBEDDING_MODEL` is `TBD` or `GEMINI_API_KEY` is blank.

### P1-3: CSV formula injection in `CheckerCsvService.escapeCsv()`
- **Evidence:** `backend/src/main/java/com/dakprep/review/CheckerCsvService.java:297-305`:
  ```java
  private static String escapeCsv(String value) {
      if (value == null) return "";
      boolean needsQuotes = value.contains(",") || value.contains("\"")
              || value.contains("\n") || value.contains("\r");
      if (!needsQuotes) return value;
      return "\"" + value.replace("\"", "\"\"") + "\"";
  }
  ```
- **Impact:** Cells starting with `=`, `+`, `-`, `@`, `\t`, or `\r` (from LLM-generated content or reviewer text) are exported un-prefixed and will be evaluated as formulas by Google Sheets / Excel.

### P1-4: 4 unfinished Phase 1 docs + `sources_manifest.csv` uncommitted diff & corruption
- **`sources_manifest.csv`** (uncommitted `git diff` + invalid UTF-8):
  - Contains invalid UTF-8 byte `0x97` (Windows-1252 em-dash) at byte offset `678` on line 3; `read_file` rejects the file as binary. `SourceManifestReader.java:63-68` hides this via a `windows-1252` fallback.
  - Line 3 (`cbs2026 Part-I.pdf`): `text_copy_test_passed` is still `PENDING_COPY_TEST`, `doc_version` is empty. File exists (`6,028,085` bytes) and SHA-256 **matches**: `14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246`. Note: `pdftotext` and Python PDF libraries (`pypdf`, `PyPDF2`, `fitz`, `pdfplumber`, `pdfminer`) are not installed in this environment; PDFBox text extraction was previously confirmed on `387 / 389` pages per `eval-results/OVERNIGHT_RUN_REPORT.md:107`.
  - Line 2 (`po guide 1.pdf`): File exists (`388,890` bytes) and SHA-256 **matches**: `5DEEB0C1AD4C58587DD94A3AC8B8F5A0CB65E67563BFB2D10FDCAE103D238598`. `text_copy_test_passed` is lowercase `yes`. `notes` still holds the unedited prompt text: `"replace the copy-test reminder with a warning that it is the 1985 historical base edition and numerical limits/rates must be cross-checked against Post Office Regulations, 2024 / current circulars."`
  - **Manifest gap:** `sources/po guide.txt` (`2,571` bytes, 52 lines, SHA-256 `C260632EC616E2E03B994FC23360813656AE378C9538274F1D8480F7EBE72578`) exists in `sources/` but is NOT listed in `sources_manifest.csv`.
- **`docs/DECISION_RISK_LOG.md`** (last updated `19 Dec 2026`):
  - Does NOT record locking `gemini-embedding-001` (`768d`), `V2__lock_embedding_vector_768.sql`, chat model switch (`gemini-2.5-flash` 404 → `gemini-3.5-flash-lite`), `jsonMode`/`2048` tokens, or cross-chunk citation risk.
  - Still shows `"Paid Gemini key and data terms read"` and `"Skeleton source PDF chosen, text copy test done"` open/blank.
  - Related: `docs/MODEL_BENCHMARK_SCORECARD.md` has zero filled rows across all 3 benchmark tables.
- **`docs/PRIVACY_AND_TERMS_BETA.md`**:
  - Line 24 still has placeholder **`[INSERT_ADMIN_CONTACT_EMAIL_BEFORE_LAUNCH]`**.
  - Line 19 still has placeholder `*(confirm and paste a plain-language summary of the current Gemini API data terms here after reading them in Google AI Studio)*`.
- **`docs/CONTENT_AUDIT_AND_LEVELS.md`** (prepared `19 Dec 2026`):
  - Section 1 table cells for URL, Date/Version (`PO Guide Part I`), `Text Copy-Paste OK?`, and `Included in v1?` are blank.
  - Does NOT list `cbs2026 Part-I.pdf` (`POSB CBS Manual, 2026 Part-I`, the active Phase 2 source).
  - Contains no 1-line deleted-guide note and does not reference `sources/po guide.txt`.
  - Related: `docs/VERIFIED_FACTS_REGISTER.md` still marks `SB-2026-13` as `UNCONFIRMED` with blank verifiers.

### P1-5: `@Transactional` wraps external Gemini HTTP calls & creates client per request
- **Evidence:** `backend/src/main/java/com/dakprep/draft/McqDraftService.java:68-127`.
- `generateDraft()` holds a PostgreSQL transaction/connection open during both `embeddingClient.embedQuery()` (line 99) and `chatModel.call(prompt)` (line 122), each taking 2–15s.
- Line 93 instantiates `new GeminiChunkEmbeddingClient(...)` on every request instead of injecting a singleton bean.

### P1-6: No backend CORS config
- **Evidence:** `git grep` found zero occurrences of `CrossOrigin`, `cors`, or `WebMvcConfigurer` in `backend/`.
- Currently masked by Vite dev proxy (`frontend/vite.config.ts:8-13` forwarding `/api` → `http://localhost:8080`). Any separate-origin frontend build will fail CORS requests.

### P1-7: `.gitignore` gaps for exported CSVs, raw dumps & temp files
- **Secret & git-history scan result:**
  - Checked all 4 commits (`de31557`, `ac4867c`, `58c1dfd`, `e3dd460`) for API key prefixes (`AIza`, `AQ.`), `GEMINI_API_KEY=`, `POSTGRES_PASSWORD=`, `DB_PASS=`, `sk-`, `ghp_`, private keys, and personal email domains.
  - Only 2 regex hits (both safe placeholders):
    - `de31557` `.env.example` (`DB_PASS`, matchLen=27 — `change_me_local_dev`)
    - `ac4867c` `docker-compose.yml` (`DB_PASS`, matchLen=16 — `${DB_PASS:?DB_PASS must be set in .env}`)
  - `.env`, `sources/`, `eval-results/`, `.idea/`, `backend/target/`, `frontend/dist/`, and `frontend/node_modules/` are all properly ignored (`git status --ignored -s`).
  - Only legitimate CSV templates/manifests are tracked: `sources_manifest.csv` and `docs/checker_review_template.csv` (31 columns match `CheckerCsvService.TEMPLATE_HEADERS` verbatim).
- **Gaps in `.gitignore`:**
  - No rule ignoring ad-hoc checker CSV exports (e.g., `checker_review_export*.csv`, `*_export.csv`, `exports/`). If adding `*.csv`, explicitly negate `!sources_manifest.csv` and `!docs/checker_review_template.csv`.
  - No rule ignoring raw scraped text dumps (e.g., `dumps/`, `raw/`), `frontend/coverage/`, `*.tsbuildinfo`, or `*.tmp` outside `eval-results/` (line 27 only covers `eval-results/*.tmp`).

### P1-8: `eval-results/OVERNIGHT_RUN_REPORT.md` is stale
- Stops at `v1.1-grounded-mcq` (`eval-results/2026-12-21_211149_dual_model_5q_dry_run.json`), omitting both commit `58c1dfd` (`citationChunkId` / `v1.2-grounded-mcq`) and the newer `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json` (`20.0%` rejected, `DRY-05` `p.259` vs `[260]`).

---

## P2 Cleanup

### P2-1: 18 stray smoke-test log files in `backend/target/`
- `health-check-run.log`, `health-check-run.err.log`, `ollama-check.log`, `ollama-check.err.log`, `step3-run.log`, `step3-err.log`, `step4-run.log`, `step4-err.log`, `step4-run2.log`, `step4-err2.log`, `step6-smoke.log`, `step6-smoke-err.log`, `step6-smoke2.log`, `step6-smoke2-err.log`, `step6-smoke3.log`, `step6-smoke3-err.log`, `polish-smoke.log`, `polish-smoke-err.log` (all dated `2026-12-22 00:40–02:31`). Clean via `mvn clean package`.

### P2-2: Local `.idea/` directory present
- Contains 6 files (`.gitignore`, `dakprep.iml`, `misc.xml`, `modules.xml`, `vcs.xml`, `workspace.xml`), properly ignored by `.gitignore:20`.

### P2-3: `PostPrep AI` vs `DakPrep` naming & stale "no runnable code" headers
- `README.md:1,3`, `docs/01_PROJECT_CONTEXT.md:1,4`, `docs/CONTENT_RULES.md:1`, `docs/DECISION_RISK_LOG.md:1`, `docs/PRIVACY_AND_TERMS_BETA.md:6` still say `PostPrep AI` and `"no runnable code yet"`, while code, `pom.xml`, `frontend/package.json`, and `docker-compose.yml` use `DakPrep` (DB name remains `postprep`). `README.md` does not mention `backend/` or `frontend/`.

### P2-4: Branch ahead of `origin/main` by 3 unpushed commits
- `ac4867c`, `58c1dfd`, `e3dd460` are local only; `sources_manifest.csv` has uncommitted edits.

### P2-5: Minor code hygiene items
- `backend/src/main/java/com/dakprep/embedding/VectorSearchService.java:10` Javadoc still claims `chunks.embedding` is untyped with no index (stale after `V2__lock_embedding_vector_768.sql`).
- `backend/src/main/java/com/dakprep/ingest/DevIngestController.java:33-53` returns ad-hoc `Map.of("error", ...)` instead of `GlobalExceptionHandler`'s `ApiError` record.
- `backend/src/main/java/com/dakprep/review/CheckerCsvService.java:209` allocates `errors` list, never populates it (always returns `[]`).
- `backend/src/main/java/com/dakprep/practice/ReportQuestionRequest.java:6-12` lacks `@Size(max = ...)` bounds on `reporterEmail` and `reason`.
- `backend/src/main/java/com/dakprep/common/GlobalExceptionHandler.java:25,38,48,53` returns raw `ex.getMessage()` on 400/404/409 (review before Phase 4 public exposure).
- `backend/src/main/resources/db/migration/.gitkeep` is still bundled inside the JAR.

---

## Recommended Phase 2 Fix Order (Not Applied)

1. **Fix `EMBEDDING_MODEL_VERSION` (P0-1):** Change `.env:20` from `001` to `v1` (to match the 396 stored vectors — zero re-embed cost) OR explicitly migrate DB + defaults if `001` is intentionally wanted. Verify via `SELECT embedding_model, embedding_model_version, vector_dims(embedding), count(*) FROM chunks GROUP BY 1,2,3;`.
2. **Rebuild JAR & purge stray logs (P0-2, P2-1):** Run `mvn -f backend/pom.xml clean package` so `dakprep-backend-0.1.0-SNAPSHOT.jar` includes `58c1dfd` and removes the 18 stray `.log` files.
3. **Tighten `McqDraftValidator.resolveClause()` (P0-3):** Use the matched chunk's own `clause_ref` when the model returns a heading that only appears inside body text (or reject mismatched headings), and investigate why `DRY-03` emitted malformed JSON `]` with `finishReason: STOP`. Run Ollama leg if dual-model comparison is still required.
4. **Lock down `/api/dev/**` (P0-4):** Add `@Profile("!prod")` (or `dev` profile) to `Dev*Controller` classes and set `server.address: ${SERVER_ADDRESS:127.0.0.1}` in `application.yml` until Phase 4 Spring Security lands.
5. **Neutralize CSV formula injection (P1-3):** Prefix cells beginning with `=`, `+`, `-`, `@`, `\t`, or `\r` with `'` in `CheckerCsvService.escapeCsv()` (add unit test).
6. **Sync config & `/api/health` (P1-1, P1-2, P1-5, P1-6):**
   - Update `.env.example` and `application.yml` defaults/comments (`gemini-embedding-001`, `v1`, `768`, `gemini-3.5-flash-lite`); add `DB_NAME` to `.env.example` or drop unused fallback mismatch.
   - Add non-secret `chatModel`, `embeddingModel`, `embeddingModelVersion`, `embeddingDimensions`, and `geminiKeyConfigured` fields to `HealthResponse` / `HealthController`.
   - Move external embedding/chat calls out of `@Transactional` and expose `GeminiChunkEmbeddingClient` as a reusable bean.
   - Add `server`/env-driven CORS allowlist for non-proxy frontend builds.
7. **Complete Phase 1 docs & manifest hygiene (P1-4, P1-7, P1-8, P2-3):**
   - Re-save `sources_manifest.csv` as clean UTF-8 (remove `0x97`), update `cbs2026 Part-I.pdf` `text_copy_test_passed` and `doc_version`, replace the placeholder instruction in `po guide 1.pdf` `notes`, standardize `yes`/`YES`, and decide whether to track or remove `sources/po guide.txt`.
   - Update `docs/DECISION_RISK_LOG.md`, `docs/MODEL_BENCHMARK_SCORECARD.md`, `docs/CONTENT_AUDIT_AND_LEVELS.md`, and `docs/PRIVACY_AND_TERMS_BETA.md` (replace `[INSERT_ADMIN_CONTACT_EMAIL_BEFORE_LAUNCH]` and Gemini data terms placeholder).
   - Check Google AI Studio billing tier vs Free Tier quota note in `.env` / `.env.example`.
   - Extend `.gitignore` for `*_export*.csv`, `checker_review_export*.csv`, `*.tmp`, `frontend/coverage/`, `*.tsbuildinfo` (preserving `!sources_manifest.csv` and `!docs/checker_review_template.csv`).

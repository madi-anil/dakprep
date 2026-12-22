FAIL

# Agent 4 — Adversarial Final Review (Pass/Fail Gate)

**Repository:** `C:\student-tribe-java\final-projects\dakprep`  
**Reviewed:** 22 Dec 2026  
**Overall Verdict:** **`FAIL`**

## Gate Split Summary

| Gate | Status | Justification |
|---|---|---|
| **Phase 2 Infrastructure & Cleanup Baseline** | **CONDITIONAL PASS** | Live Postgres (`gemini-embedding-001`, `v1`, `768`, `396` chunks), `127.0.0.1:8080` bind, `/api/health` non-secret payload, `@Profile("!prod")` bytecode on all 3 dev controllers, `sources/po guide.txt` deletion + SHA-256 log, valid UTF-8 `sources_manifest.csv`, `59/59` passing tests, and `0` PowerShell parse errors are all verified. Held back from clean pass by real P0/P1 defects in `CheckerCsvService.java` and `PyqIngestionPolicyValidator.java`. |
| **Phase 3 / 50-Question Golden Set (`>=48/50` gate)** | **HARD FAIL** | `DRY-03` JSON failure (`20.0%` rejected, misses `<20%` bar), `DRY-05` page mismatch (`3/5 = 60.0%` exact page+fact), Ollama leg `SKIPPED_UNREACHABLE`, live DB has only `1` question (`DRAFT`) and `[]` from `/api/questions/practice`, Post Office Act 2023 / Rules 2024 / Regulations 2024 PDFs missing, Free Tier Gemini quota observed, and `PyqIngestionPolicyValidator` is unwired + bypassable. |

---

## 1. Confirmed Defects & Bypasses (Ranked)

### P0 — Export/Import CSV Round-Trip Cannot Verify Any Question + Orphan Option Approval
- **`backend/src/main/java/com/dakprep/review/CheckerCsvService.java:146`** (`exportCsv`) writes only the 31-column `TEMPLATE_HEADERS` (no `approval_a..d` columns). Live `GET http://127.0.0.1:8080/api/dev/review/export-csv` confirms `approval_a..d` are absent from the header.
- **`backend/src/main/java/com/dakprep/review/CheckerCsvService.java:211-218, 256-264`** (`importCsv`) refuses to bulk-approve options on 31-column imports (fixing the old bulk-approval bug), so **a reviewer who downloads `/api/dev/review/export-csv`, fills in both checkers + quotes + verdicts, and re-uploads it can never move a question from `DRAFT` to `VERIFIED`**. (`CheckerCsvServiceTest.java:142-167`, `import31ColumnCsvDoesNotBulkApprovePendingOptions`, explicitly locks in this dead-end behavior.)
- **`backend/src/main/java/com/dakprep/review/CheckerCsvService.java:256-274`**: On the undocumented 35-column `EXTENDED_TEMPLATE_HEADERS` path, `approval_a..d = APPROVED` are persisted to `questionRepository.save(question)` **even when `checker_1_verdict` and `checker_2_verdict` are both blank**, leaving options marked `APPROVED` with zero `question_reviews` rows.

### P1 — `CheckerCsvService.escapeCsv()` Formula Injection Bypass (Executed Proof)
- **`backend/src/main/java/com/dakprep/review/CheckerCsvService.java:433-449`** only checks `safe.charAt(0)` against `=`, `+`, `-`, `@`, `\t`, `\r`.
- Executed via reflection against `backend/target/classes`:
  - `CSV [=CMD|' /C calc'!A0] -> ['=CMD|' /C calc'!A0]` (neutralized)
  - `CSV [ =1+1] -> [ =1+1]` (**BYPASS — leading space**)
  - `CSV [  =CMD|' /C calc'!A0] -> [  =CMD|' /C calc'!A0]` (**BYPASS — leading spaces**)
  - `CSV [\n=1+1] -> ["\n=1+1"]` (**BYPASS — leading LF not checked**)
  - `CSV [\r\n=1+1] -> ["'\r\n=1+1"]` (neutralized)
  - `CSV [\t=1+1] -> ['\t=1+1]` (neutralized)
  - `CSV ["=1+1"] -> ["""=1+1"""]` (raw quote-wrapped formula, not prefixed)
  - `CSV [normal\n=CMD|' /C calc'!A0] -> ["normal\n=CMD|' /C calc'!A0"]` (embedded LF formula unprefixed)
  - `CSV [<null>] -> []` (safe)

### P1 — `PyqIngestionPolicyValidator` Is Unwired Dead Code at Runtime
- Searching all Java sources under `backend/src/main/java` outside `\pyq\` returned **zero references** to `PyqIngestionPolicyValidator`, `com.dakprep.pyq`, `RawPyqRecord`, `VerifiedQuestionCandidate`, or `ManifestIndex`.
- It is only invoked by `PyqIngestionPolicyValidatorTest.java`. It does **not** guard `PdfIngestionService`, `McqDraftService`, `CheckerCsvService`, or `QuestionVerificationService`.

### P1 — `PyqIngestionPolicyValidator` Torture Test Bypasses (Executed Proof)
Executed directly against compiled `backend/target/classes` using a standalone harness (`Probe.java` in scratch dir, zero repo edits):

#### (a) Scanned Hindi PDF / OCR Errors
- **Mojibake `\uFFFD` completely undetected** (`PyqIngestionPolicyValidator.java:105-115, 198-205`):
  - `(a1) Hindi OCR mojibake U+FFFD w/ conf=0.99` -> `eligible=true, resultingStatus=APPROVED, rejectionCodes=[]`
  - `(a2) Raw Hindi PDFBOX_TEXT w/ U+FFFD + null conf` -> `eligible=true, resultingStatus=READY_FOR_OFFICIAL_DRAFTING, rejectionCodes=[]`
- **BCP-47 Indic tag bypass** (`PyqIngestionPolicyValidator.java:33, 249-253`): `INDIC_LANGUAGES = Set.of("hi", "te", "mr")` uses exact string equality.
  - `(a3) Hindi BCP-47 'hi-IN' conf=0.91` -> `eligible=true, resultingStatus=APPROVED` (bypasses `0.95` Indic floor!)
- **Non-finite / out-of-range `ocrConfidence` bypass** (`PyqIngestionPolicyValidator.java:106-114, 199-204`):
  - `(a4) ocrConfidence=Infinity` -> `eligible=true, resultingStatus=APPROVED` (missing `> 1.0` / `!Double.isFinite` check)
  - `(a5) Raw OCR conf=NaN` -> `eligible=true, resultingStatus=READY_FOR_OFFICIAL_DRAFTING` (`quarantineRawPyq` lacks `Double.isNaN` check; `NaN < minOcr` is `false`!)

#### (b) 2019 PYQ Changed Under Post Office Rules 2024
- **Spoofed `ruleEffectiveDate` bypasses pre-cutoff check** (`PyqIngestionPolicyValidator.java:302-326`):
  - `(b1) 2019 PYQ w/ spoofed ruleEffectiveDate=2025-01-01 + Registered Post/VPP/MO` -> `eligible=true, resultingStatus=APPROVED, detectedRuleChangeTags=[]`
  - `(b2) null examDate + ruleEffectiveDate=2025-01-01 + po guide 1.pdf` -> `eligible=true, resultingStatus=APPROVED`
  - `(b3) 2025 exam + 2024-01-01 rule + VPP/MO/registered post` -> `eligible=true, resultingStatus=APPROVED`
  - `(c7) po guide 1.pdf (manifest issue_date=1985-07-01!) w/ spoofed ruleEffectiveDate=2025-01-01` -> `eligible=true, resultingStatus=APPROVED` (validator never cross-checks `ruleEffectiveDate` against `ManifestEntry.issueDate()`)
- **Missing high-risk keywords** (`PyqIngestionPolicyValidator.java:39-43`): `"registered post"`, `"money order"`, `"vpp"`, and `"value payable"` are absent from `PO_RULES_KEYWORDS`.
- **Stale `SB_ORDER_RATE_LIMIT` / `PLI_RPLI_CIRCULAR` accepted** (`PyqIngestionPolicyValidator.java:321-324`): only checks `ruleEffectiveDate == null`.
  - `(c6) SB/PLI w/ stale ruleEffectiveDate=2020-01-01` -> `eligible=true, resultingStatus=APPROVED`
- **Naive substring false positives** (`PyqIngestionPolicyValidator.java:359-366`):
  - `"sapost.blogspot.com"` triggers `IT_2_0_APT` because `"sapost"` contains `"sap"` (seen in `(c1)`).
  - `"applies"` triggers `PLI_RPLI_CIRCULAR` because `"applies"` contains `"pli"` (seen in `(c8)`).

#### (c) Unmanifested Blog Answers & Origin Spoofing
- **Manifest SHA-256 never compared** (`PyqIngestionPolicyValidator.java:99-103`): only checks 64-char hex regex, NOT equality with `ManifestEntry.sha256Hash()`.
  - `(c1) Fake SHA ("DEADBEEF"*8) + null chunkId + generic listing URL` -> `eligible=true, resultingStatus=APPROVED`
- **Manifest `official_url` never compared** (`PyqIngestionPolicyValidator.java:76-97`):
  - `(c3) Mismatched officialSourceUrl (https://random.gov.in/something-else)` -> `eligible=true, resultingStatus=APPROVED`
- **Caller-spoofed `sourceOriginType` bypasses blog intake quarantine** (`PyqIngestionPolicyValidator.java:168-179`): `quarantineRawPyq()` never inspects `fetchedFromUrl`!
  - `(c2) Raw blog URL https://sapost.blogspot.com/2026/key.html w/ spoofed OFFICIAL_DOP_GOV_IN + externalAnswerKeyQuarantined=false + externalExplanationStripped=false` -> `eligible=true, resultingStatus=READY_FOR_OFFICIAL_DRAFTING`
- **`CheckerStatus.VERIFIED` rejected by `validateForVerifiedBank()`** (`PyqIngestionPolicyValidator.java:142-145`):
  - `(c4) checkerStatus=VERIFIED` -> `eligible=false, resultingStatus=QUARANTINED, rejectionCodes=[ERR_INCOMPLETE_DUAL_CHECK]` (enum mismatch with `QuestionStatus.VERIFIED`).
- **Generic listing URL accepted everywhere**: `https://www.indiapost.gov.in/documents/guidelines` is accepted in `sources_manifest.csv`, live row 1 (`citation_a..d`), `McqDraftValidator`, and `PyqIngestionPolicyValidator` (no deep-link / document-level provenance check).

### P2 — Smaller Code, Script, and Doc Defects
1. **`McqDraftValidator.isAllowedOfficialUrl()` (`McqDraftValidator.java:140-169`)** — Strong against spoofs (`http://`, trailing dot, `gov.in.evil.com`, `evilgov.in`, `user:pass@`, `\@`, IPv4, IPv6, `javascript:`, `file://`, `\0`, `\r\n`, `xn--gov-8ka.in`, `bit.ly`, `SAPOST.BLOGSPOT.COM`, `potoolsblog.in` all returned `false`). Minor gaps:
   - `https://indiapost.gov.in:9999/a` -> **`true`** (non-443 port allowed)
   - `https://www.gov.in/redirect?to=https://evil.com` -> **`true`** (expected for pure host allowlist, worth noting)
   - `resolveClause()` (`McqDraftValidator.java:171-189`) **kept** `matchedChunk.content()` matching (good for multi-rule chunks, but same behavior allowed `DRY-05` cross-chunk page mismatch to pass validation).
2. **`CheckerCsvService.resolveCitationChunkIds()` (`CheckerCsvService.java:99-135`)**:
   - **N+1 query**: calls `findBySource_DocumentTitleIgnoreCaseAndPageNumberAndSupersededFalseOrderByChunkIndexAsc` once per question inside a loop.
   - Falls back to **all** non-superseded chunks on that page when clause matching fails (explains live row 1 returning `46|47`).
   - 2-arg constructor passes `documentChunkRepository = null`, silently omitting all chunk IDs.
3. **`McqDraftService.java:189-222`**:
   - Confirmed **NO `@Transactional`** on class or `generateDraft()` (`McqDraftServiceTest.java:46-148` verifies external calls run outside tx).
   - Cache key mismatch bug (`McqDraftService.java:209`): compares `existing.modelVersion().equals(embeddingProperties.modelVersion())` without trimming or normalizing blank -> `"v1"`, whereas `GeminiChunkEmbeddingClient.java:43` trims and defaults blank to `"v1"`. Blank/padded env var causes cache miss every call.
   - `loadDraftContext()` calls `sourceDocumentRepository.findAll()` instead of a targeted lookup by `fileName`.
4. **`scripts/dev-up.ps1` & `scripts/dev-down.ps1`**:
   - Both parse with **`0` PowerShell 5.1 syntax errors**. No secret values printed (`Load-DotEnv` prints only `$count`).
   - `dev-up.ps1:39` (`Load-DotEnv`): does not strip surrounding quotes (`"..."` / `'...'`) from `.env` values.
   - `dev-up.ps1:80`: `Test-TcpPort '127.0.0.1' 5432` skips `docker compose up -d postgres` even if an unrelated Postgres instance holds port 5432.
   - `dev-up.ps1:107-143`: if another process holds 8080, still polls `/api/health` against it; if `/api/health` times out, prints a warning and exits `0` instead of failing.
   - `dev-down.ps1:25`: `taskkill /PID $pidVal /T /F` does not verify process name before killing a stale/recycled PID.
5. **Doc / Repo Hygiene**:
   - `docs/DECISION_RISK_LOG.md:26` (Blocker B3): stale note saying live DB `embedding_model_version` query couldn't be run — already verified live outside sandbox (`v1`, `396` rows, `768d`).
   - `.env:8`: stale comment says `(paid API)` while `.env.example:13` correctly notes observed Free Tier.
   - `docs/PRIVACY_AND_TERMS_BETA.md:24`: contains personal email `anil.791120@gmail.com` (not a secret/token, noted for repo visibility awareness).
   - `backend/target/surefire-reports/2026-12-22T01-01-33_113-jvmRun1.dumpstream` exists (harmless forked-JVM attach pipe error; `backend/target/` is gitignored).

---

## 2. Full Verification Checklist

| Check | Result | Exact Evidence |
|---|---|---|
| `git status --short` / diff scope | **PASS** | 22 modified files (`684 ins / 157 del`), untracked: `pyq/`, `McqDraftServiceTest.java`, `docs/agent-runs/`, `scripts/`. No unrelated app code changes. |
| Tracked secrets / exports check | **PASS** | `git ls-files .env .env.* *.csv *.log *.jar raw_pyqs/ exports/ .runtime/` -> only `.env.example`, `docs/checker_review_template.csv`, `sources_manifest.csv`. |
| `.gitignore` rules | **PASS** | `git check-ignore -v`: `.env` (`line 2`), `checker_review_export.csv` (`line 15`), `raw_pyqs/test.json` (`line 21`), `.runtime/backend.pid` (`line 26`), `backend/target/test.log` (`line 30`). `sources_manifest.csv` and `docs/checker_review_template.csv` not ignored. |
| `sources/po guide.txt` deleted + SHA-256 logged | **PASS** | `Test-Path "sources/po guide.txt"` -> `False`; `docs/CONTENT_AUDIT_AND_LEVELS.md:16` records `C260632EC616E2E03B994FC23360813656AE378C9538274F1D8480F7EBE72578`. |
| `sources_manifest.csv` strict UTF-8 | **PASS** | `UTF8_STRICT=OK BOM=False BYTES=783` (PowerShell strict `UTF8Encoding($false, $true)`). |
| `EMBEDDING_MODEL_VERSION=v1` everywhere, no `TBD` | **PASS** | Verified in `.env` (keys/non-secrets only), `.env.example:22-24`, `application.yml:42-44`, live Postgres (`gemini-embedding-001 \| v1 \| 768 \| 396`), live `/api/health`. Only `001` occurrences in configs are model name `gemini-embedding-001`. |
| `backend/target/*.log` deleted | **PASS** | `Get-ChildItem backend/target -Filter *.log` returned empty. |
| Surefire XML exact count | **PASS** | **15 suites, 59 tests, 0 failures, 0 errors, 0 skipped** (`backend/target/surefire-reports/TEST-*.xml`). |
| JAR contains fresh classes | **PASS** | `backend/target/dakprep-backend-0.1.0-SNAPSHOT.jar` (`84318817` bytes) contains `PyqIngestionPolicyValidator.class`, `McqDraftValidator.class`, `McqDraftService.class`, `HealthController.class`, `DevIngestController.class`, `DevMcqDraftController.class`, `DevReviewCsvController.class`, `CheckerCsvService.class`. |
| `@Profile("!prod")` on all 3 dev controllers | **PASS** | Confirmed in source AND via `javap -v` bytecode (`Profile(value=["!prod"])`) on `DevIngestController`, `DevMcqDraftController`, `DevReviewCsvController`. |
| `HealthController` preserves fields, no secrets | **PASS** | Preserves `status`, `database.{status,name}`, `pgvector.{status,version}`, `aiProvider`; adds `chatModel`, `embeddingModel`, `embeddingModelVersion`, `embeddingDimensions`, `geminiKeyConfigured` (boolean). Verified in code, `HealthControllerTest.java`, and live `GET /api/health` (`200`). |
| `McqDraftValidator.isAllowedOfficialUrl()` | **PASS (minor P2)** | Blocked all spoofed hosts/schemes/userinfo/IPs/control chars/blogs; allows non-443 port (`:9999`) and generic listing URLs. `resolveClause()` keeps in-chunk `content()` matching. |
| `McqDraftService` non-`@Transactional` HTTP | **PASS (minor P2)** | No `@Transactional` on class/method; DB save wrapped in `TransactionOperations`. Minor `modelVersion` trim cache-key nit. |
| `CheckerCsvService` export/import & CSV escape | **FAIL (P0/P1)** | 31-col export cannot round-trip to `VERIFIED`; 35-col import approves options without checker verdicts; `escapeCsv` misses leading space and leading `\n`. |
| `PyqIngestionPolicyValidator` wiring & torture test | **FAIL (P1)** | Unwired standalone class; fails mojibake, `hi-IN`, `NaN`/`Infinity`, spoofed `ruleEffectiveDate`, missing `PO_RULES_KEYWORDS`, manifest SHA/URL cross-check, spoofed `sourceOriginType`, `CheckerStatus.VERIFIED`, and substring false positives. |
| `scripts/dev-up.ps1`, `scripts/dev-down.ps1`, `.cmd` | **PASS (minor P2)** | `ParseErrors=0` on both `.ps1` files; no secret leakage; minor port/quote/exit-code/PID-reuse defects listed above. |
| Live DB / Server evidence (caller-verified) | **PASS** | Postgres `postprep` (`v1`, `768`, `396` chunks, `1` question, `1` source), TCP `127.0.0.1:8080`, `/api/health` `200`, `/api/questions/practice` `200 []`, `/api/dev/review/export-csv` `200` (31-col header, `retrieved_chunk_ids=46|47`, generic listing URL, empty `rule_id`). |
| `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json` matches docs | **PASS** | `MODEL_BENCHMARK_SCORECARD.md` and `DECISION_RISK_LOG.md` accurately report `1/5` (`20.0%`) rejected (`DRY-03`), `3/5` (`60.0%`) exact page+fact (`DRY-05` `p.259` vs `[260]`), and Ollama `SKIPPED_UNREACHABLE`. |

---

## 3. Exact Blockers to Unlock Phase 3 & 50-Question Golden Set (`>=48/50` Gate)

1. **Fix CSV review workflow (P0/P1):**
   - Align `exportCsv()` and `importCsv()` headers (either include `approval_a..d` in `exportCsv()` or define a clean review-sheet contract) and prohibit persisting `APPROVED` option status when checker verdicts are absent.
   - Fix `escapeCsv()` to neutralize leading whitespace + formula triggers (`=`, `+`, `-`, `@`) and leading/embedded `\n` formulas, and replace N+1 chunk queries with a batched lookup.
2. **Harden and wire `PyqIngestionPolicyValidator` (P1):**
   - Reject `\uFFFD` mojibake, normalize BCP-47 language tags (`hi-IN` -> `hi`), require `Double.isFinite(c) && c >= 0.0 && c <= 1.0` in **both** `validateForVerifiedBank()` and `quarantineRawPyq()`.
   - Cross-check `contentSha256`, `officialSourceUrl`, and `issueDate` directly against the `ManifestEntry` in `ManifestIndex`.
   - Add `"registered post"`, `"money order"`, `"vpp"`, `"value payable"` to `PO_RULES_KEYWORDS`; switch keyword detection to word-boundary regexes (fix `"sapost"` -> `"sap"`, `"applies"` -> `"pli"`).
   - Inspect `fetchedFromUrl` even when `sourceOriginType` claims `OFFICIAL_DOP_GOV_IN`.
   - Reconcile `CheckerStatus.VERIFIED` vs `APPROVED`, add staleness cutoff checks for `SB_ORDER_RATE_LIMIT`/`PLI_RPLI_CIRCULAR`, and wire the validator into actual ingestion/draft/verification paths.
3. **Fix `DRY-03` JSON reliability & `DRY-05` page/clause mismatch:** Get draft rejection strictly `< 20%` and exact page+fact accuracy `>= 95%` on the benchmark dry run, and run the local `gemma3:4b` Ollama leg.
4. **Download & manifest official post-2023 baseline PDFs:** Post Office Act 2023 (`S.O. 2352(E)`), Rules 2024 (`G.S.R. 767(E)`), Regulations 2024 (`S.O. 5440(E)`) from `egazette.gov.in` / `indiapost.gov.in`, compute SHA-256, run PDFBox copy tests, replace generic listing URLs with document-level URLs where available.
5. **Confirm Gemini API paid billing & complete 50-question human-verified golden set:** Do not send tester/personal data while on observed Free Tier. Complete 2-checker verification for 50 questions (`>=15` human-written from own PYQs) and pass `>=48/50` exact answer + clause gate.
6. **Close Phase 2 minor cleanup (P2):** Fix `dev-up.ps1` quote stripping, port-collision check, non-zero exit on health timeout; fix `McqDraftService.resolveEmbeddingClient()` version trim; update stale Blocker B3 note in `DECISION_RISK_LOG.md`.

---

## 4. Phase 2 Baseline Re-Verification (22 Dec 2026)

| Item | Status | Evidence |
|---|---|---|
| **P0/P1 — `CheckerCsvService` + `docs/checker_review_template.csv`** | **PASS** | `exportCsv()` now emits the full 35-column `EXTENDED_TEMPLATE_HEADERS` including `approval_a..d` (defaulting to each option's current status); `docs/checker_review_template.csv` updated to match. `importCsv()` never persists `approval_a..d=APPROVED` when both checker verdicts are blank. `escapeCsv()` neutralizes formula triggers after leading whitespace/tabs/CR/LF and embedded newlines followed by optional whitespace. `resolveCitationChunkIds()` uses a single batched JPQL query (`DocumentChunkRepository.findActiveBySourceTitlesAndPages`). Verified by `CheckerCsvServiceTest` (`11/11`, including export→fill→import round-trip, no-verdict guard, formula vectors, and single-query batch check). |
| **P1 — `PyqIngestionPolicyValidator` hardening & wiring** | **PASS** | Rejects `\uFFFD` mojibake (`ERR_NON_UTF8_ENCODING`); normalizes BCP-47 tags (`hi-IN` → `hi`) before applying `0.95` Indic OCR floor; requires `Double.isFinite(c) && c >= 0.0 && c <= 1.0` in both `validateForVerifiedBank()` and `quarantineRawPyq()`; cross-checks `contentSha256`, `officialSourceUrl`, and `issueDate` (vs `ruleEffectiveDate`) against the matched `ManifestEntry`; adds `"registered post"`, `"money order"`, `"vpp"`, `"value payable"` to `PO_RULES_KEYWORDS` with Unicode word-boundary regexes (fixing `"sapost"` → `"sap"` and `"applies"` → `"pli"`); inspects `fetchedFromUrl` in `quarantineRawPyq()` even when `sourceOriginType` claims `OFFICIAL_DOP_GOV_IN`; accepts `CheckerStatus.VERIFIED` alongside `APPROVED`; enforces staleness cutoff on `SB_ORDER_RATE_LIMIT`/`PLI_RPLI_CIRCULAR`. Wired into Spring via `PyqPolicyConfiguration` (`ManifestIndex` + `PyqIngestionPolicyValidator` beans) and enforced inside `QuestionVerificationService.recordReview()` before promoting to `VERIFIED`. Verified by `PyqIngestionPolicyValidatorTest` (`22/22`, covering `a1–a5`, `b1–b3`, `c1–c8`) and `QuestionVerificationServiceTest` (`11/11`). |
| **P2 nits** | **PASS** | `McqDraftService.resolveEmbeddingClient()` trims/normalizes blank `embeddingProperties.modelVersion()` to `"v1"`; `scripts/dev-up.ps1` strips surrounding single/double quotes in `Load-DotEnv` and exits `1` on `/api/health` timeout; `docs/DECISION_RISK_LOG.md` Blocker B3 updated to resolved (`v1`, `396` rows, `768d`). |
| **Maven test + package** | **PASS** | `mvn -f backend/pom.xml test package` → **`BUILD SUCCESS`**, **13 test suites, 77 tests, 0 failures, 0 errors, 0 skipped** (repackaged `backend/target/dakprep-backend-0.1.0-SNAPSHOT.jar`). |
| **PowerShell 5.1 AST parse check** | **PASS** | `scripts/dev-up.ps1 : ParseErrors=0`, `scripts/dev-down.ps1 : ParseErrors=0`. |

**Phase 2 Infrastructure & Cleanup Baseline Verdict:** **`PASS`** (Phase 3 / 50-question Golden Set items intentionally untouched and remain `HARD FAIL` until `DRY-03`/`DRY-05`, Ollama leg, missing post-2023 official PDFs, billing confirmation, and 50-question human verification are completed.)

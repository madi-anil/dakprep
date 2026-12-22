BROKEN — DakPrep's current codebase, database schema, CSV contract, and source manifest fail to enforce source provenance, copyright/hyperlinking compliance, OCR quality gates, or Post Office Act 2023 / Rules 2024 / IT 2.0 staleness protection. While `PdfIngestionService` currently hardcodes a single PDF (`cbs2026 Part-I.pdf`) and `StudentPracticeService` filters `status == VERIFIED`, **there is no DB-level, CSV-level, or manifest-level technical boundary preventing untrusted external blog answers, unverified rules, low-confidence OCR garbage, or pre-2024 stale rules from entering the question bank, `pgvector`, or golden eval set.**

**Audit Date:** 2026-12-22  
**Author:** Agent 2 — Source & External PYQ Policy Critic  
**Scope:** Policy + Schema + Contract only (no existing repo files modified; no unverified answers imported).

---

## 1. Critical Audit of Current Repo Gaps (Evidence-Based)

### 1.1 Uncontrolled / Unprovenanced Files in `sources/` and `sources_manifest.csv`
| File / Artifact | Exact Defect | Evidence |
|---|---|---|
| `sources/po guide.txt` | **Unregistered file on disk** (2,571 bytes, SHA-256 `C260632EC616E2E03B994FC23360813656AE378C9538274F1D8480F7EBE72578`). Absent from `sources_manifest.csv`. Zero URL, date, version, or copyright provenance. Contains **pre-reorganization text listing 16 Postal Circles** with obsolete names (`Orissa`, `Bombay`, `Calcutta`, `Madras`, `Trivandrum`, `NEFA`, `North Western`). | `sources/po guide.txt:17-45`; `sources_manifest.csv:1-3` |
| `sources_manifest.csv` (row 1: `po guide 1.pdf`) | Historical **01-07-1985** edition (`v1`, SHA-256 `5DEEB0C1...38598`). `official_url` points to a generic listing page (`https://www.indiapost.gov.in/documents/guidelines`), NOT a direct PDF artifact URL. Note acknowledges numerical limits/rates require cross-checking against Post Office Regulations, 2024, yet no machine-readable `edition_status` or `staleness_flag` exists. | `sources_manifest.csv:2` |
| `sources_manifest.csv` (row 2: `cbs2026 Part-I.pdf`) | `doc_version` is blank; `official_url` is a generic listing page (`https://www.indiapost.gov.in/documents/guidelines`); `text_copy_test_passed` is `PENDING_COPY_TEST` — yet `PdfIngestionService` actively allows ingesting it without reading `text_copy_test_passed`! | `sources_manifest.csv:3`; `backend/src/main/java/com/dakprep/ingest/PdfIngestionService.java:35-36, 95-100` |
| `sources_manifest.csv` (encoding corruption) | Contains raw **non-UTF-8 byte `0x97`** (Windows-1252 em-dash) at offset 678 (`Active <0x97> Phase 2`). `SourceManifestReader` papers over this with `readLinesUtf8WithCp1252Fallback`, which will corrupt Devanagari/UTF-8 manifest entries if encountered alongside a CP-1252 byte. | `sources_manifest.csv:3` (offset 678); `backend/src/main/java/com/dakprep/ingest/SourceManifestReader.java:22, 57-63` |
| `sources_manifest.csv` (uncommitted state) | Currently modified locally (`git status --short`: `M sources_manifest.csv`); git only tracks `sources_manifest.csv`, while `.gitignore` blocks `sources/` and `*.pdf`. | `.gitignore:7-8` |

### 1.2 Database & Migration Loopholes (`V1__init.sql`, `V2__lock_embedding_vector_768.sql`)
1. **No `raw_pyqs` staging table.** There is no schema-level quarantine for external PYQs, Circle notification scrapes, or untrusted blog answer keys (`V1__init.sql:1-117`).
2. **`sources` lacks tier/origin/rights columns.** `sources` has `official_url TEXT NOT NULL` with **zero `CHECK` constraint** restricting HTTPS or `.gov.in` domains, no `source_origin_type`, no `rights_status`, no `manifest_verified`, no `direct_document_url`, no `rule_effective_date`, and no `superseded` flag (`V1__init.sql:3-12`). Although `docs/CONTENT_RULES.md:8-10` defines `official` / `own` / `commercial`, **none of those labels exist in Postgres or Java**.
3. **`chunks` (and `pgvector` HNSW index) lacks origin & OCR gates.** `chunks` has no `ocr_confidence`, `extraction_method`, `ocr_engine`, or foreign-key/constraint guard confirming the parent `source` is `official` (`V1__init.sql:16-30`; `V2__lock_embedding_vector_768.sql:4-8`).
4. **`verified_facts` omits temporal & scope metadata.** `docs/VERIFIED_FACTS_REGISTER.md:5` defines `Effective / Issue Date`, `Applicable Track(s)`, and `Optional Circle`, but `verified_facts` in SQL drops all three (`V1__init.sql:34-49`). There is also no DB trigger marking linked `questions` as `NEEDS_REVERIFICATION` if a rule is updated to `SUPERSEDED` via SQL (it relies solely on Java `VerifiedFactService.supersedeRule`, `backend/src/main/java/com/dakprep/fact/VerifiedFactService.java:53-59`).
5. **`questions.rule_id` is nullable.** `V1__init.sql:55` declares `rule_id BIGINT REFERENCES verified_facts (id)` without `NOT NULL`, directly contradicting `docs/CONTENT_RULES.md:29` ("Every question carries a `rule_id`"). Same loophole in `Question.java:40-42` and `McqDraftService.java:86-88`.
6. **`questions` drops `citation_chunk_id` and all anti-loophole fields.** `McqDraftService.java:164` returns `chunkIds` only in the HTTP response DTO and never persists them; `CheckerCsvService.java:74` literally passes `Map.of()` for `chunkIdsByQuestion`, making `retrieved_chunk_ids` permanently blank on CSV export.
7. **Verification invariants NOT enforced in SQL.** As `docs/CONTENT_RULES.md:19` acknowledges, `V1__init.sql` does NOT prevent `questions.status = 'VERIFIED'` when option count != 4, options aren't all `APPROVED`, or fewer than 2 distinct `question_reviews` approvals exist.
8. **No `citation_url` domain constraint.** `V1__init.sql:65` accepts any non-null string.

### 1.3 Backend Ingestion, Validation & CSV Review Loopholes
1. **No OCR or OCR-confidence check anywhere.** Zero matches for `ocr`, `tesseract`, `tess4j`, `confidence`, `staleness`, `quarantine`, `source_class`, or `raw_pyq` across all backend `.java` and `.sql` files. `backend/pom.xml:70-75` includes only `org.apache.pdfbox:pdfbox:3.0.8` (no OCR engine). `PdfIngestionService.java:125-131` rejects only `pagesWithText == 0` — a scanned PDF carrying a broken/low-confidence embedded OCR text layer will be chunked, embedded, and ingested silently.
2. **English-only clause heading detection.** `PdfTextChunker.java:26-41, 161-177` splits sentences on Devanagari danda `।` (line 183), yet `CLAUSE_HEADING_PATTERN`, `NUMBERED_HEADING_PATTERN`, and `PROSE_VERB_PATTERN` match English ASCII only — Devanagari clause references (`नियम`, `अध्याय`, `धारा`, `परिशिष्ट`) fall through as `null` / `UNSPECIFIED`.
3. **Permissive URL validation.** `McqDraftValidator.java:111` allows plain `http://` and **any hostname** — a blog URL like `http://sapost.blogspot.com/...` passes `McqDraftValidator` if passed as `expectedOfficialUrl`.
4. **Unchecked rule linkage during drafting & verification.** `McqDraftService.java:86-88` does not verify `linkedRule.getStatus() == VerifiedFactStatus.VERIFIED`. `QuestionVerificationService.java:98-100` promotes a question to `VERIFIED` without verifying `rule != null`, `rule.status == VERIFIED`, `staleness_flag`, or `ocr_confidence`. `StudentPracticeService.java:50-60` checks `status == VERIFIED` without re-checking linked rule status.
5. **CSV bulk-approval bypass.** `CheckerCsvService.java:206-210` flips **all 4 options to `APPROVED` automatically** whenever `bothApproved` is true and `rejected_option_letters` is blank — defeating independent per-option explanation verification.
6. **CSV import ignores provenance columns.** `CheckerCsvService.java:143` checks only header equality with the 31-column `checker_review_template.csv:1`, then **never validates** `rule_id`, `citation_*`, `retrieved_chunk_ids`, `official_doc_id`, `rule_effective_date`, `ocr_confidence`, or `staleness_flag`.
7. **Unauthenticated dev ingestion endpoint.** `DevIngestController.java:16-24` exposes `POST /api/dev/ingest` with Spring Security deferred until Phase 4 (`backend/pom.xml:42`).
8. **Docs remain largely unverified.**
   - `docs/OFFICIAL_EXAM_PATTERN_TABLE.md:19-25`: `Checked by` is blank on **every row**; negative marking, PA/SA Paper-I marks/duration, Postman Paper-II/III marks/duration, DEST duration, and `Post Office Act 2023 / Rules 2024` syllabus inclusion (line 47) are all blank/unverified.
   - `docs/VERIFIED_FACTS_REGISTER.md:7-11`: `Verifier 1` and `Verifier 2` are blank on **every row**; 4 of 5 rows are `UNCONFIRMED`; `SB-2026-12` (Q3 FY 2026–27 rates) expires/needs recheck after **31 Dec 2026** (9 days from audit date).
   - `docs/CONTENT_AUDIT_AND_LEVELS.md:11-12`: `Official URL / Origin`, `Text Copy-Paste OK?`, and `Included in v1?` are blank for both listed sources.
   - `docs/PYQ_LEVEL_TAGGING_TABLE.md:13-42`: 0 of 30 PYQs tagged.
   - `docs/DECISION_RISK_LOG.md:40`: India Post written permission reply still unchecked.

---

## 2. Strict External Blog / Portal Ingestion Boundary

### 2.1 Trust Classification Matrix
| `source_origin_type` | Examples | May Supply | **Forbidden Forever** | Allowed Tables / Stores |
|---|---|---|---|---|
| `OFFICIAL_DOP_GOV_IN` | `indiapost.gov.in`, `utilities.cept.gov.in`, `egazette.gov.in`, `pib.gov.in`, `*.post.gov.in` (e.g., `westbengalpost.gov.in`, `karnatakapost.gov.in`, `odishapost.gov.in`), `sansad.in`, `ipindia.gov.in` | Official manuals, Gazettes, Acts/Rules/Regulations, Directorate orders, SB Orders, Circle LDCE notifications, official final answer keys (metadata only — verified against rules!) | Re-hosting raw PDFs or exposing stored `chunks.content` to students (`CONTENT_RULES.md:14-15`) | `sources` (after manifest SHA-256 + rights check), `chunks` / `pgvector`, `verified_facts`, `questions` (only after 2-checker review) |
| `OFFICIAL_CIRCLE_NOTIFICATION` | Public Circle LDCE PDFs hosted on `*.gov.in` or mirrored from Circle memo | Exam date, Paper-I/II/III marks, duration, negative marking, qualifying marks, DEST key depressions, Annexure E local language, raw PYQ stems (if published officially) | Acting as authority for postal rules/rates without underlying DoP manual/Gazette | `exam_pattern_records` (staging until 2-person PDF check), `raw_pyqs` |
| `EXTERNAL_BLOG_PORTAL` | SAPost (`sapost.blogspot.com` / `saposts.com`), POTools (`potoolsblog.in`), `postalstudy.in`, `epostal.in`, Telegram/YouTube/WordPress/Blogspot LDCE portals | **ONLY** (a) pointers to official Circle notifications (must be resolved to `.gov.in` URL before trusting!) and (b) **raw PYQ question stems** + exam metadata (year, circle, track, paper) into quarantine | **Blog answer keys, solved papers, coaching explanations, shorthand notes, unofficial rule summaries, predicted cutoff tables, `pgvector` embeddings** | `raw_pyqs` ONLY (`external_answer_key_quarantined = true`, `vector_eligible = false`). **NEVER** `sources`, `chunks`, `verified_facts`, `questions`, or `eval` golden set answers. |
| `COMMERCIAL_PROPRIETARY` | Paid coaching books, paid test series, Scribd/SlideShare copyrighted uploads, private PDF notes | **Nothing** (may not even seed raw PYQ stems if proprietary mock questions) | Everything — bulk scraping, question copying, explanation copying, embedding | **BLOCKED AT INGEST** (`ERR_COMMERCIAL_SOURCE_BLOCKED`) |
| `OWN_ORIGINAL` | Human-authored original stems/explanations grounded in `OFFICIAL_DOP_GOV_IN` clauses | Original questions & option explanations | Standalone truth claims without linked `official_doc_id` + `clause_ref` + `verified_facts.rule_id` | `questions` (only with FK to `VERIFIED` `verified_facts` + 2-checker approval) |

### 2.2 Hard Technical Controls (Defense in Depth)
1. **Separate storage & staging schema:**
   - Move external/blog intake to a dedicated PostgreSQL schema `staging` (`staging.raw_pyqs`, `staging.notification_leads`) and a separate non-ingested local directory `quarantine_pyqs/` (`.gitignore`d, never mounted into Spring `PdfIngestionService`).
   - Grant the Spring ingestion service account **no `SELECT` privilege** on `staging.raw_pyqs` for answer/note columns; strip any scraped answer-key field at intake (or store only `external_answer_key_sha256` + `external_answer_key_quarantined = true` so auditors can prove a key existed without storing or leaking coaching prose).
2. **Allowlisted `source_origin_type` & HTTPS `.gov.in` URL gate:**
   - Reject any row entering `sources` unless `source_origin_type = 'OFFICIAL_DOP_GOV_IN'` AND `official_url` matches `^https://([a-z0-9-]+\.)*(gov\.in|nic\.in)(/|$)` AND `manifest_verified = true` AND `text_copy_test_passed = 'YES'`.
   - Enforce at **three layers**: Java (`SourceManifestReader` / `PdfIngestionService`), PostgreSQL (`CHECK` constraint + `BEFORE INSERT` trigger on `sources` and `chunks`), and CI unit/integration tests.
3. **Hard `pgvector` firewall:**
   - Add `source_origin_type` to `sources` with `UNIQUE (id, source_origin_type)` and composite FK `(source_id, source_origin_type)` on `chunks` constrained to `CHECK (source_origin_type = 'OFFICIAL_DOP_GOV_IN')`. This makes it **physically impossible** in Postgres to embed or store a blog answer key in `chunks.embedding`.
4. **Content-hash & origin tracking:**
   - Compute `content_sha256` (UTF-8 normalized stem text) and `raw_file_sha256` (exact downloaded bytes) on every `raw_pyqs` row and every `sources` PDF.
   - Store `fetched_from_url`, `resolved_official_url`, `fetched_at_utc`, and `ingest_actor`.
   - Require `sources_manifest.csv` to be strict UTF-8 (remove the CP-1252 fallback in `SourceManifestReader.java:22, 57-63`).
5. **CI & Security Controls:**
   - CI check: verify every row in `sources_manifest.csv` has valid UTF-8, non-empty `doc_version`, HTTPS `.gov.in`/`.nic.in` `official_url` (or `direct_document_url`), valid 64-hex SHA-256, and `rights_status != 'UNVERIFIED'`.
   - CI check: fail build if any file in `sources/` (local runner) or tracked data fixture lacks a manifest row, or if `raw_pyqs` JSON/CSV exports contain non-quarantined blog explanations.
   - CI check: verify `DevIngestController` and CSV import routes are disabled (`@Profile("dev")`) outside local dev and protected by auth in Phase 4.
   - Golden-set isolation: any question referencing a `raw_pyq_id` requires fresh independent drafting + 2-checker clause verification (`checker_1 <> checker_2`) solely against `OFFICIAL_DOP_GOV_IN` chunks before becoming eligible for `verified_questions` or the golden evaluation set.

---

## 3. Copyright, Licensing & Redistribution Check

### 3.1 Legal Boundary (India) — Verified via `search_web`
1. **Indian Copyright Act, 1957 — Section 52(1)(q)** (`ipindia.gov.in` / `indiankanoon.org`, retrieved via `search_web`):
   - **s.52(1)(q)(i):** Reproducing/publishing matter from an **Official Gazette** is NOT infringement (*except* an Act of a Legislature).
   - **s.52(1)(q)(ii):** Reproducing/publishing an **Act of a Legislature** is NOT infringement **only when accompanied by commentary or other original matter** (bare Acts standalone fall outside this specific clause).
   - **s.52(1)(q)(iii):** Government committee/commission/board reports laid before the Legislature may be reproduced unless explicitly prohibited.
   - **s.52(1)(q)(iv):** Court/tribunal judgments/orders unless prohibited.
   - **s.52(1)(r):** Permits Indian-language translation of an Act and rules/orders thereunder under statutory conditions (e.g., if no official government translation is available/on sale).
2. **Department of Posts (`indiapost.gov.in`) Website Terms, Copyright & Hyperlinking Policy** (retrieved via `search_web`):
   - Copyright in material on `indiapost.gov.in` belongs solely to the **Department of Posts** unless otherwise stated.
   - Personal downloading/printing is permitted without prior permission; accessing the site **does NOT grant a license to reproduce or distribute commercially or broadly**.
   - **Any other use/reproduction requires formal prior approval from the Web Information Manager** (`webinformationmanager@indiapost.gov.in`), and content must never be used in misleading/objectionable context.
   - **Hyperlinking policy trap (currently violated by DakPrep's planned design):** Non-government external websites **require prior written permission** from the Web Information Manager to link to `indiapost.gov.in` pages (stating nature of content and hyperlink wording). Framing is prohibited; pages must open in a new window.
   - **Action item for DakPrep:** Keep `StudentCitationDto` metadata-only (no PDFs, no `chunks.content`), publish only original stems/explanations with commentary (aligned with s.52(1)(q)(ii) for Acts), **and obtain written reply from `webinformationmanager@indiapost.gov.in` before public launch** (store privately outside repo per `CONTENT_RULES.md:17` and `DECISION_RISK_LOG.md:40`).
3. **Third-Party Blogs & Study Guides (SAPost, POTools, coaching sites, Scribd):**
   - Original blog commentary, compiled answer keys, custom diagrams, tables, and paid mock questions are protected third-party copyright — **zero bulk scraping, zero redistribution, zero paraphrased answer-key ingestion**.
   - Even where blogs mirror official DoP PDFs, DakPrep must resolve the canonical `.gov.in` / `utilities.cept.gov.in` / `egazette.gov.in` URL and never redistribute third-party watermarks or proprietary study packs.

### 3.2 Provenance & Rights Audit of Existing Local Files
| File | In Manifest? | Rights / Provenance Status | Required Action |
|---|---|---|---|
| `sources/po guide 1.pdf` | Yes (`sources_manifest.csv:2`) | **AMBIGUOUS / INCOMPLETE.** Generic landing URL (`indiapost.gov.in/documents/guidelines`), 1985 historical edition, no written DoP permission recorded, non-direct PDF URL. | Replace with exact direct official PDF URL (or e-Gazette / confirmed DoP archive); tag `HISTORICAL_BASE_1985`; do NOT use alone for current tariffs/limits. |
| `sources/cbs2026 Part-I.pdf` | Yes (`sources_manifest.csv:3`) | **AMBIGUOUS / INCOMPLETE.** Generic landing URL (`indiapost.gov.in/documents/guidelines`), missing `doc_version`, `PENDING_COPY_TEST`, corrupt byte `0x97` in manifest notes, no written DoP permission recorded. | Record exact direct URL from SB Order 13/2026 PDF/link, complete PDF copy-paste text test, fix manifest encoding to pure UTF-8, record `rights_status = PENDING_WIM_APPROVAL`. |
| `sources/po guide.txt` | **NO** | **UNVERIFIED / QUARANTINE.** Zero provenance, zero SHA-256 in manifest, zero origin URL, obsolete 16-Circle text. | **Quarantine or delete immediately.** Never allow into `sources`, `chunks`, or `questions`. |

---

## 4. Staleness & Regulatory Drift Policy

### 4.1 Verified Effective-Date Cutoffs (Do NOT Fabricate Circular Numbers)
| Milestone | Verified Identifier (Exact Source) | Effective Date | Regulatory Impact | Verification Source |
|---|---|---|---|---|
| **Post Office Act, 2023** | Act No. 43 of 2023; Notification **S.O. 2352(E)** dated 17 Jun 2024 | **2024-06-18** | Repealed **Indian Post Office Act, 1898**. Alters privilege, interception, liability, digital address/code framing, penalties, and administrative powers. | `search_web` (Wikipedia / Taxmann / Vikaspedia; confirm directly on `egazette.gov.in`) |
| **Post Office Rules, 2024** | **G.S.R. 767(E)** dated 16 Dec 2024 (Gazette Extraordinary, Part II, Sec. 3(i)) | **2024-12-16** | Superseded **Indian Post Office Rules, 1933**. | `search_web` (`pib.gov.in` / FNPO / THC NIC; confirm directly on `egazette.gov.in`) |
| **Post Office Regulations, 2024** | **S.O. 5440(E)** dated 16 Dec 2024 | **2024-12-16** | Modernizes mail products, business hours, addressing, registered newspapers, operational limits & procedures (overwrites many 1985 PO Guide Part I specifics). | `search_web` (`pib.gov.in` / `sansad.in` / BankLaw; confirm directly on `egazette.gov.in`) |
| **IT 2.0 — APT Rollout** | Advanced Postal Technology (APT) platform | Phased start **2025-05-15**; nationwide completion **2025-08-04**; formal launch **2025-08-19** | Replaces legacy CSI/Finacle-adjacent front-office workflows & terminology across 1.64–1.70 lakh POs. | `search_web` (`pib.gov.in`, `potoolsblog.in`) |
| **PA/SA Local Language Removal** | Directorate `17-08/2018-SPN-I` (`29.05.2024`) | `2024-05-29` *(pending 2nd human check in repo)* | Removed Paper-II local language paper for PA/SA LDCE. | `docs/OFFICIAL_EXAM_PATTERN_TABLE.md:7, 24` |
| **Q3 FY 2026–27 Small Savings Rates** | SB Order 12/2026 (`30-09-2026`, `utilities.cept.gov.in/dop/pdfbind.ashx?id=15533`) | `2026-10-01` *(pending 2nd human check)* | **Time-sensitive:** recheck for Q4 FY 2026–27 order after **2026-12-31**. | `docs/VERIFIED_FACTS_REGISTER.md:9` |
| **Recent SB Orders & IPGX** | SB Order 11/2026 (`29-09-2026`), 13/2026 (`17-11-2026`), 14/2026 (`27-11-2026`), IPGX PIB `2345788` (`04-12-2026`) | See repo register — **all `UNCONFIRMED`** | **Do NOT write/verify questions** on clauses, prices, countries, or timings until official PDFs are opened & double-verified. | `docs/VERIFIED_FACTS_REGISTER.md:7-8, 10-11`; `docs/CONTENT_AUDIT_AND_LEVELS.md:14-20` |

> **Hard Cutoff Rule:** Any PYQ with `exam_year <= 2024` (or `exam_date < 2024-12-16`) touching statutory/operational mail rules, OR `exam_date < 2025-08-19` touching IT/APT workflows, OR referencing any quarterly Small Savings / PLI / RPLI interest/bonus/limit circular, is **automatically flagged `NEEDS_RULE_RECHECK`** at `raw_pyqs` intake. No circular number absent from a verified official PDF may be cited.

### 4.2 Topic & Keyword Trigger Matrix (`staleness_flag = 'NEEDS_RULE_RECHECK'`)
| `rule_change_tag` | Mandatory Keyword Triggers (EN + HI where applicable) | Trigger Cutoff / Condition | Required Action |
|---|---|---|---|
| `PO_ACT_2023` | `1898`, `Indian Post Office Act`, `exclusive privilege`, `interception`, `detention`, `Section 4`, `Section 10`, `Section 26`, `liability`, `fraud`, `exemption`, `penalties`, `digital address`, `भारतीय डाकघर अधिनियम` | Any PYQ `< 2024-06-18` OR citing 1898 Act sections | Flag `NEEDS_RULE_RECHECK`; cross-check against Post Office Act, 2023 (`S.O. 2352(E)`). |
| `PO_RULES_REG_2024` | `1933`, `Indian Post Office Rules`, `PO Guide Part I`, `1985`, `tariff`, `postage rate`, `weight limit`, `dimension`, `size limit`, `registered newspaper`, `book packet`, `printed book`, `business hours`, `post restante`, `redirect`, `return`, `undelivered`, `compensation`, `insured limit`, `VPP`, `COD`, `redirection fee`, `registration fee`, `पंजीकृत समाचार पत्र`, `डाक शुल्क` | Any PYQ `< 2024-12-16` OR sourced from `po guide 1.pdf` (1985) | Flag `NEEDS_RULE_RECHECK`; cross-check against `G.S.R. 767(E)` / `S.O. 5440(E)` (16 Dec 2024). |
| `IT_2_0_APT` | `IT 2.0`, `APT`, `CSI`, `SAP`, `McCamish`, `DARPAN`, `RICT`, `Finacle`, `CBS`, `Point of Sale`, `POS`, `DPMS`, `DIGIPIN`, `DAK MITRA`, `HIARM`, `IPPB`, `modernization` | Any PYQ `< 2025-08-19` OR citing CSI/DARPAN/McCamish/legacy menus | Flag `NEEDS_RULE_RECHECK`; verify against current IT 2.0 / APT / POSB CBS Manual 2026 PDF. |
| `SB_ORDER_RATE_LIMIT` | `interest rate`, `SB`, `RD`, `TD`, `MIS`, `SCSS`, `PPF`, `SSA`, `NSC`, `KVP`, `MSSC`, `minimum deposit`, `maximum limit`, `premature closure`, `TDS`, `194N`, `loan`, `nomination`, `freezing`, `silent account`, `KYC`, `POSB`, `ब्याज दर`, `नामांकन` | Always (`quarterly` rate changes + periodic SB Orders) | Flag `NEEDS_RULE_RECHECK`; bind to `rule_effective_date` from active verified SB Order / `cbs2026 Part-I.pdf`. |
| `PLI_RPLI_CIRCULAR` | `PLI`, `RPLI`, `bonus`, `sum assured`, `surrender`, `paid-up`, `revival`, `non-medical`, `medical limit`, `age limit`, `Yugal`, `Gram Priya`, `Santosh`, `Suraksha`, `Suvidha`, `बोनस` | Any PYQ older than latest verified PLI/RPLI Directorate circular | Flag `NEEDS_RULE_RECHECK`; quarantine until latest verified PLI/RPLI order is in `sources_manifest.csv`. |
| `EXAM_PATTERN_CHANGE` | `negative marking`, `Paper-II`, `Paper-III`, `local language`, `DEST`, `key depressions`, `qualifying marks`, `17-08/2018`, `SPB-I`, `SPN-I`, `Annexure E` | Any PYQ/meta `< 2024-05-29` OR circle notification older than current exam cycle | Flag `NEEDS_RULE_RECHECK`; verify against latest Circle `.gov.in` LDCE notification. |
| `UNCONFIRMED_NEW_PRODUCT` | `IPGX`, `India Post Global Express`, `DHL`, `export conclave` | Always until official tariff/country/effective-date circular exists | **BLOCK from question drafting** (`docs/CONTENT_AUDIT_AND_LEVELS.md:20`). |

---

## 5. Strict JSON Schemas & CSV Contracts

### 5.1 Rejection Error Codes (Canonical Enum)
| Code | Trigger Condition | Blocking Scope |
|---|---|---|
| `ERR_UNTRUSTED_ORIGIN` | `source_origin_type` not allowlisted for target table, or `official_url` fails `^https://([a-z0-9-]+\.)*(gov\.in\|nic\.in)(/\|$)` | `sources`, `chunks`, `verified_questions` |
| `ERR_COMMERCIAL_SOURCE_BLOCKED` | Source classified as `COMMERCIAL_PROPRIETARY` or copyright-protected study guide | `raw_pyqs`, `sources`, `chunks`, `verified_questions` |
| `ERR_EXTERNAL_KEY_LEAK` | Blog answer key, solved explanation, or coaching note text present outside quarantine (`external_answer_key_quarantined != true` on blog-origin rows) | `raw_pyqs`, `chunks`, `verified_questions` |
| `ERR_MISSING_MANIFEST_DOC` | `official_doc_id` absent from `sources_manifest.csv`, `manifest_verified != true`, or SHA-256 mismatch | `sources`, `chunks`, `verified_questions` |
| `ERR_PENDING_COPY_TEST` | Manifest `text_copy_test_passed != 'YES'` (e.g., current `cbs2026 Part-I.pdf`) | `sources`, `chunks` |
| `ERR_LOW_OCR` | `ocr_confidence < 0.90` (English) or `< 0.95` (Hindi/Devanagari/regional), OR `ocr_confidence` is null on a scanned/OCR-extracted document, OR legacy non-Unicode Devanagari glyph noise detected | `chunks` (warn/quarantine), `verified_questions` (hard reject) |
| `ERR_MISSING_CITATION_LOCATOR` | Missing/invalid `official_doc_id`, `section_or_clause`, `page_number < 1`, `citation_chunk_id`, or `rule_effective_date` | `verified_questions` |
| `ERR_RULE_RECHECK_REQUIRED` | `staleness_flag IN ('NEEDS_RULE_RECHECK', 'SUPERSEDED', 'UNCONFIRMED_CIRCULAR')` or linked `verified_facts.status != 'VERIFIED'` | `verified_questions`, student API |
| `ERR_INCOMPLETE_DUAL_CHECK` | `checker_status == 'VERIFIED'` without 2 distinct checkers (`checker_1 <> checker_2`), non-blank quoted clause from both, exact 4 options (A–D), exactly 1 correct, and **individual** approval of all 4 options | `verified_questions`, student API |
| `ERR_NON_UTF8_ENCODING` | Input CSV/manifest contains invalid UTF-8 bytes (e.g., `0x97` in `sources_manifest.csv`) | `sources_manifest.csv`, CSV import/export |
| `ERR_DUPLICATE_CONTENT_HASH` | `content_sha256` already exists for same `(exam_track, language)` | `raw_pyqs`, `verified_questions` |
| `ERR_UNCONFIRMED_PRODUCT_RULE` | References unconfirmed rule (e.g., IPGX pricing/countries/timings) | `verified_questions` |

---

### 5.2 JSON Schema — `raw_pyqs` (Staging / Untrusted Intake)
```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "https://dakprep.internal/schemas/raw_pyq.v1.schema.json",
  "title": "DakPrep Raw PYQ Staging Record",
  "type": "object",
  "additionalProperties": false,
  "required": [
    "raw_pyq_id",
    "source_origin_type",
    "fetched_from_url",
    "content_sha256",
    "exam_track",
    "exam_year",
    "circle",
    "paper",
    "language",
    "raw_stem",
    "external_answer_key_quarantined",
    "vector_eligible",
    "official_doc_id",
    "section_or_clause",
    "page_number",
    "rule_effective_date",
    "ocr_confidence",
    "extraction_method",
    "staleness_flag",
    "rule_change_tags",
    "manifest_verified",
    "checker_status"
  ],
  "properties": {
    "raw_pyq_id": { "type": "string", "pattern": "^RAW-[0-9]{4}-[A-Z0-9_-]{4,32}$" },
    "source_origin_type": {
      "type": "string",
      "enum": ["OFFICIAL_DOP_GOV_IN", "OFFICIAL_CIRCLE_NOTIFICATION", "EXTERNAL_BLOG_PORTAL"]
    },
    "source_portal_name": { "type": ["string", "null"], "maxLength": 100 },
    "fetched_from_url": { "type": "string", "format": "uri", "pattern": "^https://" },
    "resolved_official_url": {
      "type": ["string", "null"],
      "format": "uri",
      "pattern": "^https://([a-z0-9-]+\\.)*(gov\\.in|nic\\.in)(/|$)"
    },
    "raw_file_sha256": { "type": ["string", "null"], "pattern": "^[A-F0-9]{64}$" },
    "content_sha256": { "type": "string", "pattern": "^[A-F0-9]{64}$" },
    "exam_track": { "type": "string", "enum": ["MTS", "POSTMAN_MG", "PA_SA"] },
    "exam_year": { "type": "integer", "minimum": 2000, "maximum": 2030 },
    "exam_date": { "type": ["string", "null"], "format": "date" },
    "circle": { "type": "string", "minLength": 2, "maxLength": 64 },
    "paper": { "type": "string", "enum": ["PAPER_I", "PAPER_II", "PAPER_III", "DEST", "UNKNOWN"] },
    "language": { "type": "string", "enum": ["en", "hi", "te", "mr"] },
    "raw_stem": { "type": "string", "minLength": 10, "maxLength": 2000 },
    "raw_options_untrusted": {
      "type": ["object", "null"],
      "additionalProperties": false,
      "properties": {
        "A": { "type": "string" },
        "B": { "type": "string" },
        "C": { "type": "string" },
        "D": { "type": "string" }
      }
    },
    "external_answer_key_quarantined": { "type": "boolean" },
    "external_answer_key_sha256": { "type": ["string", "null"], "pattern": "^[A-F0-9]{64}$" },
    "external_explanation_stripped": { "const": true },
    "vector_eligible": { "const": false },
    "official_doc_id": { "type": ["string", "null"], "maxLength": 128 },
    "section_or_clause": { "type": ["string", "null"], "maxLength": 256 },
    "page_number": { "type": ["integer", "null"], "minimum": 1 },
    "rule_effective_date": { "type": ["string", "null"], "format": "date" },
    "extraction_method": { "type": "string", "enum": ["PDFBOX_TEXT", "OCR", "MANUAL_TRANSCRIPTION"] },
    "ocr_confidence": { "type": ["number", "null"], "minimum": 0.0, "maximum": 1.0 },
    "ocr_engine": { "type": ["string", "null"], "maxLength": 64 },
    "staleness_flag": {
      "type": "string",
      "enum": ["NONE", "NEEDS_RULE_RECHECK", "SUPERSEDED", "UNCONFIRMED_CIRCULAR"]
    },
    "rule_change_tags": {
      "type": "array",
      "uniqueItems": true,
      "items": {
        "type": "string",
        "enum": [
          "PO_ACT_2023",
          "PO_RULES_REG_2024",
          "IT_2_0_APT",
          "SB_ORDER_RATE_LIMIT",
          "PLI_RPLI_CIRCULAR",
          "EXAM_PATTERN_CHANGE",
          "UNCONFIRMED_NEW_PRODUCT"
        ]
      }
    },
    "manifest_verified": { "type": "boolean" },
    "checker_status": {
      "type": "string",
      "enum": ["QUARANTINED", "NEEDS_RULE_RECHECK", "LOW_OCR_HOLD", "MISSING_SOURCE_HOLD", "READY_FOR_OFFICIAL_DRAFTING", "REJECTED"]
    },
    "rejection_codes": {
      "type": "array",
      "uniqueItems": true,
      "items": { "type": "string", "pattern": "^ERR_[A-Z0-9_]+$" }
    },
    "notification_meta": {
      "type": ["object", "null"],
      "additionalProperties": false,
      "properties": {
        "negative_marking_present": { "type": ["boolean", "null"] },
        "paper_1_marks": { "type": ["integer", "null"], "minimum": 1 },
        "paper_2_marks": { "type": ["integer", "null"], "minimum": 0 },
        "dest_duration_minutes": { "type": ["integer", "null"], "minimum": 1 },
        "dest_key_depressions": { "type": ["integer", "null"], "minimum": 1 }
      }
    },
    "ingested_at_utc": { "type": "string", "format": "date-time" }
  },
  "allOf": [
    {
      "if": { "properties": { "source_origin_type": { "const": "EXTERNAL_BLOG_PORTAL" } } },
      "then": {
        "properties": {
          "external_answer_key_quarantined": { "const": true },
          "manifest_verified": { "const": false }
        }
      }
    },
    {
      "if": { "properties": { "extraction_method": { "const": "OCR" } } },
      "then": { "properties": { "ocr_confidence": { "type": "number", "minimum": 0.0, "maximum": 1.0 } } }
    }
  ]
}
```

### 5.3 JSON Schema — `verified_questions` (Production & Golden-Set Eligible)
```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "https://dakprep.internal/schemas/verified_question.v1.schema.json",
  "title": "DakPrep Verified Question Record",
  "type": "object",
  "additionalProperties": false,
  "required": [
    "question_id",
    "rule_id",
    "rule_code",
    "official_doc_id",
    "section_or_clause",
    "page_number",
    "official_url",
    "citation_chunk_id",
    "rule_effective_date",
    "source_origin_type",
    "external_answer_key_quarantined",
    "manifest_verified",
    "ocr_confidence",
    "staleness_flag",
    "rule_change_tags",
    "content_sha256",
    "tracks",
    "language",
    "difficulty_level",
    "reading_level",
    "stem",
    "options",
    "correct_option",
    "checker_1",
    "checker_2",
    "checker_status"
  ],
  "properties": {
    "question_id": { "type": "integer", "minimum": 1 },
    "raw_pyq_id": { "type": ["string", "null"], "pattern": "^RAW-[0-9]{4}-[A-Z0-9_-]{4,32}$" },
    "rule_id": { "type": "integer", "minimum": 1 },
    "rule_code": { "type": "string", "minLength": 3, "maxLength": 64 },
    "official_doc_id": { "type": "string", "minLength": 3, "maxLength": 128 },
    "section_or_clause": { "type": "string", "minLength": 2, "maxLength": 256 },
    "page_number": { "type": "integer", "minimum": 1 },
    "official_url": {
      "type": "string",
      "format": "uri",
      "pattern": "^https://([a-z0-9-]+\\.)*(gov\\.in|nic\\.in)(/|$)"
    },
    "citation_chunk_id": { "type": "integer", "minimum": 1 },
    "rule_effective_date": { "type": "string", "format": "date" },
    "source_origin_type": { "const": "OFFICIAL_DOP_GOV_IN" },
    "external_answer_key_quarantined": { "const": true },
    "manifest_verified": { "const": true },
    "ocr_confidence": { "type": "number", "minimum": 0.90, "maximum": 1.0 },
    "staleness_flag": { "const": "NONE" },
    "rule_change_tags": { "type": "array", "uniqueItems": true, "items": { "type": "string" } },
    "content_sha256": { "type": "string", "pattern": "^[A-F0-9]{64}$" },
    "tracks": {
      "type": "array",
      "minItems": 1,
      "uniqueItems": true,
      "items": { "type": "string", "enum": ["MTS", "POSTMAN_MG", "PA_SA"] }
    },
    "circle": { "type": ["string", "null"], "maxLength": 64 },
    "language": { "type": "string", "enum": ["en", "hi", "te", "mr"] },
    "difficulty_level": { "type": "integer", "minimum": 1, "maximum": 3 },
    "reading_level": { "type": "string", "enum": ["SIMPLE", "STANDARD", "ADVANCED"] },
    "stem": { "type": "string", "minLength": 15, "maxLength": 2000 },
    "options": {
      "type": "array",
      "minItems": 4,
      "maxItems": 4,
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": ["label", "text", "explanation", "citation_clause", "is_correct", "approval_status"],
        "properties": {
          "label": { "type": "string", "enum": ["A", "B", "C", "D"] },
          "text": { "type": "string", "minLength": 1 },
          "explanation": { "type": "string", "minLength": 10 },
          "citation_clause": { "type": "string", "minLength": 2 },
          "is_correct": { "type": "boolean" },
          "approval_status": { "const": "APPROVED" }
        }
      }
    },
    "correct_option": { "type": "string", "enum": ["A", "B", "C", "D"] },
    "checker_1": {
      "type": "object",
      "additionalProperties": false,
      "required": ["checker_id", "quoted_clause", "verdict", "reviewed_at_utc"],
      "properties": {
        "checker_id": { "type": "string", "minLength": 2 },
        "quoted_clause": { "type": "string", "minLength": 10 },
        "verdict": { "const": "APPROVED" },
        "reviewed_at_utc": { "type": "string", "format": "date-time" }
      }
    },
    "checker_2": {
      "type": "object",
      "additionalProperties": false,
      "required": ["checker_id", "quoted_clause", "verdict", "reviewed_at_utc"],
      "properties": {
        "checker_id": { "type": "string", "minLength": 2 },
        "quoted_clause": { "type": "string", "minLength": 10 },
        "verdict": { "const": "APPROVED" },
        "reviewed_at_utc": { "type": "string", "format": "date-time" }
      }
    },
    "native_language_reviewer_id": { "type": ["string", "null"], "minLength": 2 },
    "checker_status": { "const": "VERIFIED" }
  },
  "allOf": [
    {
      "if": { "properties": { "language": { "enum": ["hi", "te", "mr"] } } },
      "then": {
        "properties": {
          "ocr_confidence": { "type": "number", "minimum": 0.95, "maximum": 1.0 },
          "native_language_reviewer_id": { "type": "string", "minLength": 2 }
        }
      }
    }
  ]
}
```
> **Cross-field invariants enforced in DB/app (not expressible in pure JSON Schema):**
> 1. `lower(checker_1.checker_id) <> lower(checker_2.checker_id)`.
> 2. Exactly 1 element in `options` has `is_correct == true` and its `label == correct_option`.
> 3. Distinct labels `{A, B, C, D}`.
> 4. `official_doc_id` resolves to a row in `sources` with `manifest_verified = true`, `source_origin_type = 'OFFICIAL_DOP_GOV_IN'`, and matching `sha256_hash`.
> 5. `citation_chunk_id` belongs to that `official_doc_id` and `chunks.superseded = false`.
> 6. `verified_facts(rule_id).status = 'VERIFIED'`.

### 5.4 CSV Column Contracts (Strict UTF-8, No CP-1252 Fallback)

#### A. `raw_pyqs.csv` (Staging / Untrusted Intake)
```csv
raw_pyq_id,source_origin_type,source_portal_name,fetched_from_url,resolved_official_url,raw_file_sha256,content_sha256,exam_track,exam_year,exam_date,circle,paper,language,raw_stem,external_answer_key_quarantined,external_answer_key_sha256,external_explanation_stripped,vector_eligible,official_doc_id,section_or_clause,page_number,rule_effective_date,extraction_method,ocr_confidence,ocr_engine,staleness_flag,rule_change_tags,manifest_verified,checker_status,rejection_codes,negative_marking_present,paper_1_marks,paper_2_marks,dest_duration_minutes,dest_key_depressions,ingested_at_utc
```
- `rule_change_tags` and `rejection_codes`: pipe-delimited (`|`), sorted, no spaces.
- `external_explanation_stripped` MUST be `true`; `vector_eligible` MUST be `false`.
- **No column exists for blog answer-key text or coaching explanation text.**

#### B. `verified_questions.csv` (Extends `docs/checker_review_template.csv` — Eliminates Current Blind Spots)
```csv
question_id,raw_pyq_id,rule_id,rule_code,official_doc_id,section_or_clause,page_number,official_url,citation_chunk_id,rule_effective_date,source_origin_type,external_answer_key_quarantined,manifest_verified,ocr_confidence,staleness_flag,rule_change_tags,content_sha256,exam_track,circle,language,difficulty_level,reading_level,stem,option_a,reason_a,citation_a,approval_a,option_b,reason_b,citation_b,approval_b,option_c,reason_c,citation_c,approval_c,option_d,reason_d,citation_d,approval_d,correct_option,retrieved_chunk_ids,model_name,model_version,prompt_version,checker_1_name,checker_1_quoted_clause,checker_1_verdict,checker_2_name,checker_2_quoted_clause,checker_2_verdict,native_language_reviewer_id,checker_status,rejected_option_letters,rejection_notes
```
- **Fixes the `CheckerCsvService.java:206-210` bulk-approval loophole:** adds explicit `approval_a`, `approval_b`, `approval_c`, `approval_d` columns; backend refuses `checker_status = VERIFIED` unless all 4 equal `APPROVED` explicitly.
- **Fixes `CheckerCsvService.java:74` blank chunk IDs:** adds mandatory non-null `citation_chunk_id` persisted on `questions`.

### 5.5 Recommended PostgreSQL DDL Constraints / Triggers (Target `V3__source_policy_guards.sql`)
```sql
CREATE SCHEMA IF NOT EXISTS staging;

-- 1. Hard quarantine for raw PYQs (no answer-key prose column, never vector-embedded)
CREATE TABLE staging.raw_pyqs (
    raw_pyq_id TEXT PRIMARY KEY CHECK (raw_pyq_id ~ '^RAW-[0-9]{4}-[A-Z0-9_-]{4,32}$'),
    source_origin_type TEXT NOT NULL CHECK (source_origin_type IN (
        'OFFICIAL_DOP_GOV_IN', 'OFFICIAL_CIRCLE_NOTIFICATION', 'EXTERNAL_BLOG_PORTAL'
    )),
    source_portal_name TEXT,
    fetched_from_url TEXT NOT NULL CHECK (fetched_from_url ~ '^https://'),
    resolved_official_url TEXT CHECK (
        resolved_official_url IS NULL
        OR resolved_official_url ~* '^https://([a-z0-9-]+\.)*(gov\.in|nic\.in)(/|$)'
    ),
    raw_file_sha256 CHAR(64) CHECK (raw_file_sha256 ~ '^[A-F0-9]{64}$'),
    content_sha256 CHAR(64) NOT NULL CHECK (content_sha256 ~ '^[A-F0-9]{64}$'),
    exam_track TEXT NOT NULL CHECK (exam_track IN ('MTS', 'POSTMAN_MG', 'PA_SA')),
    exam_year INT NOT NULL CHECK (exam_year BETWEEN 2000 AND 2030),
    exam_date DATE,
    circle TEXT NOT NULL,
    paper TEXT NOT NULL CHECK (paper IN ('PAPER_I', 'PAPER_II', 'PAPER_III', 'DEST', 'UNKNOWN')),
    language VARCHAR(2) NOT NULL CHECK (language IN ('en', 'hi', 'te', 'mr')),
    raw_stem TEXT NOT NULL CHECK (char_length(raw_stem) >= 10),
    external_answer_key_quarantined BOOLEAN NOT NULL DEFAULT TRUE,
    external_answer_key_sha256 CHAR(64) CHECK (external_answer_key_sha256 ~ '^[A-F0-9]{64}$'),
    external_explanation_stripped BOOLEAN NOT NULL DEFAULT TRUE CHECK (external_explanation_stripped = TRUE),
    vector_eligible BOOLEAN NOT NULL DEFAULT FALSE CHECK (vector_eligible = FALSE),
    official_doc_id TEXT,
    section_or_clause TEXT,
    page_number INT CHECK (page_number IS NULL OR page_number >= 1),
    rule_effective_date DATE,
    extraction_method TEXT NOT NULL CHECK (extraction_method IN ('PDFBOX_TEXT', 'OCR', 'MANUAL_TRANSCRIPTION')),
    ocr_confidence NUMERIC(4,3) CHECK (ocr_confidence IS NULL OR (ocr_confidence >= 0 AND ocr_confidence <= 1)),
    staleness_flag TEXT NOT NULL DEFAULT 'NEEDS_RULE_RECHECK' CHECK (staleness_flag IN (
        'NONE', 'NEEDS_RULE_RECHECK', 'SUPERSEDED', 'UNCONFIRMED_CIRCULAR'
    )),
    rule_change_tags TEXT[] NOT NULL DEFAULT '{}',
    manifest_verified BOOLEAN NOT NULL DEFAULT FALSE,
    checker_status TEXT NOT NULL DEFAULT 'QUARANTINED' CHECK (checker_status IN (
        'QUARANTINED', 'NEEDS_RULE_RECHECK', 'LOW_OCR_HOLD',
        'MISSING_SOURCE_HOLD', 'READY_FOR_OFFICIAL_DRAFTING', 'REJECTED'
    )),
    rejection_codes TEXT[] NOT NULL DEFAULT '{}',
    ingested_at_utc TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_blog_always_quarantined CHECK (
        source_origin_type <> 'EXTERNAL_BLOG_PORTAL'
        OR (external_answer_key_quarantined = TRUE AND manifest_verified = FALSE)
    ),
    CONSTRAINT chk_ocr_confidence_present CHECK (
        extraction_method <> 'OCR' OR ocr_confidence IS NOT NULL
    )
);

-- 2. Harden sources + pgvector firewall on chunks
ALTER TABLE sources
    ADD COLUMN official_doc_id TEXT UNIQUE,
    ADD COLUMN source_origin_type TEXT NOT NULL DEFAULT 'OFFICIAL_DOP_GOV_IN'
        CHECK (source_origin_type = 'OFFICIAL_DOP_GOV_IN'),
    ADD COLUMN direct_document_url TEXT,
    ADD COLUMN rule_effective_date DATE,
    ADD COLUMN rights_status TEXT NOT NULL DEFAULT 'PENDING_WIM_APPROVAL'
        CHECK (rights_status IN ('APPROVED_WIM', 'STATUTORY_GAZETTE_S52Q', 'PENDING_WIM_APPROVAL', 'REJECTED')),
    ADD COLUMN manifest_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN text_copy_test_passed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN superseded BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT chk_sources_gov_in_https CHECK (
        official_url ~* '^https://([a-z0-9-]+\.)*(gov\.in|nic\.in)(/|$)'
    ),
    ADD CONSTRAINT chk_sources_manifest_gate CHECK (
        manifest_verified = TRUE AND text_copy_test_passed = TRUE AND rights_status <> 'REJECTED'
    ),
    ADD CONSTRAINT uq_sources_id_origin UNIQUE (id, source_origin_type);

ALTER TABLE chunks
    ADD COLUMN source_origin_type TEXT NOT NULL DEFAULT 'OFFICIAL_DOP_GOV_IN'
        CHECK (source_origin_type = 'OFFICIAL_DOP_GOV_IN'),
    ADD COLUMN extraction_method TEXT NOT NULL DEFAULT 'PDFBOX_TEXT'
        CHECK (extraction_method IN ('PDFBOX_TEXT', 'OCR')),
    ADD COLUMN ocr_confidence NUMERIC(4,3)
        CHECK (ocr_confidence IS NULL OR (ocr_confidence >= 0 AND ocr_confidence <= 1)),
    ADD CONSTRAINT fk_chunks_official_source_only
        FOREIGN KEY (source_id, source_origin_type) REFERENCES sources (id, source_origin_type),
    ADD CONSTRAINT chk_chunks_min_ocr CHECK (
        extraction_method <> 'OCR' OR ocr_confidence >= 0.90
    );

-- 3. Harden questions (mandatory rule_id, citation_chunk_id, OCR, staleness, .gov.in)
ALTER TABLE questions
    ALTER COLUMN rule_id SET NOT NULL,
    ADD COLUMN raw_pyq_id TEXT REFERENCES staging.raw_pyqs (raw_pyq_id),
    ADD COLUMN official_doc_id TEXT NOT NULL,
    ADD COLUMN citation_chunk_id BIGINT NOT NULL REFERENCES chunks (id),
    ADD COLUMN rule_effective_date DATE NOT NULL,
    ADD COLUMN source_origin_type TEXT NOT NULL DEFAULT 'OFFICIAL_DOP_GOV_IN'
        CHECK (source_origin_type = 'OFFICIAL_DOP_GOV_IN'),
    ADD COLUMN external_answer_key_quarantined BOOLEAN NOT NULL DEFAULT TRUE
        CHECK (external_answer_key_quarantined = TRUE),
    ADD COLUMN manifest_verified BOOLEAN NOT NULL DEFAULT TRUE
        CHECK (manifest_verified = TRUE),
    ADD COLUMN ocr_confidence NUMERIC(4,3) NOT NULL CHECK (ocr_confidence BETWEEN 0.90 AND 1.00),
    ADD COLUMN staleness_flag TEXT NOT NULL DEFAULT 'NONE'
        CHECK (staleness_flag IN ('NONE', 'NEEDS_RULE_RECHECK', 'SUPERSEDED', 'UNCONFIRMED_CIRCULAR')),
    ADD COLUMN rule_change_tags TEXT[] NOT NULL DEFAULT '{}',
    ADD COLUMN content_sha256 CHAR(64) NOT NULL UNIQUE CHECK (content_sha256 ~ '^[A-F0-9]{64}$'),
    ADD COLUMN native_language_reviewer_id TEXT,
    ADD CONSTRAINT chk_questions_gov_in_https CHECK (
        citation_url ~* '^https://([a-z0-9-]+\.)*(gov\.in|nic\.in)(/|$)'
    ),
    ADD CONSTRAINT chk_questions_verified_clean CHECK (
        status <> 'VERIFIED' OR (
            staleness_flag = 'NONE'
            AND manifest_verified = TRUE
            AND (language = 'en' OR (ocr_confidence >= 0.95 AND native_language_reviewer_id IS NOT NULL))
        )
    );

-- 4. DB trigger: superseding or amending verified_facts automatically quarantines linked questions
--    and a BEFORE INSERT/UPDATE trigger on questions blocks status='VERIFIED' unless:
--    - verified_facts.status = 'VERIFIED'
--    - exactly 4 options A..D, all approval_status='APPROVED', exactly 1 is_correct=TRUE
--    - >=2 distinct question_reviews with decision='APPROVED' and non-blank quoted_clause
--    - 0 question_reviews with decision='REJECTED'
```

---

## 6. Adversarial Edge-Case Walkthrough

### Case (a): Scanned Hindi PDF with OCR Errors
- **Input:** Scanned Hindi Circle notification / LDCE paper extracted via OCR (`language = 'hi'`, `extraction_method = 'OCR'`, `ocr_confidence = 0.78`, garbled Devanagari numerals like `६०` -> `६०0` or legacy KrutiDev glyphs).
- **Stage 1 (`sources` / `chunks`):**
  - If PDF fails `text_copy_test_passed` -> rejected with **`ERR_PENDING_COPY_TEST`**.
  - `ocr_confidence = 0.78` is below the `0.90` `chunks` floor AND below the `0.95` Hindi floor -> blocked from `chunks` / `pgvector` with **`ERR_LOW_OCR`**.
- **Stage 2 (`staging.raw_pyqs`):**
  - Allowed into quarantine ONLY as `checker_status = 'LOW_OCR_HOLD'`, `rejection_codes = ['ERR_LOW_OCR']`, `vector_eligible = false`.
- **Stage 3 (`verified_questions` / Golden Set):**
  - Hard-rejected by JSON Schema (`ocr_confidence >= 0.95` for `hi`), SQL `chk_questions_verified_clean`, and missing `native_language_reviewer_id`.
  - **Path to recovery:** Manual human transcription (`MANUAL_TRANSCRIPTION`) verified against the original PDF image + native Hindi reviewer sign-off + 2 distinct checkers quoting the official clause. Never feed raw `0.78`-confidence Hindi OCR into Gemini/Gemma or `pgvector`.

### Case (b): 2019 PYQ Whose Answer Changed Under Post Office Rules 2024
- **Input:** Raw 2019 PA/SA PYQ stem taken from SAPost/POTools (`exam_year = 2019`, `source_origin_type = 'EXTERNAL_BLOG_PORTAL'`) asking a limit/definition/rule covered by PO Guide Part I (1985) that changed under Post Office Act 2023 / Post Office Rules 2024 (`G.S.R. 767(E)`) / Regulations 2024 (`S.O. 5440(E)`).
- **Stage 1 (`staging.raw_pyqs`):**
  - Blog's 2019 answer key is **stripped/hashed only** (`external_answer_key_quarantined = true`, `external_explanation_stripped = true`, `vector_eligible = false`).
  - Automatic date + keyword classifier matches `exam_year <= 2024` AND `PO Guide Part I` / rule keywords -> sets `staleness_flag = 'NEEDS_RULE_RECHECK'`, `rule_change_tags = ['PO_RULES_REG_2024']`, `checker_status = 'NEEDS_RULE_RECHECK'`, `rejection_codes = ['ERR_RULE_RECHECK_REQUIRED', 'ERR_UNTRUSTED_ORIGIN']`.
- **Stage 2 (`verified_questions`):**
  - Blocked from entering `questions` as `VERIFIED` or the golden set because `staleness_flag != 'NONE'` AND `manifest_verified = false` (`ERR_RULE_RECHECK_REQUIRED`, `ERR_MISSING_MANIFEST_DOC`).
  - **Path to recovery:** Ingest the official Post Office Rules 2024 / Regulations 2024 Gazette PDF into `sources_manifest.csv` -> verify a new `verified_facts` rule record with 2 verifiers and `rule_effective_date = '2024-12-16'` -> re-draft the answer **strictly from the 2024 Gazette chunk** -> either rewrite as a current-rule question (clearing `staleness_flag = 'NONE'` after 2 checkers approve) OR retire the 2019 PYQ as `SUPERSEDED` (never publish the obsolete 2019 answer).

### Case (c): Question Whose Answer Exists on a Blog, NOT in `sources_manifest.csv`
- **Input:** Question stem and solved explanation found on `saposts.com` / `potoolsblog.in` referencing a circular or manual NOT present in `sources_manifest.csv` (e.g., an unverified circular or coaching summary).
- **Stage 1 (`staging.raw_pyqs`):**
  - Blog explanation is **dropped** (`external_explanation_stripped = true`, `ERR_EXTERNAL_KEY_LEAK` if anyone tries to paste it); only raw stem + `external_answer_key_sha256` may sit in `staging.raw_pyqs`.
  - `official_doc_id = null`, `manifest_verified = false`, `checker_status = 'MISSING_SOURCE_HOLD'`, `rejection_codes = ['ERR_MISSING_MANIFEST_DOC', 'ERR_UNTRUSTED_ORIGIN']`.
- **Stage 2 (`sources` / `chunks` / `verified_questions`):**
  - Blocked at **all** layers: `official_url` fails `.gov.in` regex (`ERR_UNTRUSTED_ORIGIN`); `sources_manifest.csv` lookup fails (`ERR_MISSING_MANIFEST_DOC`); `citation_chunk_id` FK cannot exist (`ERR_MISSING_CITATION_LOCATOR`); `pgvector` composite FK blocks embedding blog text.
  - **Outcome:** Stays `QUARANTINED` / `MISSING_SOURCE_HOLD` indefinitely. **Zero guessing.** Only unblocked if the exact official `.gov.in` / `egazette.gov.in` / `utilities.cept.gov.in` PDF is downloaded, SHA-256 verified, added to `sources_manifest.csv`, passes copy test, and ingested as `OFFICIAL_DOP_GOV_IN`.

---

## 7. Public Source Mapping (`search_web` Read-Only Survey)

> **Note:** URLs returned by `search_web` are HTTP redirect links (Google Vertex grounding redirects) shown verbatim alongside the resolved domains reported in the search results. Direct repo-recorded `.gov.in` links are copied verbatim from existing repo docs. No blog answers or PDFs were imported.

### 7.1 Official Government Sources (`OFFICIAL_DOP_GOV_IN`)
| Source / Repository | Domain / Exact URL | What Exists Publicly | Current Status in DakPrep |
|---|---|---|---|
| India Post — Guidelines & Manuals | `indiapost.gov.in` — `https://www.indiapost.gov.in/documents/guidelines` (also [search result](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFSfQ4BZf8vUp-3HIDrOnSs40DHQIK2gbzPtd6MLQc4MpFfA7VOPn_DcsFkgvhywe8bNxxTiKPPE85Uf7H6Q3e2avtyAOutl4hrvHEQUGlWfCEKIFufxrOLLJ6erpcAChs6cnyM7kc=)) | Official digital copies of POSB CBS Manual (Parts I & II/Appendices), Postal Manuals (Vol. V, Vol. VII, etc.), administrative schedules | Used as generic URL in `sources_manifest.csv:2-3` — **must be replaced with direct PDF URLs**. |
| India Post — Orders and Notices | `indiapost.gov.in` — `https://www.indiapost.gov.in/documents/ordersandnotices` (also [search result](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQGDdc9zvslPPizg9_WPHt1OndGds6Uw3uK1O8MAuo8JEYP7Uc6XdWK97-Guy4igHtkzRb5ezHFgHAzRtLonjyGbpT3O35KOn-2MAOxVCemncVSE0Or5SEtaWLnOc9s0MfyvDMW-rMffunMegpE=)) | Regular circulars, SB Orders (including CBS manual updates and digital app integrations) | Cited in `docs/VERIFIED_FACTS_REGISTER.md:7-8, 10` (`UNCONFIRMED` pending PDF download). |
| India Post — Acts & Policies | `indiapost.gov.in` — [search result](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQGn04hPiWn7Q49-WG6rdUwIovnTzjQghJ9bOmWK9n7N9_-ou-6W--6IPvWcYqJYup9cBvcrRR0UDxJVvodCoBDTADc_uCC0M320eQzmcq9SOydZp4ojxWTcyEj-82dAgQUWFhFem4rz8zIzCw==) | Post Office Act, Rules and Regulations | **Not yet ingested or in `sources_manifest.csv`.** |
| India Post — Copyright / Terms / Hyperlinking Policy | `indiapost.gov.in` — [Copyright/Terms](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQHqSTeQ6c6EKmSyT_aSt41YfxtqjDWWQgpkeXLZQta_ydg2ADcItcbDCuubYJtMLH_TRW7h64BhgnzpYiJ600nuqp6q09IONEH5KxKUo32fiL4LrRZHl4jI9OmQwHL-7WJV), [Hyperlinking/Repro](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQHDxPi7Xd9ooHwlzkwKfcWXcH97nbnlrn4uJ0oO6v4m2a7XuSJhT-DkOKJWiSkK3YYcytb5NLFrOxFtAGbzSDjJdbry4wWfMgYoyEcUUpNPekDFScp87T7B94BILXgcAr3qUFB3VZodlV8RvJ6Yum4=), [Terms](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFHpWb6a4R5jItnqCQawUiZnxxKzm1n1Jz1jWH5nEgzBLQ5Ju3f1lUHInbbe2L8RqKNwT5LFiOGA_JKHkhbC-c5ib4wOV4lqLXPeiZoyalVvzgYvMeTNqjkpHNAMsB3Ei17AgixXAVt4bxtFw==) | Ownership, personal-use download allowance, WIM prior approval for reproduction & external hyperlinks | Written WIM permission reply still missing (`docs/DECISION_RISK_LOG.md:40`). |
| e-Gazette of India | `egazette.gov.in` (referenced in `search_web` summary) | Official Gazette notifications: `S.O. 2352(E)` (Act 2023), `G.S.R. 767(E)` (Rules 2024), `S.O. 5440(E)` (Regulations 2024) | **Not yet downloaded/hashed/in `sources_manifest.csv`.** |
| Press Information Bureau (PIB) | `pib.gov.in` — [Rules/Regulations 2024](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQEhstgxsy976BgZXbqqQ0LIegLh2GcfkIPNuGk8I9TcCzqH8PihAVgujR0Ka0J5jS95hjjBREf1T0rzLomJgJ8C0QsSV-IF05xPegELCzEvCwwUz0HKwcKuIsMQJipXj61nuvDr25eWT8feemGig==), [IT 2.0 APT rollout](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQHwzhiVTOGjFl5Sf7XX5zE-CaNGsvBQ3zQ4kFxIGGsATUOMgGcjcurwtQ_Hwr5b5B-RaFIvlZU5uEwFQiLFlpSiPqAUQGihCVZ98yLc3PR2JvW_bmGPfJeckJC-56A3ZSpSrRm0A0lrZtQbPg9qmU=), [IT 2.0 completion](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQH3z9ZNHg3oaheIdXM9N9RHVTgf6bIO13nXj0ZFZIhZobMRn9hRePSCOFEs1UKatOtllmciYE3PnLnRejAkOpSZF6SVQJb_ugy32wrOK855pAlKfKAjlpu27kYHaso0EBJMSeNO5YJq11XdwJ0i5efyq6MmtHB1ccx6nYh6), [APT launch 19 Aug 2025](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQF-6uATXa0Plis3F0SsXgon9iSnrgGfhn3_Ct0iZ4Q94ImRP7BrNIlhcKazEXNqP2rY8GoesuGAOSDZKHtELX0EKzdcpEm2NIWKMR1manotUIAcMUMmovk-LadDu6FL7WWW49_viD7xg6pU_dNLvnU=), plus repo ref `https://www.pib.gov.in/PressReleasePage.aspx?PRID=2345788` | Official effective dates for Rules/Regs 2024, IT 2.0 APT rollout (May–Aug 2025), IPGX announcement | IPGX marked `UNCONFIRMED` (no rules/prices/countries). |
| CEPT Direct PDF Endpoint | `utilities.cept.gov.in` — `https://utilities.cept.gov.in/dop/pdfbind.ashx?id=12320` (Bihar LDCE 31.08.2025) and `?id=15533` (SB Order 12/2026) | Direct PDF binds for official Circle notifications & SB Orders | Cited in `docs/OFFICIAL_EXAM_PATTERN_TABLE.md:19-20` & `docs/VERIFIED_FACTS_REGISTER.md:9`. |
| Circle Official Portals (existing repo refs) | `westbengalpost.gov.in`, `karnatakapost.gov.in`, `odishapost.gov.in` | WB MTS/Postman PDF (16.03.2023), WB PA/SA 2026 PDF (11.05.2026), Karnataka Postman PDF (01.06.2026), Odisha/NE PDF (08.07.2024) | Cited in `docs/OFFICIAL_EXAM_PATTERN_TABLE.md:19-25, 34`; **all lack human 2nd check (`Checked by` blank).** |
| Indian Copyright Act, 1957 | `ipindia.gov.in` — [Copyright Act ref](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQGyfNg_JWRIeiJEIkZmxzzbaFp3si-NKXSb43hBFOnvj7pQlOnsrAH9wJvkEesmcZDIvCtYJCx-ZFvMYzBHlNK-uyKZmRQppZ8wD8F42hB-uNVXkFG23uMcadsa5cTmUET9_QYd-VgjYRN3Ak4mx8l8cQ==) | Section 52(1)(q) and 52(1)(r) statutory exceptions | Legal basis for commentary-accompanied Acts/Gazettes policy. |

### 7.2 Third-Party Aggregators & Blogs (`EXTERNAL_BLOG_PORTAL` — UNTRUSTED FOR ANSWERS)
| Portal / Domain | Returned `search_web` URLs | Observed Public Content (Discovery Only) | Allowed DakPrep Use |
|---|---|---|---|
| **SAPost** (`sapost.blogspot.com` / `saposts.com`) | [Postal Exams/Study](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQH_K0evR3C6K5BLSEl8aMN_9npcuPjRCYliCOqzpBffnbIbbjZf_VIpLTYJ2XXyFdm586LWhXf4wbb1xgS7x7u9Ccta9Pa5UqkrgR-6-CYDDm9ietenYJDdMGaFdc9qH7nTc4u5Y9m3TuSrfZoRmhViTMbWyFqrSCPsWBBQmIR8LQ==), [Provisional Answer Keys](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQGMaO9gp5EAwlf0I69KabeAqCYf4v2bEJtyzda1nnksYAXkySIGX7NXBYfpFOVPaBRgm00ZQfYO2O600ek2LRIC-6zoMpRAI9_Jk8yqZOmTpLNPQ8cSChXBPvcePZKSXJLS3cMYK1p_XaQEjhA66QLNYtRTxLaMDzebvTdyj-7A=), [Circle LDCE Notifications](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFrdHHNJvC-n-f3QEeK86mM4AgfxOXoxjDg-8-azZiioU8lpy9nTvC_wG9s1MHHOKnKojlBDiATzGe33sYvXHTxbbyMgMldThfnjpttRBTG5OnmHMvhDLL0N4hhEV78LeYfVWwS07_tQSxFGDC4Mka81GsWCgEPaZIY1W9jB9pFe-_HsRJmO9Z5otAJZzGpubX90NfxEw3ssNirf1nLHwJhcJut_bVyL5Qu1R6TrjLdZOIpv4yAKQMs9lofGQ==), [Eligibility/Calendar](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQH9cc8IAp4iwspSd9TU-Iv0ZH86Nn4BRTlGY1Xwg1K5BfLlssJ5bC6Kwvv9niuhGOdBHYXqr6gFgBkPw6OArxgyBBc1_iCjNnyGPsBXca35qzTTs8QDG6MapROC8R9LhszQ0tYQ7XrGZCWCqhT4RXbTOhsToqMfY17_uMlVUD-ovWTmj2VX0EGe89a5zBxe7qKnaxB3y0d1Kf8ZUhkmyq41AUfkz-NBlfNDSrj1FYAzGrVLk_P7ft8a5NEyWpQ0C7UoI=), [IP LDCE](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFvTS1UrZeOLXOnlhzwZjo3XIAo3NyjJBVbTUBNvlzSw_Rg2y3CiD4GjyguKP1a3CRAAF5v8LkKDbcSJZ8YDKmqY1TUBma7Cyzs7ECwfAZDt3L8KqBb4jlTNQw4Q1LiSI-GXOl2EmLcmjJD9wu0vS8TcoWEORR2R2x3dQT7ipZR), [AAO LDCE](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQEX7lWQc4nz59ww2uATq9cwVhrsMdoKs9k-uWqQ9C7qFu8yVi5x1wAO7TXeK9TQKVL8Ttc-qt5WflA7PRXEPY-M7ZeWCpXQq6yhhfeFbgZ2nd0-ZNftn_jXYGi0mtLHp-93YBctpbcXgUL2ALv-1unosAyNxk2pzA==), [PA/SA & MTS](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFCPOwssTm8uit0aScD6XY0MYHouWRMybdOMoihoupidAWnbtpWARebzBF6u6rNDzLVc9bsvLTUFsEgyIxq21CcNruKiVo7EPieoJErCk0aDpBvo-sUBnDCikq57Ib0Xj8g945fZZ0DW2FFo9XDujKbmZr9Qsxov0aNvg0PYA==), [Exam/Syllabus Index](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQGq_Wmg5U_je-eCYSVflCh9mEmnJzhi-_vyaHqgjRBKCubBNSFcFL19qvIftBGu1CWCqw3B5D8Lv4_vZrYTvt384ty2_FrxRAX7r2ZdTJ8Q1KXnYz5_aoNIBMjZRdhewe8-0AJRLMqwWR_BoqHrlqYVdnFTuxRTJrRKM7Yo3J3CyGWJl4HBrpRNFqBphrawwBKLSyRWGcAmnM3sFV1UbdKYvkz1jITe6fYcXR--Lto69EvnHy-8JuVw9Bxmrw==) | Circle-wise LDCE notifications (IP, AAO, PA/SA, MTS, Postman), syllabus revisions, provisional answer keys, solved papers & study guides | Discovery index ONLY for `.gov.in` notifications + raw PYQ stems into `staging.raw_pyqs`. **Strip all answer keys, solved papers, and study guides.** |
| **POTools Blog** (`potoolsblog.in`) | [LDCE Notifications/Vacancies](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFwqRqGiQTuyNLtlYgJsKsOUkSxXHe22YkdUPmOYeeQ39iUwveJ8btrToAG16Du-qG4SaFi8GxI_qm4BAGySXOWe683sJB4q1VdZPYb3HR1bzqmUK1QG7abet_ew6DmVXv3KD5IzPa0GFT2si7sEQsNec5lXvgLU63U-E4aV46VMQ==), [Exams/LGO](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQH3rJVB00tzc4Gh6LhEqhN13c_8YijDpy2u98wGNSn3rosGDlb8Dcp745NQvEbNJI-JPTOn1T_1kcm2BsMaKSMDEVrl4lgsAGfrPVcUBen9xO44iQtYPNuO5mbu3VpNCFNhUPHBTtzjJfVzXZ5mn92wuWmpPxRaKcFfrHY=), [Schedules/Circulars](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQF_ZQz5H7jXuZMe7fLkcl2jXXKSA3qy7AtTBVNmQOL1WdtDcjkohRglH0Z2oRgdsazCrujxLTgnJoMSHyt_30PQ0jhEjy1An5gMV0JxzJhYyJIQB09Qs4cMnBDyff4_cgtct1aNQX2ozYnGs1zuPme4Bqw7B9FVRpco_C6ylvFU8w==), [Study Material](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFX6QfN01szd8ncl17nnZAZZ-lTzjOFg8ucddblUc7Dd78WR1frWKC-Z5TbnRU9CpH97dWiStqk26TLHUQBT9t-ddnZkfqecxwky8Y1-j1aYpSbDpeeCdgBNUAVQvqGhQp4WHyOrIizHWBJomTgGgFn5xtCbmHly3yWYWqI94XtD_BLNVdZSxI=), [IT 2.0 APT rollout](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFheKZd4x91rpfgqUlhn_mFGvY6TTPJ_a4juvxEtPYMaarkcJfcd56Vr3jgBAPFTolQ4kFxIGGsATUOMgGcjcurwtQ_Hwr5b5B-RaFIvlZU5uEwFQiLFlpQo_zE9dsVnBIJTivyOf0Y7jDm-jU0zNfBFFwBQffCvd8KqDUugYn5yCcwfJxk=), [PO Guide Part I ref](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQFCsDrfw4X9fAwaJKO2gmqZrCflFV5xFdXFbGktQvOZEEuIokPVOf23iqvrXRbVlDncMuT5xmI-DcxMV-R5Cmj88wiAcuOntjdkjtlpLH98mGu3QToMnAce1UBGfL7gfVCgxEtwJoqQdi49YmtIqCHHVs3Zi8VpQb7uQ==), [Dept Exams](https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQHSD0D9bBauNPc_oe7mr-vSQCvJJIUBG-n1yK2sWxCEtVLTP_9--mD5ME6Eck3OY3IdYca4t6YhRE1y4eng7ugOf5Bb7k4hIRYwkH-2xBad3GoHIO1UUdi6QcXLRNbPob7DmJQjblqEBMiU6h8dxHGgO1vNGlw9TDMz29mwSPEPJcA9JyQq9iVt2g==) | Circle-wise vacancy/notification compilations, IT 2.0 rollout tracking, PO Guide Part I summaries, LGO/MTS/Postman exam archives | Discovery index ONLY for `.gov.in` PDFs + raw PYQ stems into `staging.raw_pyqs`. **Strip all summaries, answer keys, and blog explanations.** |
| **Other third-party aggregators** (`postalstudy.in`, `epostal.in`, `scribd.com`, `slideshare.net`, `banklaw.in`, `fnpo.org`, `karavadi.in`) | Surfaced incidentally in `search_web` | Mirrors of syllabus/PYQs, union reprints of Gazettes, user-uploaded PDFs | **Do NOT ingest or cite.** Always resolve to canonical `.gov.in` / `egazette.gov.in` / `pib.gov.in` source. |

---

## 8. Immediate Remediation Checklist (Before Phase 3 or Golden-Set Scaling)

1. **Quarantine/delete `sources/po guide.txt`** (unmanifested, pre-reorganization 16-Circle text).
2. **Fix `sources_manifest.csv`:** strip non-UTF-8 byte `0x97`, populate direct `.gov.in` PDF URLs, populate `doc_version`, complete `text_copy_test_passed` for `cbs2026 Part-I.pdf`, add `source_origin_type`, `rights_status`, `edition_status`, `rule_effective_date`.
3. **Remove CP-1252 fallback** from `SourceManifestReader.java:22, 57-63` — fail fast with `ERR_NON_UTF8_ENCODING`.
4. **Ship Flyway `V3__source_policy_guards.sql`** implementing `staging.raw_pyqs`, `sources`/`chunks` `.gov.in` + `OFFICIAL_DOP_GOV_IN` composite FK firewall, mandatory `questions.rule_id` & `citation_chunk_id`, `ocr_confidence`, `staleness_flag`, and DB-level verification triggers.
5. **Enforce HTTPS `.gov.in`/`.nic.in` allowlist** in `SourceManifestReader`, `PdfIngestionService`, and `McqDraftValidator.java:111`.
6. **Persist `citation_chunk_id` and `retrieved_chunk_ids`** from `McqDraftService.java:164` into `questions` and fix `CheckerCsvService.java:74` + remove bulk-approval shortcut at `CheckerCsvService.java:206-210`.
7. **Add Devanagari clause heading detection** in `PdfTextChunker.java` and integrate OCR-confidence gating if scanned PDFs are ever accepted.
8. **Send written permission inquiry** to `webinformationmanager@indiapost.gov.in` (reproduction + external hyperlinking) and save reply outside repo.
9. **Ingest & manifest the missing canonical legal baselines:** Post Office Act 2023 (`S.O. 2352(E)`), Post Office Rules 2024 (`G.S.R. 767(E)`), and Post Office Regulations 2024 (`S.O. 5440(E)`) directly from `egazette.gov.in` / `indiapost.gov.in` before drafting or verifying any PO Guide Part I numerical/statutory question.

# Phase 2 -- Model & Retrieval Benchmark Scorecard

**Rule:** Decide between embedding models and chat models (Gemini API vs. local Gemma on 16 GB RAM) strictly by measured scores--never by preference.

## 1. Embedding Model Retrieval Test (Locked)
Evaluated on `cbs2026 Part-I.pdf` (`POSB CBS Manual, 2026 Part-I`, 396 active chunks, `RETRIEVAL_DOCUMENT` / `RETRIEVAL_QUERY`, pgvector cosine distance `<=>`, L2-normalized).  
Source file: `eval-results/2026-12-21_195056_gemini-embedding-001_768d_retrieval.json`

| Candidate Embedding Model & Version | Vector Dimension | EN Queries: Right Clause in Top-5 | HI Queries: Right Clause in Top-5 | Latency / Cost Notes | Chosen? (`YES` / `NO`) |
|---|---|---|---|---|---|
| `gemini-embedding-001` (`v1`) | `768` | **12 / 12** (100.0%; Top-1 page: 9/12, Top-1 chunk: 8/12) | **12 / 12** (100.0%; Top-1 page: 9/12, Top-1 chunk: 9/12) | 396 chunks embedded in 670.7s (hit Free Tier 30,000 embed tokens/min limit); query avg ~0.6-1.1s | **YES** |

## 2. Drafting Quality Test (5-Question Automated Dry Run -- NOT the 50-Question Golden Set)
At least **15 of the 50** golden-set questions must be written by a person from own PYQs. Measure draft rejection rate only on the AI-drafted subset (**pass bar: < 20% rejected**; rejected by either checker = `REJECTED`).

Source file: `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json` (`2026-12-22T03:38:39Z`, `temperature: 0.2`, `topK: 5`, `maxOutputTokens: 2048`, `jsonMode: true`, `embeddingModel: gemini-embedding-001` 768d `v1`)

| Date | Model Name & Version | Prompt Version | AI Drafts Run | Valid Drafts | Rejected / Failed | Rejection Rate (%) | Exact Page + Fact Accuracy | Pass (<20% rej, >=95% acc)? |
|---|---|---|---|---|---|---|---|---|
| 2026-12-22 | `gemini-3.5-flash-lite` | `v1.2-grounded-mcq` | 5 (dry run only) | 4 / 5 | 1 / 5 (`DRY-03`) | **20.0%** | **3 / 5 (60.0%)** (`DRY-03` JSON fail; `DRY-05` page mismatch) | **NO** |
| 2026-12-22 | `gemma3:4b` (Ollama local) | `v1.2-grounded-mcq` | 0 | -- | -- | -- | -- | **SKIPPED_UNREACHABLE** (`http://localhost:11434`) |

### Per-Item Failure Details (`2026-12-22_033839_dual_model_5q_dry_run.json`)

| Item ID | Rule Code | Valid Draft | Cited Chunk / Page / Clause | Expected Pages | Page Match | Fact Match | Outcome & Notes |
|---|---|---|---|---|---|---|---|
| `DRY-01` | `NOMINATION-EFFECT` | `true` | `47` / `p.43` / `12. Nomination` | `[43]` | `true` | `true` | **PASS** (3,457 ms; 3,779 prompt / 449 completion tokens) |
| `DRY-02` | `TDS-194N` | `true` | `96` / `p.87` / `46. TDS Deductions under Section 194N` | `[87]` | `true` | `true` | **PASS** (9,455 ms; 4,590 prompt / 533 completion tokens) |
| `DRY-03` | `SILENT-REVIVAL` | **`false`** | `null` / `null` / `null` | `[120, 121]` | **`false`** | **`false`** | **FAIL (Phase 3 Blocker):** `Malformed MCQ JSON output from model: Unexpected character (']' (code 93))` despite `finishReason: STOP` (`rawOutputLength: 1056`, 2,087 ms). |
| `DRY-04` | `SSA-OPENING-AGE` | `true` | `230` / `p.215` / `Chapter 11` | `[215]` | `true` | `true` | **PASS** (1,802 ms; 4,120 prompt / 335 completion tokens) |
| `DRY-05` | `KVP-MIN-DEPOSIT` | `true` | `273` / **`p.259`** / `"155. Deposits"` | **`[260]`** | **`false`** | `true` | **FAIL (Phase 3 Blocker):** Passed validation via in-chunk text match on chunk `273` (`p.259`) while expected rule page was `260` (7,985 ms). |

- **Totals (Gemini leg):** 24,786 ms total (avg 4,957 ms/item), 20,509 prompt tokens + 2,135 completion tokens = **22,644 total tokens**.

## 3. Golden-Set Answering Benchmark (Manual Evaluation Harness -- 50 Verified Questions)
Compare Gemini API vs. local Gemma using **identical prompts, identical retrieved chunks, and identical settings**.  
**Pass bar:** >= 95% correct with the exact right clause = **at least 48 / 50 correct** (up to 2 errors still pass).

| Run Date | Model Name & Version | Prompt Version | Embedding Model | Settings (Temp / Top-P) | Right Answer + Right Clause (>=48/50) | Wrong-Option Explanation Errors | Native Hindi Check (Pass/Fail) | Avg Time / Cost | Result File (`eval-results/...`) | Pass? |
|---|---|---|---|---|---|---|---|---|---|---|
| Pending Phase 3 | Gemini (`gemini-3.5-flash-lite`) | TBD (after `DRY-03` fix) | `gemini-embedding-001` (`768d`, `v1`) | Temp `0.2`, `jsonMode: true`, `topK: 5` | ___ / 50 | Pending | Pending | Pending | Not run yet | **NO** |
| Pending Phase 3 | Local Gemma (`gemma3:4b`, Ollama, 16 GB RAM) | TBD (after `DRY-03` fix) | `gemini-embedding-001` (`768d`, `v1`) | Temp `0.2`, `jsonMode: true`, `topK: 5` | ___ / 50 | Pending | Pending | Pending | Not run yet | **NO** |

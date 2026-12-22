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

Source files:
- Latest: `eval-results/2026-12-22_153705_dual_model_5q_dry_run.json` (`2026-12-22T15:37:05Z`, `promptVersion: v1.3-structured-json`, `responseSchema: true`, `jsonMode: true`, `thinkingLevel: LOW`, `jsonRetries: 1`, `maxOutputTokens: 2048`, `topK: 5`, `embeddingModel: gemini-embedding-001` 768d `v1`)
- Previous baseline: `eval-results/2026-12-22_033839_dual_model_5q_dry_run.json` (`2026-12-22T03:38:39Z`, `v1.2-grounded-mcq`, `temperature: 0.2`, `jsonMode: true`, no `responseSchema`)

| Date | Model Name & Version | Prompt Version | AI Drafts Run | Valid Drafts | Rejected / Failed | Rejection Rate (%) | Exact Page + Fact Accuracy | Pass (<20% rej, >=80% dry-run acc)? |
|---|---|---|---|---|---|---|---|---|
| 2026-12-22 | `gemini-3.5-flash-lite` | `v1.3-structured-json` | 5 (dry run only) | **5 / 5** | **0 / 5** (`0` retries) | **0.0%** | **4 / 5 (80.0%)** (`DRY-03` PASS; `DRY-05` overlap page mismatch) | **PASS (dry run)** |
| 2026-12-22 | `gemini-3.5-flash-lite` *(prior baseline)* | `v1.2-grounded-mcq` | 5 (dry run only) | 4 / 5 | 1 / 5 (`DRY-03`) | **20.0%** | **3 / 5 (60.0%)** (`DRY-03` JSON fail; `DRY-05` page mismatch) | **NO** |
| 2026-12-22 | `gemma3:4b` (Ollama local) | `v1.3-structured-json` | 0 | -- | -- | -- | -- | **SKIPPED_UNREACHABLE** (`http://localhost:11434`) |

### Latest Per-Item Results (`2026-12-22_153705_dual_model_5q_dry_run.json`, `v1.3-structured-json`)

| Item ID | Rule Code | Valid Draft | Retries | Cited Chunk / Page / Clause | Expected Pages | Page Match | Fact Match | Outcome & Notes |
|---|---|---|---|---|---|---|---|---|
| `DRY-01` | `NOMINATION-EFFECT` | `true` | `0` | `47` / `p.43` / `12. Nomination` | `[43]` | `true` | `true` | **PASS** (5,652 ms; 3,877 prompt / 413 completion tokens; `STOP`) |
| `DRY-02` | `TDS-194N` | `true` | `0` | `96` / `p.87` / `46. TDS Deductions under Section 194N` | `[87]` | `true` | `true` | **PASS** (18,149 ms; 4,688 prompt / 331 completion tokens; `STOP`) |
| `DRY-03` | `SILENT-REVIVAL` | **`true`** | **`0`** | `133` / `p.120` / `63. Revival of Silent Account` | `[120, 121]` | **`true`** | **`true`** | **PASS (fixed!)** — native `responseSchema` + `thinkingLevel: LOW` + rule-header prompt selected exact chunk `133` (rank 5 of 5) with 0 retries (7,367 ms; 3,913 prompt / 293 completion tokens; `STOP`). |
| `DRY-04` | `SSA-OPENING-AGE` | `true` | `0` | `230` / `p.215` / `Chapter 11` | `[215]` | `true` | `true` | **PASS** (7,178 ms; 4,218 prompt / 317 completion tokens; `STOP`) |
| `DRY-05` | `KVP-MIN-DEPOSIT` | `true` | `0` | `273` / **`p.259`** / `"155. Deposits"` | **`[260]`** | **`false`** | `true` | **PARTIAL (fact OK, overlap page mismatch):** chunk `273` (`p.259`, rank 1) carries the `"155. Deposits"` sentence in its trailing overlap while chunk `274` (`p.260`, rank 2) has `"155. Deposits"` as its header `clause=` (2,187 ms; 4,303 prompt / 481 completion tokens; `STOP`). |

- **Totals (Gemini leg, `v1.3-structured-json`):** 40,533 ms total (avg 8,106 ms/item), 20,999 prompt tokens + 1,835 completion tokens = **22,834 total tokens**.
- **Prior baseline (`2026-12-22_033839_dual_model_5q_dry_run.json`, `v1.2-grounded-mcq`):** `DRY-03` failed JSON parsing (`Unexpected character ']'`) despite `finishReason: STOP`; `DRY-05` cited chunk `273` (`p.259`); total 24,786 ms / 22,644 tokens.

## 3. Golden-Set Answering Benchmark (Manual Evaluation Harness -- 50 Verified Questions)
Compare Gemini API vs. local Gemma using **identical prompts, identical retrieved chunks, and identical settings**.  
**Pass bar:** >= 95% correct with the exact right clause = **at least 48 / 50 correct** (up to 2 errors still pass).

| Run Date | Model Name & Version | Prompt Version | Embedding Model | Settings (Temp / Top-P) | Right Answer + Right Clause (>=48/50) | Wrong-Option Explanation Errors | Native Hindi Check (Pass/Fail) | Avg Time / Cost | Result File (`eval-results/...`) | Pass? |
|---|---|---|---|---|---|---|---|---|---|---|
| Pending Phase 3 | Gemini (`gemini-3.5-flash-lite`) | TBD (after `DRY-03` fix) | `gemini-embedding-001` (`768d`, `v1`) | Temp `0.2`, `jsonMode: true`, `topK: 5` | ___ / 50 | Pending | Pending | Pending | Not run yet | **NO** |
| Pending Phase 3 | Local Gemma (`gemma3:4b`, Ollama, 16 GB RAM) | TBD (after `DRY-03` fix) | `gemini-embedding-001` (`768d`, `v1`) | Temp `0.2`, `jsonMode: true`, `topK: 5` | ___ / 50 | Pending | Pending | Pending | Not run yet | **NO** |

# Phase 2 — Model & Retrieval Benchmark Scorecard

**Rule:** Decide between embedding models and chat models (paid Gemini API vs. local Gemma on 16 GB RAM) strictly by measured scores—never by preference.

## 1. Embedding Model Retrieval Test (Run First — Lock Permanently Once Chosen)
Test candidate embedding models on the exact same skeleton PDF chunks using real **English and Hindi** queries before locking `EMBEDDING_MODEL`.

| Candidate Embedding Model & Version | Vector Dimension | EN Queries: Right Clause in Top-5 | HI Queries: Right Clause in Top-5 | Latency / Cost Notes | Chosen? (`YES` / `NO`) |
|---|---|---|---|---|---|
| | | ___ / ___ | ___ / ___ | | |
| | | ___ / ___ | ___ / ___ | | |

## 2. Drafting Quality Test (AI-Drafted Subset of the 50 Questions)
At least **15 of the 50** golden-set questions must be written by a person from your own PYQs. Measure draft rejection rate only on the AI-drafted subset (**pass bar: < 20% rejected**; rejected by either checker = `REJECTED`).

| Date | Model Name & Version | Prompt Version | AI Drafts Reviewed | Verified (Both Checkers) | Rejected (Either Checker) | Rejection Rate (%) | Pass (<20%)? |
|---|---|---|---|---|---|---|---|
| | | | | | | | |
| | | | | | | | |

## 3. Golden-Set Answering Benchmark (Manual Evaluation Harness — 50 Verified Questions)
Compare Gemini API vs. local Gemma using **identical prompts, identical retrieved chunks, and identical settings**.  
**Pass bar:** ≥ 95% correct with the exact right clause = **at least 48 / 50 correct** (up to 2 errors still pass).

| Run Date | Model Name & Version | Prompt Version | Embedding Model | Settings (Temp / Top-P) | Right Answer + Right Clause (≥48/50) | Wrong-Option Explanation Errors | Native Hindi Check (Pass/Fail) | Avg Time / Cost | Result File (`eval-results/...`) | Pass? |
|---|---|---|---|---|---|---|---|---|---|---|
| | Gemini (paid API) | | | | ___ / 50 | | | | | |
| | Local Gemma (Ollama, 16 GB RAM) | | | | ___ / 50 | | | | | |

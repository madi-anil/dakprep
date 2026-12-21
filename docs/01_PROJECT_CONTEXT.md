# 01_PROJECT_CONTEXT.md — PostPrep AI (India Post LDCE Platform)

**Prepared:** 19 December 2026  
**Status:** Documentation only — no runnable code yet. Phase 3 docs (`02_REQUIREMENTS.md`, `03_ARCHITECTURE.md`, `04_DATABASE.md`, `05_API_CONTRACT.md`, `07_TASKS.md`, `08_CODING_STANDARDS.md`, `09_TESTING.md`) are intentionally held until the walking skeleton passes.

## 1. v1 Product Scope & Core Design Decisions
- **Access:** Google Sign-In with an allowlist of fewer than 25 Gmail IDs (start with 5 testers); first-login privacy notice (`docs/PRIVACY_AND_TERMS_BETA.md`).
- **Multi-Track & Optional Circle:** Exam tracks (`MTS`, `Postman/MG`, `PA/SA`) and Postal Circle are stored as data. **A single question can apply to several tracks** and carries an **optional Circle** (for Circle-specific rules or local-language variants).
- **Languages:** English and Hindi first, then Telugu, then Marathi (each new language unlocked only after a native speaker reviews 20 items).
- **Two Separate Level Concepts:**
  - **Question difficulty level (`1` to `3`):** Measures rule/question complexity (calibrated on 30 PYQs in Phase 1).
  - **Student reading level (`simple`, `standard`, `advanced`):** Controls explanation style/wording for the learner.
- **Practice & Mocks:** Exactly 4 options, 1 correct answer, a reason and citation for every option (document, clause, page, official link). **Students never see stored chunk text.** Mocks reveal explanations only after submission.
- **Feedback:** A **"Report this answer"** button on every question, reviewed weekly on Sundays.
- **AI Usage:** Pre-generate and human-verify content; live AI only for follow-ups with a per-user daily cap.

## 2. v1 Technical Scope & Exclusions
- **Included:** Java 21, Maven, Spring Boot modular monolith, PostgreSQL 16 + `pgvector`, Flyway, Apache PDFBox (OCR only if scanned), Spring AI (`ChatModel` switched by Spring profile `gemini` vs. `ollama`), and React (Phase 4).
- **Explicitly NOT in v1:** RabbitMQ, Redis, MinIO, private vault, community pool, offline AI, microservices, Stax, and Markdown-file OKF bundles.
- **Private Git & Secrets:** Private Git repository from day one; all keys in environment variables only. Official PDFs are excluded from Git and tracked in `sources_manifest.csv`; permission replies live in a private folder outside the repo.
- **Embedding Model:** Unnamed until tested on English and Hindi retrieval queries over the skeleton PDF; locked permanently once chosen.
- **Model Selection:** Measurement-first via manual evaluation harness (`docs/WALKING_SKELETON_EVAL_SPEC.md`) using identical prompts, retrieved chunks, and settings across Gemini API and local Gemma (16 GB RAM batch mode).

## 3. Content, Verification & Draft Schema Status
Full rules live in `docs/CONTENT_RULES.md`:
- **`VERIFIED` Question:** Exactly 4 options, 1 correct, all 4 approved, checked against an official clause by **two different checkers** who quote the clause. Rejected by either checker = `REJECTED`.
- **`verified_facts` Rule Records:** Every rule record also requires **two verifiers**, just like a question. Every question carries a `rule_id` so rule changes flag linked questions `NEEDS_REVERIFICATION`.
- **Draft SQL Schema Notice:** `V1__walking_skeleton_schema.sql` (created earlier as a technical sketch) is a **draft only** and is excluded from this documentation-only pack. Open points to resolve before Phase 2 coding:
  1. Pinning the `pgvector` embedding dimension after the EN+HI retrieval test.
  2. Supporting **multiple tracks per question** (join table or array) plus an **optional `circle` column**.
  3. Splitting **question difficulty (`1`–`3`)** from **student reading level (`simple`, `standard`, `advanced`)**.
  4. Adding **two-verifier fields and distinct-verifier constraint** on `verified_facts`.
  5. Enforcing exact 4-option / 1-correct / all-4-approved rules at verification time.

## 4. Verified vs. Unverified Exam Facts
- **Verified (re-check links in Phase 0):** Governing order `17-08/2018-SPB-I` (`10.05.2019` + amendments); exams held without books; PA/SA Paper-II local language paper removed (`17-08/2018-SPN-I`, `29.05.2024`); DEST `1000 key depressions` for PA/SA (2026) and `600` for Postman/MG (2023).
- **Unverified (do not state as fact until `docs/OFFICIAL_EXAM_PATTERN_TABLE.md` is sourced):** Negative marking, marks, durations, question counts, section weights, eligibility, current DEST duration, Annexure E local languages for Tripura/Arunachal, and whether DIGIPIN/IPPB/Post Office Act 2023/IPGX are in the syllabus.

## 5. Build-Time Checklist (Check Only When Phase 2 Coding Starts)
- Spring Boot & Spring AI BOM versions on Maven Central.
- Spring profile provider switch (`gemini` vs. `ollama`).
- Local `.env` loading and secret hygiene.
- Manual-eval command (`@Tag("manual-eval")` excluded from routine `mvn test`).
- Docker PostgreSQL + `pgvector` port binding (`localhost:5432`).
- Hindi UTF-8 handling in CSV exports (import `checker_review_template.csv` into Google Sheets).

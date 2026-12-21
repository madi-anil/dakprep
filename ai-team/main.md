# ai-team/main.md — Master Session Rules

Every AI coding session in **VS Code** and **IntelliJ IDEA** must follow these rules.

## 1. Startup Sequence
1. Read `docs/01_PROJECT_CONTEXT.md`, `docs/CONTENT_RULES.md`, and `docs/DECISION_RISK_LOG.md`.
2. In Phase 2, follow `docs/WALKING_SKELETON_EVAL_SPEC.md`. Do not write Phase 3 design docs or Phase 4 web/security code until the walking skeleton passes.
3. Once Phase 3 docs exist, never implement backend endpoints absent from `docs/05_API_CONTRACT.md`.
4. State assumptions clearly before generating code, and work only on the single requested task.

## 2. v1 Guardrails
- **Private Git & Secrets:** Private Git repo from day one (`git push` to private repo is permitted). Never commit `.env`, API keys, or local `.pdf` files. Track official PDFs in `sources_manifest.csv`.
- **Minimal Dependencies:** Phase 2 `pom.xml` includes only Spring Boot, Spring AI, Postgres/`pgvector`, Flyway, PDFBox, and JUnit 5. Add Spring Web and Spring Security in Phase 4.
- **Excluded from v1:** Never add RabbitMQ, Redis, MinIO, private vault, community pool, offline AI, microservices, Stax, or Markdown-file OKF bundles.
- **Database Integrity:** Keep `verified_facts`, `document_chunks` (with `doc_version`, `chunk_hash`, `embedding_model_name`, `embedding_model_version`, `superseded`), `questions` (`rule_id`, `checker_1 <> checker_2`), and `question_options` clean.
- **Manual Eval Only:** Keep live-model evaluation in `@Tag("manual-eval")` so routine `mvn test` stays fast, deterministic, and zero-token. Never evaluate a model on unverified drafts it generated itself.
- **No Unverified Exam Figures:** Never hardcode marks, durations, negative marking, or eligibility until sourced in `docs/OFFICIAL_EXAM_PATTERN_TABLE.md`.

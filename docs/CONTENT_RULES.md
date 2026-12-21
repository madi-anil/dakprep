# Content Rules — PostPrep AI

**Effective:** 19 December 2026  
**Scope:** Applies to all shared study content, rule records, and question banks.

## 1. Source Tiers
Every source document must be tagged with one of three labels in Phase 1:
- **`official`**: Department of Posts notifications, Directorate orders, PO Guides, Postal Manuals, or PIB releases from `.gov.in` portals.
- **`own`**: Original study notes, questions, and explanations written by the project team from official sources.
- **`commercial`**: Coaching books, private websites, or paid test series. **Never use commercial sources as authoritative truth** or copy their text/questions.

## 2. Shared Bank, Chunk Visibility & Raw PDF Rule
- The shared question bank contains **only original writing grounded in official sources**—never re-host or serve raw `indiapost.gov.in` PDFs to users.
- **Students see only the citation metadata (document name, clause, page number, and official link)—never stored chunk text.**
- Local copies of official PDFs used during ingestion are blocked by `.gitignore` and tracked in `sources_manifest.csv` (filename, official URL, date, version, SHA-256 hash).
- Keep written permission replies in a **private folder outside this repository**.
- User uploads / private vault are **not in v1**. If added in a future release, user uploads remain strictly private to the uploader.

## 3. Definition of `VERIFIED` and `REJECTED`
A question becomes **`VERIFIED`** only when **all** of the following hold:
1. It has **exactly 4 options**, **exactly 1 correct option**, and **all 4 options are `APPROVED`** (the draft SQL schema does not yet enforce all of these counts, so this rule must be enforced in review and application logic).
2. The correct answer and all four option explanations are checked against an official clause.
3. **Two different checkers** (`checker_1 <> checker_2`) independently verify the item and each quotes the supporting official clause.

A question is **`REJECTED`** if **either checker rejects it** (or rejects any single option explanation). Rejected items cannot be published until fixed and re-checked.

## 4. No Auto-Update Rule (Rule Change Workflow)
- AI never auto-updates rules or publishes unverified answers.
- New or amended rules enter **only** from official announcements and are stored as rule records in `verified_facts`, verified by **two checkers** (same standard as a question).
- Every question carries a `rule_id`. When a rule in `verified_facts` is marked `SUPERSEDED` or amended, all linked questions are flagged `NEEDS_REVERIFICATION` and removed from active practice until re-checked.

## 5. Publishing Cap & Escalation
- Weekly publishing volume is capped at what checkers can verify per week (measured on the first 50 skeleton items).
- Senior checkers are reserved for the hardest 10%: disputed items or recently amended rules.

# Content Audit & Difficulty Levels (Phase 1)

**Prepared:** 19 December 2026 | **Updated:** 22 December 2026

## 1. Source Audit Sheet
Label every source as `official`, `own`, or `commercial`. Never use `commercial` sources as authoritative truth.

| Source Title | Label (`official` / `own` / `commercial`) | Official URL / Origin | Date / Version | Text Copy-Paste OK? | Included in v1? |
|---|---|---|---|---|---|
| `POSB CBS Manual, 2026 Part-I` (`cbs2026 Part-I.pdf`) | `official` | `https://www.indiapost.gov.in/documents/guidelines` | `17-11-2026` / `2026-Part-I` (SB Order 13/2026) | `YES` (PDFBox 3.0.8 verified: 387 / 389 pages, 941,657 chars) | `YES` (Active Phase 2 skeleton source) |
| Post Office Guide Part I (`po guide 1.pdf`) | `official` | `https://www.indiapost.gov.in/documents/guidelines` | `01-07-1985` / `v1` (historical base edition) | `YES` | `HOLD` (Cross-check numerical limits/rates against Post Office Act 2023 / Rules 2024 / Regulations 2024 before drafting) |
| Directorate Order `17-08/2018-SPB-I` | `official` | Pending direct `.gov.in` URL verification | `10.05.2019` | Pending PDF download | Pending 2-checker review |
| Post Office Act 2023 (`S.O. 2352(E)`), Rules 2024 (`G.S.R. 767(E)`), Regulations 2024 (`S.O. 5440(E)`) | `official` | `egazette.gov.in` / `indiapost.gov.in` (manual download required) | Eff. `18-06-2024` / `16-12-2024` | Pending manual download | **Phase 3 Blocker** (never scrape unofficial PDFs) |

### Removed / Quarantined Files
- **Deleted unregistered guide:** `sources/po guide.txt` (SHA-256 `C260632EC616E2E03B994FC23360813656AE378C9538274F1D8480F7EBE72578`, 2,571 bytes) was removed on 22 Dec 2026 because it had no manifest entry, no origin URL/copyright provenance, and contained obsolete pre-reorganization 16-Circle text.

## 2. Tracked Rule Record -- IPGX (Unconfirmed)
- **Name:** India Post Global Express (IPGX), with DHL
- **Reported source:** PIB release ID `2345788` (dated 4 Dec 2026 -- pending independent verification)
- **Announced:** 2 Dec 2026 at the Mumbai Export Conclave (Maharashtra Circle)
- **Status:** Announced; effective date, tariff, and launch countries unconfirmed
- **Syllabus link:** None confirmed
- **Rule:** Do **not** write questions on IPGX prices, countries, or timings until official confirmation exists.

## 3. Difficulty Level Calibration (30 PYQs -- Tag With a Friend)
Before drafting the 50 skeleton questions, tag 30 real PYQs together to settle exact boundaries for Levels 1-3:

| Level | UI Label | Working Definition (Refine After Tagging 30 PYQs) | Skeleton Target (50 Qs) |
|---|---|---|---|
| **Level 1** | `simple` | Direct single-clause recall (one rule, no exceptions) | 20 questions |
| **Level 2** | `standard` | Applied scenario or single exception within a rule | 20 questions |
| **Level 3** | `advanced` | Multi-clause distinction, recent rule amendment, or tricky edge case | 10 questions |

*At least **10** of the 50 skeleton questions must cover recently changed rules.*

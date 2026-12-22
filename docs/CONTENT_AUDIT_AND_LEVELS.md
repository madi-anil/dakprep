# Content Audit & Difficulty Levels (Phase 1)

**Prepared:** 19 December 2026 | **Updated:** 22 December 2026

## 1. Source Audit Sheet
Label every source as `official`, `own`, or `commercial`. Never use `commercial` sources as authoritative truth.

| Source Title | Label (`official` / `own` / `commercial`) | Official URL / Origin | Date / Version | Text Copy-Paste OK? | Included in v1? |
|---|---|---|---|---|---|
| `POSB CBS Manual, 2026 Part-I` (`cbs2026 Part-I.pdf`) | `official` | `https://www.indiapost.gov.in/documents/guidelines` | `17-11-2026` / `2026-Part-I` (SB Order 13/2026) | `YES` (PDFBox 3.0.8 verified: 387 / 389 pages, 941,657 chars) | `YES` (Active Phase 2 skeleton source) |
| Post Office Guide Part I (`po guide 1.pdf`) | `official` | `https://www.indiapost.gov.in/documents/guidelines` | `01-07-1985` / `v1` (historical base edition) | `YES` | `HOLD` (Cross-check numerical limits/rates against Post Office Act 2023 / Rules 2024 / Regulations 2024 before drafting) |
| `The Post Office Act, 2023` (`250875.pdf`, Act 43 of 2023, eff. `18-06-2024` via `S.O. 2352(E)`) | `official` | `https://egazette.gov.in/WriteReadData/2023/250875.pdf` | Gaz. `24-12-2023` (eff. `18-06-2024`) / `Act-43-2023` | `YES` (PDFBox 3.0.8: 4 / 4 pages, 9,519 chars, `U+FFFD=0`; digital eGazette `CG-DL-E-24122023-250875`, statutory EN text clean; replaces scanned `Post Office Act, 2023.pdf`) | `YES` (Ingested & embedded) |
| `Post Office Rules, 2024` (`259441.pdf`, `G.S.R. 767(E)`) | `official` | `https://egazette.gov.in/WriteReadData/2024/259441.pdf` | Eff. `16-12-2024` / `GSR-767-E-2024` | `YES` (PDFBox 3.0.8: 8 / 8 pages, 24,937 chars, `U+FFFD=0`; pp. 1–5 HI, pp. 6–8 EN clean; minor Indic glyph mapping artifacts in HI) | `YES` (Ingested & embedded) |
| `Post Office Regulations, 2024` (`PORegulationAct2024.pdf`, `S.O. 5440(E)`) | `official` | `https://www.indiapost.gov.in/documents/documents/actsandpolicies/PORegulationAct2024.pdf` | Eff. `16-12-2024` / `SO-5440-E-2024` | `YES` (PDFBox 3.0.8: 205 / 205 pages, 384,194 chars, `U+FFFD=0`; pp. 1–104 HI, pp. 105–205 EN clean; minor Indic glyph mapping artifacts in HI) | `YES` (Ingested & embedded) |
| `Post Office (Fifth Amendment) Regulations, 2026` (`274848.pdf`, `S.O. 4053(E)`) | `official` | `https://egazette.gov.in/WriteReadData/2026/274848.pdf` | Gaz. `27-07-2026` (dated `23-07-2026`, eff. `01-08-2026`) / `SO-4053-E-2026` | `YES` (PDFBox 3.0.8: 5 / 5 pages, 8,727 chars, `U+FFFD=0`; pp. 1–3 HI, pp. 4–5 EN clean) | `YES` (Ingested & embedded; 24/48 Speed Post & Document/Parcel notes) |
| `Post Office (Eighth Amendment) Regulations, 2026` (`278989.pdf`, `S.O. 6905(E)`) | `official` | `https://egazette.gov.in/WriteReadData/2026/278989.pdf` | Eff. `21-12-2026` / `SO-6905-E-2026` | `YES` (PDFBox 3.0.8: 9 / 9 pages, 24,914 chars, `U+FFFD=0`; pp. 1–5 HI, pp. 6–9 EN clean) | `YES` (Ingested & embedded; codifies IPGX Reg. 118A & Schedule III Tables XIII–XIV) |
| Directorate Order `17-08/2018-SPB-I` | `official` | Pending direct `.gov.in` URL verification | `10.05.2019` | Pending PDF download | Pending 2-checker review |

### Removed / Quarantined Files
- **Deleted unregistered guide:** `sources/po guide.txt` (SHA-256 `C260632EC616E2E03B994FC23360813656AE378C9538274F1D8480F7EBE72578`, 2,571 bytes) was removed on 22 Dec 2026 because it had no manifest entry, no origin URL/copyright provenance, and contained obsolete pre-reorganization 16-Circle text.
- **Replaced scanned Act PDF:** `sources/Post Office Act, 2023.pdf` (SHA-256 `25888206F858F78934474131EB942BD4EBA4EBB88E208FC2CFDE832C1F4BF20C`, 1,606,549 bytes) was deleted on 22 Dec 2026 after PDFBox revealed garbled OCR (`lndia`, `4ct.202.1`, `lSth`, `204`, garbled Hindi p.2); replaced by clean digital eGazette `sources/250875.pdf` (`CG-DL-E-24122023-250875`).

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

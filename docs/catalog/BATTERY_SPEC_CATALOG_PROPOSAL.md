# D1 — Battery-spec catalogue (Tata Motors, Mahindra)

Status: **APPROVED and IMPLEMENTED (2026-12-07).** The owner approved the 30 A/B rows, disputed ranges left
blank, the 5 on-hold rows excluded, and the V6 schema / V7 data split.
* Schema: `backend/src/main/resources/db/migration/V6__battery_spec_provenance_account_deletion_vin_privacy.sql`.
* Data: `V7__seed_tata_mahindra_battery_spec_catalog.sql`, generated from [`generator/`](generator/)
  (`rows.py`, `sources.py`).
* Verification date for every source below: **2026-12-07** (fetched and read on that day).

**Correction found during the final source check (before V7 was written).** Row 24 (XUV400 Pro, 34.5 kWh) was
proposed with 359 km from the current product page (M3). The January 2024 Pro press note (M2) states 375 km for
the same pack. Under the approved rule "disputed ranges remain blank", row 24 has `rated_range_km = NULL` in V7.
Both figures are kept in its evidence notes. Row 24 stays status B.

## 1. How the evidence was gathered

* Only manufacturer sources were used: press releases, product notes, spec sheets, brochures, stock-exchange intimations,
  and manufacturer product/FAQ pages on tatamotors.com, static-assets.tatamotors.com, tata.cars, auto.mahindra.com,
  mahindra.com and mahindraelectricsuv.com.
* PDFs were downloaded and their text extracted locally (`pdftotext`). Image-only PDFs are marked **unreadable**,
  and nothing is taken from them.
* `ev.tatamotors.com` and `ev.tata.cars` (Tata.ev spec, support and owner's-manual range pages) refuse automated
  access (HTTP 403). Their figures were **not** used, even where search-engine snippets quoted them.
* A field is filled only when an official document states it. A field is **unavailable** when it is absent, only
  implied, or official documents disagree.
* **Gross vs usable capacity.** No source states usable capacity, and no source states that its figure is usable.
  So every published kWh figure is recorded as the pack's stated (nominal/gross) capacity, and usable capacity is
  unavailable for every row.
* **Nominal voltage:** not published in any source. Unavailable for every row.
* **Chemistry:**
  * Mahindra's INGLO SUVs (BE 6, XEV 9e, XEV 9S) are stated as **LFP**.
  * Other models are only described as "Lithium-ion", which does not identify the chemistry. Those rows get a
    `NULL` chemistry enum, with the published wording kept in provenance.
* **Charging:**
  * Tata quotes AC **wall-box options** and DC **charge times on a named charger**. These are not the vehicle's
    onboard AC rating or maximum DC acceptance, so `max_ac_charge_kw` and `max_dc_charge_kw` are unavailable.
  * The one exception is Mahindra's launch spec table, which states "On Board Charger (OBC) 11 kW".
  * The charger claims are kept as evidence notes.
* **Connector:** filled only where a document says "CCS2" / "Charging Standard CCS2".

## 2. Sources (S-ids are referenced in the catalogue tables)

| S-id | Publisher | Title (as published) | Date | URL | Read? |
|---|---|---|---|---|---|
| T1 | Tata Motors | Get ready to Go.ev with Tiago.ev! Tata Motors launches its first electric hatch… | 2022-09-28 | https://www.tatamotors.com/press-releases/get-ready-to-go-ev-with-tiago-ev-tata-motors-launches-its-first-electric-hatch-with-segment-first-premium-features/ | yes |
| T2 | Tata Motors | Tiago.ev brochure (PDF; file metadata 2023-05-02) | n/a | https://dealer-locator.cars.tatamotors.com/ev/assets/images/tiago-ev-brochure.pdf | yes (text) |
| T3 | Tata Motors | Tata Motors launches the extended range Tigor EV | 2019-10-09 | https://www.tatamotors.com/press-releases/tata-motors-launches-the-extended-range-tigor-ev/ | yes |
| T4 | Tata Motors | Tata Motors drives in the All New Tigor EV Sedan with Ziptron technology | 2021-08-31 | https://www.tatamotors.com/press-releases/tata-motors-drives-in-the-all-new-tigor-ev-sedan-with-ziptron-technology/ | yes |
| T5 | Tata Motors | The all-new Tigor EV — product note (PDF) | 2021-08-31 | https://www.tatamotors.com/wp-content/uploads/2023/12/product-note-31aug21.pdf | yes (text) |
| T6 | Tata Motors | #BeNewForeverTigor.ev, now with More Tech and More Lux Features (PDF) | 2022-11-23 (from file name) | https://www.tatamotors.com/wp-content/uploads/2023/11/press-23nov22.pdf | **no — image-only** |
| T7 | Tata Motors | Tata Motors announces commercial launch of the 'XPRES T EV' for fleet customers with FAME subsidy pricing | 2021-09-15 | https://tatamotors.com/press/tata-motors-announces-commercial-launch-of-the-xpres-t-ev-for-fleet-customers-with-fame-subsidy-pricing | yes |
| T8 | Tata Motors | Tata Motors unveils India's own Electric SUV, the Nexon EV | 2019-12-19 | https://www.tatamotors.com/press-releases/tata-motors-unveils-indias-own-electric-suv-the-nexon-ev/ | yes |
| T9 | Tata Motors | Tata Motors introduces NEXON EV PRIME with exciting new intelligent features | 2022-07-12 | https://tatamotors.com/press/tata-motors-introduces-nexon-ev-prime-with-exciting-new-intelligent-features | yes |
| T10 | Tata Motors | Experience EVs at their MAX Tata Motors introduces the new Nexon EV MAX at INR 17.74 lakh | 2022-05-11 | https://www.tatamotors.com/press-releases/experience-evs-at-their-max-tata-motors-introduces-the-new-nexon-ev-max-at-inr-17-74-lakh/ | yes |
| T11 | Tata Motors | Nexon EV Max technical specifications (PDF) | n/a | https://www.tatamotors.com/wp-content/uploads/2023/11/nexon-ev-max-technical-specification.pdf | yes (text) |
| T12 | Tata Motors | Tata Motors repositions Nexon EV portfolio with aggressive pricing; enhances range of MAX variants to 453 kms (PDF) | 2023-01-17 | https://www.tatamotors.com/wp-content/uploads/2023/11/press-17jan23.pdf | yes (text) |
| T13 | Tata Motors | All-new Nexon.ev — Specification Sheet (PDF) | 2023-09-14 (from file name) | https://www.tatamotors.com/wp-content/uploads/2023/10/press-14sep23-2-specification-sheet-1.pdf | yes (text) |
| T14 | Tata Motors | Tata Motors boosts the Nexon's appeal – launches Nexon iCNG and Nexon.ev 45 kWh (HTML + PDF) | 2024-09-24 | https://www.tatamotors.com/press-releases/tata-motors-boosts-the-nexons-appeal-launches-nexon-icng-and-nexon-ev-45-kwh/ | yes |
| T15 | Tata Motors | Tata Passenger Electric Mobility launches its first Pure EV Punch.ev, powered by acti.ev | 2024-01-17 | https://www.tatamotors.com/press-releases/tata-passenger-electric-mobility-launches-its-first-pure-ev-punch-ev-powered-by-acti-ev/ | yes |
| T16 | Tata Motors | Punch EV: Gear Up for Life Beyond — product note (PDF) | 2024-01 | https://www.tatamotors.com/wp-content/uploads/2024/01/Punch.ev-Product-Note-1.pdf | yes (text) |
| T17 | Tata Motors | Punch.ev brochure (PDF) | 2024-01 | https://www.tatamotors.com/wp-content/uploads/2024/01/Punch.ev-Brochure.pdf | yes (text) |
| T18 | Tata Motors | #ShapedForYou Tata Motors disrupts the mid–SUV segment with India's first SUV Coupe | 2024-08-07 | https://www.tatamotors.com/press-releases/shapedforyou-tata-motors-disrupts-the-mid-suv-segment-with-indias-first-suv-coupe/ | yes |
| T19 | Tata Motors | Delete—Impossible Harrier.ev unleashes a Bold New League of SUVs | 2025-06-03 | https://www.tatamotors.com/press-releases/delete-impossible-harrier-ev-unleashes-a-bold-new-league-of-suvs/ | yes |
| T20 | Tata Motors | introducing Harrier.ev delete — impossible — product note (PDF) | 2025-06 | https://static-assets.tatamotors.com/Production/www-tatamotors-com-NEW/wp-content/uploads/2025/06/Product-Note-Harrier.ev_.pdf | yes (text) |
| T21 | Tata Motors | Harrier.ev QWD Dual Motor — Technical Specifications (PDF) | 2025-06 | https://static-assets.tatamotors.com/Production/www-tatamotors-com-NEW/wp-content/uploads/2025/06/Specification-Sheet-Harrier.ev-QWD.pdf | yes (text) |
| T22 | Tata Motors | Tata Motors Announces Introductory Prices of the Harrier.ev – India's Most Powerful Homegrown SUV | 2025-06-23 | https://www.tatamotors.com/press-releases/tata-motors-announces-introductory-prices-of-the-harrier-ev-indias-most-powerful-homegrown-suv/ | yes |
| T23 | Tata Motors | Tata Motors unveils prices of the Quad Wheel Drive Harrier.ev… starting at ₹28.99 Lakh | 2025-06-27 | https://www.tatamotors.com/press-releases/tata-motors-unveils-prices-of-the-quad-wheel-drive-harrier-ev-starting-at-%E2%82%B928-99-lakh/ | yes |
| T24 | Tata Passenger Electric Mobility | Legend—Hypercharged: Introducing the All-New Sierra.ev | 2026-06-30 | https://tata.cars/article/press-release/legend-hypercharged-introducing-the-all-new-sierra-ev.html (301 from cars.tatamotors.com) | yes |
| M1 | Mahindra | Mahindra launches its first C-Segment Electric SUV, the fun and fast XUV400; Starting at INR 15.99 Lakh (PDF) | 2023-01-16 | https://auto.mahindra.com/on/demandware.static/-/Sites-amc-Library/default/dw54687d08/mahindraelectricimages/images/xuv400images/Press_Release-Mahindra-launches-its-first-C-Segment-Electric-SUV.pdf | yes (text) |
| M2 | Mahindra | Mahindra Introduces All-Electric XUV400 Pro Range… (PDF press note) | 2024-01-11 | https://auto.mahindra.com/on/demandware.static/-/Sites-amc-Library/default/dw26c87bc9/mahindraelectricimagesnew/xuv400images/xuv-features/Press_Note-Mahindra_Introduces_All_Electric_XUV400_Pro_Range.pdf | yes (text) |
| M3 | Mahindra | New Mahindra XUV400 - Price & Specifications in India (product page) | undated (© 2026) | https://auto.mahindra.com/xuv400.html | yes |
| M4 | Mahindra | Mahindra launches BE 6e starting at ₹ 18.90 Lakh and XEV 9e starting at ₹ 21.90 Lakh | 2024-11-26 | https://www.mahindra.com/news-room/press-release/en/Mahindra-launches-BE-6e-and-XEV-9e | yes |
| M5 | Mahindra | Launch Press Release — Annexure 1 (tech spec table, PDF) | 2024-11 | https://www.mahindraelectricsuv.com/on/demandware.static/-/Library-Sites-eSUVSharedLibrary/default/dwb5c7bb18/press-release/26nov/Launch_Press_Release_Annexure.pdf | yes (text) |
| M6 | Mahindra & Mahindra Ltd | Stock-exchange intimation: launch of Electric Origin SUVs (PDF) | 2024-11-26 | https://www.mahindra.com/sites/default/files/2024-11/SEIntimationLaunchofElectricOriginSUVs26thNovember2024.pdf | yes (text) |
| M7 | Mahindra | Mahindra Democratises Premium EV Technology, Announces Top Variant Prices of BE 6 and XEV 9e | 2025-01-07 | https://www.mahindra.com/news-room/press-release/en/Mahindra-Democratises-Premium-EV-Technology-Announces-Top-Variant-Prices-of-BE-6-and-XEV-9e | yes |
| M8 | Mahindra | Mahindra to Commence Deliveries of BE 6 and XEV 9e Pack Two from End-July | 2025-07-04 | https://mahindra.com/news-room/press-release/en/mahindra-to-commence-deliveries-of-be-6-and-xev-9e-pack-two-from-end-july | yes |
| M9 | Mahindra | Mahindra Unveils XEV 9S — India's Big New Electric 7-seater SUV Starting at ₹ 19.95 Lakh (HTML + PDF) | 2025-11-27 | https://www.mahindra.com/news-room/press-release/en/mahindra-unveils-xev-9s-indias-big-new-electric-7-seater-suv-starting-at-rupees-19.95-lakh | yes |
| M10 | Mahindra | XEV 9S brochure (PDF, ref "XEV9S BROCHURE_R20_V10") | 2025-11 | https://www.mahindraelectricsuv.com/on/demandware.static/-/Library-Sites-eSUVSharedLibrary/default/XEV-9s/PDFs/XEV9S_BROCHURE.pdf | yes (text) |
| M11 | Mahindra | Mahindra Electric SUVs FAQs \| BE 6 SPORTEQ, XEV 9e & XEV 9S | undated | https://www.mahindraelectricsuv.com/faq.html | yes |
| M12 | Mahindra | BE 6 brochure / specification (PDF) | n/a | https://www.mahindraelectricsuv.com/on/demandware.static/-/Library-Sites-eSUVSharedLibrary/default/MBE6/MBE6-Brochure-Specification.pdf | **no — image-only** |

## 3. Proposed catalogue rows

Legend:
* **Status**
  * **A**: ready; every published field is unambiguous.
  * **B**: insertable; capacity is official but some fields are unavailable or in conflict, and are stored as `NULL`.
  * **P**: pending; hold out of V6 until the owner checks it.
* **Capacity**: the stated pack kWh (gross/nominal). Usable capacity and nominal voltage are unavailable in **every** row.
* **Generation**: Tata and Mahindra do not publish model years. Generation is labelled with the launch it comes from,
  and `model_year` stays `NULL`.
* **Range**: the certified figure, with its test cycle as published.

### 3.1 Tata Motors

| # | Model | Generation (launch) | Variant / pack | Drive | kWh | Chemistry | Certified range | Connector | Status | Sources | Notes |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | Tigor EV | Extended range (2019-10) | 21.5 kWh (XE+, XM+, XT+) | n/a | 21.5 | unavailable | 213 km, "certified by ARAI" (cycle not named) | unavailable | B | T3 | Connector not stated. The 2019 fleet-only Tigor EV (16.2 kWh in secondary sources) has **no official source found** and is excluded. |
| 2 | Tigor EV | Ziptron (2021-08) | 26 kWh (XE, XM, XZ+) | n/a | 26 | "Lithium-ion" → NULL | 306 km, "ARAI certified" | CCS2 | A | T4, T5 | T5: "0%-80% from any 25 kW DC charger" (time claim on a named charger). |
| 3 | Tigor.ev | 2022 update (2022-11) | 26 kWh | n/a | 26? | — | 315 km? | — | **P** | T6 | T6 is image-only. Its figures come only from a search-engine extract and were **not read**. Owner to confirm against the PDF, or drop. |
| 4 | XPRES-T EV | Fleet (2021-09) | XpresT 165 (XM, XZ) | n/a | 16.5 | unavailable | 165 km, "ARAI certified" | unavailable | B | T7 | Pack-to-range pairing follows T7's own "respectively" ordering. Charge-time claim: 0-80% in 90 min (fast charging, charger kW not stated). |
| 5 | XPRES-T EV | Fleet (2021-09) | XpresT 213 (XM+, XZ+) | n/a | 21.5 | unavailable | 213 km, "ARAI certified" | unavailable | B | T7 | 0-80% in 110 min. Not merged with row 1: different model name and generation. |
| 6 | Tiago.ev | Gen 1 (2022-09) | 19.2 kWh (MR) | n/a | 19.2 | "Lithium-ion" → NULL | **unavailable**: 250 km is "estimated… under certification" (T1, T2) | CCS2 | B | T1, T2 | AC 3.3 kW standard charger (wall box). |
| 7 | Tiago.ev | Gen 1 (2022-09) | 24 kWh (LR) | n/a | 24 | "Lithium-ion" → NULL | 315 km, MIDC | CCS2 | A | T1, T2 | 3.3 or 7.2 kW AC wall box. DC: 10-80% in 57 min (charger kW not stated). |
| 8 | Nexon EV | Gen 1 (2019-12 unveil; "Prime" from 2022-07) | 30.2 kWh (XM, XZ+, XZ+ Lux) | n/a | 30.2 | "lithium-ion" → NULL | 312 km, "ARAI certified" (T9) | unavailable | B | T8, T9, T12 | T8 itself only said "more than 300 kms". "Nexon EV Prime" restates 30.2 kWh (T9, T12), so one row. |
| 9 | Nexon EV MAX | MAX (2022-05) | 40.5 kWh (XM, XZ+, XZ+ Lux) | n/a | 40.5 | "Lithium ion" → NULL | **453 km, MIDC** (enhanced from 2023-01-25; launch figure was 437 km) | CCS2 | A | T10, T11, T12 | Range was revised by Tata (T12), so the current certified figure is used and 437 km is kept in provenance. DC: 0-80% in 56 min from a 50 kW charger. |
| 10 | Nexon.ev | All-new (2023-09) | Medium Range 30 kWh | n/a | 30 | unavailable | 325 km, MIDC | CCS2 | A | T13 | AC wall box included: 3.3 kW. |
| 11 | Nexon.ev | All-new (2023-09) | Long Range 40.5 kWh | n/a | 40.5 | unavailable | 465 km, MIDC | CCS2 | A | T13 | AC wall box included: 7.2 kW. 10-80% in 56 min from a 50 kW DC charger. Same kWh as row 9 but a different generation and range: **not a duplicate**. |
| 12 | Nexon.ev | 45 (2024-09) | Creative 45, Fearless 45, Empowered 45, Empowered+ 45, Red #DARK | n/a | 45 | unavailable | 489 km, "Urban + Extra Urban" | unavailable | B | T14 | **Discrepancy:** a Tata.ev spec page reportedly says 46.08 kWh. It could not be read (403), so 45 kWh per T14 is proposed. Charging "1.2C". |
| 13 | Punch.ev | acti.ev (2024-01) | 25 kWh (MR) | n/a | 25 | unavailable | 315 km, MIDC ("As per ARAI") | CCS2 | A | T15, T16, T17 | 3.3 kW AC wall box. |
| 14 | Punch.ev | acti.ev (2024-01) | 35 kWh (LR) | n/a | 35 | unavailable | 421 km, MIDC ("As per ARAI") | CCS2 | A | T15, T16, T17 | 3.3 or 7.2 kW AC wall box (LR). 10-80% in 56 min from a 50 kW DC charger. |
| 15 | Curvv.ev | acti.ev (2024-08) | Curvv.ev 45 | n/a | 45 | unavailable | 502 km, "ARAI certified, MIDC Part 1" | unavailable | B | T18 | Note the cycle is MIDC **Part 1** only, so it is not comparable with P1+P2 figures. |
| 16 | Curvv.ev | acti.ev (2024-08) | Curvv.ev 55 | n/a | 55 | unavailable ("prismatic cells", a cell format, not a chemistry) | 585 km, "ARAI certified, MIDC Part 1" | unavailable | B | T18 | 10-80% in 40 min (charger not stated). 1.2C. |
| 17 | Harrier.ev | acti.ev+ (2025-06) | 65 (Adventure 65, Adventure S 65, Fearless+ 65) | RWD | 65 | unavailable | **unavailable** (538 km appears only in an unreadable Tata.ev owner's-manual page) | unavailable | B | T19, T20, T22 | Persona-to-pack mapping comes from the "65"/"75" persona suffixes in T22 and T23. |
| 18 | Harrier.ev | acti.ev+ (2025-06) | 75 (Fearless+ 75, Empowered 75) | RWD | 75 | unavailable | 627 km, MIDC P1+P2 | unavailable | A | T20, T22, T23 | 250 km in 15 min; 1.5C. |
| 19 | Harrier.ev | acti.ev+ (2025-06) | Empowered 75 QWD | AWD (QWD) | 75 | unavailable | 622 km, MIDC P1+P2 | CCS2 | A | T20, T21, T23 | T21: DC 20-80% about 25 min on a 120 kW charger; 7.2 kW AC wall box. |
| 20 | Sierra.ev | 2026-06 | 63 kWh | unavailable | 63 | unavailable | **unavailable** (no per-pack figure in T24) | unavailable | B | T24 | T24 names "63 kWh and 75 kWh battery pack" in its warranty footnote. |
| 21 | Sierra.ev | 2026-06 | 75 kWh | unavailable | 75 | unavailable | **unavailable**: T24's "665 km MIDC" headline is not tied to a pack or drive | unavailable | **P** | T24 | T24 also describes a QWD dual-motor version. Whether 75 kWh comes as RWD and QWD (two rows) cannot be confirmed from a readable source. Hold until the split is known. |

### 3.2 Mahindra

| # | Model | Generation (launch) | Variant / pack | Drive | kWh | Chemistry | Certified range | Connector | Status | Sources | Notes |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 22 | XUV400 | Launch (2023-01) | EC | n/a | 34.5 | "lithium-ion" → NULL | 375 km, MIDC | unavailable | B | M1 | M1 says only "fast-charging compatibility (CCS)", not CCS2. 3.3 kW charger; 7.2 kW optional. |
| 23 | XUV400 | Launch (2023-01) | EL | n/a | 39.4 | "lithium-ion" → NULL | 456 km, MIDC | unavailable | B | M1 | 7.2 kW charger. Some secondary sources say 39.5 kWh; **official sources say 39.4**. |
| 24 | XUV400 | Pro (2024-01) | EC Pro, EL Pro (34.5) | n/a | 34.5 | "lithium-ion" → NULL | **unavailable — conflict**: 375 km (M2, 2024 press note) vs 359 km (M3, product page), both MIDC | unavailable | B | M2, M3 | Separate generation ("Pro" range) from row 22. |
| 25 | XUV400 | Pro (2024-01) | EL Pro (39.4) | n/a | 39.4 | "lithium-ion" → NULL | 456 km, MIDC | unavailable | B | M2, M3 | — |
| 26 | BE 6 (launched as "BE 6e") | INGLO launch (2024-11) | 59 kWh (Pack One, Pack Two) | unavailable | 59 | **LFP** | **unavailable — conflict**: 556 km (M5) vs 535 km (M6), both "MIDC P1+P2" | unavailable | B | M4, M5, M6, M8 | OBC 11 kW (M5). DC 20-80% in 20 min, "min 140 kW charger input". |
| 27 | BE 6 | INGLO launch (2024-11) | 79 kWh (Pack Two, Pack Three) | unavailable | 79 | **LFP** | 682 km, MIDC P1+P2 | unavailable | A | M4, M5, M6, M7, M8 | M7 (2025-01) says 683 km (MIDC Part 1 & 2), a 1 km difference; 682 is the launch-certified figure. OBC 11 kW. DC 20-80% in 20 min, "min 175 kW charger input". |
| 28 | XEV 9e | INGLO launch (2024-11) | 59 kWh (Pack One, Pack Two, Pack Three Select) | unavailable | 59 | **LFP** | **unavailable — conflict**: 542 km (M5, M6) vs 522 km (M11 FAQ) | unavailable | B | M4, M5, M6, M8, M11 | OBC 11 kW. "min 140 kW charger input". |
| 29 | XEV 9e | INGLO launch (2024-11) | 79 kWh (Pack Two, Pack Three) | unavailable | 79 | **LFP** | 656 km, MIDC P1+P2 | unavailable | A | M4, M5, M6, M7, M11 | Every source agrees. OBC 11 kW. |
| 30 | XEV 9S | Launch (2025-11) | 59 kWh (Pack One Above) | unavailable | 59 | **LFP** ("Advanced LFP") | 521 km, MIDC P1+P2 | CCS2 | A | M9, M10, M11 | DC 20-80% in 20 min with a 140 kW charger. AC wall-box options 7.2 / 11.2 kW. |
| 31 | XEV 9S | Launch (2025-11) | 70 kWh (Pack Two Above) | unavailable | 70 | **LFP** | 600 km, MIDC P1+P2 | CCS2 | A | M9, M10, M11 | 160 kW DC charger claim. |
| 32 | XEV 9S | Launch (2025-11) | 79 kWh (Pack One Above, Two Above, Three, Three Above) | unavailable | 79 | **LFP** | 679 km, MIDC P1+P2 | CCS2 | A | M9, M10, M11 | 180 kW DC charger claim. |
| 33 | BE 6 ("SPORTEQ" line-up) | undated (M11 only) | 59 kWh (ONE) | RWD | 59 | unavailable | 573 km, "MIDC certified" | unavailable | **P** | M11 | Found only on an undated FAQ page; no dated release found. It may be a re-certification of row 26 or a new generation. |
| 34 | BE 6 ("SPORTEQ" line-up) | undated (M11 only) | 70 kWh | RWD | 70 | unavailable | 651 km, "MIDC certified" | unavailable | **P** | M11 | No 70 kWh BE 6 appears in any dated Mahindra release. |
| 35 | BE 6 ("SPORTEQ" line-up) | undated (M11 only) | 79 kWh (FOUR, LAUNCH EDITION) | RWD | 79 | unavailable | 708 km, "MIDC certified" | unavailable | **P** | M11 | Differs from row 27 (682 km). |

Drive is filled only where a source states it. M11 (undated) says every BE 6 SPORTEQ variant is rear-wheel drive. That
applies to rows 33–35. The dated launch documents M4–M8 do not state the drive, so rows 26–29 leave it unavailable.

### 3.3 Investigated and excluded (no official battery capacity found)

| Model | Result |
|---|---|
| Tigor EV fleet/government version (2017–2019, 16.2 kWh in secondary sources) | No Tata document stating the kWh was found. Excluded. |
| Mahindra e2o / e2oPlus | The 2016 e2oPlus announcement (mahindra.com investor PDF) gives range ("up to 140 kms") but **no kWh**. Excluded. |
| Mahindra e-Verito, eKUV100 | No Mahindra document with a battery capacity found. Excluded. |
| Later Tiago.ev / Punch.ev / Curvv.ev persona refreshes | Only on `ev.tatamotors.com` / `ev.tata.cars`, which could not be read. The launch-generation rows above stand; refresh rows are not proposed. |

### 3.4 Totals

35 rows reviewed: **14 A**, **16 B**, **5 P**. Proposed for V6 data: the **30 A + B rows**. The 5 P rows are held.

## 4. V6 schema changes (as proposed; implemented with the differences listed first)

**As implemented in V6** (where it differs from the proposal text below):
* `fields_covered` is a comma-separated `varchar(300)` (the API returns it as a list), not `text[]`.
* The duplicate key is `lower(make), lower(model), lower(generation), drive_layout, nominal_capacity_kwh, model_year`,
  for verified rows only. The free-text `variant` label is **not** in the key: per the approved rule (model,
  generation, drive, capacity), two spellings of one pack must collide.
* Verified rows with a range must also have `range_test_cycle` (CHECK), and source URLs must be `https://` (CHECK).
* V6 also holds the D2 account-deletion tombstone table and the per-owner VIN index (see `docs/ACCOUNT_DELETION.md`
  and `docs/PHASE_3_HANDOVER.md`).


Reviewed: V1–V5, `VehicleBatterySpec`, `BatterySpecService`, `BatterySpecResponse`, and the vehicle create path.
`usable_capacity_kwh`, `baseline_efficiency_wh_per_km` and `primary_connector_type` are only echoed in API responses;
no calculation uses them yet.

1. **Allow "unavailable".**
   * `ALTER COLUMN usable_capacity_kwh DROP NOT NULL` (no OEM publishes it).
   * `baseline_efficiency_wh_per_km DROP NOT NULL`. Deriving it from range ÷ capacity would be invented data.
   * `primary_connector_type DROP NOT NULL`.
   * The existing CHECKs (`> 0`, `usable ≤ nominal`) stay; they are null-safe.
2. **New columns on `evora.vehicle_battery_specs`.** All nullable, so existing rows are untouched.
   * `generation varchar(80)`: e.g. "All-new (2023-09)".
   * `drive_layout varchar(10)`, CHECK in (`FWD`,`RWD`,`AWD`).
   * `range_test_cycle varchar(80)`: verbatim cycle wording, e.g. "MIDC P1+P2", "ARAI (cycle not stated)".
   * `launched_on date`.
   * `variant_names text`: persona list as published.
3. **Provenance table** `evora.vehicle_battery_spec_sources`.
   * Columns:
     * `id`, `spec_id` FK → specs (`ON DELETE CASCADE`).
     * `source_url varchar(1000)` NOT NULL, `source_title varchar(300)` NOT NULL, `publisher varchar(120)` NOT NULL.
     * `published_on date`, `verified_on date` NOT NULL.
     * `fields_covered text[]` NOT NULL (e.g. `{nominal_capacity_kwh,rated_range_km}`).
     * `evidence_note text`: verbatim wording such as "Lithium-ion", charger time claims, superseded figures and conflicts.
   * Unique on `(spec_id, source_url)`.
   * A CHECK, or a service-level test, that every verified spec has at least one source.
4. **Duplicate prevention.** Replace `uq_vehicle_battery_specs_catalog` with a unique index on
   `(LOWER(make), LOWER(model), LOWER(COALESCE(generation,'')), LOWER(COALESCE(variant,'')), COALESCE(drive_layout,''), nominal_capacity_kwh)`,
   still restricted to `WHERE is_verified_catalog`.
   * This keeps rows 9 and 11 (both 40.5 kWh) distinct by generation.
   * It rejects a repeated model/generation/pack/drive.
   * `model_year` leaves the key because the OEMs do not publish it.
5. **Data.** The 30 approved rows with fixed UUIDs and `is_verified_catalog = true`, plus their source rows. Two
   options:
   * Put the data in V6 itself.
   * **Recommended:** split it, with V6 = schema and V7 = catalogue data. Future corrections such as a re-certified
     range then become new, reviewable migrations, and V1–V5 history is untouched.
6. **Entity/DTO.**
   * The new fields go into `VehicleBatterySpec` and `BatterySpecResponse`.
   * A `sources` list goes into the catalogue response, or `GET /api/v1/battery-specs/{id}/sources`.
   * Nullable fields are serialized as `null`, never as defaults.

## 5. Test plan (to add with V6)

* **Migration:**
  * Flyway V1→V6(/V7) runs on a clean Testcontainers database.
  * V6 applies on top of a database that already holds V2–V5 rows (existing spec, vehicle and session rows survive unchanged).
* **Catalogue retrieval:**
  * Only verified rows are listed, ordered by make/model/generation/capacity.
  * Unavailable fields are `null`.
  * Each row carries at least one source with URL, title and verification date.
* **Variant selection:**
  * Filtering by make and model returns each pack variant separately (e.g. Nexon.ev MR 30 vs LR 40.5 vs 45).
  * Nexon EV MAX 40.5 and Nexon.ev LR 40.5 come back as two distinct entries.
* **Duplicates:**
  * Inserting a second verified row with the same make/model/generation/variant/drive/kWh violates the unique index (case-insensitive).
  * An unverified duplicate is still allowed.
* **Vehicle-to-spec association:**
  * Creating a vehicle with a catalogue spec id succeeds and returns the spec.
  * An unknown spec id → 404 problem.
  * The spec's nullable fields don't break vehicle responses.
  * Deleting a spec referenced by a vehicle is refused (existing FK behaviour).
* **Constraints:**
  * `usable > nominal` is still rejected; `NULL` usable is accepted.
  * Bad `drive_layout` is rejected.
  * A source without a URL or verification date is rejected.
* **Data integrity check:**
  * Every seeded row has ≥ 1 source.
  * No seeded row has usable capacity, voltage or baseline efficiency set, matching this proposal.

## 6. Decisions (all approved 2026-12-07: the recommended option in each case)

1. **Approve the 30 A/B rows**, or name the rows to drop or change.
2. **Conflicting ranges** (rows 24, 26 and 28): keep `NULL` until resolved (recommended), or use the launch-day figure.
3. **Pending rows** (3, 21, 33–35): leave out of V6/V7 (recommended), or include with the figures shown and a note.
4. **Schema:** approve section 4, including the V6 schema / V7 data split.

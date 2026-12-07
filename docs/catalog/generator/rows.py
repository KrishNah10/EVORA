# The 30 approved catalogue rows (proposal rows 1,2,4-20 Tata; 22-32 Mahindra). None = unavailable.
CAP, RNG, CYC, CHEM, CONN, AC, NAMES, DRIVE, LAUNCH, GEN = ("nominal_capacity_kwh", "rated_range_km", "range_test_cycle",
    "battery_chemistry", "primary_connector_type", "max_ac_charge_kw", "variant_names", "drive_layout", "launched_on", "generation")
ARAI = "ARAI certified (cycle not stated)"
R = []
def row(pid, make, model, gen, variant, names, launched, drive, kwh, rng, cyc, chem, conn, ac, sources):
    R.append(dict(pid=pid, make=make, model=model, gen=gen, variant=variant, names=names, launched=launched, drive=drive,
                  kwh=kwh, rng=rng, cyc=cyc, chem=chem, conn=conn, ac=ac, sources=sources))
T, M = "Tata Motors", "Mahindra"
# ---- Tata Motors ----------------------------------------------------------------------------------------------
row(1, T, "Tigor EV", "Extended range (2019)", "21.5 kWh", "XE+, XM+, XT+", "2019-10-09", None, "21.5", "213", ARAI, None, None, None,
    [("T3", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], 'Release: "21.5 kWh battery pack", range "213 km, certified by ARAI". Chemistry, connector and charging power not stated. The 2017-2019 fleet Tigor EV (16.2 kWh in secondary sources) is excluded: no Tata document found.')])
row(2, T, "Tigor EV", "Ziptron (2021)", "26 kWh", "XE, XM, XZ+, XZ+ Dual Tone", "2021-08-31", None, "26", "306", ARAI, None, "CCS2", None,
    [("T4", [CAP, RNG, CYC, CONN, NAMES, LAUNCH, GEN], '"26-kWh liquid-cooled, high energy density battery pack"; "ARAI-certified range of 306 kms"; "CCS2 charging protocol".'),
     ("T5", [CAP, RNG, CYC, CONN], 'Spec table: "26 kWh High energy density Lithium-ion battery pack" (chemistry type not identified, stored as NULL); "Charging standard CCS2"; DC time claim "SOC 0%-80% from any 25 kW DC charger" (charger used, not the vehicle maximum).')])
row(4, T, "XPRES-T EV", "Fleet launch (2021)", "16.5 kWh (XpresT 165)", "XM, XZ", "2021-09-15", None, "16.5", "165", ARAI, None, None, None,
    [("T7", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"a high energy density battery of 21.5 kWh and 16.5 kWh"; "213km and 165km (ARAI certified range under test conditions)"; pack-to-range pairing per the release\'s own "respectively" ordering and the XpresT 165 / XpresT 213 range names. "0-80% in 90 mins" fast charging for 16.5 kWh (charger kW not stated).')])
row(5, T, "XPRES-T EV", "Fleet launch (2021)", "21.5 kWh (XpresT 213)", "XM+, XZ+", "2021-09-15", None, "21.5", "213", ARAI, None, None, None,
    [("T7", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], 'See the 16.5 kWh entry. "0-80% in ... 110 mins" fast charging for 21.5 kWh (charger kW not stated). Separate model name and generation from the 2019 Tigor EV 21.5 kWh entry.')])
row(6, T, "Tiago.ev", "Gen 1 (2022)", "19.2 kWh (Medium Range)", "XE, XT", "2022-09-28", None, "19.2", None, None, None, "CCS2", None,
    [("T1", [CAP, NAMES, LAUNCH, GEN], '"19.2kWh battery pack"; range given only as "an estimated MIDC range of 250km", so rated_range_km is NULL (not a certified figure). Standard 3.3 kW AC charger.'),
     ("T2", [CAP, CONN], 'Brochure: "24 kWh / 19.2 kWh battery pack", "Lithium-ion" (type not identified); "Charging Standard CCS2"; 250 km footnoted "Under certification > Estimated".')])
row(7, T, "Tiago.ev", "Gen 1 (2022)", "24 kWh (Long Range)", "XT, XZ+, XZ+ Tech LUX", "2022-09-28", None, "24", "315", "MIDC", None, "CCS2", None,
    [("T1", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"24kWh battery pack" with "a Modified Indian Driving Cycle (MIDC) range of 315km"; 3.3 kW or 7.2 kW AC home charger; DC "10%-80% in just 57 mins" (charger kW not stated).'),
     ("T2", [CAP, RNG, CYC, CONN], 'Brochure: "Range (As Per MIDC Range) (km) 315"; "Charging Standard CCS2"; "24 kWh Lithium-ion battery".')])
row(8, T, "Nexon EV", "Gen 1 (2019; Prime from 2022)", "30.2 kWh", "XM, XZ+, XZ+ LUX (sold as Nexon EV Prime from July 2022)", "2019-12-19", None, "30.2", "312", ARAI, None, None, None,
    [("T8", [CAP, NAMES, LAUNCH, GEN], '"high capacity 30.2 kWh lithium-ion battery"; launch-era range wording only "more than 300 kms"; Fast DC charger "80% battery capacity within 60 minutes" (charger kW not stated). Scheduled launch January 2020.'),
     ("T9", [CAP, RNG, CYC], 'Nexon EV Prime: "high-capacity 30.2 kWh lithium-ion battery"; "ARAI certified range of 312 kms".'),
     ("T12", [CAP], 'January 2023 price table lists "Nexon EV Prime" XM/XZ+/XZ+ Lux with "30.2 kWh".')])
row(9, T, "Nexon EV MAX", "MAX (2022)", "40.5 kWh", "XZ+, XZ+ Lux (XM added January 2023)", "2022-05-11", None, "40.5", "453", "MIDC", None, "CCS2", None,
    [("T10", [CAP, NAMES, LAUNCH, GEN], '"40.5 kWh Lithium-ion battery pack"; launch range "ARAI certified range of 437 km" (superseded, see T12); 3.3 kW charger or 7.2 kW AC fast charger.'),
     ("T11", [CAP, CONN], '"40.5 kWh High energy density Lithium ion battery"; "Charging standard CCS 2"; "0%-80% from 50 kW DC fast charger 56 minutes" (charger used, not vehicle maximum); certified range 437 km at the time of the sheet.'),
     ("T12", [RNG, CYC, NAMES], 'Historical range: 437 km (2022 launch). "Nexon EV MAX certified range enhanced to 453 km (MIDC), from January 25, 2023, onwards", offered to existing owners by software update; MAX XM listed.')])
row(10, T, "Nexon.ev", "All-new (2023)", "30 kWh (Medium Range)", None, "2023-09-14", None, "30", "325", "MIDC", None, "CCS2", None,
    [("T13", [CAP, RNG, CYC, CONN, GEN, LAUNCH], 'Spec sheet columns "Long Range / Medium Range": "Battery pack (kWh) 40.5 30"; "Certified full charge range (as per MIDC Cycle) (km) 465 325"; "Charging Standard CCS2"; AC wall box included 3.3 kW for Medium Range. Launch date from the document file name (press-14sep23).')])
row(11, T, "Nexon.ev", "All-new (2023)", "40.5 kWh (Long Range)", None, "2023-09-14", None, "40.5", "465", "MIDC", None, "CCS2", None,
    [("T13", [CAP, RNG, CYC, CONN, GEN, LAUNCH], 'Same sheet: Long Range 40.5 kWh, 465 km (MIDC), CCS2, 7.2 kW AC wall box included, "SOC 10%-80% from 50 kW DC fast charger 56 minutes". Distinct from the 2022 Nexon EV MAX 40.5 kWh (different generation and certified range).')])
row(12, T, "Nexon.ev", "All-new (2023)", "45 kWh", "Creative 45, Fearless 45, Empowered 45, Empowered + 45, Empowered + 45 Red #DARK", "2024-09-24", None, "45", "489", "Urban + Extra Urban (certification body not stated)", None, None, None,
    [("T14", [CAP, RNG, CYC, NAMES, LAUNCH], '"Nexon.ev now comes with a 45kWh battery pack, enabling faster charging speeds at 1.2C rating and a range of 489 km (Urban + Extra Urban)"; C75 real-world estimate 350-370 km. Unresolved: a Tata.ev specification page reportedly states 46.08 kWh but refuses automated access, so the press-release value is used.')])
row(13, T, "Punch.ev", "acti.ev (2024)", "25 kWh (Medium Range)", None, "2024-01-17", None, "25", "315", "MIDC (ARAI)", None, "CCS2", None,
    [("T15", [CAP, RNG, CYC, LAUNCH, GEN], '"25 kWh" pack with "an MIDC range of 315 km"; 10-80% in 56 minutes "from any 50 kW DC fast charger" (charger used).'),
     ("T16", [CAP, RNG, CYC], '"Battery pack (kWh) 25 35"; "Certified full charge range (as per MIDC Cycle) (km) 315 421"; footnote "As per ARAI".'),
     ("T17", [CAP, RNG, CONN], 'Brochure: "Battery Pack (kWh) 25 35"; "Charging Standard CCS2"; 3.3 kW AC wall box included.')])
row(14, T, "Punch.ev", "acti.ev (2024)", "35 kWh (Long Range)", "Punch.ev LR", "2024-01-17", None, "35", "421", "MIDC (ARAI)", None, "CCS2", None,
    [("T15", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"35 kWh" pack with "an MIDC range of 421 km"; "Punch.ev LR" offered with a 3.3 kW or 7.2 kW AC fast charger.'),
     ("T16", [CAP, RNG, CYC], 'Product note spec table, 35 kWh: 421 km (MIDC cycle, as per ARAI).'),
     ("T17", [CAP, RNG, CONN], 'Brochure: "Charging Standard CCS2"; option of 7.2 kW AC fast charger (LR only).')])
row(15, T, "Curvv.ev", "acti.ev (2024)", "45 kWh", "Curvv.ev 45", "2024-08-07", None, "45", "502", "ARAI certified, MIDC Part 1", None, None, None,
    [("T18", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"502 km for the 45kWh (ARAI certified, MIDC Part 1)". MIDC Part 1 only: not comparable with MIDC P1+P2 figures. Connector and charging power not stated in readable sources.')])
row(16, T, "Curvv.ev", "acti.ev (2024)", "55 kWh", "Curvv.ev 55", "2024-08-07", None, "55", "585", "ARAI certified, MIDC Part 1", None, None, None,
    [("T18", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"585 km on a single charge for the 55kWh battery pack ... (ARAI certified, MIDC Part 1)"; "prismatic cells (1.2C rated)" (a cell format, not a chemistry); 10-80% in 40 minutes (charger not stated).')])
row(17, T, "Harrier.ev", "acti.ev+ (2025)", "65 kWh", "Adventure 65, Adventure S 65, Fearless+ 65", "2025-06-03", "RWD", "65", None, None, None, None, None,
    [("T19", [CAP, LAUNCH, GEN], 'Launch release: "Long-range 65 kWh and 75 kWh battery packs".'),
     ("T20", [CAP], 'Product note: "High density battery packs with 65 & 75kWh capacity"; "Born RWD & QWD option". No certified range for 65 kWh in any readable source (538 km appears only on a Tata.ev owner-manual page that refuses automated access), so rated_range_km is NULL.'),
     ("T22", [NAMES, DRIVE], 'RWD introductory prices: Adventure 65, Adventure S 65, Fearless+ 65 (persona suffix = pack).')])
row(18, T, "Harrier.ev", "acti.ev+ (2025)", "75 kWh", "Fearless+ 75, Empowered 75", "2025-06-03", "RWD", "75", "627", "MIDC P1+P2 (ARAI certified)", None, None, None,
    [("T20", [CAP, RNG, CYC, GEN], '"622 km QWD 75 kWh | 627 RWD 75 kWh certified range (MIDC P1+P2)"; 1.5C fast charging, "250 km of driving range with just 15 mins of charging".'),
     ("T22", [RNG, CYC, NAMES, DRIVE], '"Powered by a 75kWh battery pack"; "ARAI certified (P1+P2) range of 627 km (Estimated C75 range of 480 km - 505 km)"; RWD personas Fearless+ 75, Empowered 75.'),
     ("T23", [RNG, CYC], '"superior MIDC range of 627 km (P1+P2)"; 7.2 kW AC fast charger option.')])
row(19, T, "Harrier.ev", "acti.ev+ (2025)", "75 kWh QWD", "Empowered 75 QWD", "2025-06-03", "AWD", "75", "622", "MIDC P1+P2 (ARAI certified)", None, "CCS2", None,
    [("T21", [CAP, RNG, CYC, CONN, DRIVE], 'QWD dual-motor spec sheet: "Battery Pack (kWh) 75"; "Charging Standard CCS2"; "Certified Full Charge Range (km) (as per MIDC Part 1 + Part 2 Cycle) 622", footnote "ARAI Certified"; 7.2 kW AC wall box option. QWD (quad wheel drive) stored as AWD.'),
     ("T20", [CAP, RNG, CYC, GEN], '"622 km QWD 75 kWh" certified range (MIDC P1+P2).'),
     ("T23", [NAMES], 'Empowered 75 QWD pricing (27 June 2025).')])
row(20, T, "Sierra.ev", "Launch (2026)", "63 kWh", None, "2026-06-30", None, "63", None, None, None, None, None,
    [("T24", [CAP, LAUNCH, GEN], 'Release footnote names "63 kWh and 75 kWh battery pack". The headline "665 km MIDC range" is not tied to a pack or drive layout, so rated_range_km is NULL. The 75 kWh pack is held out of the catalogue until its RWD/QWD split is confirmed. Reached via a 301 redirect from cars.tatamotors.com.')])
# ---- Mahindra ---------------------------------------------------------------------------------------------------
row(22, M, "XUV400", "Launch (2023)", "34.5 kWh (EC)", "EC", "2023-01-16", None, "34.5", "375", "MIDC", None, None, None,
    [("M1", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"XUV400 EC is powered by a 34.5 kWh lithium-ion battery, offers a MIDC range of upto 375 km"; 3.3 kW charger, 7.2 kW optional; "fast-charging compatibility (CCS)" (CCS variant not stated, connector stored as NULL).')])
row(23, M, "XUV400", "Launch (2023)", "39.4 kWh (EL)", "EL", "2023-01-16", None, "39.4", "456", "MIDC", None, None, None,
    [("M1", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"XUV400 EL is powered by a 39.4 kWh lithium-ion battery, offers a MIDC range of upto 456 km and comes along with a 7.2 kW charger". Official capacity is 39.4 kWh (some secondary sources say 39.5).')])
row(24, M, "XUV400", "Pro (2024)", "34.5 kWh", "EC Pro, EL Pro", "2024-01-11", None, "34.5", None, None, None, None, None,
    [("M2", [CAP, NAMES, LAUNCH, GEN], '"EC Pro (34.5kWh battery, 3.3 kW AC Charger), EL Pro (34.5 kWh battery, 7.2 kW AC charger)". Range conflict: this note states 375 km (MIDC) for 34.5 kWh.'),
     ("M3", [CAP, NAMES], 'Current product page: EC Pro "34.5 kWh", MIDC "359"; EL Pro "34.5 kWh, 39.4 kWh", MIDC "359, 456". Disputed range (375 vs 359 km) left NULL per the approved policy.')])
row(25, M, "XUV400", "Pro (2024)", "39.4 kWh", "EL Pro", "2024-01-11", None, "39.4", "456", "MIDC", None, None, None,
    [("M2", [CAP, RNG, CYC, NAMES, LAUNCH, GEN], '"EL Pro (39.4 kWh battery, 7.2 kW AC charger)"; 456 km as per MIDC.'),
     ("M3", [CAP, RNG, CYC], '"Go up to 456* km on a single charge with 39.4 kWh pack. *MIDC".')])
row(26, M, "BE 6", "INGLO launch (2024)", "59 kWh", "Pack Two (59 kWh option)", "2024-11-26", None, "59", None, None, "LFP", None, "11",
    [("M4", [GEN, LAUNCH], 'Launched as "BE 6e" (later "BE 6"). Lifetime battery warranty for both 79 kWh and 59 kWh packs.'),
     ("M5", [CAP, CHEM, AC], 'Annexure: "79 kWh and 59 kWh LFP Battery options: High-capacity Lithium Iron Phosphate"; "On Board Charger (OBC) 11 kW"; DC "59 kWh: 20 min (min 140 kW charger input)"; range table "682 / 556 (79 kWh / 59 kWh battery)" MIDC P1+P2.'),
     ("M6", [CAP, CHEM], 'Stock-exchange filing of the same launch: range table "682 / 535 (79 kWh / 59 kWh battery)". Disputed 59 kWh range (556 vs 535 km) left NULL per the approved policy.'),
     ("M8", [CAP, NAMES], 'BE 6 and XEV 9e Pack Two available with 59 kWh and 79 kWh battery options.')])
row(27, M, "BE 6", "INGLO launch (2024)", "79 kWh", "Pack Two (79 kWh option), Pack Three", "2024-11-26", None, "79", "682", "MIDC P1+P2", "LFP", None, "11",
    [("M4", [CAP, RNG, CYC, CHEM, GEN, LAUNCH], '"Certified Range of 682 km (MIDC P1+P2) for BE 6e ... with 79 kWh advanced LFP battery pack"; 20-80% in under 20 min with a 175 kW fast charger.'),
     ("M5", [CAP, RNG, CYC, CHEM, AC], '"On Board Charger (OBC) 11 kW"; "79 kWh: 20 min (min 175 kW charger input)".'),
     ("M6", [CAP, RNG, CYC], 'Filing repeats 682 km for 79 kWh.'),
     ("M7", [NAMES], '"BE 6 Pack Three | 79 kWh"; states "683 km (MIDC Part 1 & 2)" - a 1 km difference from the launch-certified 682 km, recorded here.'),
     ("M8", [NAMES], 'Pack Two available with 79 kWh.')])
row(28, M, "XEV 9e", "INGLO launch (2024)", "59 kWh", "Pack One, Pack Two, Pack Three Select", "2024-11-26", None, "59", None, None, "LFP", None, "11",
    [("M5", [CAP, CHEM, AC], 'Annexure: LFP; OBC 11 kW; range table "656 / 542 (79 kWh / 59 kWh battery)"; "59 kWh: 20 min (min 140 kW charger input)".'),
     ("M6", [CAP], 'Filing range table also "656 / 542".'),
     ("M11", [NAMES], 'FAQ: 59 kWh for Pack One, Pack Two and Pack Three Select; states "certified range of 522 km" for 59 kWh. Disputed range (542 vs 522 km) left NULL per the approved policy.'),
     ("M4", [GEN, LAUNCH], 'XEV 9e launch, 26 November 2024.')])
row(29, M, "XEV 9e", "INGLO launch (2024)", "79 kWh", "Pack Two (79 kWh option), Pack Three", "2024-11-26", None, "79", "656", "MIDC P1+P2", "LFP", None, "11",
    [("M4", [CAP, RNG, CYC, CHEM, GEN, LAUNCH], '"656 km (MIDC P1 + P2) for XEV 9e with 79 kWh advanced LFP battery pack".'),
     ("M5", [CAP, RNG, CYC, CHEM, AC], 'OBC 11 kW; "79 kWh: 20 min (min 175 kW charger input)".'),
     ("M7", [RNG, CYC], '"656 km (MIDC Part 1 & 2)".'),
     ("M11", [NAMES, RNG], 'FAQ: 79 kWh in Pack Two and Pack Three (and Cineluxe Edition); 656 km.')])
row(30, M, "XEV 9S", "Launch (2025)", "59 kWh", "Pack One Above", "2025-11-27", None, "59", "521", "MIDC P1+P2", "LFP", "CCS2", None,
    [("M9", [CAP, CHEM, NAMES, GEN, LAUNCH], '"Advanced LFP Battery with Lifetime Warranty"; Pack One Above (59, 79 kWh); 140 kW DC charger for the 59 kWh pack (20-80% in 20 min).'),
     ("M10", [CAP, RNG, CYC, CHEM, CONN], 'Brochure: "Advanced LFP"; "Range (MIDC P1 + P2) 521 km, 679 km" for Pack One Above; "Charger type/Charging Standard CCS2"; AC wall-charger options 7.2 kW and 11.2 kW (onboard rating not stated).'),
     ("M11", [RNG], 'FAQ: "MIDC (P1+P2) range of 521 km" for 59 kWh.')])
row(31, M, "XEV 9S", "Launch (2025)", "70 kWh", "Pack Two Above", "2025-11-27", None, "70", "600", "MIDC P1+P2", "LFP", "CCS2", None,
    [("M9", [CAP, CHEM, NAMES, GEN, LAUNCH], '"Introducing 70 kWh battery offering best-in-class power of 180 kW"; Pack Two Above (70, 79 kWh); 160 kW DC charger.'),
     ("M10", [CAP, RNG, CYC, CHEM, CONN], 'Brochure: Pack Two Above "600 km, 679 km" (MIDC P1 + P2); CCS2.'),
     ("M11", [RNG], 'FAQ: "600 km MIDC range" for 70 kWh.')])
row(32, M, "XEV 9S", "Launch (2025)", "79 kWh", "Pack One Above, Pack Two Above, Pack Three, Pack Three Above", "2025-11-27", None, "79", "679", "MIDC P1+P2", "LFP", "CCS2", None,
    [("M9", [CAP, CHEM, NAMES, GEN, LAUNCH], '79 kWh in Pack One Above, Pack Two Above, Pack Three and Pack Three Above; 180 kW DC charger (20-80% in 20 min).'),
     ("M10", [CAP, RNG, CYC, CHEM, CONN], 'Brochure: 679 km (MIDC P1 + P2) for every 79 kWh pack; CCS2.'),
     ("M11", [RNG], 'FAQ: "679 km of MIDC range" for 79 kWh.')])
assert len(R) == 30, len(R)

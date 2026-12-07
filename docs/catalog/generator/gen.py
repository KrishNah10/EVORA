# Regenerates backend/src/main/resources/db/migration/V7__seed_tata_mahindra_battery_spec_catalog.sql from rows.py + sources.py.
# Usage: python -I gen.py docs/catalog/generator backend/src/main/resources/db/migration/V7__seed_tata_mahindra_battery_spec_catalog.sql
# V7 is applied history: never regenerate it after it has run anywhere; curate changes in a new migration.
import sys, uuid, datetime
sys.path.insert(0, sys.argv[1])
from sources import S
from rows import R
NS = uuid.UUID("6f1c8a52-4d0b-4a5e-9b7e-2f3c1d0e9a10")   # fixed namespace: ids are stable across regenerations
VERIFIED = "2026-12-07"
def q(v):
    if v is None: return "NULL"
    return "'" + str(v).replace("'", "''") + "'"
def num(v): return "NULL" if v is None else v
seen_keys, seen_ids = set(), set()
out = []
out.append("""-- =============================================================================
-- V7: Tata Motors and Mahindra battery-spec catalogue (decision D1)
--
-- 30 approved rows from docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md (statuses A and B).
-- Every value comes from a manufacturer document listed in vehicle_battery_spec_sources;
-- all sources were read and verified on 2026-12-07.
--
--  * NULL means "not published" or "official sources disagree": nothing is estimated.
--  * nominal_capacity_kwh is the capacity as stated by the manufacturer. No source states usable
--    capacity or nominal voltage, so those columns are NULL in every row, as is baseline efficiency.
--  * Disputed ranges (BE 6 59 kWh, XEV 9e 59 kWh, XUV400 Pro 34.5 kWh) are NULL; both figures are
--    kept in the evidence notes. Superseded figures (Nexon EV MAX 437 km) are kept the same way.
--  * The five on-hold entries (Tigor.ev 2022, Sierra.ev 75 kWh, BE 6 "SPORTEQ" 59/70/79 kWh) are
--    deliberately absent.
--
-- Ids are fixed UUIDs, so the data is identical in every environment. Plain INSERTs: an existing
-- verified row with the same identity makes the migration fail instead of silently duplicating.
-- Generated from a reviewed source list; edit the catalogue with a new migration, never by changing V7.
-- =============================================================================
""")
spec_rows, src_rows = [], []
for r in R:
    key = (r["make"].lower(), r["model"].lower(), r["gen"].lower(), r["drive"] or "", r["kwh"])
    assert key not in seen_keys, key; seen_keys.add(key)
    sid = uuid.uuid5(NS, "spec|" + "|".join(key)); assert sid not in seen_ids; seen_ids.add(sid)
    assert (r["rng"] is None) == (r["cyc"] is None), r["pid"]
    spec_rows.append("    (%s, %s, %s, %s, %s, %s, %s, 'FOUR_WHEELER', %s, %s, %s, %s, %s, %s, %s, true)" % (
        q(sid), q(r["make"]), q(r["model"]), q(r["gen"]), q(r["variant"]), q(r["names"]), q(r["launched"]),
        q(r["drive"]), num(r["kwh"]), num(r["rng"]), q(r["cyc"]), num(r["ac"]), q(r["conn"]), q(r["chem"])))
    used = set()
    for sk, fields, note in r["sources"]:
        assert sk not in used, (r["pid"], sk); used.add(sk)
        pub, title, date, url = S[sk]
        assert url.startswith("https://")
        if date: assert date <= VERIFIED
        rid = uuid.uuid5(NS, "source|%s|%s" % (sid, url))
        src_rows.append("    (%s, %s, %s, %s, %s, %s, DATE '%s', %s, %s)" % (
            q(rid), q(sid), q(url), q(title), q(pub), ("DATE " + q(date)) if date else "NULL", VERIFIED,
            q(",".join(fields)), q(note)))
out.append("""INSERT INTO evora.vehicle_battery_specs (
    id, make, model, generation, variant, variant_names, launched_on, vehicle_category, drive_layout,
    nominal_capacity_kwh, rated_range_km, range_test_cycle, max_ac_charge_kw, primary_connector_type,
    battery_chemistry, is_verified_catalog)
VALUES
""" + ",\n".join(spec_rows) + ";\n")
out.append("""INSERT INTO evora.vehicle_battery_spec_sources (
    id, battery_spec_id, source_url, source_title, publisher, published_on, verified_on, fields_covered,
    evidence_note)
VALUES
""" + ",\n".join(src_rows) + ";\n")
open(sys.argv[2], "w", encoding="utf-8", newline="\n").write("\n".join(out))
print("specs", len(spec_rows), "sources", len(src_rows))

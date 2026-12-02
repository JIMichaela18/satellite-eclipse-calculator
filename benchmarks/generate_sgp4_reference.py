"""Generate independent TEME vectors from the pinned 15 historical TLEs.

Run with Python and sgp4==2.27. The package uses Vallado's C++ implementation;
its deep-space branch is selected automatically for these GPS TLEs.
"""

import csv
import hashlib
import json
from pathlib import Path

import sgp4
from sgp4.api import Satrec, WGS72, accelerated

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = json.loads((ROOT / "benchmarks/sgp4-reference.json").read_text())
TLES = ROOT / "benchmarks/fixtures/orbit-cohort-tles.tsv"
OUTPUT = ROOT / "benchmarks/results/sgp4-teme-reference.csv"

assert sgp4.__version__ == MANIFEST["sgp4_version"]
assert accelerated, "The pinned comparison uses Vallado's C++ implementation"
assert hashlib.sha256(TLES.read_bytes()).hexdigest() == MANIFEST["tle_fixture_sha256"]

with TLES.open(newline="") as stream:
    tles = list(csv.DictReader(stream, dialect="excel-tab"))
assert len(tles) == 15

with OUTPUT.open("w", newline="") as stream:
    writer = csv.writer(stream, lineterminator="\n")
    writer.writerow(("gps_date", "prn", "norad_id", "tle_epoch_utc", "offset_minutes",
                     "x_m", "y_m", "z_m", "vx_m_s", "vy_m_s", "vz_m_s"))
    for row in tles:
        satellite = Satrec.twoline2rv(row["tle_line_1"], row["tle_line_2"], WGS72)
        assert satellite.satnum == int(row["norad_id"])
        assert satellite.method == "d" and satellite.operationmode == "i"
        for minutes in MANIFEST["offset_minutes"]:
            code, position_km, velocity_km_s = satellite.sgp4_tsince(minutes)
            if code:
                raise ValueError(f"SGP4 error {code} for {row['norad_id']} at {minutes} min")
            writer.writerow((row["gps_date"], row["prn"], row["norad_id"],
                             row["tle_epoch_utc"], minutes,
                             *(f"{coordinate * 1000:.9f}" for coordinate in position_km),
                             *(f"{coordinate * 1000:.12f}" for coordinate in velocity_km_s)))

digest = hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
assert digest == MANIFEST["reference_csv_sha256"], digest
print(f"Generated {15 * len(MANIFEST['offset_minutes'])} TEME vectors; SHA-256 {digest}")

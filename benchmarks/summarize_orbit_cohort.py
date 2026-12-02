"""Publish the pinned five-day orbit benchmark and a compact explanatory chart."""

import csv
import hashlib
import json
import math
import shutil
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONFIG = json.loads((ROOT / "benchmarks/orbit-cohort-sources.json").read_text())
SOURCE = ROOT / "target/benchmark-orbit-cohort.csv"
RESULT = ROOT / "benchmarks/results/orbit-cohort.csv"
SUMMARY = ROOT / "benchmarks/results/orbit-cohort-summary.json"
FIGURE = ROOT / "benchmarks/results/orbit-cohort.svg"


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


for item in CONFIG["sp3"]:
    path = ROOT / "benchmarks/fixtures" / item["file"]
    assert sha256(path) == item["plaintext_sha256"], path

shutil.copyfile(SOURCE, RESULT)
rows = list(csv.DictReader(RESULT.open(newline="")))
assert len(rows) == 5 * 3 * 96
days = CONFIG["dates_gps"]
prns = [sat["prn"] for sat in CONFIG["satellites"]]
assert {(row["gps_date"], row["prn"]) for row in rows} == {(day, prn) for day in days for prn in prns}


def stats(items):
    errors = [float(row["position_error_m"]) for row in items]
    assert len(errors) == len(items) and all(math.isfinite(value) for value in errors)
    ordered = sorted(errors)
    return {
        "samples": len(errors),
        "minimum_m": min(errors),
        "mean_m": statistics.mean(errors),
        "median_m": statistics.median(errors),
        "rmse_m": math.sqrt(statistics.mean(value * value for value in errors)),
        "p95_nearest_rank_m": ordered[math.ceil(0.95 * len(errors)) - 1],
        "maximum_m": max(errors),
        "tle_age_hours_min": min(float(row["age_hours"]) for row in items),
        "tle_age_hours_max": max(float(row["age_hours"]) for row in items),
    }


cases = []
for day in days:
    for prn in prns:
        items = [row for row in rows if row["gps_date"] == day and row["prn"] == prn]
        assert len(items) == 96
        cases.append({"gps_date": day, "prn": prn, "norad_id": int(items[0]["norad_id"]),
                      "tle_epoch_utc": items[0]["tle_epoch_utc"], **stats(items)})

pilot = list(csv.DictReader((ROOT / "benchmarks/results/orbit-igs12371.csv").open(newline="")))
first_case = [row for row in rows if row["gps_date"] == "2003-09-22" and row["prn"] == "14"]
assert len(pilot) == len(first_case) == 96
assert all(a["utc"] == b["utc"] and a["position_error_m"] == b["position_error_m"]
           for a, b in zip(pilot, first_case))

summary = {
    "status": "measured_orbit_cohort_eclipse_timing_pending",
    "comparison": "TLE/SGP4 via Orekit vs IGS final SP3 positions at native GPS epochs",
    "cohort": {"satellites": 3, "gps_days": 5, "satellite_days": 15, "cadence_seconds": 900},
    "frame": {
        "sp3_header": "IGS00",
        "implemented_as": "Orekit ITRF_2000 with IERS_2010 conventions and EOP",
        "basis": "IGS00 is the IGS realization aligned to ITRF2000 for GPS weeks 1143-1252; week 1237 lies in that interval",
        "source": "https://www.acc.igs.org/igs-frames.html",
        "limit": "This benchmark does not estimate a centimetre-level IGS00-to-ITRF2000 transformation or SP3 orbit uncertainty."
    },
    "time": {"sp3_scale": "GPS", "tle_scale": "UTC", "gps_minus_utc_seconds_in_2003": 13,
             "first_sp3_epoch_utc": "2003-09-21T23:59:47Z",
             "check": "Orekit test asserts GPS midnight equals UTC 23:59:47 and all 15 SP3 first epochs match GPS midnight."},
    "selection_rule": CONFIG["selection_rule"],
    "sources": {"manifest": "benchmarks/orbit-cohort-sources.json",
                "tle_cohort_sha256": sha256(ROOT / "benchmarks/fixtures/orbit-cohort-tles.tsv"),
                "csv_sha256": sha256(RESULT)},
    "position_error": stats(rows),
    "by_satellite": {prn: stats([row for row in rows if row["prn"] == prn]) for prn in prns},
    "cases": cases,
    "eclipse_timing_error_seconds": None,
    "interpretation": "Differences measure TLE/SGP4 orbit positions against IGS SP3, not eclipse event timing or intrinsic calculator accuracy. Samples within a satellite-day are temporally correlated."
}
SUMMARY.write_text(json.dumps(summary, indent=2, ensure_ascii=False) + "\n")

colors = {"14": "#2474ac", "16": "#d16c44", "28": "#3b9767"}
W, H = 1040, 620
left, top, bottom = 90, 160, 495
ymax = 10.0
parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" aria-labelledby="title desc">',
         '<title id="title">Median TLE versus IGS orbit position difference by GPS satellite and day</title>',
         '<desc id="desc">Fifteen groups of 96 positions each, for GPS PRNs 14, 16 and 28 from 22 to 26 September 2003. Vertical axis is median position difference in kilometres, not eclipse timing error.</desc>',
         '<rect width="100%" height="100%" fill="#f5f8fc"/>',
         '<text x="48" y="52" fill="#173047" font-family="sans-serif" font-size="28" font-weight="700">Orbit differences across five GPS days</text>',
         '<text x="48" y="82" fill="#526b7d" font-family="sans-serif" font-size="16">15 satellite-days · 96 precise SP3 positions per case · median distance in km</text>',
         '<rect x="48" y="110" width="944" height="455" rx="16" fill="white" stroke="#dce4ec"/>']
for km in range(0, 11, 2):
    y = bottom - km / ymax * (bottom - top)
    parts.append(f'<line x1="{left}" y1="{y:.1f}" x2="950" y2="{y:.1f}" stroke="#e1e9ef"/>')
    parts.append(f'<text x="{left-12}" y="{y+5:.1f}" text-anchor="end" fill="#506578" font-family="sans-serif" font-size="14">{km}</text>')
for index, day in enumerate(days):
    center = 180 + index * 170
    parts.append(f'<text x="{center}" y="{bottom+31}" text-anchor="middle" fill="#304d62" font-family="sans-serif" font-size="15">{day[5:]}</text>')
    for offset, prn in enumerate(prns):
        case = next(case for case in cases if case["gps_date"] == day and case["prn"] == prn)
        height = case["median_m"] / 1000 / ymax * (bottom - top)
        x = center - 48 + offset * 37
        y = bottom - height
        parts.append(f'<rect x="{x}" y="{y:.1f}" width="29" height="{height:.1f}" rx="3" fill="{colors[prn]}"/>')
for index, prn in enumerate(prns):
    x = 340 + index * 150
    parts.append(f'<rect x="{x}" y="{H-70}" width="16" height="16" fill="{colors[prn]}"/>')
    parts.append(f'<text x="{x+23}" y="{H-56}" fill="#324c60" font-family="sans-serif" font-size="15">GPS G{prn}</text>')
parts.extend(['<text x="50" y="574" fill="#627688" font-family="sans-serif" font-size="12">GPS dates in 2003 · SP3 IGS00 interpreted in ITRF2000 · TLE epoch chosen nearest 12:00 UTC</text>',
              '</svg>'])
FIGURE.write_text("\n".join(parts) + "\n")
print(f"Published {len(rows)} positions, {len(cases)} cases, {SUMMARY}, {FIGURE}")

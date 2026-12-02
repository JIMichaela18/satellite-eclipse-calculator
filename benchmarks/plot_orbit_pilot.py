"""Summarize and plot the pinned GPS BIIR-06 orbit pilot using only stdlib."""
import csv
import hashlib
import json
import math
import statistics
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[1]
CSV = ROOT / "benchmarks/results/orbit-igs12371.csv"
SUMMARY = ROOT / "benchmarks/results/orbit-igs12371-summary.json"
PLOT = ROOT / "benchmarks/results/orbit-igs12371.svg"

rows = list(csv.DictReader(CSV.open(newline="")))
assert len(rows) == 96
ages = [float(row["age_hours"]) for row in rows]
errors = [float(row["position_error_m"]) for row in rows]
assert all(math.isfinite(x) for x in ages + errors)
ordered = sorted(errors)
nearest_epoch_index = min(range(len(rows)), key=lambda i: abs(ages[i]))
summary = {
    "status": "measured_orbit_pilot_only",
    "comparison": "TLE/SGP4 via Orekit vs IGS final SP3 positions",
    "satellite": "GPS BIIR-06 / NORAD 26605 / historical PRN 14",
    "sp3_date_gps": "2003-09-22",
    "samples": len(rows),
    "cadence_seconds": 900,
    "tle_epoch_utc": "2003-09-22T12:36:19.352736Z",
    "reference_frame_assumption": "SP3 IGS00 interpreted as ITRF2000; confirm transformation before claiming metre-level accuracy",
    "time_scales": "SP3 GPS time parsed by Orekit; TLE uses UTC from pinned Orekit data",
    "source_sha256": {
        "sp3_plaintext": hashlib.sha256((ROOT / "benchmarks/fixtures/igs12371.sp3").read_bytes()).hexdigest(),
        "csv": hashlib.sha256(CSV.read_bytes()).hexdigest(),
    },
    "position_error_m": {
        "minimum": min(errors),
        "mean": statistics.mean(errors),
        "median": statistics.median(errors),
        "rmse": math.sqrt(statistics.mean(x * x for x in errors)),
        "p95_nearest_rank": ordered[math.ceil(0.95 * len(ordered)) - 1],
        "maximum": max(errors),
        "nearest_tle_epoch_sample": {
            "utc": rows[nearest_epoch_index]["utc"],
            "age_hours": ages[nearest_epoch_index],
            "error_m": errors[nearest_epoch_index],
        },
    },
    "eclipse_timing_error_seconds": None,
    "scope": "One satellite, one day. Quantifies an orbital difference only; does not validate eclipse boundaries.",
}
SUMMARY.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")

width, height = 900, 520
left, right, top, bottom = 85, 30, 65, 75
xmin, xmax = min(ages), max(ages)
ymin, ymax = 0.0, math.ceil(max(errors) / 1000) * 1000.0
sx = lambda x: left + (x - xmin) / (xmax - xmin) * (width - left - right)
sy = lambda y: height - bottom - y / ymax * (height - top - bottom)
points = " ".join(f"{sx(x):.1f},{sy(y):.1f}" for x, y in zip(ages, errors))
parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-label="Écart orbital TLE contre IGS SP3">',
         '<rect width="100%" height="100%" fill="white"/>',
         '<text x="450" y="33" text-anchor="middle" font-size="20" font-family="sans-serif">GPS BIIR-06 : écart TLE–IGS, 22 septembre 2003</text>']
for km in range(0, int(ymax / 1000) + 1, 2):
    y = sy(km * 1000)
    parts.extend([f'<line x1="{left}" y1="{y:.1f}" x2="{width-right}" y2="{y:.1f}" stroke="#dde3ea"/>',
                  f'<text x="{left-12}" y="{y+4:.1f}" text-anchor="end" font-size="13" font-family="sans-serif">{km}</text>'])
for hour in [-12, -6, 0, 6, 12]:
    if xmin <= hour <= xmax:
        x = sx(hour)
        parts.extend([f'<line x1="{x:.1f}" y1="{top}" x2="{x:.1f}" y2="{height-bottom}" stroke="#eef1f4"/>',
                      f'<text x="{x:.1f}" y="{height-bottom+24}" text-anchor="middle" font-size="13" font-family="sans-serif">{hour}</text>'])
if xmin < 0 < xmax:
    x = sx(0)
    parts.append(f'<line x1="{x:.1f}" y1="{top}" x2="{x:.1f}" y2="{height-bottom}" stroke="#cf4d31" stroke-dasharray="5,5"/>')
parts.extend([f'<polyline points="{points}" fill="none" stroke="#1c65a5" stroke-width="2.5"/>',
              f'<text x="450" y="{height-18}" text-anchor="middle" font-size="15" font-family="sans-serif">Heures depuis l’époque du TLE</text>',
              f'<text transform="translate(23,{height/2}) rotate(-90)" text-anchor="middle" font-size="15" font-family="sans-serif">Écart de position (km)</text>',
              f'<text x="{width-right}" y="52" text-anchor="end" font-size="12" font-family="sans-serif">96 échantillons ; SP3 IGS00 ≈ ITRF2000</text>',
              '</svg>'])
PLOT.write_text("\n".join(parts) + "\n")
print(SUMMARY)
print(PLOT)

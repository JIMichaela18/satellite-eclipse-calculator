"""Publish the Orekit versus Vallado/python-sgp4 TEME comparison."""

import csv
import hashlib
import json
import math
import shutil
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = json.loads((ROOT / "benchmarks/sgp4-reference.json").read_text())
SOURCE = ROOT / "target/benchmark-sgp4-teme.csv"
RESULT = ROOT / "benchmarks/results/sgp4-orekit-comparison.csv"
SUMMARY = ROOT / "benchmarks/results/sgp4-orekit-summary.json"
FIGURE = ROOT / "benchmarks/results/sgp4-orekit-offsets.svg"


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


assert sha256(ROOT / MANIFEST["reference_csv"]) == MANIFEST["reference_csv_sha256"]
assert sha256(ROOT / MANIFEST["tle_fixture"]) == MANIFEST["tle_fixture_sha256"]
shutil.copyfile(SOURCE, RESULT)
rows = list(csv.DictReader(RESULT.open(newline="")))
assert len(rows) == 75
offsets = MANIFEST["offset_minutes"]
prns = ("14", "16", "28")
assert {(row["gps_date"], row["prn"], int(row["offset_minutes"])) for row in rows} == {
    (day, prn, offset)
    for day in ("2003-09-22", "2003-09-23", "2003-09-24", "2003-09-25", "2003-09-26")
    for prn in prns for offset in offsets}


def stats(items, column):
    values = sorted(float(row[column]) for row in items)
    assert values and all(math.isfinite(value) and value >= 0 for value in values)
    return {
        "samples": len(values),
        "minimum": values[0],
        "mean": statistics.mean(values),
        "median": statistics.median(values),
        "rmse": math.sqrt(statistics.mean(value * value for value in values)),
        "p95_nearest_rank": values[math.ceil(0.95 * len(values)) - 1],
        "maximum": values[-1],
    }


summary = {
    "status": "measured_implementation_agreement_not_physical_accuracy",
    "comparison": "Orekit 11.3.3 TLE propagator vs python-sgp4 2.27 Vallado C++ backend",
    "frame": "TEME",
    "sample_design": "15 TLEs (3 satellites x 5 days), each at -12, -6, 0, +6 and +12 hours from its UTC epoch",
    "gravity_constants": "WGS72",
    "source_manifest": "benchmarks/sgp4-reference.json",
    "source_sha256": {"python_sgp4_reference_csv": MANIFEST["reference_csv_sha256"],
                      "comparison_csv": sha256(RESULT)},
    "numerical_agreement_guard": {"maximum_position_m_less_than": 0.1,
                                  "maximum_velocity_m_s_less_than": 0.001},
    "position_difference_m": stats(rows, "position_error_m"),
    "velocity_difference_m_s": stats(rows, "velocity_error_m_s"),
    "by_offset": [
        {"offset_minutes": offset,
         "position_difference_m": stats([row for row in rows if int(row["offset_minutes"]) == offset], "position_error_m"),
         "velocity_difference_m_s": stats([row for row in rows if int(row["offset_minutes"]) == offset], "velocity_error_m_s")}
        for offset in offsets],
    "by_satellite": {
        prn: {"position_difference_m": stats([row for row in rows if row["prn"] == prn], "position_error_m"),
              "velocity_difference_m_s": stats([row for row in rows if row["prn"] == prn], "velocity_error_m_s")}
        for prn in prns},
    "interpretation": "Agreement between two implementations of the same SGP4/SDP4 theory checks software consistency. It cannot establish physical orbit or eclipse-timing accuracy; compare with IGS and independent event times for those questions."
}
SUMMARY.write_text(json.dumps(summary, indent=2) + "\n")

W, H = 1060, 620
left, right = 95, 975
top1, bottom1 = 150, 320
top2, bottom2 = 390, 545
sx = lambda offset: left + (offset + 720) / 1440 * (right - left)


def sy(value, maximum, top, bottom):
    return bottom - value / maximum * (bottom - top)


parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" aria-labelledby="title desc">',
         '<title id="title">Orekit versus Vallado SGP4/SDP4 differences around the TLE epoch</title>',
         '<desc id="desc">For each of 15 TLEs, positions and velocities are compared in TEME at five offsets from minus 12 to plus 12 hours. The plotted median and maximum numerical differences are in micrometres and nanometres per second. These are not physical orbit or eclipse timing errors.</desc>',
         '<rect width="100%" height="100%" fill="#f5f8fc"/>',
         '<text x="45" y="46" fill="#173047" font-family="sans-serif" font-size="27" font-weight="700">Two SGP4 implementations agree numerically</text>',
         '<text x="45" y="76" fill="#526b7d" font-family="sans-serif" font-size="16">15 historical GPS TLEs · 75 TEME state comparisons · WGS72</text>',
         '<rect x="48" y="108" width="965" height="470" rx="16" fill="white" stroke="#dce4ec"/>',
         '<text x="95" y="136" fill="#25455a" font-family="sans-serif" font-size="16" font-weight="700">Position difference (µm)</text>',
         '<text x="95" y="374" fill="#25455a" font-family="sans-serif" font-size="16" font-weight="700">Velocity difference (nm/s)</text>']

for top, bottom, maximum in ((top1, bottom1, 12), (top2, bottom2, 2.5)):
    for fraction in (0, 0.5, 1):
        value = maximum * fraction
        y = sy(value, maximum, top, bottom)
        parts.append(f'<line x1="{left}" y1="{y:.1f}" x2="{right}" y2="{y:.1f}" stroke="#dfe8ef"/>')
        parts.append(f'<text x="{left-12}" y="{y+5:.1f}" text-anchor="end" fill="#526b7d" font-family="sans-serif" font-size="13">{value:g}</text>')

for index, (column, factor, top, bottom, maximum) in enumerate((
        ("position_error_m", 1e6, top1, bottom1, 12),
        ("velocity_error_m_s", 1e9, top2, bottom2, 2.5))):
    for label, reducer, color in (("median", statistics.median, "#2474ac"), ("maximum", max, "#d16c44")):
        points = []
        for offset in offsets:
            values = [float(row[column]) * factor for row in rows if int(row["offset_minutes"]) == offset]
            points.append((sx(offset), sy(reducer(values), maximum, top, bottom)))
        coords = " ".join(f"{x:.1f},{y:.1f}" for x, y in points)
        parts.append(f'<polyline points="{coords}" fill="none" stroke="{color}" stroke-width="3"/>')
        for x, y in points:
            parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="4" fill="{color}"/>')

for offset in offsets:
    x = sx(offset)
    parts.append(f'<text x="{x:.1f}" y="{bottom2+29}" text-anchor="middle" fill="#344e62" font-family="sans-serif" font-size="14">{offset // 60:+d} h</text>')
parts.extend(['<line x1="710" y1="132" x2="750" y2="132" stroke="#2474ac" stroke-width="3"/><text x="758" y="137" fill="#344e62" font-family="sans-serif" font-size="14">Median</text>',
              '<line x1="840" y1="132" x2="880" y2="132" stroke="#d16c44" stroke-width="3"/><text x="888" y="137" fill="#344e62" font-family="sans-serif" font-size="14">Maximum</text>',
              '<text x="48" y="601" fill="#627688" font-family="sans-serif" font-size="13">Numerical implementation agreement only; physical orbit differences versus IGS are kilometres.</text>',
              '</svg>'])
FIGURE.write_text("\n".join(parts) + "\n")
print(f"Published {len(rows)} comparisons, {SUMMARY}, {FIGURE}")

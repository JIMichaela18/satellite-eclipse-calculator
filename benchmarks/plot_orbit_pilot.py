"""Summarize and plot the pinned GPS BIIR-06 orbit pilot using only stdlib."""
import csv
import hashlib
import json
import math
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CSV = ROOT / "benchmarks/results/orbit-igs12371.csv"
SUMMARY = ROOT / "benchmarks/results/orbit-igs12371-summary.json"
PLOT = ROOT / "benchmarks/results/orbit-igs12371.svg"
CDF_PLOT = ROOT / "benchmarks/results/orbit-igs12371-cdf.svg"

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
    "reference_frame_assumption": "IGS00 aligned to ITRF2000 for GPS week 1237; interpreted using Orekit ITRF2000 for kilometre-scale comparison; centimetre-level mapping not assessed",
    "reference_frame_source": "https://www.acc.igs.org/igs-frames.html",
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

# One explanatory figure: inputs and geometry on the left, measured curve on the right.
width, height = 1220, 770
plot_left, plot_right, plot_top, plot_bottom = 455, 1160, 185, 555
xmin, xmax = min(ages), max(ages)
ymax_km = math.ceil(max(errors) / 1000)
sx = lambda x: plot_left + (x - xmin) / (xmax - xmin) * (plot_right - plot_left)
sy = lambda km: plot_bottom - km / ymax_km * (plot_bottom - plot_top)
points = " ".join(f"{sx(x):.1f},{sy(y / 1000):.1f}" for x, y in zip(ages, errors))
median_km = summary["position_error_m"]["median"] / 1000
p95_km = summary["position_error_m"]["p95_nearest_rank"] / 1000
parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-labelledby="title desc">',
    '<title id="title">TLE and IGS orbit comparison, GPS BIIR-06</title>',
    '<desc id="desc">Two position sources are compared at the same time. The measured position differences range from two to eight kilometers over 96 samples on 22 September 2003. Eclipse times have not been measured.</desc>',
    '<defs><linearGradient id="earth" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#46b3c8"/><stop offset="1" stop-color="#105b8a"/></linearGradient><marker id="arrow" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0 0 L10 5 L0 10 Z" fill="#526579"/></marker></defs>',
    '<rect width="1220" height="770" fill="#f5f8fc"/>',
    '<text x="40" y="46" fill="#12263a" font-family="sans-serif" font-size="29" font-weight="700">Two orbits, compared at the same time</text>',
    '<text x="40" y="78" fill="#536779" font-family="sans-serif" font-size="17">GPS BIIR-06 · 22 September 2003 · 96 positions at 15-minute intervals</text>',
    '<rect x="28" y="112" width="390" height="505" rx="18" fill="white" stroke="#d8e2eb"/>',
    '<text x="50" y="153" fill="#17354e" font-family="sans-serif" font-size="19" font-weight="700">What the curve measures</text>',
    '<rect x="48" y="174" width="155" height="44" rx="10" fill="#e6f0fc"/><text x="126" y="202" text-anchor="middle" fill="#14588d" font-family="sans-serif" font-size="15" font-weight="700">TLE → SGP4</text>',
    '<rect x="218" y="174" width="170" height="44" rx="10" fill="#e7f4ed"/><text x="303" y="202" text-anchor="middle" fill="#1d6b51" font-family="sans-serif" font-size="15" font-weight="700">IGS → precise SP3</text>',
    '<ellipse cx="217" cy="365" rx="143" ry="104" fill="none" stroke="#c5d5e1" stroke-width="2" stroke-dasharray="6 6"/>',
    '<circle cx="217" cy="365" r="68" fill="url(#earth)"/><path d="M180 333 Q211 320 241 339 Q255 359 229 369 Q198 384 181 366Z" fill="#59b995" opacity=".8"/>',
    '<text x="217" y="374" text-anchor="middle" fill="white" font-family="sans-serif" font-size="17" font-weight="700">Earth</text>',
    '<circle cx="334" cy="303" r="10" fill="#2a7bbb" stroke="white" stroke-width="3"/>',
    '<circle cx="347" cy="292" r="10" fill="#27865d" stroke="white" stroke-width="3"/>',
    '<line x1="334" y1="303" x2="347" y2="292" stroke="#da703a" stroke-width="3"/>',
    '<text x="64" y="485" fill="#355367" font-family="sans-serif" font-size="15">Difference = distance between</text>',
    '<text x="64" y="507" fill="#355367" font-family="sans-serif" font-size="15">positions at each instant.</text>',
    '<text x="64" y="556" fill="#7b4b2e" font-family="sans-serif" font-size="14">Separation enlarged for clarity.</text>',
    '<text x="64" y="578" fill="#7b4b2e" font-family="sans-serif" font-size="14">Drawing is not to scale.</text>',
    '<rect x="438" y="112" width="750" height="505" rx="18" fill="white" stroke="#d8e2eb"/>',
    '<text x="458" y="151" fill="#17354e" font-family="sans-serif" font-size="19" font-weight="700">Position difference vs TLE age</text>',
    '<text x="458" y="173" fill="#627688" font-family="sans-serif" font-size="13">Vertical: TLE–IGS distance in km · Horizontal: hours from TLE epoch</text>']
for km in range(0, ymax_km + 1, 2):
    y = sy(km)
    parts.extend([f'<line x1="{plot_left}" y1="{y:.1f}" x2="{plot_right}" y2="{y:.1f}" stroke="#e1e8ef"/>',
                  f'<text x="{plot_left-13}" y="{y+5:.1f}" text-anchor="end" fill="#526579" font-family="sans-serif" font-size="14">{km}</text>'])
for hour in [-12, -6, 0, 6]:
    x = sx(hour)
    parts.append(f'<text x="{x:.1f}" y="{plot_bottom+26}" text-anchor="middle" fill="#526579" font-family="sans-serif" font-size="14">{hour:+d} h</text>')
parts.append(f'<line x1="{sx(0):.1f}" y1="{plot_top}" x2="{sx(0):.1f}" y2="{plot_bottom}" stroke="#c46641" stroke-width="2" stroke-dasharray="5 5"/>')
parts.append(f'<text x="{sx(0)+7:.1f}" y="{plot_top+17}" fill="#a8492b" font-family="sans-serif" font-size="13">TLE epoch</text>')
parts.append(f'<line x1="{plot_left}" y1="{sy(median_km):.1f}" x2="{plot_right}" y2="{sy(median_km):.1f}" stroke="#9466af" stroke-dasharray="4 5"/>')
parts.append(f'<polyline points="{points}" fill="none" stroke="#1c65a5" stroke-width="3"/>')
for x, y in zip(ages[::6], errors[::6]):
    parts.append(f'<circle cx="{sx(x):.1f}" cy="{sy(y/1000):.1f}" r="3" fill="#1c65a5"/>')
parts.extend(['<rect x="42" y="642" width="356" height="80" rx="13" fill="#eaf2fa"/>',
              '<text x="60" y="669" fill="#294358" font-family="sans-serif" font-size="14">This pilot measures orbital positions.</text>',
              '<text x="60" y="693" fill="#294358" font-family="sans-serif" font-size="14">Eclipse timings still need validation.</text>'])
for x, label, value, color in [(430, "MEDIAN", f"{median_km:.2f} km", "#76539a"),
                               (680, "P95", f"{p95_km:.2f} km", "#1c65a5"),
                               (930, "MAXIMUM", f"{max(errors)/1000:.2f} km", "#c35f3a")]:
    parts.extend([f'<rect x="{x}" y="642" width="228" height="80" rx="13" fill="white" stroke="#d8e2eb"/>',
                  f'<text x="{x+18}" y="670" fill="#627688" font-family="sans-serif" font-size="13" font-weight="700">{label}</text>',
                  f'<text x="{x+18}" y="703" fill="{color}" font-family="sans-serif" font-size="28" font-weight="700">{value}</text>'])
parts.append('</svg>')
PLOT.write_text("\n".join(parts) + "\n")
print(SUMMARY)
print(PLOT)

# The empirical CDF shows how many of the 96 comparisons fall below each error.
width, height = 1120, 670
left, right, top, bottom = 115, 1000, 150, 545
xmax = math.ceil(max(errors) / 1000)
cx = lambda km: left + km / xmax * (right - left)
cy = lambda percent: bottom - percent / 100 * (bottom - top)
path = [f"M {cx(0):.1f} {cy(0):.1f}"]
for index, error in enumerate(ordered, start=1):
    x = cx(error / 1000)
    path.append(f"H {x:.1f} V {cy(index / len(ordered) * 100):.1f}")
parts = [
    f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-labelledby="title desc">',
    '<title id="title">Distribution of TLE versus IGS orbit position errors</title>',
    '<desc id="desc">Empirical cumulative distribution of 96 measured orbital position differences. Median 3.44 km; 95th percentile 7.65 km. Eclipse timing has not been measured.</desc>',
    '<rect width="100%" height="100%" fill="#f5f8fc"/>',
    '<text x="52" y="52" fill="#152b40" font-family="sans-serif" font-size="29" font-weight="700">How often is the orbital difference below a given value?</text>',
    '<text x="52" y="84" fill="#596d80" font-family="sans-serif" font-size="17">GPS BIIR-06 · 22 September 2003 · 96 IGS comparison points</text>',
    '<rect x="48" y="112" width="1024" height="493" rx="18" fill="white" stroke="#d8e2eb"/>',
]
for percent in range(0, 101, 20):
    y = cy(percent)
    parts.append(f'<line x1="{left}" y1="{y:.1f}" x2="{right}" y2="{y:.1f}" stroke="#dfe7ef"/>')
    parts.append(f'<text x="{left-17}" y="{y+5:.1f}" text-anchor="end" fill="#536779" font-family="sans-serif" font-size="14">{percent}%</text>')
for km in range(0, xmax + 1, 2):
    x = cx(km)
    parts.append(f'<text x="{x:.1f}" y="{bottom+28}" text-anchor="middle" fill="#536779" font-family="sans-serif" font-size="14">{km}</text>')
for error_km, label, color in [(median_km, f"Median {median_km:.2f} km", "#76539a"), (p95_km, f"P95 {p95_km:.2f} km", "#c35f3a")]:
    x = cx(error_km)
    parts.append(f'<line x1="{x:.1f}" y1="{top}" x2="{x:.1f}" y2="{bottom}" stroke="{color}" stroke-width="2" stroke-dasharray="6 5"/>')
    parts.append(f'<text x="{x+8:.1f}" y="{top+23 if label.startswith("Median") else top+48}" fill="{color}" font-family="sans-serif" font-size="15" font-weight="700">{label}</text>')
parts.append(f'<path d="{" ".join(path)}" fill="none" stroke="#1c65a5" stroke-width="3"/>')
parts.extend([
    f'<text x="{(left+right)/2:.1f}" y="{bottom+65}" text-anchor="middle" fill="#334c62" font-family="sans-serif" font-size="16">TLE–IGS position difference (km)</text>',
    '<text x="52" y="644" fill="#596d80" font-family="sans-serif" font-size="14">Orbit position differences on one day; these are not eclipse timing errors.</text>',
    '</svg>',
])
CDF_PLOT.write_text("\n".join(parts) + "\n")
print(CDF_PLOT)

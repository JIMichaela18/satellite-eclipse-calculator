"""Check that published benchmark data still matches fresh Maven test output.

This check uses only the Python standard library and does not edit tracked files.
Small numeric tolerances allow Java's floating-point results to differ across CPUs.
"""

import csv
import hashlib
import json
import math
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def read_csv(path):
    with path.open(newline="") as stream:
        reader = csv.DictReader(stream)
        return reader.fieldnames, list(reader)


def compare_csv(published_path, fresh_path, expected_rows, exact_fields, tolerances):
    fields, published = read_csv(published_path)
    fresh_fields, fresh = read_csv(fresh_path)
    require(fields == fresh_fields, f"CSV columns differ: {published_path}")
    require(len(published) == len(fresh) == expected_rows,
            f"CSV row count differs: {published_path}")
    for index, (saved, computed) in enumerate(zip(published, fresh), start=2):
        for field in fields:
            if field in exact_fields:
                require(saved[field] == computed[field],
                        f"{published_path}:{index} {field} differs")
            else:
                a, b = float(saved[field]), float(computed[field])
                require(math.isfinite(a) and math.isfinite(b),
                        f"{published_path}:{index} {field} is not finite")
                tolerance = tolerances.get(field, tolerances["default"])
                require(abs(a - b) <= tolerance,
                        f"{published_path}:{index} {field} differs by {abs(a-b):.6g} > {tolerance}")
    return published


def check_summary(summary_path, csv_path, rows, value_field, metric_key, suffix,
                  hash_section, hash_key, metric_tolerance=1e-9):
    summary = json.loads(summary_path.read_text())
    require(summary[hash_section][hash_key] == sha256(csv_path),
            f"Recorded CSV checksum differs: {summary_path}")
    values = sorted(float(row[value_field]) for row in rows)
    metrics = summary[metric_key]
    require(metrics.get("samples", summary.get("samples")) == len(rows),
            f"Sample count differs: {summary_path}")
    expected = {
        "minimum": values[0],
        "mean": statistics.mean(values),
        "median": statistics.median(values),
        "rmse": math.sqrt(statistics.mean(value * value for value in values)),
        "p95_nearest_rank": values[math.ceil(0.95 * len(values)) - 1],
        "maximum": values[-1],
    }
    for name, value in expected.items():
        key = name + suffix
        require(math.isclose(metrics[key], value, rel_tol=0, abs_tol=metric_tolerance),
                f"Stale {key} in {summary_path}")


def result_path(name):
    return ROOT / "benchmarks/results" / name


cases = [
    {
        "published": result_path("orbit-igs12371.csv"),
        "fresh": ROOT / "target/benchmark-orbit-igs12371.csv",
        "summary": result_path("orbit-igs12371-summary.json"),
        "rows": 96,
        "exact": {"utc"},
        "tolerances": {"default": 0.02, "age_hours": 1e-6},
        "value": "position_error_m", "metric": "position_error_m", "suffix": "",
        "hash_section": "source_sha256", "hash_key": "csv",
    },
    {
        "published": result_path("orbit-cohort.csv"),
        "fresh": ROOT / "target/benchmark-orbit-cohort.csv",
        "summary": result_path("orbit-cohort-summary.json"),
        "rows": 1440,
        "exact": {"gps_date", "prn", "norad_id", "tle_epoch_utc", "utc"},
        "tolerances": {"default": 0.02, "age_hours": 1e-6},
        "value": "position_error_m", "metric": "position_error", "suffix": "_m",
        "hash_section": "sources", "hash_key": "csv_sha256",
    },
    {
        "published": result_path("sgp4-orekit-comparison.csv"),
        "fresh": ROOT / "target/benchmark-sgp4-teme.csv",
        "summary": result_path("sgp4-orekit-summary.json"),
        "rows": 75,
        "exact": {"gps_date", "prn", "norad_id", "offset_minutes"},
        "tolerances": {"default": 5e-5, "velocity_error_m_s": 1e-7,
                       "delta_vx_m_s": 1e-7, "delta_vy_m_s": 1e-7, "delta_vz_m_s": 1e-7},
        "value": "position_error_m", "metric": "position_difference_m", "suffix": "",
        "hash_section": "source_sha256", "hash_key": "comparison_csv",
    },
]

for case in cases:
    rows = compare_csv(case["published"], case["fresh"], case["rows"],
                       case["exact"], case["tolerances"])
    check_summary(case["summary"], case["published"], rows, case["value"],
                  case["metric"], case["suffix"], case["hash_section"],
                  case["hash_key"])
    if case["metric"] == "position_difference_m":
        check_summary(case["summary"], case["published"], rows,
                      "velocity_error_m_s", "velocity_difference_m_s", "",
                      case["hash_section"], case["hash_key"], 1e-15)
    print(f"Verified {len(rows)} rows: {case['published'].name}")

manifest = json.loads((ROOT / "benchmarks/orbit-cohort-sources.json").read_text())
for item in manifest["sp3"]:
    fixture = ROOT / "benchmarks/fixtures" / item["file"]
    require(sha256(fixture) == item["plaintext_sha256"], f"SP3 checksum differs: {fixture}")

reference = json.loads((ROOT / "benchmarks/sgp4-reference.json").read_text())
for path_key, hash_key in (("tle_fixture", "tle_fixture_sha256"),
                           ("reference_csv", "reference_csv_sha256")):
    fixture = ROOT / reference[path_key]
    require(sha256(fixture) == reference[hash_key], f"Reference checksum differs: {fixture}")
print("Verified five SP3 fixtures, TLE cohort and Vallado reference checksums")

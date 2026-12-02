"""Select the closest valid historical TLE to 12:00 UTC on each benchmark day.

Download the three CelesTrak legacy ZIP archives listed in orbit-cohort-sources.json
and pass their containing directory with --archive-dir. This script uses no packages.
"""

import argparse
import csv
import datetime as dt
import hashlib
import json
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCES = ROOT / "benchmarks/orbit-cohort-sources.json"
OUTPUT = ROOT / "benchmarks/fixtures/orbit-cohort-tles.tsv"


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def valid(line):
    return (len(line) == 69 and line[-1].isdigit()
            and (sum(int(char) for char in line[:-1] if char.isdigit())
                 + line[:-1].count("-")) % 10 == int(line[-1]))


def epoch_utc(line):
    yy = int(line[18:20])
    year = 1900 + yy if yy >= 57 else 2000 + yy
    return (dt.datetime(year, 1, 1, tzinfo=dt.timezone.utc)
            + dt.timedelta(days=float(line[20:32]) - 1))


def candidates(path, norad):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        assert len(names) == 1, names
        lines = archive.read(names[0]).decode("ascii").splitlines()
    assert len(lines) % 2 == 0
    result = []
    for first, second in zip(lines[::2], lines[1::2]):
        if (valid(first) and valid(second) and first.startswith("1 ")
                and second.startswith("2 ") and first[2:7] == second[2:7]
                and int(first[2:7]) == norad):
            result.append((epoch_utc(first), first, second))
    assert result, (path, norad)
    return result


def main():
    argp = argparse.ArgumentParser(description=__doc__)
    argp.add_argument("--archive-dir", type=Path, required=True)
    args = argp.parse_args()
    config = json.loads(SOURCES.read_text())
    rows = []
    for sat in config["satellites"]:
        archive = args.archive_dir / sat["archive_filename"]
        assert sha256(archive) == sat["archive_sha256"], archive
        pairs = candidates(archive, sat["norad_id"])
        assert len(pairs) == sat["valid_tle_pairs"], archive
        for day in config["dates_gps"]:
            target = dt.datetime.fromisoformat(day + "T12:00:00+00:00")
            epoch, first, second = min(pairs, key=lambda pair: (abs(pair[0] - target), pair[0]))
            assert abs((epoch - target).total_seconds()) < 14 * 86400
            rows.append((day, sat["prn"], sat["norad_id"], epoch.isoformat(), first, second))
    rows.sort()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with OUTPUT.open("w", newline="") as stream:
        writer = csv.writer(stream, dialect="excel-tab", lineterminator="\n")
        writer.writerow(("gps_date", "prn", "norad_id", "tle_epoch_utc", "tle_line_1", "tle_line_2"))
        writer.writerows(rows)
    print(f"Selected {len(rows)} satellite-days into {OUTPUT}")


if __name__ == "__main__":
    main()

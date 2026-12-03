# Satellite Eclipse Calculator

**Language:** [English](README.en.md) · [Français](README.md)

**Help wanted:** [Open scientific validation tasks](https://github.com/MdialloC19/satellite-eclipse-calculator/issues?q=is%3Aissue+is%3Aopen+label%3A%22help+wanted%22) · [Contribution guide](CONTRIBUTING.md)

A Java 17 and Spring Boot service that computes when a satellite enters and leaves **Earth's umbra** using a two-line element set (TLE) and Orekit. It can supply eclipse intervals to a satellite battery simulation. The service reports the portion of each eclipse inside the requested time window.

![Sun, Earth, the satellite orbit, and the umbra and penumbra; schematic, not to scale](benchmarks/figures/eclipses-schema.svg)

*The diagram explains the geometry. The API currently reports the **umbra**; penumbra is shown for context and is not included in its response.*

## Run locally

You need Java 17. The Maven wrapper is included; its first run may download Maven and dependencies. From the repository root:

```bash
git clone https://github.com/MdialloC19/satellite-eclipse-calculator.git
cd satellite-eclipse-calculator
./mvnw -B -ntp verify
./mvnw spring-boot:run
```

The API listens on port `8081` under `/satellite-eclipse`. To run the bundled example instead of the server, use `./mvnw spring-boot:run -Dspring-boot.run.profiles=example`.

For API usage and testing instructions, see the [English API Testing Guide](docs/api_test_guide.en.md), which includes request and response examples, error scenarios, and examples using cURL, PowerShell, Python, JavaScript, and Postman.

The default Orekit data path is relative to the **current working directory**. When starting the packaged JAR elsewhere, set an absolute path:

```bash
OREKIT_DATA_PATH=/absolute/path/to/orekit-data-master \
  java -jar target/satellite-eclipse-calculator-0.0.1-SNAPSHOT.jar
```

## Calculate eclipses

`POST /satellite-eclipse/api/eclipse/calculate` accepts a TLE and a UTC time window. This frozen ISS example stays close to the TLE's epoch in March 2022:

```bash
curl --fail-with-body -sS http://localhost:8081/satellite-eclipse/api/eclipse/calculate \
  -H 'Content-Type: application/json' \
  --data-binary @- <<'JSON'
{
  "tle": {
    "satelliteName": "Historical ISS example",
    "line1": "1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9991",
    "line2": "2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334477"
  },
  "startDate": "2022-03-26T00:00:00Z",
  "endDate": "2022-03-26T04:00:00Z",
  "stepInSeconds": 60
}
JSON
```

With the committed data snapshot, the packaged JAR returned:

```json
[
  {
    "entryTime": "2022-03-26T00:45:23.638Z",
    "exitTime": "2022-03-26T01:20:30.989Z",
    "durationMinutes": 35.12251666666667,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2022-03-26T02:18:21.142Z",
    "exitTime": "2022-03-26T02:53:27.376Z",
    "durationMinutes": 35.103899999999996,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2022-03-26T03:51:18.666Z",
    "exitTime": "2022-03-26T04:00:00Z",
    "durationMinutes": 8.688899999999999,
    "eclipseType": "umbra"
  }
]
```

The last interval ends at the requested `endDate`: that is a **clipped window boundary**, not necessarily the physical shadow exit. An interval already in progress at `startDate` is clipped in the same way. `durationMinutes` describes only the returned portion and retains fractional seconds.

### Input rules and limits

The service validates requests before propagation, including when called directly from Java:

- `tle`, `startDate`, and `endDate` are required. Both TLE lines must be 69 characters long, have valid checksums, and identify the same satellite. Basic orbital fields are checked: positive mean motion, inclination from 0 to 180 degrees, and eccentricity from 0 inclusive to 1 exclusive.
- Dates must be ISO 8601 instant strings with `startDate` before `endDate`. Numeric timestamps and explicit `23:59:60` labels are rejected because `java.time.Instant` does not preserve that label. A window that crosses a leap second is supported and timed with Orekit.
- `stepInSeconds` must be a positive JSON integer. If omitted it defaults to `60`; `null`, decimals, and strings are rejected. This is a fixed-step sampling setting and a resource-budget input. It **does not set the event detector's timing accuracy**.
- `satelliteName` is optional and limited to 128 characters without control characters.

| Spring property | Environment variable | Default |
| --- | --- | ---: |
| `eclipse.limits.max-duration-days` | `ECLIPSE_MAX_DURATION_DAYS` | 7 |
| `eclipse.limits.max-samples` | `ECLIPSE_MAX_SAMPLES` | 100,000 |
| `eclipse.limits.max-tle-offset-days` | `ECLIPSE_MAX_TLE_OFFSET_DAYS` | 14 |

All three limits must be positive integers or startup fails. Duration is measured in SI seconds, including leap seconds. The sample budget counts `ceil(duration_seconds / stepInSeconds) + 1` points, including the first point. Both ends of the window must be within 14 × 24 hours of the TLE epoch by default. **That limit is an API policy, not a guarantee of orbital accuracy for 14 days.** Historical TLEs can be used for historical windows near their epochs.

Invalid JSON, invalid TLEs, exceeded limits, and unsupported dates return HTTP `400` with a public `error` field. Internal failures return HTTP `500` with a generic error and a `requestId` for server logs; internal paths and stack traces are not sent to clients. Public error text is currently in French.

## Orekit data and coverage

The repository includes the Orekit data needed by this service: `tai-utc.dat` for time scales, `finals2000A.all` for Earth orientation, `itrf-versions.conf` for ITRF definitions, and the existing JPL `lnxp1990.430` solar ephemeris. The [data manifest](orekit-data-manifest.json) records official sources, retrieval information, byte counts, and SHA-256 checksums. The JPL binary is identified as retained legacy data rather than a newly downloaded file.

The IERS snapshot fetched on 2 December 2026 has observed UT1 values through 26 November 2026 and later predictions. Nutation corrections end sooner than the pole and UT1 predictions. The service therefore accepts requests only from **1973-01-02T00:00:00Z through 2027-02-15T00:00:00Z, inclusive**, subject also to solar ephemeris availability. The last bound is **midnight at the start of 15 February**, not the whole day.

Orekit 11 can load trailing IERS rows with missing corrections as zeros. The loader rejects incomplete rows as coverage and removes them from the Earth-frame histories so they cannot influence interpolation near the boundary. It also checks daily continuity and the presence of the ITRF configuration. Each request is checked against coverage and solar positions; out-of-range data produce a safe client error instead of a partial result. Missing, unreadable, or inconsistent data fail startup with details in server logs.

| Spring property | Environment variable | Default |
| --- | --- | --- |
| `orekit.data.path` | `OREKIT_DATA_PATH` | `orekit-data-master` |
| `orekit.data.validation-date` | `OREKIT_DATA_VALIDATION_DATE` | `2000-01-01T12:00:00Z` |

The validation date is a startup probe and must be covered by the selected dataset. It proves that representative data can be read, **not** that the dataset is current. To use another trusted Orekit dataset, preserve its official formats and `Earth-Orientation-Parameters/IAU-2000/finals2000A.all` layout, verify its provenance and checksums, set its path and a covered validation date, rerun the tests, and restart. Startup never downloads or fabricates data.

## Scientific validation

A comparison with [Vallado's implementation through `python-sgp4` 2.27](https://github.com/brandon-rhodes/python-sgp4) covers **75 TEME states** from 15 historical TLEs, at −12, −6, 0, +6 and +12 hours from each epoch. The maximum Orekit–Vallado difference is **0.000010578 m** in position and **0.000000001542 m/s** in velocity. This checks numerical agreement between SGP4/SDP4 implementations; **it does not measure real orbit or eclipse timing accuracy**. The [independent vectors](benchmarks/results/sgp4-teme-reference.csv), [per-case differences](benchmarks/results/sgp4-orekit-comparison.csv), and [summary](benchmarks/results/sgp4-orekit-summary.json) are retained.

![Orekit versus Vallado propagation difference by time from TLE epoch](benchmarks/results/sgp4-orekit-offsets.svg)

The software test suite covers HTTP errors, TLE and date validation, data coverage, complete and clipped eclipses, and startup failures. The **orbital** benchmark now covers **3 GPS satellites over 5 days** (22–26 September 2003): **1,440 positions** compared with IGS final SP3 orbits. The TLE–IGS differences have a **4.16 km median**, **9.20 km P95**, and **11.05 km maximum**. SP3 GPS timestamps are converted to UTC (13-second offset in 2003); the IGS00 frame was [aligned to ITRF2000 in this period](https://www.acc.igs.org/igs-frames.html). These are **position differences, not eclipse timing errors**. Centimetre-level frame agreement has not been evaluated.

![Daily median orbital position differences for three GPS satellites](benchmarks/results/orbit-cohort.svg)

The [cohort CSV](benchmarks/results/orbit-cohort.csv), [per-satellite and per-day summary](benchmarks/results/orbit-cohort-summary.json), and [source manifest](benchmarks/orbit-cohort-sources.json) document all 15 cases. The original G14 case on 22 September remains illustrated below: **3.44 km median**, **7.65 km P95**, and **7.83 km maximum** across 96 positions.

![Measured TLE–IGS position difference over time](benchmarks/results/orbit-igs12371.svg)

The second curve shows how the 96 differences are distributed. A value of 95% at 7.65 km means 95% of the sampled position differences are at or below that threshold; it does not mean 95% eclipse timing accuracy.

![Cumulative distribution of measured position differences](benchmarks/results/orbit-igs12371-cdf.svg)

The [scientific validation plan](docs/plan-validation-scientifique.md) specifies how to compare the same trajectory with NASA/JPL SPICE, then compare eclipse boundaries against precise orbits. **Independent entry/exit timing errors have not yet been measured.** The [reference manifest](benchmarks/reference-manifest.json), [pilot CSV](benchmarks/results/orbit-igs12371.csv), and its [summary](benchmarks/results/orbit-igs12371-summary.json) retain the first case.

Reproduce the comparisons from the repository root:

```bash
./mvnw -B -ntp -Dtest=Sgp4ImplementationBenchmarkTest test
python3 benchmarks/summarize_sgp4_comparison.py
./mvnw -B -ntp -Dtest=Sp3OrbitBenchmarkTest test
cp target/benchmark-orbit-igs12371.csv benchmarks/results/orbit-igs12371.csv
python3 benchmarks/plot_orbit_pilot.py
./mvnw -B -ntp -Dtest=Sp3OrbitCohortBenchmarkTest test
python3 benchmarks/summarize_orbit_cohort.py
```

## Integration and project status

A battery simulator can call the endpoint for a satellite and time window, then use the returned umbra intervals to set solar input during that window. Consumers should treat clipped endpoints as window boundaries and handle HTTP `400` before using a result. The application currently uses an in-memory H2 database and enables the H2 console; its deployment configuration needs review before production use.

For startup failures, check the server log for the missing UTC, EOP, ITRF, or JPL component and verify `OREKIT_DATA_PATH` and `OREKIT_DATA_VALIDATION_DATE`. See the [existing troubleshooting notes (French)](docs/erreurs_connues.md).

## Contributing — help wanted

We welcome help with [SP3 interpolation validation (#5)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/5) and [independent SPICE shadow-geometry validation (#6)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/6). The [eclipse-time comparison (#7)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/7) and [final statistical assessment (#8)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/8) follow those two foundations. Please comment on an issue before starting to coordinate scope. See [CONTRIBUTING.md](CONTRIBUTING.md) for setup, test commands, data requirements, and pull request guidance.

Original project code and documentation are licensed under [Apache-2.0](LICENSE). Third-party scientific data have separate source terms and attribution; see [DATA_SOURCES.md](DATA_SOURCES.md).

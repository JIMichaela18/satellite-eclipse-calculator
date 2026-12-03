# Contributing to Satellite Eclipse Calculator

Thank you for considering a contribution. The project needs help with its remaining scientific validation, especially [SP3 interpolation and its uncertainty](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/5) and an [independent SPICE shadow-geometry reference](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/6). The later [eclipse-time comparison](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/7) and [statistical report](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/8) depend on those results.

## Before starting

1. Read the issue and the [scientific validation plan](docs/plan-validation-scientifique.md). Comment on the issue with the small part you propose to take and any questions about its inputs or acceptance criteria. Maintainers can then coordinate overlapping work.
2. Keep a pull request focused on one verifiable result. A test, a documented data check, an interpolation experiment, and a SPICE comparison can be reviewed separately.
3. Use the existing historical fixtures. Do not commit credentials, private telemetry, unlicensed datasets, or large new binaries. Record the source URL, acquisition date, units, time scale, reference frame, and SHA-256 for any new public data. See [data provenance and rights](DATA_SOURCES.md).
4. If a method or threshold changes, explain why before reporting its results. Do not label orbital position differences as eclipse-time accuracy.

## Build and test

The project uses Java 17 and the included Maven wrapper. From the repository root:

```bash
./mvnw -B -ntp verify
python3 benchmarks/check_benchmark_artifacts.py
```

The second command checks the published benchmark CSVs against files freshly produced under `target/`; run it after Maven verification. If you change a fixture or benchmark, include the reproducible generation command, input provenance, and before/after metrics in the pull request. Python scripts use the standard library unless a script explicitly documents an additional dependency.

## Scientific changes

For numerical or physical results, include:

- The question, hypothesis, reference method, and conventions for UTC/GPS/ET, frame, units, and eclipse type.
- The cohort-selection rule, raw CSV or an openly accessible source, versioned configuration, and checksums.
- Tests for no event, multiple events, clipped window boundaries, and missing or out-of-coverage data when applicable.
- Effect sizes and uncertainty, not only a passing threshold; discuss discrepancies and limitations.

The [validation plan](docs/plan-validation-scientifique.md) records completed phases as **Validé** and keeps unfinished phases visible. Update that status only when the corresponding evidence is committed.

## Pull requests and review

Fork the repository, create a descriptive branch, and open a pull request against `main`. Link the issue, summarize the change and its limits, list the exact commands run, and attach compact tables or figures where useful. CI must pass. Review may request a smaller scope or an additional check; please keep the discussion on the issue or pull request so others can follow it.

Project code, scripts, documentation, and original figures are offered under Apache-2.0. Third-party input data and derived benchmark data have their own source terms and attribution requirements; see [DATA_SOURCES.md](DATA_SOURCES.md). By submitting a contribution, you confirm that you have the right to submit it under the applicable terms.

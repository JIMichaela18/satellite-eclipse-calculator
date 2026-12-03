# Data provenance, attribution, and rights

The [Apache-2.0 license](LICENSE) covers original project code, scripts, documentation, and project-created figures. It does **not** claim ownership of third-party input data or change their source terms. Historical TLE, SP3, Earth-orientation, time-scale, and ephemeris data in this repository are present to make the documented examples reproducible. Check the current source terms before redistributing them elsewhere.

| Data | Source and local record | Attribution and use |
|---|---|---|
| IGS final SP3 orbit products | [IGS products](https://igs.org/products/) and [cohort manifest](benchmarks/orbit-cohort-sources.json) | Attribute the International GNSS Service and contributing analysis centers under the [IGS terms](https://igs.org/wp-content/uploads/2020/09/IGS-Data-and-Product-Disclaimer-and-Terms-of-Use-200805.pdf). |
| Historical TLEs | [CelesTrak archive](https://celestrak.org/norad/archives/legacy/) and [cohort manifest](benchmarks/orbit-cohort-sources.json) | Preserve the source and acquisition record; check CelesTrak's current terms for further redistribution. |
| IERS Earth-orientation data | [IERS Data Center](https://datacenter.iers.org/eop.php) and [Orekit data manifest](orekit-data-manifest.json) | Preserve the IERS source and file version; check its current terms for further redistribution. |
| UTC–TAI history | [USNO source](https://maia.usno.navy.mil/ser7/tai-utc.dat) and [Orekit data manifest](orekit-data-manifest.json) | Preserve the source and file version; check its current terms for further redistribution. |
| ITRF configuration and JPL DE430 subset | [Orekit data project](https://gitlab.orekit.org/orekit/orekit-data), [NASA/JPL NAIF information](https://naif.jpl.nasa.gov/naif/rules.html), and [Orekit data manifest](orekit-data-manifest.json) | The JPL binary was retained from an older project commit. The project license is not a new license for these files. Check each originating source's applicable terms. |

For any new data contribution, add a manifest entry with an official source URL, retrieval date, checksum, unit and time-scale conventions, and a note on allowed sharing. If these rights are unclear, link to the public upstream source and provide a retrieval script rather than committing a copy.

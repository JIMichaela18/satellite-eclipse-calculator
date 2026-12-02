package com.satellite.eclipse.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.orekit.data.DataSource;
import org.orekit.files.sp3.SP3;
import org.orekit.files.sp3.SP3Parser;
import org.orekit.frames.ITRFVersion;
import org.orekit.gnss.TimeSystem;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.IERSConventions;

import com.satellite.eclipse.service.OrekitDataLoader;

/** Pinned orbit-only cohort: three historical GPS satellites over five IGS days. */
class Sp3OrbitCohortBenchmarkTest {

    @Test
    void compareHistoricalTlesWithIgsPositions() throws Exception {
        var loader = new OrekitDataLoader("orekit-data-master", "2003-09-24T12:00:00Z");
        loader.initialize();
        var context = loader.getDataContext();
        var utc = context.getTimeScales().getUTC();
        var gps = context.getTimeScales().getGPS();
        var terrestrial = context.getFrames().getITRF(ITRFVersion.ITRF_2000, IERSConventions.IERS_2010, false);
        var parser = new SP3Parser(Constants.WGS84_EARTH_MU, 8, name -> {
            if (!"IGS00".equals(name)) {
                throw new IllegalArgumentException("Unexpected SP3 frame: " + name);
            }
            return terrestrial;
        }, context.getTimeScales());

        // GPS was 13 seconds ahead of UTC in September 2003. Check both the
        // time-scale conversion and the actual epoch read from the SP3 file.
        var firstGpsMidnight = new AbsoluteDate(2003, 9, 22, 0, 0, 0.0, gps);
        var firstUtcInstant = new AbsoluteDate(2003, 9, 21, 23, 59, 47.0, utc);
        assertEquals(0.0, firstGpsMidnight.durationFrom(firstUtcInstant), 1.0e-9);

        var rows = Files.readAllLines(Path.of("benchmarks/fixtures/orbit-cohort-tles.tsv"));
        assertEquals(16, rows.size());
        assertEquals("gps_date\tprn\tnorad_id\ttle_epoch_utc\ttle_line_1\ttle_line_2", rows.get(0));
        List<String> csv = new ArrayList<>();
        csv.add("gps_date,prn,norad_id,tle_epoch_utc,utc,age_hours,position_error_m");
        String loadedDay = null;
        SP3 sp3 = null;
        for (String row : rows.subList(1, rows.size())) {
            String[] fields = row.split("\t", -1);
            assertEquals(6, fields.length);
            String day = fields[0];
            String prn = fields[1];
            int norad = Integer.parseInt(fields[2]);
            if (!day.equals(loadedDay)) {
                int dayOfMonth = Integer.parseInt(day.substring(8));
                Path input = Path.of("benchmarks/fixtures/igs1237" + (dayOfMonth - 21) + ".sp3");
                sp3 = parser.parse(new DataSource(input.toFile()));
                assertEquals("IGS00", sp3.getCoordinateSystem());
                assertEquals(TimeSystem.GPS, sp3.getTimeSystem());
                assertEquals(900.0, sp3.getEpochInterval());
                loadedDay = day;
            }
            var tle = new TLE(fields[4], fields[5], utc);
            assertEquals(norad, tle.getSatelliteNumber());
            var declaredTleEpoch = new AbsoluteDate(fields[3].replace("+00:00", ""), utc);
            assertEquals(0.0, tle.getDate().durationFrom(declaredTleEpoch), 1.0e-6);
            var propagator = TLEPropagator.selectExtrapolator(tle, context.getFrames());
            var satellite = sp3.getSatellites().get(prn);
            assertTrue(satellite != null, "Missing PRN " + prn + " on " + day);
            assertEquals(96, satellite.getCoordinates().size());
            var gpsMidnight = new AbsoluteDate(2003, 9, dayOfMonth(day), 0, 0, 0.0, gps);
            assertEquals(0.0, satellite.getCoordinates().get(0).getDate().durationFrom(gpsMidnight), 1.0e-9);
            for (var point : satellite.getCoordinates()) {
                var tlePosition = propagator.getPVCoordinates(point.getDate(), terrestrial).getPosition();
                double error = Vector3D.distance(tlePosition, point.getPosition());
                double ageHours = point.getDate().durationFrom(tle.getDate()) / 3600.0;
                assertTrue(Double.isFinite(error) && Math.abs(ageHours) < 14 * 24);
                csv.add(String.format(Locale.ROOT, "%s,%s,%d,%s,%s,%.9f,%.6f",
                        day, prn, norad, fields[3], point.getDate().toString(utc), ageHours, error));
            }
            if ("2003-09-22".equals(day) && "14".equals(prn)) {
                var first = satellite.getCoordinates().get(0);
                var atCorrectTime = propagator.getPVCoordinates(first.getDate(), terrestrial).getPosition();
                var atWrongTime = propagator.getPVCoordinates(first.getDate().shiftedBy(13), terrestrial).getPosition();
                assertTrue(Vector3D.distance(atCorrectTime, atWrongTime) > 30_000,
                        "Treating GPS timestamps as UTC would cause a large orbit displacement");
            }
        }
        assertEquals(1 + 3 * 5 * 96, csv.size());
        Path output = Path.of("target/benchmark-orbit-cohort.csv");
        Files.createDirectories(output.getParent());
        Files.write(output, csv);
    }

    private static int dayOfMonth(String date) {
        return Integer.parseInt(date.substring(8));
    }
}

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
import org.orekit.utils.Constants;
import org.orekit.utils.IERSConventions;

import com.satellite.eclipse.service.OrekitDataLoader;

/** Pilot comparison against independent IGS orbit positions, without SPICE. */
class Sp3OrbitBenchmarkTest {

    @Test
    void compareHistoricalTleWithIgsPositions() throws Exception {
        var loader = new OrekitDataLoader("orekit-data-master", "2003-09-22T12:00:00Z");
        loader.initialize();
        var context = loader.getDataContext();
        var tleLines = Files.readAllLines(Path.of("benchmarks/fixtures/gps_biir06_2003-09-22.tle"));
        var tle = new TLE(tleLines.get(0), tleLines.get(1), context.getTimeScales().getUTC());
        var propagator = TLEPropagator.selectExtrapolator(tle, context.getFrames());
        var terrestrial = context.getFrames().getITRF(ITRFVersion.ITRF_2000, IERSConventions.IERS_2010, false);
        var parser = new SP3Parser(Constants.WGS84_EARTH_MU, 8, name -> {
            if (!"IGS00".equals(name)) {
                throw new IllegalArgumentException("Unexpected SP3 frame: " + name);
            }
            return terrestrial;
        }, context.getTimeScales());
        SP3 sp3 = parser.parse(new DataSource(Path.of("benchmarks/fixtures/igs12371.sp3").toFile()));
        assertEquals("IGS00", sp3.getCoordinateSystem());
        assertEquals(TimeSystem.GPS, sp3.getTimeSystem());
        assertEquals(900.0, sp3.getEpochInterval());
        var satellite = sp3.getSatellites().get("14");
        assertTrue(satellite != null, "Expected historical GPS PRN 14 in SP3");
        assertEquals(96, satellite.getCoordinates().size());

        List<String> csv = new ArrayList<>();
        csv.add("utc,age_hours,position_error_m,tle_x_m,tle_y_m,tle_z_m,sp3_x_m,sp3_y_m,sp3_z_m");
        for (var point : satellite.getCoordinates()) {
            var tlePosition = propagator.getPVCoordinates(point.getDate(), terrestrial).getPosition();
            var reference = point.getPosition();
            double error = Vector3D.distance(tlePosition, reference);
            assertTrue(Double.isFinite(error));
            csv.add(String.format(Locale.ROOT, "%s,%.9f,%.6f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f",
                    point.getDate().toString(context.getTimeScales().getUTC()),
                    point.getDate().durationFrom(tle.getDate()) / 3600.0, error,
                    tlePosition.getX(), tlePosition.getY(), tlePosition.getZ(),
                    reference.getX(), reference.getY(), reference.getZ()));
        }
        Path output = Path.of("target/benchmark-orbit-igs12371.csv");
        Files.createDirectories(output.getParent());
        Files.write(output, csv);
        System.out.println("IGS pilot: 96 position comparisons saved to " + output);
    }
}

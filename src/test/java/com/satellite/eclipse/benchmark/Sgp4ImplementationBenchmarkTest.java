package com.satellite.eclipse.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.time.AbsoluteDate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.satellite.eclipse.service.OrekitDataLoader;

/** Compare Orekit with pinned Vallado/python-sgp4 vectors in the same TEME frame. */
class Sgp4ImplementationBenchmarkTest {

    @Test
    void comparePositionsAndVelocitiesAtFiveTleOffsets() throws Exception {
        var loader = new OrekitDataLoader("orekit-data-master", "2003-09-24T12:00:00Z");
        loader.initialize();
        var context = loader.getDataContext();
        var utc = context.getTimeScales().getUTC();
        var teme = context.getFrames().getTEME();

        var tles = new HashMap<String, TLE>();
        List<String> fixture = Files.readAllLines(Path.of("benchmarks/fixtures/orbit-cohort-tles.tsv"));
        assertEquals(16, fixture.size());
        for (String line : fixture.subList(1, fixture.size())) {
            String[] fields = line.split("\t", -1);
            assertEquals(6, fields.length);
            var tle = new TLE(fields[4], fields[5], utc);
            assertEquals(Integer.parseInt(fields[2]), tle.getSatelliteNumber());
            tles.put(fields[0] + "|" + fields[1], tle);
        }
        assertEquals(15, tles.size());

        Path reference = Path.of("benchmarks/results/sgp4-teme-reference.csv");
        var manifest = new ObjectMapper().readTree(Path.of("benchmarks/sgp4-reference.json").toFile());
        String actualSha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(reference)));
        assertEquals(manifest.get("reference_csv_sha256").asText(), actualSha);
        List<String> vectors = Files.readAllLines(reference);
        assertEquals(76, vectors.size());
        assertEquals("gps_date,prn,norad_id,tle_epoch_utc,offset_minutes,x_m,y_m,z_m,vx_m_s,vy_m_s,vz_m_s", vectors.get(0));

        List<String> output = new ArrayList<>();
        var seen = new HashSet<String>();
        output.add("gps_date,prn,norad_id,offset_minutes,position_error_m,velocity_error_m_s,delta_x_m,delta_y_m,delta_z_m,delta_vx_m_s,delta_vy_m_s,delta_vz_m_s");
        double maxPositionError = 0;
        double maxVelocityError = 0;
        for (String line : vectors.subList(1, vectors.size())) {
            String[] fields = line.split(",", -1);
            assertEquals(11, fields.length);
            TLE tle = tles.get(fields[0] + "|" + fields[1]);
            assertTrue(tle != null);
            assertEquals(tle.getSatelliteNumber(), Integer.parseInt(fields[2]));
            var declaredEpoch = new AbsoluteDate(fields[3].replace("+00:00", ""), utc);
            assertEquals(0.0, tle.getDate().durationFrom(declaredEpoch), 1.0e-6);
            int minutes = Integer.parseInt(fields[4]);
            assertTrue(minutes == -720 || minutes == -360 || minutes == 0 || minutes == 360 || minutes == 720);
            assertTrue(seen.add(fields[0] + "|" + fields[1] + "|" + minutes));
            var propagator = TLEPropagator.selectExtrapolator(tle, context.getFrames());
            var orekit = propagator.getPVCoordinates(tle.getDate().shiftedBy(minutes * 60.0), teme);
            var expectedPosition = new Vector3D(Double.parseDouble(fields[5]), Double.parseDouble(fields[6]), Double.parseDouble(fields[7]));
            var expectedVelocity = new Vector3D(Double.parseDouble(fields[8]), Double.parseDouble(fields[9]), Double.parseDouble(fields[10]));
            var deltaPosition = orekit.getPosition().subtract(expectedPosition);
            var deltaVelocity = orekit.getVelocity().subtract(expectedVelocity);
            double positionError = deltaPosition.getNorm();
            double velocityError = deltaVelocity.getNorm();
            assertTrue(Double.isFinite(positionError) && Double.isFinite(velocityError));
            maxPositionError = Math.max(maxPositionError, positionError);
            maxVelocityError = Math.max(maxVelocityError, velocityError);
            output.add(String.format(Locale.ROOT, "%s,%s,%s,%d,%.9f,%.12f,%.9f,%.9f,%.9f,%.12f,%.12f,%.12f",
                    fields[0], fields[1], fields[2], minutes, positionError, velocityError,
                    deltaPosition.getX(), deltaPosition.getY(), deltaPosition.getZ(),
                    deltaVelocity.getX(), deltaVelocity.getY(), deltaVelocity.getZ()));
        }
        Path result = Path.of("target/benchmark-sgp4-teme.csv");
        Files.createDirectories(result.getParent());
        Files.write(result, output);
        assertEquals(76, output.size());
        assertEquals(75, seen.size());
        assertTrue(maxPositionError < 0.1, "Position mismatch above 0.1 m; see " + result + ": " + maxPositionError);
        assertTrue(maxVelocityError < 0.001, "Velocity mismatch above 0.001 m/s; see " + result + ": " + maxVelocityError);
    }
}

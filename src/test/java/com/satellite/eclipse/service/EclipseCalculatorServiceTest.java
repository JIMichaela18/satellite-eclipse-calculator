package com.satellite.eclipse.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.satellite.eclipse.model.EclipsePeriod;
import com.satellite.eclipse.model.EclipseRequest;
import com.satellite.eclipse.model.TleData;

class EclipseCalculatorServiceTest {
    // Frozen ISS elements from the project's example, used near their March 2022 epoch.
    private static final TleData TLE = new TleData("ISS regression fixture",
            "1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9991",
            "2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334477");
    private static EclipseCalculatorService service;
    private static EclipsePeriod reference;

    @BeforeAll
    static void loadFrozenDataAndFindACompleteEclipse() {
        System.setProperty("orekit.data.path", System.getProperty("orekit.data.path", "orekit-data-master"));
        OrekitDataLoader loader = new OrekitDataLoader();
        loader.initialize();
        service = new EclipseCalculatorService(loader);
        Instant start = Instant.parse("2022-03-26T00:00:00Z");
        List<EclipsePeriod> periods = calculate(start, start.plusSeconds(4 * 3600));
        assertTrue(periods.size() >= 2, "The frozen orbit should contain several eclipse intervals");
        reference = periods.stream()
                .filter(p -> p.getEntryTime().isAfter(start) && p.getExitTime().isBefore(start.plusSeconds(4 * 3600)))
                .findFirst().orElseThrow();
        assertTrue(reference.getDurationMinutes() > 10 && reference.getDurationMinutes() < 50);
    }

    @Test
    void includesAnEclipseAlreadyActiveAtTheStart() {
        Instant start = reference.getEntryTime().plusSeconds(300);
        Instant end = reference.getExitTime().plusSeconds(300);
        EclipsePeriod period = onlyPeriod(start, end);
        assertEquals(start, period.getEntryTime());
        assertNear(reference.getExitTime(), period.getExitTime());
        assertConsistentDuration(period);
    }

    @Test
    void closesAnEclipseStillActiveAtTheEnd() {
        Instant start = reference.getEntryTime().minusSeconds(300);
        Instant end = reference.getEntryTime().plusSeconds(300);
        EclipsePeriod period = onlyPeriod(start, end);
        assertNear(reference.getEntryTime(), period.getEntryTime());
        assertEquals(end, period.getExitTime());
        assertConsistentDuration(period);
    }

    @Test
    void includesAWindowEntirelyInsideAnEclipse() {
        Instant start = reference.getEntryTime().plusSeconds(300);
        Instant end = reference.getExitTime().minusSeconds(300);
        EclipsePeriod period = onlyPeriod(start, end);
        assertEquals(start, period.getEntryTime());
        assertEquals(end, period.getExitTime());
        assertConsistentDuration(period);
    }

    @Test
    void keepsFractionalSecondsInTheReportedDuration() {
        Instant start = reference.getEntryTime().plusSeconds(300).plusNanos(123_456_789);
        Instant end = start.plusMillis(1500);
        EclipsePeriod period = onlyPeriod(start, end);
        assertEquals(start, period.getEntryTime());
        assertEquals(end, period.getExitTime());
        assertEquals(0.025, period.getDurationMinutes(), 1e-12);
    }

    @Test
    void leavesAWindowEntirelyInSunlightEmpty() {
        assertTrue(calculate(reference.getExitTime().plusSeconds(300),
                reference.getExitTime().plusSeconds(600)).isEmpty());
    }

    @Test
    void preservesACompleteEclipseWithinTheWindow() {
        EclipsePeriod period = onlyPeriod(reference.getEntryTime().minusSeconds(300),
                reference.getExitTime().plusSeconds(300));
        assertNear(reference.getEntryTime(), period.getEntryTime());
        assertNear(reference.getExitTime(), period.getExitTime());
        assertEquals("umbra", period.getEclipseType());
        assertConsistentDuration(period);
    }

    private static List<EclipsePeriod> calculate(Instant start, Instant end) {
        return service.calculateEclipsePeriods(new EclipseRequest(TLE, start, end, 60));
    }

    private static EclipsePeriod onlyPeriod(Instant start, Instant end) {
        List<EclipsePeriod> periods = calculate(start, end);
        assertEquals(1, periods.size());
        EclipsePeriod period = periods.get(0);
        assertFalse(period.getEntryTime().isBefore(start));
        assertFalse(period.getExitTime().isAfter(end));
        assertTrue(period.getExitTime().isAfter(period.getEntryTime()));
        return period;
    }

    private static void assertNear(Instant expected, Instant actual) {
        assertTrue(Math.abs(Duration.between(expected, actual).toNanos()) <= 2_000_000,
                () -> "Expected event near " + expected + " but got " + actual);
    }

    private static void assertConsistentDuration(EclipsePeriod period) {
        assertEquals(Duration.between(period.getEntryTime(), period.getExitTime()).toNanos() / 60_000_000_000.0,
                period.getDurationMinutes(), 1e-9);
    }
}

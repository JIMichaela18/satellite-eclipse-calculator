package com.satellite.eclipse.service;

import static com.satellite.eclipse.EclipseTestFixtures.LINE1;
import static com.satellite.eclipse.EclipseTestFixtures.START;
import static com.satellite.eclipse.EclipseTestFixtures.request;
import static com.satellite.eclipse.EclipseTestFixtures.withField;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.satellite.eclipse.exception.InvalidEclipseRequestException;

class EclipseRequestValidatorTest {
    private static OrekitDataLoader loader;
    private static EclipseRequestValidator validator;

    @BeforeAll
    static void setUp() {
        loader = new OrekitDataLoader("orekit-data-master", "2000-01-01T12:00:00Z");
        loader.initialize();
        validator = new EclipseRequestValidator(loader, 7, 100000, 14);
    }

    @Test
    void acceptsAHistoricalRequestNearItsTleEpoch() {
        var input = validator.validate(request());
        assertThat(input.tle().getSatelliteNumber()).isEqualTo(25544);
        assertThat(input.start()).isEqualTo(START);
        assertThat(input.stepInSeconds()).isEqualTo(60);
    }

    @Test
    void rejectsANullRequestEvenWhenCalledOutsideHttp() {
        assertThrows(InvalidEclipseRequestException.class, () -> validator.validate(null));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void rejectsNonPositiveSteps(int step) {
        var request = request();
        request.setStepInSeconds(step);
        assertThrows(InvalidEclipseRequestException.class, () -> validator.validate(request));
    }

    @Test
    void acceptsTheDurationLimitAndRejectsOneNanosecondBeyondIt() {
        var request = request();
        request.setEndDate(START.plusSeconds(7 * 86400));
        assertDoesNotThrow(() -> validator.validate(request));
        request.setEndDate(request.getEndDate().plusNanos(1));
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> validator.validate(request)))
                .hasMessageContaining("durée maximale");
    }

    @Test
    void countsTheInitialPointAndDoesNotRoundAwayAFractionalInterval() {
        var request = request();
        request.setStepInSeconds(1);
        request.setEndDate(START.plusSeconds(99999));
        assertDoesNotThrow(() -> validator.validate(request));
        request.setEndDate(request.getEndDate().plusNanos(1));
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> validator.validate(request)))
                .hasMessageContaining("budget maximal");
    }

    @Test
    void durationLimitsIncludeTheUtcLeapSecond() {
        var request = request();
        request.getTleData().setLine1(withField(LINE1, 18, 32, "16366.00000000"));
        request.setStartDate(Instant.parse("2016-12-31T00:00:00Z"));
        request.setEndDate(Instant.parse("2017-01-01T00:00:00Z"));
        var oneDay = new EclipseRequestValidator(loader, 1, 100000, 14);
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> oneDay.validate(request)))
                .hasMessageContaining("durée maximale");
    }

    @Test
    void samplingLimitsIncludeTheUtcLeapSecond() {
        var request = request();
        request.getTleData().setLine1(withField(LINE1, 18, 32, "16366.00000000"));
        request.setStartDate(Instant.parse("2016-12-31T00:00:00Z"));
        request.setEndDate(Instant.parse("2017-01-01T00:00:00Z"));
        request.setStepInSeconds(1);
        var budget = new EclipseRequestValidator(loader, 7, 86401, 14);
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> budget.validate(request)))
                .hasMessageContaining("budget maximal");
    }

    @Test
    void enforcesTheTleEpochLimitOnBothEndpoints() {
        var request = request();
        request.getTleData().setLine1(withField(LINE1, 18, 32, "22085.00000000"));
        request.setStartDate(START.plusSeconds(14 * 86400 - 3600));
        request.setEndDate(START.plusSeconds(14 * 86400));
        assertDoesNotThrow(() -> validator.validate(request));
        request.setEndDate(request.getEndDate().plusNanos(1));
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> validator.validate(request)))
                .hasMessageContaining("époque du TLE");

        request.setStartDate(START.minusSeconds(14 * 86400).minusNanos(1));
        request.setEndDate(START.minusSeconds(14 * 86400 - 3600));
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> validator.validate(request)))
                .hasMessageContaining("époque du TLE");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "ordinary satellite", "ISS (ZARYA)"})
    void aNameIsOptionalAndDoesNotChangeTheOrbit(String name) {
        var request = request();
        request.getTleData().setSatelliteName(name);
        assertThat(validator.validate(request).tle().getSatelliteNumber()).isEqualTo(25544);
    }

    @ParameterizedTest
    @MethodSource("invalidConfigurations")
    void configurationLimitsMustBePositive(int days, int samples, int age) {
        assertThrows(IllegalArgumentException.class,
                () -> new EclipseRequestValidator(loader, days, samples, age));
    }

    static Stream<Arguments> invalidConfigurations() {
        return Stream.of(Arguments.of(0, 100000, 14), Arguments.of(7, 0, 14),
                Arguments.of(7, 100000, 0), Arguments.of(-1, 100000, 14));
    }
}

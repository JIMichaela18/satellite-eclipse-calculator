package com.satellite.eclipse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.security.MessageDigest;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.orekit.data.DataContext;
import org.orekit.data.LazyLoadedDataContext;
import org.orekit.frames.ITRFVersion;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.IERSConventions;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.satellite.eclipse.exception.InvalidEclipseRequestException;

class OrekitDataLoaderTest {
    private static final Path DATA = Path.of("orekit-data-master").toAbsolutePath();
    private static final String PROBE = "2000-01-01T12:00:00Z";
    private static final Path UTC = Path.of("tai-utc.dat");
    private static final Path EOP = Path.of("Earth-Orientation-Parameters/IAU-2000/finals2000A.all");
    private static final Path JPL = Path.of("DE-430-ephemerides/lnxp1990.430");

    @TempDir
    Path temporary;

    @Test
    void bundledEarthOrientationDataCoversDecember2026() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        var context = loader.getDataContext();
        var history = context.getFrames().getEOPHistory(IERSConventions.IERS_2010, true);
        var date = new AbsoluteDate("2026-12-02T00:00:00Z", context.getTimeScales().getUTC());
        assertTrue(date.compareTo(history.getStartDate()) >= 0);
        assertTrue(date.compareTo(history.getEndDate()) <= 0,
                "A successful startup must not be mistaken for current-date EOP coverage");
    }

    @Test
    void bundledReferenceFrameConfigurationIncludesItrf2020() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        var context = loader.getDataContext();
        var date = new AbsoluteDate("2026-12-02T00:00:00Z", context.getTimeScales().getUTC());
        var history = context.getFrames().getEOPHistory(IERSConventions.IERS_2010, true);
        assertThat(history.getITRFVersion(date)).isEqualTo(ITRFVersion.ITRF_2020);
    }

    @Test
    void acceptsAWindowCoveredByTheUpdatedData() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        assertDoesNotThrow(() -> loader.validateCoverage(
                Instant.parse("2026-12-02T00:00:00Z"), Instant.parse("2026-12-03T00:00:00Z")));
    }

    @Test
    void acceptsTheLastEopInstantWithoutExtrapolatingPastIt() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        Instant end = loader.getEopCoverage().end();
        assertDoesNotThrow(() -> loader.validateCoverage(end.minusSeconds(3600), end));
    }

    @Test
    void rejectsOneNanosecondPastTheLastEopInstant() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        Instant end = loader.getEopCoverage().end();
        assertThat(assertThrows(InvalidEclipseRequestException.class,
                () -> loader.validateCoverage(end.minusSeconds(60), end.plusNanos(1))))
                .hasMessageContaining("couverture EOP");
    }

    @Test
    void rejectsOneNanosecondBeforeTheFirstEopInstant() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        Instant start = loader.getEopCoverage().start();
        assertThat(assertThrows(InvalidEclipseRequestException.class,
                () -> loader.validateCoverage(start.minusNanos(1), start.plusSeconds(60))))
                .hasMessageContaining("couverture EOP");
    }

    @Test
    void eopCoverageDoesNotConcealMissingSolarEphemerides() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        assertThat(assertThrows(InvalidEclipseRequestException.class, () -> loader.validateCoverage(
                Instant.parse("1975-01-01T00:00:00Z"), Instant.parse("1975-01-02T00:00:00Z"))))
                .hasMessageContaining("Soleil");
    }

    @Test
    void aLeapSecondDoesNotCreateAnArtificialGap() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        assertDoesNotThrow(() -> loader.validateCoverage(
                Instant.parse("2016-12-31T00:00:00Z"), Instant.parse("2017-01-02T00:00:00Z")));
    }

    @Test
    void missingReferenceFrameConfigurationIsRejected() throws IOException {
        copy(UTC);
        copy(EOP);
        copy(JPL);
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("ITRF");
    }

    @Test
    void aMissingDailyEopRecordIsRejectedAtStartup() throws IOException {
        copy(UTC);
        copyEopData();
        copy(JPL);
        var complete = Files.readAllLines(temporary.resolve(EOP));
        var withGap = complete.stream()
                .filter(line -> !line.substring(7, 15).trim().equals("58851.00"))
                .toList();
        assertThat(withGap).hasSize(complete.size() - 1);
        Files.write(temporary.resolve(EOP), withGap);
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("EOP");
    }

    @Test
    void partialPredictionsAndDateOnlyRowsDoNotExtendCoverage() {
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        var context = loader.getDataContext();
        Instant loadedEnd = context.getFrames().getEOPHistory(IERSConventions.IERS_2010, true)
                .getEndDate().toDate(context.getTimeScales().getUTC()).toInstant();
        assertThat(loader.getEopCoverage().end()).isEqualTo(Instant.parse("2027-02-15T00:00:00Z"));
        assertThat(loadedEnd).isEqualTo(loader.getEopCoverage().end());
        assertThrows(InvalidEclipseRequestException.class, () -> loader.validateCoverage(
                Instant.parse("2027-06-01T00:00:00Z"), Instant.parse("2027-06-02T00:00:00Z")));
    }

    @Test
    void incompleteTailRecordsCannotAffectInterpolationNearTheBoundary() throws IOException {
        copy(UTC);
        copyEopData();
        copy(JPL);
        var trimmed = Files.readAllLines(temporary.resolve(EOP)).stream()
                .filter(line -> Double.parseDouble(line.substring(7, 15).trim()) <= 61451).toList();
        Files.write(temporary.resolve(EOP), trimmed);
        OrekitDataLoader fullFile = loader(DATA);
        OrekitDataLoader trimmedFile = loader(temporary);
        fullFile.initialize();
        trimmedFile.initialize();
        for (long offset : new long[] {0, 3600, 86400}) {
            Instant instant = fullFile.getEopCoverage().end().minusSeconds(offset);
            var a = fullFile.getDataContext();
            var b = trimmedFile.getDataContext();
            var dateA = new AbsoluteDate(instant.toString(), a.getTimeScales().getUTC());
            var dateB = new AbsoluteDate(instant.toString(), b.getTimeScales().getUTC());
            var rotationA = a.getFrames().getITRF(IERSConventions.IERS_2010, true)
                    .getTransformTo(a.getFrames().getEME2000(), dateA).getRotation();
            var rotationB = b.getFrames().getITRF(IERSConventions.IERS_2010, true)
                    .getTransformTo(b.getFrames().getEME2000(), dateB).getRotation();
            assertThat(Rotation.distance(rotationA, rotationB)).isLessThan(1e-14);
        }
    }

    @Test
    void aMissingNutationSectionCannotSilentlyBecomeZero() throws IOException {
        copy(UTC);
        copyEopData();
        copy(JPL);
        var lines = Files.readAllLines(temporary.resolve(EOP)).stream().map(line -> {
            if (!line.substring(7, 15).trim().equals("58851.00")) {
                return line;
            }
            return new StringBuilder(line).replace(95, 134, " ".repeat(39))
                    .replace(165, 185, " ".repeat(20)).toString();
        }).toList();
        Files.write(temporary.resolve(EOP), lines);
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasStackTraceContaining("Données EOP incomplètes");
    }

    @Test
    void theManifestIdentifiesTheExactFilesUsedByTheService() throws Exception {
        var manifest = new ObjectMapper().readTree(Path.of("orekit-data-manifest.json").toFile());
        assertThat(manifest.get("files").size()).isEqualTo(4);
        for (var entry : manifest.get("files")) {
            byte[] data = Files.readAllBytes(Path.of(entry.get("path").asText()));
            String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
            assertThat(checksum).isEqualTo(entry.get("sha256").asText());
            assertThat(data.length).isEqualTo(entry.get("bytes").asInt());
        }
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        assertThat(loader.getEopCoverage().start().toString())
                .isEqualTo(manifest.at("/coverage/eop_supported_start").asText());
        assertThat(loader.getEopCoverage().end().toString())
                .isEqualTo(manifest.at("/coverage/eop_supported_end").asText());
    }

    @Test
    void missingDirectoryFailsWithoutCreatingFiles() {
        Path missing = temporary.resolve("missing");
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> loader(missing).initialize());
        assertThat(error).hasMessageContaining(missing.toString());
        assertFalse(Files.exists(missing));
    }

    @Test
    void aRegularFileCannotBeUsedAsADatasetDirectory() throws IOException {
        Path file = Files.writeString(temporary.resolve("file"), "not a directory");
        assertThrows(IllegalStateException.class, () -> loader(file).initialize());
    }

    @Test
    void emptyDirectoryFailsWithoutGeneratingFallbackData() throws IOException {
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("UTC");
        try (var files = Files.list(temporary)) {
            assertThat(files.count()).isZero();
        }
    }

    @Test
    void fabricatedMinimalFilesAreRejected() throws IOException {
        Files.writeString(temporary.resolve("UTC-TAI.history"), "1972-01-01 00:00:00 10\n");
        Files.writeString(temporary.resolve("eopc04_IAU2000.62-now"), "59580.00 0.000100 0.000100\n");
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("UTC");
    }

    @Test
    void missingEarthOrientationDataIsRejected() throws IOException {
        copy(UTC);
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("EOP");
    }

    @Test
    void corruptEarthOrientationDataIsRejected() throws IOException {
        copy(UTC);
        Files.writeString(temporary.resolve("finals2000A.all"), "invalid EOP data\n");
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("EOP");
    }

    @Test
    void aProbeOutsideTheEarthOrientationCoverageIsRejected() throws IOException {
        copy(UTC);
        copyEopData();
        OrekitDataLoader loader = new OrekitDataLoader(temporary.toString(), "2100-01-01T00:00:00Z");
        assertThat(assertThrows(IllegalStateException.class, loader::initialize)).hasMessageContaining("EOP");
    }

    @Test
    void missingSolarEphemeridesAreRejected() throws IOException {
        copy(UTC);
        copyEopData();
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("JPL");
    }

    @Test
    void corruptSolarEphemeridesAreRejected() throws IOException {
        copy(UTC);
        copyEopData();
        Files.writeString(temporary.resolve("lnxp1990.430"), "invalid binary ephemerides");
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("JPL");
    }

    @Test
    void truncatedEphemeridesAreRejectedEvenWithRealHeaders() throws IOException {
        copy(UTC);
        copyEopData();
        try (InputStream source = Files.newInputStream(DATA.resolve(JPL))) {
            Files.write(temporary.resolve("lnxp1990.430"), source.readNBytes(32_768));
        }
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("JPL");
    }

    @Test
    void validatedDatasetIsReusableWithoutChangingTheGlobalContext() {
        LazyLoadedDataContext global = DataContext.getDefault();
        OrekitDataLoader loader = loader(DATA);
        loader.initialize();
        LazyLoadedDataContext loaded = loader.getDataContext();
        loader.initialize();
        assertSame(loaded, loader.getDataContext());
        assertNotSame(global, loaded);
        assertSame(global, DataContext.getDefault());
        assertThat(loaded.getDataProvidersManager().getProviders()).hasSize(1);
        assertTrue(Double.isFinite(loaded.getCelestialBodies().getSun().getGM()));
    }

    @Test
    void anotherSuccessfulInitializationCannotHideAnInvalidDataset() {
        loader(DATA).initialize();
        OrekitDataLoader invalid = loader(temporary);
        assertThrows(IllegalStateException.class, invalid::initialize);
        assertThrows(IllegalStateException.class, invalid::getDataContext);
    }

    @Test
    void failedInitializationCanBeRetriedAfterInstallingValidData() throws IOException {
        OrekitDataLoader loader = loader(temporary);
        assertThrows(IllegalStateException.class, loader::initialize);
        copy(UTC);
        copyEopData();
        copy(JPL);
        loader.initialize();
        assertThat(loader.getDataContext().getDataProvidersManager().getProviders()).hasSize(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void datasetPathMustBeConfigured(String path) {
        assertThat(assertThrows(IllegalArgumentException.class, () -> new OrekitDataLoader(path, PROBE)))
                .hasMessageContaining("orekit.data.path");
    }

    @Test
    void validationDateMustBeAnInstant() {
        assertThat(assertThrows(IllegalArgumentException.class,
                () -> new OrekitDataLoader(DATA.toString(), "not-a-date")))
                .hasMessageContaining("orekit.data.validation-date");
    }

    @Test
    void anUninitializedDatasetCannotBeUsedForCalculation() {
        assertThrows(IllegalStateException.class, () -> loader(DATA).getDataContext());
    }

    @Test
    void springPropertyControlsThePathEvenWhenAnOldSystemPropertyExists() {
        new ApplicationContextRunner().withUserConfiguration(OrekitDataLoader.class)
                .withSystemProperties("orekit.data.path=" + temporary.resolve("missing"))
                .withPropertyValues("orekit.data.path=" + DATA, "orekit.data.validation-date=" + PROBE)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(OrekitDataLoader.class).getDataContext()).isNotNull();
                });
    }

    @Test
    void springStartupFailsForTheConfiguredMissingDirectory() {
        new ApplicationContextRunner().withUserConfiguration(OrekitDataLoader.class)
                .withPropertyValues("orekit.data.path=" + temporary.resolve("missing"),
                        "orekit.data.validation-date=" + PROBE)
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasStackTraceContaining("missing"));
    }

    private OrekitDataLoader loader(Path path) {
        return new OrekitDataLoader(path.toString(), PROBE);
    }

    private void copyEopData() throws IOException {
        copy(EOP);
        copy(Path.of("itrf-versions.conf"));
    }

    private void copy(Path relative) throws IOException {
        Path destination = temporary.resolve(relative);
        Files.createDirectories(destination.getParent());
        Files.copy(DATA.resolve(relative), destination);
    }
}

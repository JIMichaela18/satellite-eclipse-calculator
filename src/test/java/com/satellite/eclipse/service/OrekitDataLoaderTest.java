package com.satellite.eclipse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.orekit.data.DataContext;
import org.orekit.data.LazyLoadedDataContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class OrekitDataLoaderTest {
    private static final Path DATA = Path.of("orekit-data-master").toAbsolutePath();
    private static final String PROBE = "2000-01-01T12:00:00Z";
    private static final Path UTC = Path.of("tai-utc.dat");
    private static final Path EOP = Path.of("Earth-Orientation-Parameters/IAU-2000/finals2000A.all");
    private static final Path JPL = Path.of("DE-430-ephemerides/lnxp1990.430");

    @TempDir
    Path temporary;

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
        copy(EOP);
        OrekitDataLoader loader = new OrekitDataLoader(temporary.toString(), "2100-01-01T00:00:00Z");
        assertThat(assertThrows(IllegalStateException.class, loader::initialize)).hasMessageContaining("EOP");
    }

    @Test
    void missingSolarEphemeridesAreRejected() throws IOException {
        copy(UTC);
        copy(EOP);
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("JPL");
    }

    @Test
    void corruptSolarEphemeridesAreRejected() throws IOException {
        copy(UTC);
        copy(EOP);
        Files.writeString(temporary.resolve("lnxp1990.430"), "invalid binary ephemerides");
        assertThat(assertThrows(IllegalStateException.class, () -> loader(temporary).initialize()))
                .hasMessageContaining("JPL");
    }

    @Test
    void truncatedEphemeridesAreRejectedEvenWithRealHeaders() throws IOException {
        copy(UTC);
        copy(EOP);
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
        copy(EOP);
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

    private void copy(Path relative) throws IOException {
        Path destination = temporary.resolve(relative);
        Files.createDirectories(destination.getParent());
        Files.copy(DATA.resolve(relative), destination);
    }
}

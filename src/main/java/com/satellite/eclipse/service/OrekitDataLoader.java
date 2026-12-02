package com.satellite.eclipse.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;

import org.orekit.data.DirectoryCrawler;
import org.orekit.data.LazyLoadedDataContext;
import org.orekit.errors.OrekitException;
import org.orekit.errors.OrekitMessages;
import org.orekit.frames.EOPHistory;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.UTCScale;
import org.orekit.utils.IERSConventions;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

import com.satellite.eclipse.exception.InvalidEclipseRequestException;

/** Loads one configured dataset and validates it before exposing it to calculations. */
@Component
public class OrekitDataLoader {
    private static final Logger logger = LoggerFactory.getLogger(OrekitDataLoader.class);

    private final Path dataPath;
    private final Instant validationInstant;
    private EopCoverage eopCoverage;
    private volatile LazyLoadedDataContext dataContext;

    public OrekitDataLoader(@Value("${orekit.data.path}") String configuredPath,
                           @Value("${orekit.data.validation-date}") String validationDate) {
        if (configuredPath == null || configuredPath.isBlank()) {
            throw new IllegalArgumentException("orekit.data.path doit désigner un répertoire de données");
        }
        dataPath = Path.of(configuredPath).toAbsolutePath().normalize();
        try {
            validationInstant = Instant.parse(validationDate);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("orekit.data.validation-date doit être un instant ISO-8601 valide", e);
        }
    }

    @PostConstruct
    public synchronized void initialize() {
        if (dataContext != null) {
            return;
        }
        if (!Files.isDirectory(dataPath) || !Files.isReadable(dataPath)) {
            throw new IllegalStateException("Répertoire de données Orekit absent ou illisible : " + dataPath);
        }

        // A private context prevents an earlier initialization or a global cache from
        // concealing missing files in the newly configured directory.
        LazyLoadedDataContext candidate = new LazyLoadedDataContext();
        candidate.getDataProvidersManager().addProvider(new DirectoryCrawler(dataPath.toFile()));
        String component = "UTC";
        try {
            UTCScale utc = candidate.getTimeScales().getUTC();
            AbsoluteDate validationDate = new AbsoluteDate(Date.from(validationInstant), utc);

            component = "orientation terrestre (EOP)";
            EOPHistory history = candidate.getFrames().getEOPHistory(IERSConventions.IERS_2010, true);
            if (history.getEntries().size() < 4) {
                throw new IllegalStateException("Historique EOP absent ou insuffisant pour l'interpolation");
            }
            // Daily records may be 86401 seconds apart across a UTC leap second.
            history.checkEOPContinuity(Constants.JULIAN_DAY + 1.0);
            EopCoverage complete = EopCoverage.read(dataPath.resolve(
                    "Earth-Orientation-Parameters/IAU-2000/finals2000A.all"), utc);
            Instant first = history.getStartDate().toDate(utc).toInstant();
            Instant last = history.getEndDate().toDate(utc).toInstant();
            EopCoverage coverage = new EopCoverage(
                    complete.start().isAfter(first) ? complete.start() : first,
                    complete.end().isBefore(last) ? complete.end() : last);
            if (validationInstant.isBefore(coverage.start()) || validationInstant.isAfter(coverage.end())) {
                throw new IllegalStateException("La date de validation est hors de la couverture EOP");
            }
            // Incomplete tail records must not enter interpolation near the valid boundary.
            var history2003 = candidate.getFrames().getEOPHistory(IERSConventions.IERS_2003, true);
            var entries2010 = history.getEntries().stream()
                    .filter(entry -> withinCoverage(entry.getDate(), utc, coverage)).toList();
            var entries2003 = history2003.getEntries().stream()
                    .filter(entry -> withinCoverage(entry.getDate(), utc, coverage)).toList();
            candidate.getFrames().clearEOPHistoryLoaders();
            candidate.getFrames().addDefaultEOP1980HistoryLoaders(null, null, null, null, null);
            candidate.getFrames().addEOPHistoryLoader(IERSConventions.IERS_2010,
                    (converter, entries) -> entries.addAll(entries2010));
            candidate.getFrames().addEOPHistoryLoader(IERSConventions.IERS_2003,
                    (converter, entries) -> entries.addAll(entries2003));

            component = "configuration ITRF";
            if (!Files.isRegularFile(dataPath.resolve("itrf-versions.conf"))) {
                throw new IllegalStateException("Le fichier itrf-versions.conf est requis pour interpréter les EOP");
            }
            candidate.getFrames().getITRF(IERSConventions.IERS_2010, true)
                    .getTransformTo(candidate.getFrames().getEME2000(), validationDate);

            component = "éphémérides du Soleil (JPL)";
            checkSun(candidate, validationDate);

            eopCoverage = coverage;
            dataContext = candidate;
            logger.info("Données Orekit validées depuis {} à {} ; couverture EOP exploitable de {} à {}",
                    dataPath, validationInstant, coverage.start(), coverage.end());
        } catch (RuntimeException e) {
            throw new IllegalStateException("Données Orekit invalides dans " + dataPath + " : " + component, e);
        }
    }

    public LazyLoadedDataContext getDataContext() {
        LazyLoadedDataContext context = dataContext;
        if (context == null) {
            throw new IllegalStateException("Les données Orekit n'ont pas été validées");
        }
        return context;
    }

    public EopCoverage getEopCoverage() {
        getDataContext();
        return eopCoverage;
    }

    /** Refuse EOP extrapolation and check that solar data exists at both endpoints. */
    public void validateCoverage(Instant start, Instant end) {
        if (start == null || end == null) {
            throw new InvalidEclipseRequestException("startDate et endDate sont requis");
        }
        if (!start.isBefore(end)) {
            throw new InvalidEclipseRequestException("startDate doit précéder endDate");
        }
        LazyLoadedDataContext context = getDataContext();
        UTCScale utc = context.getTimeScales().getUTC();
        Instant first = eopCoverage.start();
        Instant last = eopCoverage.end();
        // A nanosecond outside the range must not be rounded back into it.
        if (start.isBefore(first) || end.isAfter(last)) {
            throw new InvalidEclipseRequestException(
                    "La période demandée est hors de la couverture EOP : " + first + " à " + last);
        }
        try {
            checkSun(context, new AbsoluteDate(start.toString(), utc));
            checkSun(context, new AbsoluteDate(end.toString(), utc));
        } catch (OrekitException e) {
            if (isEphemerisCoverageError(e)) {
                throw new InvalidEclipseRequestException(
                        "Les éphémérides du Soleil ne couvrent pas la période demandée");
            }
            throw e;
        }
    }

    static boolean isEphemerisCoverageError(OrekitException error) {
        return error.getSpecifier() == OrekitMessages.NO_CACHED_ENTRIES
                || error.getSpecifier() == OrekitMessages.NO_DATA_GENERATED
                || error.getSpecifier() == OrekitMessages.UNABLE_TO_GENERATE_NEW_DATA_BEFORE
                || error.getSpecifier() == OrekitMessages.UNABLE_TO_GENERATE_NEW_DATA_AFTER
                || error.getSpecifier() == OrekitMessages.NOT_ENOUGH_CACHED_NEIGHBORS
                || error.getSpecifier() == OrekitMessages.OUT_OF_RANGE_BODY_EPHEMERIDES_DATE
                || error.getSpecifier() == OrekitMessages.OUT_OF_RANGE_EPHEMERIDES_DATE
                || error.getSpecifier() == OrekitMessages.OUT_OF_RANGE_EPHEMERIDES_DATE_BEFORE
                || error.getSpecifier() == OrekitMessages.OUT_OF_RANGE_EPHEMERIDES_DATE_AFTER;
    }

    private static boolean withinCoverage(AbsoluteDate date, UTCScale utc, EopCoverage coverage) {
        Instant instant = date.toDate(utc).toInstant();
        return !instant.isBefore(coverage.start()) && !instant.isAfter(coverage.end());
    }

    private static void checkSun(LazyLoadedDataContext context, AbsoluteDate date) {
        PVCoordinates sun = context.getCelestialBodies().getSun()
                .getPVCoordinates(date, context.getFrames().getEME2000());
        double distance = sun.getPosition().getNorm();
        if (!Double.isFinite(distance) || distance <= 0
                || !Double.isFinite(sun.getVelocity().getNorm())) {
            throw new IllegalStateException("Les éphémérides solaires ne produisent pas de coordonnées finies");
        }
    }
}

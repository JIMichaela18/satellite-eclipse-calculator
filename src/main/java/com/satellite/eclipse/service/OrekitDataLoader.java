package com.satellite.eclipse.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;

import org.orekit.data.DirectoryCrawler;
import org.orekit.data.LazyLoadedDataContext;
import org.orekit.frames.EOPHistory;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.UTCScale;
import org.orekit.utils.IERSConventions;
import org.orekit.utils.PVCoordinates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/** Loads one configured dataset and validates it before exposing it to calculations. */
@Component
public class OrekitDataLoader {
    private static final Logger logger = LoggerFactory.getLogger(OrekitDataLoader.class);

    private final Path dataPath;
    private final Instant validationInstant;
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
            if (validationDate.compareTo(history.getStartDate()) < 0
                    || validationDate.compareTo(history.getEndDate()) > 0) {
                throw new IllegalStateException("La date de validation est hors de la couverture EOP");
            }
            candidate.getFrames().getITRF(IERSConventions.IERS_2010, true)
                    .getTransformTo(candidate.getFrames().getEME2000(), validationDate);

            component = "éphémérides du Soleil (JPL)";
            PVCoordinates sun = candidate.getCelestialBodies().getSun()
                    .getPVCoordinates(validationDate, candidate.getFrames().getEME2000());
            double distance = sun.getPosition().getNorm();
            if (!Double.isFinite(distance) || distance <= 0
                    || !Double.isFinite(sun.getVelocity().getNorm())) {
                throw new IllegalStateException("Les éphémérides solaires ne produisent pas de coordonnées finies");
            }

            dataContext = candidate;
            logger.info("Données Orekit validées depuis {} à {} (UTC, EOP, Soleil)", dataPath, validationInstant);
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
}

package com.satellite.eclipse.service;

import java.time.Duration;
import java.time.Instant;

import org.orekit.errors.OrekitException;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.time.AbsoluteDate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.satellite.eclipse.exception.InvalidEclipseRequestException;
import com.satellite.eclipse.model.EclipseRequest;

/** Validates the request and its resource limits before any propagation. */
@Component
public class EclipseRequestValidator {
    private final OrekitDataLoader dataLoader;
    private final Duration maxDuration;
    private final int maxSamples;
    private final double maxTleOffsetSeconds;

    public EclipseRequestValidator(OrekitDataLoader dataLoader,
            @Value("${eclipse.limits.max-duration-days:7}") int maxDurationDays,
            @Value("${eclipse.limits.max-samples:100000}") int maxSamples,
            @Value("${eclipse.limits.max-tle-offset-days:14}") int maxTleOffsetDays) {
        if (maxDurationDays <= 0 || maxSamples <= 0 || maxTleOffsetDays <= 0) {
            throw new IllegalArgumentException("Les limites eclipse.limits doivent être strictement positives");
        }
        this.dataLoader = dataLoader;
        this.maxDuration = Duration.ofDays(maxDurationDays);
        this.maxSamples = maxSamples;
        this.maxTleOffsetSeconds = Duration.ofDays(maxTleOffsetDays).getSeconds();
    }

    public ValidatedRequest validate(EclipseRequest request) {
        if (request == null || request.getTleData() == null) {
            throw new InvalidEclipseRequestException("Le champ tle est requis");
        }
        Instant start = request.getStartDate();
        Instant end = request.getEndDate();
        if (start == null || end == null) {
            throw new InvalidEclipseRequestException("startDate et endDate sont requis");
        }
        if (!start.isBefore(end)) {
            throw new InvalidEclipseRequestException("startDate doit précéder endDate");
        }
        if (Duration.between(start, end).compareTo(maxDuration) > 0) {
            throw new InvalidEclipseRequestException("La fenêtre de calcul dépasse la durée maximale autorisée");
        }
        int step = request.getStepInSeconds();
        if (step <= 0) {
            throw new InvalidEclipseRequestException("stepInSeconds doit être un entier strictement positif");
        }
        String name = request.getTleData().getSatelliteName();
        if (name != null && (name.length() > 128 || name.codePoints().anyMatch(Character::isISOControl))) {
            throw new InvalidEclipseRequestException("satelliteName doit contenir au plus 128 caractères sans contrôle");
        }

        var utc = dataLoader.getDataContext().getTimeScales().getUTC();
        TLE tle;
        try {
            String line1 = request.getTleData().getLine1();
            String line2 = request.getTleData().getLine2();
            if (!TLE.isFormatOK(line1, line2)) {
                throw new InvalidEclipseRequestException("Les deux lignes TLE doivent respecter le format de 69 caractères");
            }
            tle = new TLE(line1, line2, utc);
        } catch (OrekitException | IllegalArgumentException e) {
            throw new InvalidEclipseRequestException(
                    "TLE invalide : vérifiez le format, les identifiants et les sommes de contrôle");
        }
        if (!Double.isFinite(tle.getMeanMotion()) || tle.getMeanMotion() <= 0
                || !Double.isFinite(tle.getI()) || tle.getI() < 0 || tle.getI() > Math.PI
                || !Double.isFinite(tle.getE()) || tle.getE() < 0 || tle.getE() >= 1) {
            throw new InvalidEclipseRequestException("Les paramètres orbitaux du TLE sont invalides");
        }

        dataLoader.validateCoverage(start, end);
        AbsoluteDate startDate = new AbsoluteDate(start.toString(), utc);
        AbsoluteDate endDate = new AbsoluteDate(end.toString(), utc);
        double duration = endDate.durationFrom(startDate);
        // Orekit accounts for UTC leap seconds, unlike java.time.Duration.
        if (duration > maxDuration.getSeconds()) {
            throw new InvalidEclipseRequestException("La fenêtre de calcul dépasse la durée maximale autorisée");
        }
        if (Math.ceil(duration / step) + 1 > maxSamples) {
            throw new InvalidEclipseRequestException("La durée et le pas dépassent le budget maximal de points");
        }
        if (Math.abs(startDate.durationFrom(tle.getDate())) > maxTleOffsetSeconds
                || Math.abs(endDate.durationFrom(tle.getDate())) > maxTleOffsetSeconds) {
            throw new InvalidEclipseRequestException(
                    "La période demandée est trop éloignée de l'époque du TLE");
        }
        return new ValidatedRequest(tle, start, end, startDate, endDate, step);
    }

    public record ValidatedRequest(TLE tle, Instant start, Instant end,
                                   AbsoluteDate startDate, AbsoluteDate endDate, int stepInSeconds) {
    }
}

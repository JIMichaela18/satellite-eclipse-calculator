package com.satellite.eclipse.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.orekit.time.AbsoluteDate;
import org.orekit.time.DateComponents;
import org.orekit.time.UTCScale;

/** Coverage with pole, UT1 and nutation values present in finals2000A records. */
public record EopCoverage(Instant start, Instant end) {
    static EopCoverage read(Path file, UTCScale utc) {
        Instant first = null;
        Instant last = null;
        int previousMjd = -1;
        int count = 0;
        boolean incomplete = false;
        try (var lines = Files.lines(file)) {
            var iterator = lines.iterator();
            while (iterator.hasNext()) {
                String line = iterator.next();
                // Bulletin B takes precedence when present; otherwise Orekit uses A.
                // Empty sections become zeros in Orekit 11 and must not extend coverage.
                boolean pole = present(line, 134, 154) || present(line, 16, 55);
                boolean ut1 = present(line, 154, 165) || present(line, 57, 78);
                boolean nutation = present(line, 165, 185) || present(line, 95, 134);
                if (!pole || !ut1 || !nutation) {
                    incomplete = first != null;
                    continue;
                }
                if (incomplete) {
                    throw new IllegalStateException("Données EOP incomplètes au milieu de l'historique");
                }
                // The date and numeric sections have already been parsed by Orekit.
                int mjd = (int) Double.parseDouble(line.substring(7, 15).trim());
                if (previousMjd >= 0 && mjd != previousMjd + 1) {
                    throw new IllegalStateException("Historique EOP quotidien discontinu");
                }
                Instant date = new AbsoluteDate(
                        new DateComponents(DateComponents.MODIFIED_JULIAN_EPOCH, mjd), utc)
                        .toDate(utc).toInstant();
                if (first == null) {
                    first = date;
                }
                last = date;
                previousMjd = mjd;
                count++;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Le fichier finals2000A.all est absent ou illisible", e);
        }
        if (count < 4) {
            throw new IllegalStateException("Historique EOP complet insuffisant pour l'interpolation");
        }
        return new EopCoverage(first, last);
    }

    private static boolean present(String line, int start, int end) {
        return line.length() >= end && !line.substring(start, end).isBlank();
    }
}

package com.satellite.eclipse.service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.ode.events.Action;
import org.hipparchus.util.FastMath;
import org.orekit.bodies.CelestialBody;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.data.LazyLoadedDataContext;
import org.orekit.errors.OrekitException;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.Propagator;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.analytical.KeplerianPropagator;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.propagation.events.EclipseDetector;
import org.orekit.propagation.events.EventDetector;
import org.orekit.propagation.events.handlers.EventHandler;
import org.orekit.propagation.sampling.OrekitFixedStepHandler;
import org.orekit.propagation.sampling.OrekitStepHandler;
import org.orekit.propagation.sampling.OrekitStepInterpolator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.UTCScale;
import org.orekit.utils.Constants;
import org.orekit.utils.IERSConventions;
import org.orekit.utils.PVCoordinates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.satellite.eclipse.model.EclipsePeriod;
import com.satellite.eclipse.model.EclipseRequest;
import com.satellite.eclipse.model.TleData;
import com.satellite.eclipse.exception.InvalidEclipseRequestException;

/**
 * Service pour calculer les périodes d'éclipse d'un satellite en utilisant Orekit.
 */
@Service
public class EclipseCalculatorService {
    private static final Logger logger = LoggerFactory.getLogger(EclipseCalculatorService.class);

    private final OrekitDataLoader dataLoader;

    public EclipseCalculatorService(OrekitDataLoader dataLoader) {
        this.dataLoader = dataLoader;
    }

    /**
     * Calcule les périodes d'éclipse pour un satellite en utilisant ses données TLE.
     * 
     * @param request La requête contenant les données TLE et la période de calcul
     * @return Liste des périodes d'éclipse détectées
     */
    public List<EclipsePeriod> calculateEclipsePeriods(EclipseRequest request) {
        dataLoader.validateCoverage(request.getStartDate(), request.getEndDate());
        logger.info("Calcul des périodes d'éclipse pour le satellite: {}", 
                request.getTleData().getSatelliteName());
        
        try {
            LazyLoadedDataContext context = dataLoader.getDataContext();
            UTCScale utc = context.getTimeScales().getUTC();
            // Création de l'objet TLE à partir des données
            TLE tle = new TLE(request.getTleData().getLine1(), request.getTleData().getLine2(), utc);
            
            // Convertir les instants Java en dates Orekit
            AbsoluteDate startDate = new AbsoluteDate(Date.from(request.getStartDate()), 
                    utc);
            AbsoluteDate endDate = new AbsoluteDate(Date.from(request.getEndDate()), 
                    utc);
            
            // Créer le propagateur TLE
            Propagator propagator = TLEPropagator.selectExtrapolator(tle, context.getFrames());

            System.out.println("propagator: " + propagator);
            
            // Obtenir les corps célestes pour la détection d'éclipse
            CelestialBody sun = context.getCelestialBodies().getSun();
            OneAxisEllipsoid earth = new OneAxisEllipsoid(
                    Constants.WGS84_EARTH_EQUATORIAL_RADIUS,
                    Constants.WGS84_EARTH_FLATTENING,
                    context.getFrames().getITRF(IERSConventions.IERS_2010, true));
            
            // Créer le détecteur d'éclipse pour le Soleil
            final List<EclipsePeriod> eclipsePeriods = new ArrayList<>();
            final Instant[] entryTime = {null};
            
            // Handler d'événement pour l'éclipse
            EventHandler<EclipseDetector> eclipseHandler = new EventHandler<EclipseDetector>() {
                @Override
                public void init(SpacecraftState initialState, AbsoluteDate target, EclipseDetector detector) {
                    // The requested window can start after the physical eclipse entry.
                    entryTime[0] = detector.g(initialState) <= 0.0 ? request.getStartDate() : null;
                }

                @Override
                public Action eventOccurred(SpacecraftState s, EclipseDetector detector, boolean increasing) {
                    AbsoluteDate currentDate = s.getDate();
                    Instant currentInstant = Instant.ofEpochMilli(
                            currentDate.toDate(utc).getTime());
                    // Keep the millisecond conversion inside the requested window.
                    if (currentInstant.isBefore(request.getStartDate())) {
                        currentInstant = request.getStartDate();
                    } else if (currentInstant.isAfter(request.getEndDate())) {
                        currentInstant = request.getEndDate();
                    }
                    
                    if (!increasing) { // Entrée dans l'éclipse
                        if (entryTime[0] == null) {
                            entryTime[0] = currentInstant;
                        }
                        logger.debug("Entrée en éclipse à {}", currentInstant);
                    } else { // Sortie de l'éclipse
                        if (entryTime[0] != null) {
                            addPeriod(eclipsePeriods, entryTime[0], currentInstant);
                            logger.debug("Sortie d'éclipse à {}", currentInstant);
                        }
                        
                        entryTime[0] = null;
                    }
                    // Continuer la propagation
                    return Action.CONTINUE;
                }

                @Override
                public SpacecraftState resetState(EclipseDetector detector, SpacecraftState oldState) {
                    return oldState;
                }
            };
            
            // Créer et ajouter le détecteur d'éclipse
            EclipseDetector eclipseDetector = new EclipseDetector(sun, Constants.SUN_RADIUS, earth)
                    .withHandler(eclipseHandler);
            
            propagator.addEventDetector(eclipseDetector);
            
            // Configurer le propagateur pour utiliser des pas fixes
            double stepInSeconds = request.getStepInSeconds();
            propagator.getMultiplexer().add(stepInSeconds, currentState -> {
                // Vous pouvez ajouter du traitement supplémentaire à chaque pas si nécessaire
            });
            
            // Propager l'orbite pour calculer les éclipses
            propagator.propagate(startDate, endDate);
            if (entryTime[0] != null) {
                addPeriod(eclipsePeriods, entryTime[0], request.getEndDate());
            }
            
            logger.info("Calcul terminé. Nombre de périodes d'éclipse trouvées: {}", eclipsePeriods.size());
            return eclipsePeriods;
            
        } catch (OrekitException e) {
            if (OrekitDataLoader.isEphemerisCoverageError(e)) {
                throw new InvalidEclipseRequestException(
                        "Les éphémérides ne couvrent pas toute la période demandée");
            }
            throw e;
        } catch (Exception e) {
            logger.error("Erreur lors du calcul des périodes d'éclipse", e);
            throw new RuntimeException("Erreur lors du calcul des périodes d'éclipse", e);
        }
    }

    private static void addPeriod(List<EclipsePeriod> periods, Instant entry, Instant exit) {
        if (exit.isAfter(entry)) {
            Duration duration = Duration.between(entry, exit);
            double durationMinutes = (duration.getSeconds() + duration.getNano() / 1_000_000_000.0) / 60.0;
            periods.add(new EclipsePeriod(entry, exit, durationMinutes, "umbra"));
        }
    }
}

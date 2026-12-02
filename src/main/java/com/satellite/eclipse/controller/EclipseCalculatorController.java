package com.satellite.eclipse.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.satellite.eclipse.model.EclipsePeriod;
import com.satellite.eclipse.model.EclipseRequest;
import com.satellite.eclipse.service.EclipseCalculatorService;
import com.satellite.eclipse.exception.InvalidEclipseRequestException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Contrôleur REST pour calculer les périodes d'éclipse d'un satellite.
 */
@RestController
@RequestMapping("/api/eclipse")
@RequiredArgsConstructor
@Slf4j
public class EclipseCalculatorController {

    private final EclipseCalculatorService eclipseCalculatorService;

    /**
     * Endpoint pour calculer les périodes d'éclipse à partir des données TLE d'un satellite.
     * 
     * @param request La requête contenant les données TLE et la période de calcul
     * @return Liste des périodes d'éclipse détectées
     */
    @PostMapping("/calculate")
    public ResponseEntity<?> calculateEclipsePeriods(@RequestBody EclipseRequest request) {
        if (request == null || request.getTleData() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Le champ tle est requis"));
        }
        log.info("Réception d'une requête de calcul d'éclipse pour le satellite: {}", 
                request.getTleData().getSatelliteName());
        
        try {
            List<EclipsePeriod> eclipsePeriods = eclipseCalculatorService.calculateEclipsePeriods(request);
            return ResponseEntity.ok(eclipsePeriods);
        } catch (InvalidEclipseRequestException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            String requestId = UUID.randomUUID().toString();
            log.error("Erreur lors du calcul des périodes d'éclipse [requestId={}]", requestId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Erreur lors du calcul des périodes d'éclipse",
                    "requestId", requestId));
        }
    }
}

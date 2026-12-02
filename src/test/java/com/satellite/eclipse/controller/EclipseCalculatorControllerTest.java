package com.satellite.eclipse.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.satellite.eclipse.model.EclipseRequest;
import com.satellite.eclipse.service.EclipseCalculatorService;
import com.satellite.eclipse.exception.InvalidEclipseRequestException;

class EclipseCalculatorControllerTest {
    private static final String REQUEST = """
            {"tle":{"satelliteName":"test satellite",
             "line1":"1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9991",
             "line2":"2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334477"},
             "startDate":"2022-03-26T00:00:00Z","endDate":"2022-03-26T04:00:00Z"}
            """;

    private EclipseCalculatorService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(EclipseCalculatorService.class);
        mvc = MockMvcBuilders.standaloneSetup(new EclipseCalculatorController(service))
                .setControllerAdvice(new EclipseApiExceptionHandler()).build();
    }

    @Test
    void returnsTheCalculatedPeriods() throws Exception {
        when(service.calculateEclipsePeriods(any())).thenReturn(List.of());
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        verify(service).calculateEclipsePeriods(any(EclipseRequest.class));
    }

    @Test
    void returnsAnIncidentIdWithoutInternalExceptionDetails() throws Exception {
        when(service.calculateEclipsePeriods(any()))
                .thenThrow(new IllegalStateException("private ephemeris path /srv/internal/data"));
        String response = mvc.perform(post("/api/eclipse/calculate")
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Erreur lors du calcul des périodes d'éclipse"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist())
                .andExpect(jsonPath("$.message").doesNotExist())
                .andExpect(content().string(not(containsString("private ephemeris"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andReturn().getResponse().getContentAsString();
        String requestId = new ObjectMapper().readTree(response).get("requestId").asText();
        assertDoesNotThrow(() -> UUID.fromString(requestId));
    }

    @Test
    void returnsAClientErrorWhenTheRequestedDataIsNotCovered() throws Exception {
        when(service.calculateEclipsePeriods(any()))
                .thenThrow(new InvalidEclipseRequestException("Période hors de la couverture EOP"));
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Période hors de la couverture EOP"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"tle\":null}", "null", "{invalid json"})
    void rejectsMissingTleAndUnreadableBodiesBeforeCalculation(String body) throws Exception {
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}

package com.satellite.eclipse.controller;

import static com.satellite.eclipse.EclipseTestFixtures.LINE1;
import static com.satellite.eclipse.EclipseTestFixtures.LINE2;
import static com.satellite.eclipse.EclipseTestFixtures.START;
import static com.satellite.eclipse.EclipseTestFixtures.withField;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.satellite.eclipse.EclipseTestFixtures;

@SpringBootTest
@AutoConfigureMockMvc
class EclipseApiValidationTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Test
    void aValidRequestRunsTheRealPropagator() throws Exception {
        ObjectNode body = EclipseTestFixtures.json(mapper);
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eclipseType").value("umbra"))
                .andExpect(jsonPath("$[0].durationMinutes").isNumber());
    }

    @Test
    void anOmittedStepUsesTheDefault() throws Exception {
        ObjectNode body = EclipseTestFixtures.json(mapper);
        body.remove("stepInSeconds");
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].eclipseType").value("umbra"));
    }

    @Test
    void anIsoOffsetRepresentsTheSameInstant() throws Exception {
        ObjectNode body = EclipseTestFixtures.json(mapper);
        body.put("startDate", "2022-03-26T01:00:00+01:00");
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].eclipseType").value("umbra"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void invalidRequestsAreClientErrorsWithoutJavaDiagnostics(String description, String body) throws Exception {
        mvc.perform(post("/api/eclipse/calculate").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.stackTrace").doesNotExist())
                .andExpect(content().string(not(containsString("java.lang"))))
                .andExpect(content().string(not(containsString("Exception"))));
    }

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
                invalid("missing start", n -> n.remove("startDate")),
                invalid("null start", n -> n.putNull("startDate")),
                invalid("missing end", n -> n.remove("endDate")),
                invalid("null end", n -> n.putNull("endDate")),
                invalid("equal dates", n -> n.put("endDate", START.toString())),
                invalid("reversed dates", n -> n.put("endDate", START.minusSeconds(1).toString())),
                invalid("invalid date", n -> n.put("startDate", "2022-02-30T00:00:00Z")),
                invalid("numeric date", n -> n.put("startDate", START.getEpochSecond())),
                invalid("unrepresentable leap-second label", n -> n.put("startDate", "2016-12-31T23:59:60Z")),
                invalid("zero step", n -> n.put("stepInSeconds", 0)),
                invalid("negative step", n -> n.put("stepInSeconds", -1)),
                invalid("fractional step", n -> n.put("stepInSeconds", 1.5)),
                invalid("null step", n -> n.putNull("stepInSeconds")),
                invalid("string step", n -> n.put("stepInSeconds", "60")),
                invalid("oversized integer step", n -> n.put("stepInSeconds", Long.MAX_VALUE)),
                invalid("excessive window", n -> n.put("endDate", START.plusSeconds(8 * 86400).toString())),
                invalid("excessive sample count", n -> {
                    n.put("stepInSeconds", 1);
                    n.put("endDate", START.plusSeconds(100000).toString());
                }),
                invalid("missing first line", n -> tle(n).remove("line1")),
                invalid("missing second line", n -> tle(n).remove("line2")),
                invalid("short line", n -> tle(n).put("line1", "1 25544")),
                invalid("invalid first checksum", n -> tle(n).put("line1", LINE1.substring(0, 68) + "0")),
                invalid("invalid second checksum", n -> tle(n).put("line2", LINE2.substring(0, 68) + "0")),
                invalid("different satellite numbers", n -> tle(n).put("line2", withField(LINE2, 2, 7, "25545"))),
                invalid("invalid inclination", n -> tle(n).put("line2", withField(LINE2, 8, 16, "181.0000"))),
                invalid("zero mean motion", n -> tle(n).put("line2", withField(LINE2, 52, 63, " 0.00000000"))),
                invalid("invalid day of year", n -> tle(n).put("line1", withField(LINE1, 18, 32, "22367.00000000"))),
                invalid("control characters in name", n -> tle(n).put("satelliteName", "name\nforged log")),
                invalid("oversized name", n -> tle(n).put("satelliteName", "x".repeat(129))),
                invalid("old TLE for current dates", n -> {
                    n.put("startDate", "2026-12-02T00:00:00Z");
                    n.put("endDate", "2026-12-03T00:00:00Z");
                }),
                invalid("one nanosecond beyond EOP coverage", n -> {
                    n.put("startDate", "2027-02-14T23:00:00Z");
                    n.put("endDate", "2027-02-15T00:00:00.000000001Z");
                }),
                invalid("solar data unavailable", n -> {
                    n.put("startDate", "1975-01-01T00:00:00Z");
                    n.put("endDate", "1975-01-02T00:00:00Z");
                }),
                invalid("extreme but parseable instants", n -> {
                    n.put("startDate", "+999999999-12-30T00:00:00Z");
                    n.put("endDate", "+999999999-12-30T01:00:00Z");
                })
        );
    }

    private static Arguments invalid(String name, Consumer<ObjectNode> mutation) {
        ObjectNode node = EclipseTestFixtures.json(new ObjectMapper());
        mutation.accept(node);
        return Arguments.of(name, node.toString());
    }

    private static ObjectNode tle(ObjectNode node) {
        return (ObjectNode) node.get("tle");
    }
}

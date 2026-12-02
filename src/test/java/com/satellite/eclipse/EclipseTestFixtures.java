package com.satellite.eclipse;

import java.time.Instant;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.satellite.eclipse.model.EclipseRequest;
import com.satellite.eclipse.model.TleData;

/** Historical ISS elements; altered variants are synthetic validation fixtures. */
public final class EclipseTestFixtures {
    public static final String LINE1 = "1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9991";
    public static final String LINE2 = "2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334477";
    public static final Instant START = Instant.parse("2022-03-26T00:00:00Z");

    private EclipseTestFixtures() {
    }

    public static EclipseRequest request() {
        return new EclipseRequest(new TleData("Historical ISS fixture", LINE1, LINE2),
                START, START.plusSeconds(4 * 3600), 60);
    }

    public static ObjectNode json(ObjectMapper mapper) {
        ObjectNode node = mapper.createObjectNode();
        node.putObject("tle").put("satelliteName", "Historical ISS fixture")
                .put("line1", LINE1).put("line2", LINE2);
        node.put("startDate", START.toString());
        node.put("endDate", START.plusSeconds(4 * 3600).toString());
        node.put("stepInSeconds", 60);
        return node;
    }

    public static String withField(String line, int start, int end, String value) {
        if (value.length() != end - start) {
            throw new IllegalArgumentException("The replacement must preserve the fixed-width field");
        }
        String changed = new StringBuilder(line).replace(start, end, value).substring(0, 68);
        int checksum = changed.chars().map(c -> c >= '0' && c <= '9' ? c - '0' : c == '-' ? 1 : 0).sum() % 10;
        return changed + checksum;
    }
}

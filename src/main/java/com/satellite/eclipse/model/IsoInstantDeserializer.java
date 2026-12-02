package com.satellite.eclipse.model;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;

/** Require an ISO instant without silently normalizing a leap-second label. */
public class IsoInstantDeserializer extends JsonDeserializer<Instant> {
    @Override
    public Instant deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            throw JsonMappingException.from(parser, "Un instant ISO-8601 est requis");
        }
        try {
            var parsed = DateTimeFormatter.ISO_INSTANT.parse(parser.getText());
            if (parsed.query(DateTimeFormatter.parsedLeapSecond())) {
                throw JsonMappingException.from(parser, "Les secondes intercalaires explicites ne sont pas représentables");
            }
            return Instant.from(parsed);
        } catch (DateTimeException e) {
            throw JsonMappingException.from(parser, "Un instant ISO-8601 valide est requis");
        }
    }
}

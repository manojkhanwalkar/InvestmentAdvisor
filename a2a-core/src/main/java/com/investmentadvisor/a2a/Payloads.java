package com.investmentadvisor.a2a;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.a2aproject.sdk.spec.DataPart;
import org.a2aproject.sdk.spec.Part;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Carries a stage payload losslessly inside an A2A data part. The SDK maps data parts through protobuf {@code Struct},
 * which turns every JSON number into a double (10 becomes 10.0 and 9007199254740993 loses its last digit). So the
 * payload travels as one JSON string under the key {@value #KEY}, and Jackson parses it on both sides: integers stay
 * integral, decimals are {@link BigDecimal}.
 */
final class Payloads {

    /** The data part's single key; its value is the payload as a JSON string. */
    static final String KEY = "json";

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private Payloads() {
    }

    /** Wraps a payload as a data part; throws {@link JacksonException} when it is not serializable as JSON. */
    static DataPart toPart(Map<String, Object> payload) {
        return new DataPart(Map.of(KEY, MAPPER.writeValueAsString(payload)));
    }

    /** The payload of the first well-formed data part, or empty when there is none or its JSON is invalid. */
    static Optional<Map<String, Object>> firstPayload(List<Part<?>> parts) {
        for (Part<?> part : parts) {
            if (part instanceof DataPart data && data.data() instanceof Map<?, ?> map
                    && map.get(KEY) instanceof String json) {
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> parsed = MAPPER.readValue(json, Map.class);
                    return Optional.ofNullable(parsed);
                } catch (JacksonException e) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }
}

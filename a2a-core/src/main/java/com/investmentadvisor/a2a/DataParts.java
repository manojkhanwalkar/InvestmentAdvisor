package com.investmentadvisor.a2a;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.a2aproject.sdk.spec.DataPart;
import org.a2aproject.sdk.spec.Part;

/** Reads the structured payload out of A2A message parts; shared by the client and the server executor. */
final class DataParts {

    private DataParts() {
    }

    /** The first data part whose content is a JSON object, as a map with string keys. */
    static Optional<Map<String, Object>> firstData(List<Part<?>> parts) {
        for (Part<?> part : parts) {
            if (part instanceof DataPart data && data.data() instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((k, v) -> copy.put(String.valueOf(k), v));
                return Optional.of(copy);
            }
        }
        return Optional.empty();
    }
}

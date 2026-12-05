package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.a2aproject.sdk.spec.Part;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("REQ-CON-4")
class PayloadsTest {

    @Test
    void numbersSurviveARoundTripWithTheirTypeAndValue() {
        Map<String, Object> payload = Map.of("years", 10, "huge", 9007199254740993L,
                "weight", new BigDecimal("33.30"), "nested", Map.of("list", List.of(1, 2)));

        var back = Payloads.firstPayload(List.<Part<?>>of(Payloads.toPart(payload))).orElseThrow();

        assertThat(back.get("years")).isEqualTo(10);
        assertThat(back.get("huge")).isEqualTo(9007199254740993L);
        assertThat(back.get("weight")).isEqualTo(new BigDecimal("33.30"));
        assertThat(back.get("nested")).isEqualTo(Map.of("list", List.of(1, 2)));
    }

    @Test
    void anythingButOneJsonObjectIsNoPayload() {
        assertThat(Payloads.firstPayload(List.of())).isEmpty();
        assertThat(Payloads.firstPayload(List.<Part<?>>of(new org.a2aproject.sdk.spec.DataPart(Map.of("json", "[1]"))))).isEmpty();
        assertThat(Payloads.firstPayload(List.<Part<?>>of(new org.a2aproject.sdk.spec.DataPart(Map.of("json", "null"))))).isEmpty();
    }
}

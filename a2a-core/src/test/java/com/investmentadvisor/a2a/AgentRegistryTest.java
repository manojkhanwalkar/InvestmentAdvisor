package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("REQ-SEC-5")
class AgentRegistryTest {

    private static final Set<String> HOSTS = Set.of("localhost", "Research.Internal");

    @Test
    void servesConfiguredUrlsOnAllowedHosts() {
        var registry = new AgentRegistry(
                Map.of("research.find", "http://localhost:9001", "review.check", "https://research.internal/agents"), HOSTS);
        assertThat(registry.urlFor("research.find")).isEqualTo(URI.create("http://localhost:9001"));
        assertThat(registry.urlFor("review.check").getHost()).isEqualTo("research.internal");
    }

    @Test
    void anUnknownSkillIsAnError() {
        var registry = new AgentRegistry(Map.of(), HOSTS);
        assertThatThrownBy(() -> registry.urlFor("nope")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://evil.example.com:9001",        // host not on the allowlist
        "http://localhost.evil.example.com",   // look-alike host
        "ftp://localhost/agent",               // not http(s)
        "file:///etc/passwd",
        "localhost:9001",                      // no scheme
        "http://user:pw@localhost:9001",       // credentials in the URL
        "http:///no-host",
        "http://exa mple.com",                 // malformed
    })
    void rejectsAnyOtherUrlAtConstruction(String url) {
        assertThatThrownBy(() -> new AgentRegistry(Map.of("research.find", url), HOSTS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("pw");
    }
}

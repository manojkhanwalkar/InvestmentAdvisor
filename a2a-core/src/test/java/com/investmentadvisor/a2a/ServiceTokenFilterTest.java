package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit-level checks of the filter; the real-server 401 tests are in the e2e module. */
@Tag("REQ-SEC-2")
class ServiceTokenFilterTest {

    private static final String TOKEN = "test-token-not-a-secret";
    private final ServiceTokenFilter filter = new ServiceTokenFilter(TOKEN);

    private MockHttpServletResponse run(String method, String path, String authorization) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        response.setCommitted(chain.getRequest() != null); // marks "reached the application" for the assertions
        return response;
    }

    @Test
    void letsAMatchingTokenThrough() throws Exception {
        var response = run("POST", "/", "Bearer " + TOKEN);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.isCommitted()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Bearer ", "Bearer wrong", "Bearer test-token-not-a-secret-and-more", "Basic test-token-not-a-secret",
        "bearer test-token-not-a-secret", "test-token-not-a-secret"})
    void rejectsAMissingOrWrongTokenWithABareUnauthorized(String header) throws Exception {
        var response = run("POST", "/", header);
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.isCommitted()).isFalse();
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void theAgentCardIsPublicButOnlyForGet() throws Exception {
        assertThat(run("GET", "/.well-known/agent-card.json", null).isCommitted()).isTrue();
        assertThat(run("POST", "/.well-known/agent-card.json", null).getStatus()).isEqualTo(401);
        assertThat(run("GET", "/other", null).getStatus()).isEqualTo(401);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void failsClosedWhenNoTokenIsConfigured(String token) {
        assertThatThrownBy(() -> new ServiceTokenFilter(token)).isInstanceOf(IllegalStateException.class);
    }
}

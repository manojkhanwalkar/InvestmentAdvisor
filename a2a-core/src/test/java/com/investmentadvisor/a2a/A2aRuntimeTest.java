package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;

@Tag("REQ-CON-4")
class A2aRuntimeTest {

    private final AgentSpec spec = new AgentSpec("a", "d", "1", List.of(new AgentSpec.Skill("a.run", "Run", "d")));
    private final WebServerApplicationContext owner = mock(WebServerApplicationContext.class);

    private WebServerInitializedEvent event(WebServerApplicationContext context, String namespace, int port) {
        var server = mock(WebServer.class);
        when(server.getPort()).thenReturn(port);
        var event = mock(WebServerInitializedEvent.class);
        when(event.getApplicationContext()).thenReturn(context);
        when(event.getWebServer()).thenReturn(server);
        when(context.getServerNamespace()).thenReturn(namespace);
        return event;
    }

    private String cardUrl(A2aRuntime runtime) {
        return runtime.handler().getAgentCard().supportedInterfaces().get(0).url();
    }

    @Test
    void theCardUrlUsesThePortOfTheMainServerOfItsOwnContextOnly() {
        try (var runtime = new A2aRuntime(spec, (skill, request) -> request, "", owner)) {
            runtime.onWebServerReady(event(mock(WebServerApplicationContext.class), null, 1111)); // another context
            runtime.onWebServerReady(event(owner, "management", 2222));                          // management server
            assertThatThrownBy(runtime::handler).isInstanceOf(IllegalStateException.class);

            runtime.onWebServerReady(event(owner, null, 8123));
            assertThat(cardUrl(runtime)).isEqualTo("http://localhost:8123");
            assertThat(runtime.handler()).isSameAs(runtime.handler());
            assertThat(runtime.openQueueCount()).isZero();
        }
    }

    @Test
    void aConfiguredPublicUrlNeedsNoPort() {
        try (var runtime = new A2aRuntime(spec, (skill, request) -> request, "https://agents.example.test/research", owner)) {
            assertThat(cardUrl(runtime)).isEqualTo("https://agents.example.test/research");
        }
    }
}

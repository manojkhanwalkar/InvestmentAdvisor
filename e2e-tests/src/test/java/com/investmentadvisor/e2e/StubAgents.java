package com.investmentadvisor.e2e;

import com.investmentadvisor.a2a.AgentSpec;
import com.investmentadvisor.a2a.EnableA2aAgent;
import com.investmentadvisor.a2a.StageHandler;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Two tiny stub agents (research, review) as real Spring Boot servers on random loopback ports, each with its own
 * service token, so tests use the real A2A transport and SEC-2 instead of in-process shortcuts (C-3). Synthetic data only.
 */
final class StubAgents {

    static final String RESEARCH_FIND = "research.find";
    static final String REVIEW_CHECK = "review.check";
    static final String REVIEW_SLOW = "review.slow";

    private StubAgents() {
    }

    /** Starts a stub on 127.0.0.1 with an OS-chosen port and the given token. */
    static ConfigurableApplicationContext start(Class<?> config, String token) {
        return new SpringApplicationBuilder(config)
                .properties("server.port=0", "server.address=127.0.0.1", "a2a.service-token=" + token,
                        "spring.main.banner-mode=off")
                .run();
    }

    static int port(ConfigurableApplicationContext context) {
        return context.getBean(Environment.class).getProperty("local.server.port", Integer.class);
    }

    /** Answers {@code research.find} with one fixed, synthetic finding. */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EnableA2aAgent
    static class ResearchStub {

        @Bean
        AgentSpec spec() {
            return new AgentSpec("Research stub", "Stub research agent", "0.0.1",
                    List.of(new AgentSpec.Skill(RESEARCH_FIND, "Find", "Returns a fixed finding")));
        }

        @Bean
        StageHandler handler() {
            return (skill, request) -> Map.of("status", "ok", "stage", "research",
                    "echoSessionId", request.get("sessionId"),
                    "findings", List.of(Map.of("findingId", "stub-market-AAPL-1", "sourceUrl", "stub:market/AAPL")));
        }
    }

    /** Answers {@code review.check}; {@code review.slow} sleeps past any short client timeout. */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EnableA2aAgent
    static class ReviewStub {

        @Bean
        AgentSpec spec() {
            return new AgentSpec("Review stub", "Stub review agent", "0.0.1", List.of(
                    new AgentSpec.Skill(REVIEW_CHECK, "Check", "Approves anything"),
                    new AgentSpec.Skill(REVIEW_SLOW, "Slow", "Sleeps, for timeout tests"),
                    new AgentSpec.Skill("review.fail", "Fail", "Throws, for error tests")));
        }

        @Bean
        StageHandler handler() {
            return (skill, request) -> {
                if (REVIEW_SLOW.equals(skill)) {
                    try {
                        Thread.sleep(2_500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                } else if ("review.fail".equals(skill)) {
                    throw new IllegalStateException("boom: synthetic failure");
                }
                return Map.of("status", "ok", "stage", "review", "verdict", "approved");
            };
        }
    }
}

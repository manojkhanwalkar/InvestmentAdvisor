package com.investmentadvisor.a2a;

import java.util.List;
import java.util.Map;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.AgentSkill;
import org.a2aproject.sdk.spec.HTTPAuthSecurityScheme;
import org.a2aproject.sdk.spec.SecurityRequirement;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Wires an A2A agent: the token, request-limit and size filters and the SDK runtime. Imported through
 * {@link EnableA2aAgent}; needs an {@link AgentSpec} and a {@link StageHandler} bean. Beans are exposed only by their
 * own types, never as plain {@code ExecutorService} or SDK types, so an application's beans cannot collide with them.
 *
 * <p>Properties: {@code a2a.service-token} (required), {@code a2a.public-url}, {@code a2a.rate-limit.requests-per-second}
 * (default 20), {@code a2a.rate-limit.burst} (default 40) and {@code a2a.max-concurrent} (default 8); see A-11.
 */
@Configuration(proxyBeanMethods = false)
class A2aServerSupport {

    /** A stage request is one structured payload; 256 KiB is far beyond a real one (A-8). */
    static final int MAX_REQUEST_BYTES = 256 * 1024;

    /** The card's security scheme name, referenced by the security requirement. */
    static final String BEARER_SCHEME = "serviceToken";

    /** SEC-2: runs first, so an unauthenticated caller costs the server nothing. */
    @Bean
    FilterRegistrationBean<ServiceTokenFilter> serviceTokenFilter(@Value("${a2a.service-token:}") String token) {
        var registration = new FilterRegistrationBean<>(new ServiceTokenFilter(token));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }

    /** Rate and concurrency limits (owner rule 6), after authentication. */
    @Bean
    FilterRegistrationBean<RequestLimitFilter> requestLimitFilter(
            @Value("${a2a.rate-limit.requests-per-second:20}") double ratePerSecond,
            @Value("${a2a.rate-limit.burst:40}") int burst,
            @Value("${a2a.max-concurrent:8}") int maxConcurrent) {
        var registration = new FilterRegistrationBean<>(
                new RequestLimitFilter(ratePerSecond, burst, maxConcurrent, System::nanoTime));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }

    @Bean
    FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimitFilter() {
        var registration = new FilterRegistrationBean<>(new RequestSizeLimitFilter(MAX_REQUEST_BYTES));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 30);
        return registration;
    }

    @Bean
    A2aJsonRpcController a2aJsonRpcController(A2aRuntime runtime) {
        return new A2aJsonRpcController(runtime);
    }

    @Bean
    A2aRuntime a2aRuntime(AgentSpec spec, StageHandler stageHandler, ApplicationContext context,
            @Value("${a2a.public-url:}") String publicUrl) {
        return new A2aRuntime(spec, stageHandler, publicUrl, context);
    }

    /** The Agent Card (CON-4): skills, JSON-RPC interface, and an HTTP bearer scheme every call must satisfy (SEC-2). */
    static AgentCard agentCard(AgentSpec spec, String url) {
        List<AgentSkill> skills = spec.skills().stream()
                .map(s -> AgentSkill.builder().id(s.id()).name(s.name()).description(s.description())
                        .tags(List.of("investment-advisor")).build())
                .toList();
        return AgentCard.builder()
                .name(spec.name())
                .description(spec.description())
                .version(spec.version())
                .supportedInterfaces(List.of(new AgentInterface(TransportProtocol.JSONRPC.asString(), url)))
                .capabilities(AgentCapabilities.builder().streaming(false).pushNotifications(false).build())
                .defaultInputModes(List.of("application/json"))
                .defaultOutputModes(List.of("application/json"))
                .skills(skills)
                .securitySchemes(Map.of(BEARER_SCHEME, HTTPAuthSecurityScheme.builder().scheme("bearer").build()))
                .securityRequirements(List.of(SecurityRequirement.builder().scheme(BEARER_SCHEME, List.of()).build()))
                .build();
    }
}

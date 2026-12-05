package com.investmentadvisor.a2a;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Requires {@code Authorization: Bearer <service token>} on every request except the public Agent Card (SEC-2).
 *
 * <p>The comparison is constant-time ({@link MessageDigest#isEqual}), and a rejection is a bare 401 with no body, so
 * it reveals neither whether a token was close nor why it failed. A blank configured token fails the constructor, so
 * an agent never starts open.
 */
public final class ServiceTokenFilter extends OncePerRequestFilter {

    /** The one unauthenticated path: the Agent Card is public discovery metadata. */
    static final String AGENT_CARD_PATH = "/.well-known/agent-card.json";

    private static final String PREFIX = "Bearer ";

    private final byte[] expected;

    /**
     * Creates the filter.
     *
     * @param token the configured service token
     * @throws IllegalStateException when the token is blank (fail closed at startup)
     */
    public ServiceTokenFilter(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("a2a.service-token (env A2A_SERVICE_TOKEN) must be set");
        }
        this.expected = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) && AGENT_CARD_PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        boolean ok = header != null && header.startsWith(PREFIX)
                && MessageDigest.isEqual(header.substring(PREFIX.length()).getBytes(StandardCharsets.UTF_8), expected);
        if (!ok) {
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(request, response);
    }
}

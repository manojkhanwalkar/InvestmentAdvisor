package com.investmentadvisor.a2a;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.function.LongSupplier;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Protects an agent from overload (owner rule 6): a token bucket limits the request rate (429) and a semaphore caps
 * requests in flight (503). Both rejections carry {@code Retry-After}, so the orchestrator's retry layer can back off.
 * It runs after the token filter, so only authenticated callers spend tokens.
 */
public final class RequestLimitFilter extends OncePerRequestFilter {

    private final double ratePerSecond;
    private final double burst;
    private final LongSupplier nanoClock;
    private final Semaphore inFlight;
    private double tokens;
    private long lastRefill;

    /**
     * Creates the filter.
     *
     * @param ratePerSecond  sustained requests per second; positive
     * @param burst          bucket size, the most requests allowed at once from idle; at least 1
     * @param maxConcurrent  most requests in flight at once; at least 1
     * @param nanoClock      monotonic clock in nanoseconds (injectable for tests)
     */
    public RequestLimitFilter(double ratePerSecond, int burst, int maxConcurrent, LongSupplier nanoClock) {
        if (ratePerSecond <= 0 || burst < 1 || maxConcurrent < 1) {
            throw new IllegalArgumentException("rate must be positive, burst and max-concurrent at least 1");
        }
        this.ratePerSecond = ratePerSecond;
        this.burst = burst;
        this.nanoClock = nanoClock;
        this.inFlight = new Semaphore(maxConcurrent);
        this.tokens = burst;
        this.lastRefill = nanoClock.getAsLong();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!takeToken()) {
            reject(response, 429, (int) Math.max(1, Math.ceil(1 / ratePerSecond)));
            return;
        }
        if (!inFlight.tryAcquire()) {
            reject(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, 1);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            inFlight.release();
        }
    }

    private synchronized boolean takeToken() {
        long now = nanoClock.getAsLong();
        tokens = Math.min(burst, tokens + (now - lastRefill) / 1e9 * ratePerSecond);
        lastRefill = now;
        if (tokens < 1) {
            return false;
        }
        tokens -= 1;
        return true;
    }

    private static void reject(HttpServletResponse response, int status, int retryAfterSeconds) {
        response.setStatus(status);
        response.setHeader("Retry-After", Integer.toString(retryAfterSeconds));
    }
}

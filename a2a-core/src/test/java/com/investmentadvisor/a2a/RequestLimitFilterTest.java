package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("REQ-SEC-2")
class RequestLimitFilterTest {

    private final AtomicLong clock = new AtomicLong();

    private MockHttpServletResponse call(RequestLimitFilter filter) throws Exception {
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/"), response, (req, res) -> { });
        return response;
    }

    @Test
    void theBucketAllowsABurstThenAnswers429WithRetryAfterAndRefillsOverTime() throws Exception {
        var filter = new RequestLimitFilter(2, 3, 8, clock::get);
        for (int i = 0; i < 3; i++) {
            assertThat(call(filter).getStatus()).isEqualTo(200);
        }
        var limited = call(filter);
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isEqualTo("1");

        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(500)); // 2/s -> one token after 0.5 s
        assertThat(call(filter).getStatus()).isEqualTo(200);
        assertThat(call(filter).getStatus()).isEqualTo(429);

        clock.addAndGet(TimeUnit.SECONDS.toNanos(100)); // refill is capped at the burst
        for (int i = 0; i < 3; i++) {
            assertThat(call(filter).getStatus()).isEqualTo(200);
        }
        assertThat(call(filter).getStatus()).isEqualTo(429);
    }

    @Test
    void aSlowRateAdvisesALongerRetryAfter() throws Exception {
        var filter = new RequestLimitFilter(0.2, 1, 8, clock::get);
        call(filter);
        assertThat(call(filter).getHeader("Retry-After")).isEqualTo("5");
    }

    @Test
    void theConcurrencyCapAnswers503WithRetryAfterAndReleasesAfterwards() throws Exception {
        var filter = new RequestLimitFilter(1000, 1000, 1, clock::get);
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var holder = Thread.ofVirtual().start(() -> {
            try {
                filter.doFilter(new MockHttpServletRequest("POST", "/"), new MockHttpServletResponse(), (req, res) -> {
                    inside.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();

        var rejected = call(filter);
        assertThat(rejected.getStatus()).isEqualTo(503);
        assertThat(rejected.getHeader("Retry-After")).isEqualTo("1");

        release.countDown();
        holder.join();
        assertThat(call(filter).getStatus()).isEqualTo(200);
    }

    @Test
    void invalidLimitsAreRefused() {
        assertThatThrownBy(() -> new RequestLimitFilter(0, 1, 1, clock::get)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RequestLimitFilter(1, 0, 1, clock::get)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RequestLimitFilter(1, 1, 0, clock::get)).isInstanceOf(IllegalArgumentException.class);
    }
}

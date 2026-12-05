package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("REQ-SEC-2")
class RequestSizeLimitFilterTest {

    private final RequestSizeLimitFilter filter = new RequestSizeLimitFilter(8);

    private MockHttpServletResponse run(byte[] body, AtomicReference<String> seen) throws Exception {
        var request = new MockHttpServletRequest("POST", "/");
        request.setContent(body);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            var in = req.getInputStream();
            assertThat(in.isReady()).isTrue();
            var bytes = in.readAllBytes();
            assertThat(in.isFinished()).isTrue();
            seen.set(new String(bytes, StandardCharsets.UTF_8));
        });
        return response;
    }

    @Test
    void passesABodyWithinTheLimitOnIntact() throws Exception {
        var seen = new AtomicReference<String>();
        assertThat(run("12345678".getBytes(StandardCharsets.UTF_8), seen).getStatus()).isEqualTo(200);
        assertThat(seen.get()).isEqualTo("12345678");
    }

    @Test
    void refusesAnOversizedBodyWith413WithoutRunningTheApplication() throws Exception {
        var seen = new AtomicReference<String>();
        assertThat(run("123456789".getBytes(StandardCharsets.UTF_8), seen).getStatus()).isEqualTo(413);
        assertThat(seen.get()).isNull();
    }

    @Test
    void refusesAChunkedBodyOverTheLimitWithoutTrustingTheHeader() throws Exception {
        var request = new MockHttpServletRequest("POST", "/") {
            @Override
            public long getContentLengthLong() {
                return -1; // as for Transfer-Encoding: chunked
            }
        };
        request.setContent("123456789".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            throw new IOException("must not be reached");
        });
        assertThat(response.getStatus()).isEqualTo(413);
    }

    @Test
    void replayedStreamsRefuseAsyncReads() throws Exception {
        filter.doFilter(new MockHttpServletRequest("POST", "/"), new MockHttpServletResponse(), (req, res) ->
                assertThatThrownBy(() -> req.getInputStream().setReadListener(null))
                        .isInstanceOf(UnsupportedOperationException.class));
    }

    @Test
    void theReplayedReaderDecodesTheBodyWithTheRequestCharset() throws Exception {
        var request = new MockHttpServletRequest("POST", "/");
        request.setCharacterEncoding("ISO-8859-1");
        request.setContent("caf\u00e9".getBytes(StandardCharsets.ISO_8859_1));
        var seen = new AtomicReference<String>();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(req.getReader().readLine()));
        assertThat(seen.get()).isEqualTo("caf\u00e9");

        var utf8 = new MockHttpServletRequest("POST", "/");
        utf8.setContent("\u00e9".getBytes(StandardCharsets.UTF_8));
        filter.doFilter(utf8, new MockHttpServletResponse(), (req, res) -> seen.set(req.getReader().readLine()));
        assertThat(seen.get()).isEqualTo("\u00e9");
    }

    @Test
    void theLimitMustBePositive() {
        assertThatThrownBy(() -> new RequestSizeLimitFilter(0)).isInstanceOf(IllegalArgumentException.class);
    }
}

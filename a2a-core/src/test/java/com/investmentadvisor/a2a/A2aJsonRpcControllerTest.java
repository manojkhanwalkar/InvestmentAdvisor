package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.a2aproject.sdk.spec.InvalidParamsError;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("REQ-CON-4")
class A2aJsonRpcControllerTest {

    private static final String SEND = "{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"method\":\"SendMessage\",\"params\":{\"message\":"
            + "{\"messageId\":\"m\",\"role\":\"ROLE_USER\",\"parts\":[{\"text\":\"hi\"}]}}}";

    private final A2aRuntime runtime = mock(A2aRuntime.class);
    private final A2aJsonRpcController controller = new A2aJsonRpcController(runtime);

    @Test
    void anA2aErrorFromTheRuntimeIsAJsonRpcErrorWithItsCode() {
        when(runtime.send(any(), any())).thenThrow(new InvalidParamsError("bad"));
        assertThat(controller.jsonRpc(SEND, new MockHttpServletRequest()).getBody()).contains("-32602");
    }

    @Test
    void anUnexpectedFailureIsAnOpaqueInternalError() {
        when(runtime.send(any(), any())).thenThrow(new IllegalStateException("secret detail"));
        assertThat(controller.jsonRpc(SEND, new MockHttpServletRequest()).getBody())
                .contains("-32603").doesNotContain("secret");
    }
}

package com.investmentadvisor.a2a;

import org.a2aproject.sdk.server.TransportMetadata;
import org.a2aproject.sdk.spec.TransportProtocol;

/**
 * Tells the SDK's Agent Card validator that this server offers JSON-RPC. The SDK registers that only from its
 * Quarkus servers, which we do not use, so without this the validator rejects our card. Registered through
 * {@code META-INF/services/org.a2aproject.sdk.server.TransportMetadata}.
 */
public final class JsonRpcTransportMetadata implements TransportMetadata {

    @Override
    public String getTransportProtocol() {
        return TransportProtocol.JSONRPC.asString();
    }
}

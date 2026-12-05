package com.investmentadvisor.a2a;

/** The agent answered over HTTP, but with a JSON-RPC error or a reply that is not a structured-data message. */
public final class StageProtocolException extends StageException {

    private static final long serialVersionUID = 1L;

    private final int code;

    /** Creates the exception; {@code code} is the JSON-RPC error code, or 0 when the reply was malformed. */
    public StageProtocolException(String message, int code, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /** The JSON-RPC error code, or 0 when the reply was malformed rather than an error. */
    public int code() {
        return code;
    }
}

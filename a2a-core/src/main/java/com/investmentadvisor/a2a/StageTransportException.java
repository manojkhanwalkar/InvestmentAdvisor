package com.investmentadvisor.a2a;

/** The HTTP exchange failed: connection error, or a non-2xx status such as 401 or 503. */
public final class StageTransportException extends StageException {

    private static final long serialVersionUID = 1L;

    private final int status;

    /** Creates the exception for a failure with no HTTP status (connection refused, reset, interrupted). */
    public StageTransportException(String message, Throwable cause) {
        super(message, cause);
        this.status = -1;
    }

    /** Creates the exception for a non-2xx response. */
    public StageTransportException(int status) {
        super("agent answered HTTP " + status, null);
        this.status = status;
    }

    /** The HTTP status, or -1 when there was no response. Lets the caller tell 5xx (retryable) from 4xx. */
    public int status() {
        return status;
    }
}

package com.investmentadvisor.a2a;

/** The agent did not connect or answer within the client's timeout; safe to treat as recoverable. */
public final class StageTimeoutException extends StageException {

    private static final long serialVersionUID = 1L;

    /** Creates the exception for a connect or request timeout. */
    public StageTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}

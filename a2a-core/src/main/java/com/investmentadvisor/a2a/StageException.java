package com.investmentadvisor.a2a;

/**
 * Base of the failures a stage call can end in. The orchestrator decides what is retryable (CON-7); the client
 * itself never retries. Messages carry no payload text (PRV-2).
 */
public abstract class StageException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Creates the exception with a payload-free message and an optional cause. */
    protected StageException(String message, Throwable cause) {
        super(message, cause);
    }
}

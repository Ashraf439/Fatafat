package com.ashraf.shared.exception;

/**
 * The request was valid but lost a race with someone else (e.g. another rider claimed the
 * order first). Mapped to HTTP 409 so clients can refresh and move on.
 */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}

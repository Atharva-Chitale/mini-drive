package com.minidrive;

import org.springframework.http.HttpStatus;

/** An error with a short code, so the page knows which message to show. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String code) {
        super(code);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}

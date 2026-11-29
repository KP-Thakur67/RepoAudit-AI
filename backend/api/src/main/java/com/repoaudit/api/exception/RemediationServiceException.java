package com.repoaudit.api.exception;

import org.springframework.http.HttpStatus;

public class RemediationServiceException extends RuntimeException {
    private final HttpStatus status;

    public RemediationServiceException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    public RemediationServiceException(String message, HttpStatus status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}


package com.repoaudit.api.exception;

public class ScanNotFoundException extends RuntimeException {

    public ScanNotFoundException(String message) {
        super(message);
    }
}
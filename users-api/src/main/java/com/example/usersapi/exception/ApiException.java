package com.example.usersapi.exception;

public abstract class ApiException extends RuntimeException {

    private final int status;
    private final String error;

    protected ApiException(int status, String error, String message) {
        super(message);
        this.status = status;
        this.error = error;
    }

    public int getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}

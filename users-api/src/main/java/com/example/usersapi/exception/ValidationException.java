package com.example.usersapi.exception;

import com.example.usersapi.model.ErrorDetail;

import java.util.List;

public class ValidationException extends ApiException {

    private final List<ErrorDetail> details;

    public ValidationException(List<ErrorDetail> details) {
        super(400, "Bad Request", "Validation failed.");
        this.details = details;
    }

    public ValidationException(String message, List<ErrorDetail> details) {
        super(400, "Bad Request", message);
        this.details = details;
    }

    public List<ErrorDetail> getDetails() {
        return details;
    }
}

package com.example.usersapi.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.example.usersapi.model.ErrorDetail;
import java.util.List;

public class ValidationErrorResponse extends ErrorResponse {

    @JsonProperty("details")
    private List<ErrorDetail> details;

    public ValidationErrorResponse() {
    }

    public ValidationErrorResponse(int status, String error, String message, List<ErrorDetail> details) {
        super(status, error, message);
        this.details = details;
    }

    public List<ErrorDetail> getDetails() {
        return details;
    }

    public void setDetails(List<ErrorDetail> details) {
        this.details = details;
    }
}

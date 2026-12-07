package com.example.usersapi.util;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.model.ErrorDetail;
import com.example.usersapi.model.ErrorResponse;
import com.example.usersapi.model.ValidationErrorResponse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ResponseBuilder {

    private ResponseBuilder() {
    }

    public static APIGatewayV2HTTPResponse ok(Object body, String requestId) {
        return APIGatewayV2HTTPResponse.builder()
                .withStatusCode(200)
                .withHeaders(buildHeaders(requestId, true))
                .withBody(JsonMapper.toJson(body))
                .build();
    }

    public static APIGatewayV2HTTPResponse created(Object body, String location, String requestId) {
        Map<String, String> headers = buildHeaders(requestId, true);
        if (location != null) {
            headers.put("Location", location);
        }
        return APIGatewayV2HTTPResponse.builder()
                .withStatusCode(201)
                .withHeaders(headers)
                .withBody(JsonMapper.toJson(body))
                .build();
    }

    public static APIGatewayV2HTTPResponse noContent(String requestId) {
        return APIGatewayV2HTTPResponse.builder()
                .withStatusCode(204)
                .withHeaders(buildHeaders(requestId, false))
                .build();
    }

    public static APIGatewayV2HTTPResponse error(int status, String error, String message, String requestId) {
        ErrorResponse errorResponse = new ErrorResponse(status, error, message);
        return APIGatewayV2HTTPResponse.builder()
                .withStatusCode(status)
                .withHeaders(buildHeaders(requestId, true))
                .withBody(JsonMapper.toJson(errorResponse))
                .build();
    }

    public static APIGatewayV2HTTPResponse validationError(List<ErrorDetail> details, String requestId) {
        ValidationErrorResponse validationErrorResponse =
                new ValidationErrorResponse(400, "Bad Request", "Validation failed.", details);
        return APIGatewayV2HTTPResponse.builder()
                .withStatusCode(400)
                .withHeaders(buildHeaders(requestId, true))
                .withBody(JsonMapper.toJson(validationErrorResponse))
                .build();
    }

    private static Map<String, String> buildHeaders(String requestId, boolean includeContentType) {
        Map<String, String> headers = new HashMap<>();
        if (includeContentType) {
            headers.put("Content-Type", "application/json");
        }
        if (requestId != null && !requestId.isBlank()) {
            headers.put("X-Request-Id", requestId);
        }
        return headers;
    }
}

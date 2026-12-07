package com.example.usersapi.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.usersapi.exception.ValidationException;
import com.example.usersapi.model.ErrorDetail;

import java.util.List;

public class JsonMapper {

    private static final ObjectMapper mapper;

    static {
        mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    public static <T> T fromJson(String json, Class<T> clazz) {
        if (json == null || json.isBlank()) {
            throw new ValidationException(List.of(
                new ErrorDetail("body", "Request body is required and must be valid JSON")
            ));
        }
        try {
            return mapper.readValue(json, clazz);
        } catch (JsonProcessingException e) {
            throw new ValidationException(List.of(
                new ErrorDetail("body", "Request body must be valid JSON: " + e.getOriginalMessage())
            ));
        }
    }

    public static String toJson(Object obj) {
        try {
            return mapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize response", e);
        }
    }
}

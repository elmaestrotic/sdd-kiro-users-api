package com.example.usersapi.validator;

import com.example.usersapi.exception.ValidationException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.ErrorDetail;
import com.example.usersapi.model.UpdateUserRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class UserRequestValidator {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[!@#$%^&*()\\-_=+\\[\\]{}|;:,.<>?]).{8,16}$");

    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    public static void validateCreate(CreateUserRequest req) {
        List<ErrorDetail> errors = new ArrayList<>();

        // firstName: required, 1–100 characters
        if (req.getFirstName() == null || req.getFirstName().isBlank()) {
            errors.add(new ErrorDetail("firstName", "First name is required."));
        } else if (req.getFirstName().length() < 1 || req.getFirstName().length() > 100) {
            errors.add(new ErrorDetail("firstName", "First name must be between 1 and 100 characters."));
        }

        // lastName: required, 1–100 characters
        if (req.getLastName() == null || req.getLastName().isBlank()) {
            errors.add(new ErrorDetail("lastName", "Last name is required."));
        } else if (req.getLastName().length() < 1 || req.getLastName().length() > 100) {
            errors.add(new ErrorDetail("lastName", "Last name must be between 1 and 100 characters."));
        }

        // email: required, RFC 5322 simplified format
        if (req.getEmail() == null || req.getEmail().isBlank()) {
            errors.add(new ErrorDetail("email", "Email is required."));
        } else if (!EMAIL_PATTERN.matcher(req.getEmail()).matches()) {
            errors.add(new ErrorDetail("email", "Must be a valid email address."));
        }

        // password: required, 8–16 chars, complexity rules
        if (req.getPassword() == null || req.getPassword().isBlank()) {
            errors.add(new ErrorDetail("password", "Password is required."));
        } else if (!PASSWORD_PATTERN.matcher(req.getPassword()).matches()) {
            errors.add(new ErrorDetail("password",
                    "Password must be 8–16 characters and include at least one uppercase letter, " +
                    "one lowercase letter, one digit, and one special character (!@#$%^&*()-_=+[]{}|;:,.<>?)."));
        }

        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }

    public static void validateUpdate(UpdateUserRequest req) {
        List<ErrorDetail> errors = new ArrayList<>();

        // At least one field must be provided
        if (req.getFirstName() == null && req.getLastName() == null && req.getEmail() == null) {
            errors.add(new ErrorDetail("body", "At least one field (firstName, lastName, email) must be provided."));
            throw new ValidationException(errors);
        }

        // firstName: if provided, 1–100 characters
        if (req.getFirstName() != null) {
            if (req.getFirstName().isBlank() || req.getFirstName().length() < 1 || req.getFirstName().length() > 100) {
                errors.add(new ErrorDetail("firstName", "First name must be between 1 and 100 characters."));
            }
        }

        // lastName: if provided, 1–100 characters
        if (req.getLastName() != null) {
            if (req.getLastName().isBlank() || req.getLastName().length() < 1 || req.getLastName().length() > 100) {
                errors.add(new ErrorDetail("lastName", "Last name must be between 1 and 100 characters."));
            }
        }

        // email: if provided, RFC 5322 format
        if (req.getEmail() != null) {
            if (!EMAIL_PATTERN.matcher(req.getEmail()).matches()) {
                errors.add(new ErrorDetail("email", "Must be a valid email address."));
            }
        }

        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }

    public static void validateUserId(String userId) {
        if (userId == null || !UUID_PATTERN.matcher(userId).matches()) {
            List<ErrorDetail> errors = new ArrayList<>();
            errors.add(new ErrorDetail("userId",
                    "Must be a valid UUID (e.g. 123e4567-e89b-12d3-a456-426614174000)."));
            throw new ValidationException(errors);
        }
    }
}

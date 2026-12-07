package com.example.usersapi.validator;

import com.example.usersapi.exception.ValidationException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.ErrorDetail;
import com.example.usersapi.model.UpdateUserRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UserRequestValidatorTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static CreateUserRequest validCreate() {
        CreateUserRequest r = new CreateUserRequest();
        r.setFirstName("John");
        r.setLastName("Doe");
        r.setEmail("test@example.com");
        r.setPassword("Abcdef1!");
        return r;
    }

    private static boolean hasField(ValidationException ex, String field) {
        return ex.getDetails().stream()
                .map(ErrorDetail::getField)
                .anyMatch(field::equals);
    }

    private static String repeat(char c, int n) {
        return String.valueOf(c).repeat(n);
    }

    // =========================================================================
    // validateCreate — firstName
    // =========================================================================

    @Test
    void validateCreate_firstNameNull_throwsWithFirstNameField() {
        CreateUserRequest req = validCreate();
        req.setFirstName(null);
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "firstName"));
    }

    @Test
    void validateCreate_firstNameEmpty_throwsWithFirstNameField() {
        CreateUserRequest req = validCreate();
        req.setFirstName("");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "firstName"));
    }

    @Test
    void validateCreate_firstNameOneChar_noException() {
        CreateUserRequest req = validCreate();
        req.setFirstName("A");
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_firstNameHundredChars_noException() {
        CreateUserRequest req = validCreate();
        req.setFirstName(repeat('A', 100));
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_firstNameHundredOneChars_throwsWithFirstNameField() {
        CreateUserRequest req = validCreate();
        req.setFirstName(repeat('A', 101));
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "firstName"));
    }

    // =========================================================================
    // validateCreate — lastName
    // =========================================================================

    @Test
    void validateCreate_lastNameNull_throwsWithLastNameField() {
        CreateUserRequest req = validCreate();
        req.setLastName(null);
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "lastName"));
    }

    @Test
    void validateCreate_lastNameEmpty_throwsWithLastNameField() {
        CreateUserRequest req = validCreate();
        req.setLastName("");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "lastName"));
    }

    @Test
    void validateCreate_lastNameOneChar_noException() {
        CreateUserRequest req = validCreate();
        req.setLastName("Z");
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_lastNameHundredChars_noException() {
        CreateUserRequest req = validCreate();
        req.setLastName(repeat('Z', 100));
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_lastNameHundredOneChars_throwsWithLastNameField() {
        CreateUserRequest req = validCreate();
        req.setLastName(repeat('Z', 101));
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "lastName"));
    }

    // =========================================================================
    // validateCreate — email
    // =========================================================================

    @Test
    void validateCreate_validEmail_noException() {
        CreateUserRequest req = validCreate();
        req.setEmail("test@example.com");
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_emailMissingAtSign_throwsWithEmailField() {
        CreateUserRequest req = validCreate();
        req.setEmail("testexample.com");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "email"));
    }

    @Test
    void validateCreate_emailEmpty_throwsWithEmailField() {
        CreateUserRequest req = validCreate();
        req.setEmail("");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "email"));
    }

    // =========================================================================
    // validateCreate — password
    // =========================================================================

    @Test
    void validateCreate_passwordEightCharsAllRules_noException() {
        // 8 chars, upper, lower, digit, special
        CreateUserRequest req = validCreate();
        req.setPassword("Abcdef1!");
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_passwordSixteenCharsAllRules_noException() {
        // 16 chars, all character classes present
        CreateUserRequest req = validCreate();
        req.setPassword("Abcdefgh1!Abcd1!");
        assertDoesNotThrow(() -> UserRequestValidator.validateCreate(req));
    }

    @Test
    void validateCreate_passwordSevenChars_throwsWithPasswordField() {
        CreateUserRequest req = validCreate();
        req.setPassword("Abcde1!");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "password"));
    }

    @Test
    void validateCreate_passwordSeventeenChars_throwsWithPasswordField() {
        CreateUserRequest req = validCreate();
        req.setPassword("Abcdefgh1!Abcde1!");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "password"));
    }

    @Test
    void validateCreate_passwordNoUppercase_throwsWithPasswordField() {
        CreateUserRequest req = validCreate();
        req.setPassword("abcdef1!");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "password"));
    }

    @Test
    void validateCreate_passwordNoDigit_throwsWithPasswordField() {
        CreateUserRequest req = validCreate();
        req.setPassword("Abcdefg!");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "password"));
    }

    @Test
    void validateCreate_passwordNoSpecialChar_throwsWithPasswordField() {
        CreateUserRequest req = validCreate();
        req.setPassword("Abcdefg1");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));
        assertTrue(hasField(ex, "password"));
    }

    // =========================================================================
    // validateCreate — multiple simultaneous violations
    // =========================================================================

    @Test
    void validateCreate_allFieldsInvalid_throwsWithAllFourViolations() {
        CreateUserRequest req = new CreateUserRequest();
        req.setFirstName(null);
        req.setLastName(null);
        req.setEmail("not-an-email");
        req.setPassword("bad");

        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateCreate(req));

        List<String> fields = ex.getDetails().stream()
                .map(ErrorDetail::getField)
                .toList();

        assertTrue(fields.contains("firstName"), "Expected violation for firstName");
        assertTrue(fields.contains("lastName"),  "Expected violation for lastName");
        assertTrue(fields.contains("email"),     "Expected violation for email");
        assertTrue(fields.contains("password"),  "Expected violation for password");
        assertEquals(4, fields.size(), "Expected exactly 4 violations");
    }

    // =========================================================================
    // validateUpdate
    // =========================================================================

    @Test
    void validateUpdate_allFieldsNull_throwsWithBodyField() {
        UpdateUserRequest req = new UpdateUserRequest();
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateUpdate(req));
        assertTrue(hasField(ex, "body"));
    }

    @Test
    void validateUpdate_onlyFirstNameSetValid_noException() {
        UpdateUserRequest req = new UpdateUserRequest();
        req.setFirstName("Alice");
        assertDoesNotThrow(() -> UserRequestValidator.validateUpdate(req));
    }

    @Test
    void validateUpdate_onlyEmailSetInvalid_throwsWithEmailField() {
        UpdateUserRequest req = new UpdateUserRequest();
        req.setEmail("not-an-email");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> UserRequestValidator.validateUpdate(req));
        assertTrue(hasField(ex, "email"));
    }

    // =========================================================================
    // validateUserId
    // =========================================================================

    @Test
    void validateUserId_validLowercaseUuid_noException() {
        assertDoesNotThrow(() ->
                UserRequestValidator.validateUserId("123e4567-e89b-12d3-a456-426614174000"));
    }

    @Test
    void validateUserId_validUppercaseUuid_noException() {
        assertDoesNotThrow(() ->
                UserRequestValidator.validateUserId("123E4567-E89B-12D3-A456-426614174000"));
    }

    @Test
    void validateUserId_uuidWithoutDashes_throwsValidationException() {
        assertThrows(ValidationException.class, () ->
                UserRequestValidator.validateUserId("123e4567e89b12d3a456426614174000"));
    }

    @Test
    void validateUserId_arbitraryString_throwsValidationException() {
        assertThrows(ValidationException.class, () ->
                UserRequestValidator.validateUserId("not-a-uuid"));
    }

    @Test
    void validateUserId_null_throwsValidationException() {
        assertThrows(ValidationException.class, () ->
                UserRequestValidator.validateUserId(null));
    }
}

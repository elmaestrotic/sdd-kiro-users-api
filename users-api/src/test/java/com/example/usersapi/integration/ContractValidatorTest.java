package com.example.usersapi.integration;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Pure contract-shape checks for {@link ContractValidator} that do NOT require a live environment.
 *
 * <p>These run during a normal {@code mvn test} (this is a {@code *Test.java} file, so surefire
 * includes it) and exercise the OpenAPI validator against hand-built sample responses. They prove
 * the validator is wired correctly and that {@code docs/openapi.yaml} is loadable, independent of
 * any deployed API. When the spec file is not on disk the checks are skipped via a JUnit
 * assumption so the build still passes in a module-only checkout.</p>
 */
class ContractValidatorTest {

    private final ContractValidator contract = ContractValidator.instance();

    private static final String SAMPLE_USER_JSON = """
            {
              "id": "d290f1ee-6c54-4b01-90e6-d701748f0851",
              "firstName": "Jane",
              "lastName": "Doe",
              "email": "jane.doe@example.com",
              "createdAt": "2026-05-28T19:57:00+00:00"
            }
            """;

    @Test
    void validUserResponse_conformsToContract() {
        Assumptions.assumeTrue(contract.isAvailable(),
                "OpenAPI spec not found at " + contract.specPath() + "; skipping contract check");

        // A well-formed 200 GET /users/{userId} response must pass without failing the test.
        contract.assertResponseValid(
                "GET",
                "/users/d290f1ee-6c54-4b01-90e6-d701748f0851",
                200,
                Map.of("Content-Type", "application/json"),
                SAMPLE_USER_JSON);
    }

    @Test
    void malformedUserResponse_violatesContract() {
        Assumptions.assumeTrue(contract.isAvailable(),
                "OpenAPI spec not found at " + contract.specPath() + "; skipping contract check");

        // Missing the required "email" and "createdAt" fields -> must be flagged as a violation.
        String missingRequiredFields = """
                {
                  "id": "d290f1ee-6c54-4b01-90e6-d701748f0851",
                  "firstName": "Jane",
                  "lastName": "Doe"
                }
                """;

        assertThrows(AssertionError.class, () -> contract.assertResponseValid(
                "GET",
                "/users/d290f1ee-6c54-4b01-90e6-d701748f0851",
                200,
                Map.of("Content-Type", "application/json"),
                missingRequiredFields),
                "a User response missing required fields should violate the contract");
    }

    @Test
    void validationErrorResponse_conformsToContract() {
        Assumptions.assumeTrue(contract.isAvailable(),
                "OpenAPI spec not found at " + contract.specPath() + "; skipping contract check");

        String validationError = """
                {
                  "status": 400,
                  "error": "Bad Request",
                  "message": "Validation failed.",
                  "details": [
                    { "field": "email", "issue": "must be a valid email address" }
                  ]
                }
                """;

        contract.assertResponseValid(
                "POST",
                "/users",
                400,
                Map.of("Content-Type", "application/json"),
                validationError);
    }
}

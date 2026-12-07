package com.example.usersapi.integration;

import com.example.usersapi.model.CreateUserRequest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for {@code POST /users} (public, no auth).
 *
 * <p>Covers: 201 happy path, 400 missing required field, 400 invalid password, 409 duplicate email.
 * All live-call tests are guarded by {@code @EnabledIfSystemProperty(it.live=true)} so the suite
 * compiles and the build passes without a running environment. See {@link IntegrationTestSupport}
 * for configuration and the execution model.</p>
 */
@EnabledIfSystemProperty(named = IntegrationTestSupport.LIVE_PROPERTY, matches = "true")
class CreateUserIT extends IntegrationTestSupport {

    private String createdUserId;

    @AfterEach
    void cleanUp() {
        deleteUserQuietly(createdUserId);
        createdUserId = null;
    }

    private HttpResponse<String> postUser(Object body) throws Exception {
        HttpRequest req = request("/users")
                .POST(HttpRequest.BodyPublishers.ofString(toJson(body)))
                .build();
        return send(req);
    }

    private static CreateUserRequest validRequest(String email) {
        CreateUserRequest r = new CreateUserRequest();
        r.setFirstName("Jane");
        r.setLastName("Doe");
        r.setEmail(email);
        r.setPassword(VALID_PASSWORD);
        return r;
    }

    @Test
    void createUser_happyPath_returns201() throws Exception {
        HttpResponse<String> response = postUser(validRequest(uniqueEmail()));

        assertEquals(201, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type")
                .orElse("").contains("application/json"), "Content-Type should be application/json");
        assertTrue(response.headers().firstValue("Location").isPresent(), "Location header present");
        assertTrue(response.headers().firstValue("X-Request-Id").isPresent(), "X-Request-Id present");

        JsonNode body = parseTree(response.body());
        assertNotNull(body.get("id"), "body should contain id");
        assertFalse(body.get("id").asText().isBlank(), "id should be non-null/non-blank");
        createdUserId = body.get("id").asText();

        assertResponseMatchesContract("POST", "/users", response);
    }

    @Test
    void createUser_missingFirstName_returns400WithDetails() throws Exception {
        // Omit firstName entirely.
        Map<String, Object> body = Map.of(
                "lastName", "Doe",
                "email", uniqueEmail(),
                "password", VALID_PASSWORD);

        HttpResponse<String> response = postUser(body);

        assertEquals(400, response.statusCode());
        JsonNode tree = parseTree(response.body());
        assertTrue(tree.has("details") && tree.get("details").isArray(),
                "400 body should carry a details array");
        assertTrue(tree.get("details").size() > 0, "details should be non-empty");

        assertResponseMatchesContract("POST", "/users", response);
    }

    @Test
    void createUser_invalidPassword_returns400() throws Exception {
        CreateUserRequest r = validRequest(uniqueEmail());
        r.setPassword(TOO_SHORT_PASSWORD);

        HttpResponse<String> response = postUser(r);

        assertEquals(400, response.statusCode());
        JsonNode tree = parseTree(response.body());
        assertTrue(tree.has("details") && tree.get("details").isArray(),
                "400 body should carry a details array");

        assertResponseMatchesContract("POST", "/users", response);
    }

    @Test
    void createUser_duplicateEmail_returns409() throws Exception {
        String email = uniqueEmail();

        HttpResponse<String> first = postUser(validRequest(email));
        assertEquals(201, first.statusCode(), "first create should succeed");
        createdUserId = parseTree(first.body()).get("id").asText();

        HttpResponse<String> second = postUser(validRequest(email));
        assertEquals(409, second.statusCode(), "second create with same email should conflict");

        assertResponseMatchesContract("POST", "/users", second);
    }
}

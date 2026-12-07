package com.example.usersapi.integration;

import com.example.usersapi.model.CreateUserRequest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for {@code GET /users/{userId}} (JWT-protected).
 *
 * <p>Covers: 200 happy path, 401 no token, 404 unknown userId, 400 invalid UUID format.
 * All live-call tests are guarded by {@code @EnabledIfSystemProperty(it.live=true)} so the suite
 * compiles and the build passes without a running environment. Auth-dependent scenarios obtain a
 * token via {@link IntegrationTestSupport#obtainAccessToken(String, String)}. See
 * {@link IntegrationTestSupport} for configuration and the execution model.</p>
 */
@EnabledIfSystemProperty(named = IntegrationTestSupport.LIVE_PROPERTY, matches = "true")
class GetUserIT extends IntegrationTestSupport {

    private String createdUserId;
    private String createdEmail;

    @AfterEach
    void cleanUp() {
        deleteUserQuietly(createdUserId);
        createdUserId = null;
        createdEmail = null;
    }

    /** Create a user via the public endpoint and return its id; records state for cleanup. */
    private String createUser() throws Exception {
        CreateUserRequest r = new CreateUserRequest();
        r.setFirstName("Jane");
        r.setLastName("Doe");
        createdEmail = uniqueEmail();
        r.setEmail(createdEmail);
        r.setPassword(VALID_PASSWORD);

        HttpRequest req = request("/users")
                .POST(HttpRequest.BodyPublishers.ofString(toJson(r)))
                .build();
        HttpResponse<String> response = send(req);
        assertEquals(201, response.statusCode(), "setup create should succeed");
        createdUserId = parseTree(response.body()).get("id").asText();
        return createdUserId;
    }

    private HttpResponse<String> getUser(String userId, String accessToken) throws Exception {
        HttpRequest.Builder b = request("/users/" + userId).GET();
        if (accessToken != null) {
            b.header("Authorization", "Bearer " + accessToken);
        }
        return send(b.build());
    }

    @Test
    void getUser_happyPath_returns200() throws Exception {
        String userId = createUser();
        String token = obtainAccessToken(createdEmail, VALID_PASSWORD);

        HttpResponse<String> response = getUser(userId, token);

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("X-Request-Id").isPresent(), "X-Request-Id present");
        JsonNode body = parseTree(response.body());
        assertEquals(userId, body.get("id").asText(), "returned id should match");
        assertEquals(createdEmail, body.get("email").asText(), "returned email should match");

        assertResponseMatchesContract("GET", "/users/" + userId, response);
    }

    @Test
    void getUser_noToken_returns401() throws Exception {
        String userId = randomNonexistentUuid();
        HttpResponse<String> response = getUser(userId, null);
        assertEquals(401, response.statusCode());

        assertResponseMatchesContract("GET", "/users/" + userId, response);
    }

    @Test
    void getUser_unknownUserId_returns404() throws Exception {
        // A real user is created so we have a valid token; we then fetch a different, nonexistent id.
        createUser();
        String token = obtainAccessToken(createdEmail, VALID_PASSWORD);

        String unknownId = randomNonexistentUuid();
        HttpResponse<String> response = getUser(unknownId, token);
        assertEquals(404, response.statusCode());

        assertResponseMatchesContract("GET", "/users/" + unknownId, response);
    }

    @Test
    void getUser_invalidUuidFormat_returns400() throws Exception {
        createUser();
        String token = obtainAccessToken(createdEmail, VALID_PASSWORD);

        HttpResponse<String> response = getUser("not-a-valid-uuid", token);
        assertEquals(400, response.statusCode());

        assertResponseMatchesContract("GET", "/users/not-a-valid-uuid", response);
    }
}

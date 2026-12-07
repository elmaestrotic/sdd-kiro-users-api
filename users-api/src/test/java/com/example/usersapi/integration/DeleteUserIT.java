package com.example.usersapi.integration;

import com.example.usersapi.model.CreateUserRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Integration tests for {@code DELETE /users/{userId}} (JWT-protected; owner/admin authorization).
 *
 * <p>Covers: 204 owner deletes self, 204 admin deletes other, 403 non-owner, 401 no token,
 * 404 unknown userId. All live-call tests are guarded by
 * {@code @EnabledIfSystemProperty(it.live=true)} so the suite compiles and the build passes
 * without a running environment.</p>
 *
 * <p>Admin scenarios require a pre-provisioned user in the {@code admin} group; configure its
 * credentials via {@code it.admin.email} / {@code it.admin.password} (or the matching env vars).
 * See {@link IntegrationTestSupport} for configuration and the execution model. Any users that are
 * created but not actually deleted by the test under exercise are cleaned up in {@link #cleanUp()}.</p>
 */
@EnabledIfSystemProperty(named = IntegrationTestSupport.LIVE_PROPERTY, matches = "true")
class DeleteUserIT extends IntegrationTestSupport {

    private final List<String> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // Deleting an already-deleted user is a no-op here (deleteUserQuietly swallows errors).
        createdUserIds.forEach(IntegrationTestSupport::deleteUserQuietly);
        createdUserIds.clear();
    }

    private record CreatedUser(String id, String email, String password) {
    }

    private CreatedUser createUser() throws Exception {
        CreateUserRequest r = new CreateUserRequest();
        r.setFirstName("Jane");
        r.setLastName("Doe");
        String email = uniqueEmail();
        r.setEmail(email);
        r.setPassword(VALID_PASSWORD);

        HttpRequest req = request("/users")
                .POST(HttpRequest.BodyPublishers.ofString(toJson(r)))
                .build();
        HttpResponse<String> response = send(req);
        assertEquals(201, response.statusCode(), "setup create should succeed");
        String id = parseTree(response.body()).get("id").asText();
        createdUserIds.add(id);
        return new CreatedUser(id, email, VALID_PASSWORD);
    }

    private HttpResponse<String> deleteUser(String userId, String accessToken) throws Exception {
        HttpRequest.Builder b = request("/users/" + userId).DELETE();
        if (accessToken != null) {
            b.header("Authorization", "Bearer " + accessToken);
        }
        return send(b.build());
    }

    private static String adminEmail() {
        return System.getProperty("it.admin.email", System.getenv("IT_ADMIN_EMAIL"));
    }

    private static String adminPassword() {
        return System.getProperty("it.admin.password", System.getenv("IT_ADMIN_PASSWORD"));
    }

    @Test
    void deleteUser_ownerDeletesSelf_returns204() throws Exception {
        CreatedUser owner = createUser();
        String token = obtainAccessToken(owner.email(), owner.password());

        HttpResponse<String> response = deleteUser(owner.id(), token);
        assertEquals(204, response.statusCode());

        assertResponseMatchesContract("DELETE", "/users/" + owner.id(), response);
    }

    @Test
    void deleteUser_adminDeletesOther_returns204() throws Exception {
        CreatedUser target = createUser();
        String adminToken = obtainAccessToken(adminEmail(), adminPassword());

        HttpResponse<String> response = deleteUser(target.id(), adminToken);
        assertEquals(204, response.statusCode());

        assertResponseMatchesContract("DELETE", "/users/" + target.id(), response);
    }

    @Test
    void deleteUser_nonOwner_returns403() throws Exception {
        CreatedUser caller = createUser();
        CreatedUser target = createUser();
        String callerToken = obtainAccessToken(caller.email(), caller.password());

        HttpResponse<String> response = deleteUser(target.id(), callerToken);
        assertEquals(403, response.statusCode());

        assertResponseMatchesContract("DELETE", "/users/" + target.id(), response);
    }

    @Test
    void deleteUser_noToken_returns401() throws Exception {
        String userId = randomNonexistentUuid();
        HttpResponse<String> response = deleteUser(userId, null);
        assertEquals(401, response.statusCode());

        assertResponseMatchesContract("DELETE", "/users/" + userId, response);
    }

    @Test
    void deleteUser_unknownUserId_returns404() throws Exception {
        // An admin token passes the owner/admin check so the request reaches the 404 path.
        String adminToken = obtainAccessToken(adminEmail(), adminPassword());

        String userId = randomNonexistentUuid();
        HttpResponse<String> response = deleteUser(userId, adminToken);
        assertEquals(404, response.statusCode());

        assertResponseMatchesContract("DELETE", "/users/" + userId, response);
    }
}

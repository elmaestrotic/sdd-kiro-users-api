package com.example.usersapi.integration;

import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Integration tests for {@code PUT /users/{userId}} (JWT-protected; owner/admin authorization).
 *
 * <p>Covers: 200 owner updates self, 200 admin updates other, 403 non-owner non-admin, 401 no
 * token, 404 unknown userId, 409 email conflict. All live-call tests are guarded by
 * {@code @EnabledIfSystemProperty(it.live=true)} so the suite compiles and the build passes
 * without a running environment.</p>
 *
 * <p>Owner/admin scenarios need real Cognito tokens. An "admin" token requires a user that belongs
 * to the {@code admin} group in the pool; obtain it via
 * {@link IntegrationTestSupport#obtainAccessToken(String, String)} using credentials for a
 * pre-provisioned admin user (configure via system properties {@code it.admin.email} /
 * {@code it.admin.password}). See {@link IntegrationTestSupport} for configuration.</p>
 */
@EnabledIfSystemProperty(named = IntegrationTestSupport.LIVE_PROPERTY, matches = "true")
class UpdateUserIT extends IntegrationTestSupport {

    private final List<String> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        createdUserIds.forEach(IntegrationTestSupport::deleteUserQuietly);
        createdUserIds.clear();
    }

    private record CreatedUser(String id, String email, String password) {
    }

    /** Create a user via the public endpoint, tracking the id for cleanup. */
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

    private HttpResponse<String> putUser(String userId, Object body, String accessToken) throws Exception {
        HttpRequest.Builder b = request("/users/" + userId)
                .PUT(HttpRequest.BodyPublishers.ofString(toJson(body)));
        if (accessToken != null) {
            b.header("Authorization", "Bearer " + accessToken);
        }
        return send(b.build());
    }

    private static UpdateUserRequest firstNameUpdate(String firstName) {
        UpdateUserRequest u = new UpdateUserRequest();
        u.setFirstName(firstName);
        return u;
    }

    private static String adminEmail() {
        return System.getProperty("it.admin.email", System.getenv("IT_ADMIN_EMAIL"));
    }

    private static String adminPassword() {
        return System.getProperty("it.admin.password", System.getenv("IT_ADMIN_PASSWORD"));
    }

    @Test
    void updateUser_ownerUpdatesSelf_returns200() throws Exception {
        CreatedUser owner = createUser();
        String token = obtainAccessToken(owner.email(), owner.password());

        HttpResponse<String> response = putUser(owner.id(), firstNameUpdate("Janet"), token);
        assertEquals(200, response.statusCode());

        assertResponseMatchesContract("PUT", "/users/" + owner.id(), response);
    }

    @Test
    void updateUser_adminUpdatesOther_returns200() throws Exception {
        CreatedUser target = createUser();
        String adminToken = obtainAccessToken(adminEmail(), adminPassword());

        HttpResponse<String> response = putUser(target.id(), firstNameUpdate("AdminEdited"), adminToken);
        assertEquals(200, response.statusCode());

        assertResponseMatchesContract("PUT", "/users/" + target.id(), response);
    }

    @Test
    void updateUser_nonOwnerNonAdmin_returns403() throws Exception {
        CreatedUser caller = createUser();
        CreatedUser target = createUser();
        String callerToken = obtainAccessToken(caller.email(), caller.password());

        HttpResponse<String> response = putUser(target.id(), firstNameUpdate("Nope"), callerToken);
        assertEquals(403, response.statusCode());

        assertResponseMatchesContract("PUT", "/users/" + target.id(), response);
    }

    @Test
    void updateUser_noToken_returns401() throws Exception {
        String userId = randomNonexistentUuid();
        HttpResponse<String> response =
                putUser(userId, firstNameUpdate("Nobody"), null);
        assertEquals(401, response.statusCode());

        assertResponseMatchesContract("PUT", "/users/" + userId, response);
    }

    @Test
    void updateUser_unknownUserId_returns404() throws Exception {
        // An admin token lets the request pass the owner/admin check so it reaches the 404 path.
        String adminToken = obtainAccessToken(adminEmail(), adminPassword());

        String userId = randomNonexistentUuid();
        HttpResponse<String> response =
                putUser(userId, firstNameUpdate("Ghost"), adminToken);
        assertEquals(404, response.statusCode());

        assertResponseMatchesContract("PUT", "/users/" + userId, response);
    }

    @Test
    void updateUser_emailConflict_returns409() throws Exception {
        CreatedUser existing = createUser();
        CreatedUser owner = createUser();
        String ownerToken = obtainAccessToken(owner.email(), owner.password());

        UpdateUserRequest update = new UpdateUserRequest();
        update.setEmail(existing.email()); // collide with an already-registered email

        HttpResponse<String> response = putUser(owner.id(), update, ownerToken);
        assertEquals(409, response.statusCode());

        assertResponseMatchesContract("PUT", "/users/" + owner.id(), response);
    }
}

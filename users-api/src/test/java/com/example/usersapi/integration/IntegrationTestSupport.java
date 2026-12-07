package com.example.usersapi.integration;

import com.example.usersapi.util.JsonMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDeleteUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminInitiateAuthRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminInitiateAuthResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AuthFlowType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Shared support for the Users API integration tests ({@code *IT.java}).
 *
 * <p><strong>Execution model.</strong> These tests exercise a <em>deployed</em> API — either a
 * LocalStack stack (see {@code docker-compose.yml} / {@code samconfig.toml}) or a throwaway AWS
 * test stack. They run under the Maven {@code integration} profile via the failsafe plugin
 * ({@code mvn verify -Pintegration}). Because a live Cognito / LocalStack environment is not
 * guaranteed to be present when these sources are authored or in CI, every test that performs a
 * live HTTP call or Cognito SDK call is guarded with
 * {@code @EnabledIfSystemProperty(named = "it.live", matches = "true")}. With {@code it.live}
 * unset the suite still <em>compiles</em> and the build passes; the live tests are simply skipped.
 * To run them for real, bring up the environment and pass {@code -Dit.live=true} (optionally
 * {@code -Dapi.base.url=...}).</p>
 *
 * <p><strong>Configuration</strong> is read from system properties with environment-variable
 * fallbacks:</p>
 * <ul>
 *   <li>{@code api.base.url} / {@code API_BASE_URL} — base URL of the deployed API
 *       (default {@code http://localhost:3000}).</li>
 *   <li>{@code cognito.endpoint} / {@code COGNITO_ENDPOINT} — Cognito endpoint used for cleanup
 *       and token issuance (default {@code http://localhost:4566}, the LocalStack edge port).</li>
 *   <li>{@code cognito.user.pool.id} / {@code COGNITO_USER_POOL_ID} — User Pool id for admin ops.</li>
 *   <li>{@code cognito.client.id} / {@code COGNITO_CLIENT_ID} — app client id for auth.</li>
 *   <li>{@code aws.region} / {@code AWS_REGION} — region (default {@code us-east-1}).</li>
 * </ul>
 */
public abstract class IntegrationTestSupport {

    /** System property that gates all live-environment tests. */
    protected static final String LIVE_PROPERTY = "it.live";

    private static final String DEFAULT_BASE_URL = "http://localhost:3000";
    private static final String DEFAULT_COGNITO_ENDPOINT = "http://localhost:4566";
    private static final String DEFAULT_REGION = "us-east-1";

    /** Example values that satisfy {@code UserRequestValidator} (see design.md D4). */
    protected static final String VALID_PASSWORD = "Passw0rd!";
    protected static final String TOO_SHORT_PASSWORD = "Pw1!";

    /** Shared JSON mapper for ad-hoc parsing of response bodies. */
    protected static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /** Shared HTTP client for all requests against the deployed API. */
    protected final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    // ----------------------------------------------------------------- config

    protected static String baseUrl() {
        return System.getProperty(
                "api.base.url",
                System.getenv().getOrDefault("API_BASE_URL", DEFAULT_BASE_URL));
    }

    protected static String cognitoEndpoint() {
        return System.getProperty(
                "cognito.endpoint",
                System.getenv().getOrDefault("COGNITO_ENDPOINT", DEFAULT_COGNITO_ENDPOINT));
    }

    protected static String userPoolId() {
        return System.getProperty(
                "cognito.user.pool.id",
                System.getenv().getOrDefault("COGNITO_USER_POOL_ID", ""));
    }

    protected static String clientId() {
        return System.getProperty(
                "cognito.client.id",
                System.getenv().getOrDefault("COGNITO_CLIENT_ID", ""));
    }

    protected static String region() {
        return System.getProperty(
                "aws.region",
                System.getenv().getOrDefault("AWS_REGION", DEFAULT_REGION));
    }

    // ------------------------------------------------------------ JSON helpers

    /** Serialize an object to a JSON string using the project's {@link JsonMapper}. */
    protected static String toJson(Object value) {
        return JsonMapper.toJson(value);
    }

    /** Deserialize a JSON string to the given type using the project's {@link JsonMapper}. */
    protected static <T> T fromJson(String json, Class<T> type) {
        return JsonMapper.fromJson(json, type);
    }

    /** Parse a JSON string into a tree for flexible shape assertions. */
    protected static JsonNode parseTree(String json) {
        try {
            return OBJECT_MAPPER.readTree(json);
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse JSON response: " + json, e);
        }
    }

    // ------------------------------------------------------------ HTTP helpers

    protected HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + path))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json");
    }

    protected HttpResponse<String> send(HttpRequest request) throws Exception {
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    // --------------------------------------------------------- contract checks

    /** Shared OpenAPI contract validator (no-op when {@code docs/openapi.yaml} is absent). */
    protected static final ContractValidator CONTRACT = ContractValidator.instance();

    /**
     * Assert that {@code response} conforms to the OpenAPI contract for {@code method path}.
     *
     * <p>Flattens the response headers into a simple map (first value per name) and delegates to
     * {@link ContractValidator#assertResponseValid}. No-op when the spec file is unavailable, so
     * live tests stay valid even if the contract document is not on disk.</p>
     *
     * @param method HTTP method, e.g. {@code "POST"}
     * @param path   path with the real id substituted, e.g. {@code "/users/<uuid>"}
     * @param response the HTTP response received from the deployed API
     */
    protected static void assertResponseMatchesContract(String method,
                                                        String path,
                                                        HttpResponse<String> response) {
        Map<String, String> headers = response.headers().map().entrySet().stream()
                .filter(e -> !e.getValue().isEmpty())
                .collect(java.util.stream.Collectors.toMap(
                        Map.Entry::getKey,
                        e -> e.getValue().get(0),
                        (a, b) -> a));
        CONTRACT.assertResponseValid(method, path, response.statusCode(), headers, response.body());
    }

    /** Generate a unique email so repeated runs do not collide. */
    protected static String uniqueEmail() {
        return "it-" + System.nanoTime() + "@example.com";
    }

    // --------------------------------------------------------- Cognito cleanup

    /**
     * Build a {@link CognitoIdentityProviderClient} pointed at the configured endpoint
     * (LocalStack by default). Only called when {@code it.live=true}; uses dummy static
     * credentials, which LocalStack accepts.
     */
    protected static CognitoIdentityProviderClient cognitoClient() {
        return CognitoIdentityProviderClient.builder()
                .endpointOverride(URI.create(cognitoEndpoint()))
                .region(Region.of(region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test", "test")))
                .build();
    }

    /**
     * Delete a user by {@code userId} (= Cognito {@code sub}, used as the username). Swallows all
     * exceptions so cleanup never fails a test. No-op if {@code userId} is null/blank.
     */
    protected static void deleteUserQuietly(String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        try (CognitoIdentityProviderClient client = cognitoClient()) {
            client.adminDeleteUser(AdminDeleteUserRequest.builder()
                    .userPoolId(userPoolId())
                    .username(userId)
                    .build());
        } catch (Exception ignored) {
            // Cleanup is best-effort; never fail a test because teardown could not run.
        }
    }

    /**
     * Obtain a Cognito Access Token for {@code email}/{@code password} via admin-initiated auth
     * against the configured endpoint. Only meaningful when {@code it.live=true} and a real
     * user/client exist. Returns the Access Token string, or {@code null} if auth did not yield one.
     */
    protected static String obtainAccessToken(String email, String password) {
        try (CognitoIdentityProviderClient client = cognitoClient()) {
            AdminInitiateAuthResponse response = client.adminInitiateAuth(
                    AdminInitiateAuthRequest.builder()
                            .userPoolId(userPoolId())
                            .clientId(clientId())
                            .authFlow(AuthFlowType.ADMIN_USER_PASSWORD_AUTH)
                            .authParameters(Map.of("USERNAME", email, "PASSWORD", password))
                            .build());
            if (response.authenticationResult() != null) {
                return response.authenticationResult().accessToken();
            }
            return null;
        } catch (Exception e) {
            throw new RuntimeException("Failed to obtain access token for " + email, e);
        }
    }

    /** A syntactically valid UUID that is overwhelmingly unlikely to exist in the pool. */
    protected static String randomNonexistentUuid() {
        return java.util.UUID.randomUUID().toString();
    }
}

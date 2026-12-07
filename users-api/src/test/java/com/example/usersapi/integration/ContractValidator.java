package com.example.usersapi.integration;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.Response;
import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * OpenAPI contract validation helper for the integration suite.
 *
 * <p>Builds a single {@link OpenApiInteractionValidator} from the project's OpenAPI document
 * ({@code docs/openapi.yaml}) and asserts that observed HTTP responses conform to that contract.
 * The suite drives {@link java.net.http.HttpClient} directly (not REST Assured), so this helper
 * uses the framework-agnostic {@code swagger-request-validator-core} module and builds
 * {@link SimpleRequest}/{@link SimpleResponse} instances manually.</p>
 *
 * <p><strong>Spec path resolution.</strong> The spec location is taken from the system property
 * {@code openapi.spec.path}; when unset it defaults to {@code ../docs/openapi.yaml}, resolved
 * relative to the {@code users-api} module directory (the working directory when Maven runs the
 * tests). The repository layout places the contract at {@code <repo>/docs/openapi.yaml} while the
 * Maven module lives at {@code <repo>/users-api}, so the default reaches the shared contract.</p>
 *
 * <p><strong>Graceful skip.</strong> If the spec file cannot be found, the validator is simply not
 * built and {@link #isAvailable()} returns {@code false}; {@link #assertResponseValid} becomes a
 * no-op. This keeps the build green in environments where only the module (not the full repo) is
 * checked out, and lets live tests still exercise their status/header assertions.</p>
 */
final class ContractValidator {

    /** System property naming the OpenAPI document; overrides the default relative location. */
    static final String SPEC_PATH_PROPERTY = "openapi.spec.path";

    /** Default spec location relative to the {@code users-api} module working directory. */
    static final String DEFAULT_SPEC_PATH = "../docs/openapi.yaml";

    private static final ContractValidator INSTANCE = new ContractValidator();

    private final OpenApiInteractionValidator validator;
    private final Path resolvedSpecPath;

    private ContractValidator() {
        Path specPath = Path.of(
                System.getProperty(SPEC_PATH_PROPERTY, DEFAULT_SPEC_PATH)).toAbsolutePath();
        OpenApiInteractionValidator built = null;
        if (Files.isRegularFile(specPath)) {
            built = OpenApiInteractionValidator
                    .createFor(specPath.toString())
                    // The contract models ValidationError as `allOf: [ErrorResponse, {details}]`,
                    // the idiomatic OpenAPI way to compose schemas. The underlying JSON-schema
                    // engine validates each allOf branch in isolation and, because neither branch
                    // alone lists the other's properties, reports spurious "properties not allowed"
                    // errors for a composite object that is in fact valid against the union. We
                    // down-level only that additional-properties rule to IGNORE; required-field,
                    // type, format, and enum checks remain enforced.
                    .withLevelResolver(LevelResolver.create()
                            .withLevel("validation.schema.additionalProperties",
                                    ValidationReport.Level.IGNORE)
                            .build())
                    .build();
        }
        this.resolvedSpecPath = specPath;
        this.validator = built;
    }

    /** Shared singleton — parsing the OpenAPI document once is enough. */
    static ContractValidator instance() {
        return INSTANCE;
    }

    /** True when the OpenAPI document was found and a validator could be built. */
    boolean isAvailable() {
        return validator != null;
    }

    /** The absolute path the validator attempted to load, for diagnostics. */
    Path specPath() {
        return resolvedSpecPath;
    }

    /**
     * Assert that a response conforms to the OpenAPI contract for the given operation.
     *
     * <p>No-op when the spec file is absent (see class docs). When present, any validation error
     * fails the current test with the collected contract-violation messages.</p>
     *
     * @param method  HTTP method, e.g. {@code "POST"} (case-insensitive)
     * @param path    request path as it appears in the spec's {@code paths}, with the real id
     *                substituted, e.g. {@code "/users/<uuid>"}; may include a leading base path
     * @param status  HTTP status code of the response
     * @param headers response headers (may be {@code null})
     * @param body    response body as a string ({@code null} or empty for no-body responses)
     */
    void assertResponseValid(String method,
                             String path,
                             int status,
                             Map<String, String> headers,
                             String body) {
        if (!isAvailable()) {
            return;
        }

        Request.Method httpMethod = Request.Method.valueOf(method.toUpperCase());

        // A request context is required so the validator can resolve the operation that the
        // response belongs to (path + method -> operation -> responses[status]).
        SimpleRequest.Builder requestBuilder = new SimpleRequest.Builder(httpMethod, path);

        SimpleResponse.Builder responseBuilder = new SimpleResponse.Builder(status);
        if (headers != null) {
            headers.forEach(responseBuilder::withHeader);
        }
        if (body != null && !body.isEmpty()) {
            responseBuilder.withBody(body);
        }

        Response response = responseBuilder.build();
        ValidationReport report = validator.validateResponse(path, httpMethod, response);

        if (report.hasErrors()) {
            String messages = report.getMessages().stream()
                    .map(ContractValidator::render)
                    .collect(Collectors.joining(System.lineSeparator()));
            fail("Response for " + method + " " + path + " (status " + status
                    + ") violates the OpenAPI contract:" + System.lineSeparator() + messages);
        }
    }

    /** Render a message with any nested sub-messages so {@code allOf} causes are not hidden. */
    private static String render(ValidationReport.Message message) {
        StringBuilder sb = new StringBuilder()
                .append(message.getLevel()).append(": ").append(message.getMessage());
        for (ValidationReport.Message nested : message.getNestedMessages()) {
            sb.append(System.lineSeparator())
                    .append("    -> ").append(nested.getMessage());
        }
        return sb.toString();
    }
}

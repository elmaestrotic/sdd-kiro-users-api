# Requirements Document

## Introduction

This document defines the requirements for the **Users API**, a serverless HTTP API for creating, retrieving, updating, and deleting user accounts. The API is built on AWS Lambda (Java 21) deployed via AWS SAM, exposed through Amazon API Gateway (HTTP API), and uses Amazon Cognito as the sole user data store. Authentication is enforced through a Cognito JWT authorizer on API Gateway.

The source of truth for endpoint contracts is the OpenAPI 3.0.3 specification (`docs/openapi.yaml`). Email verification, password reset, and social login are explicitly out of scope for this version.

---

## Glossary

| Term | Definition |
|------|-----------|
| **System** | The Users API: all Lambda functions, API Gateway routes, and Cognito integration collectively |
| **Caller** | Any HTTP client that sends a request to the API |
| **Authenticated Caller** | A caller presenting a valid, non-expired Cognito JWT Bearer token |
| **User** | A registered account record stored in the Cognito User Pool |
| **User Pool** | The Amazon Cognito User Pool that is the sole system of record for all user data |
| **JWT** | JSON Web Token issued by the Cognito User Pool and presented in the `Authorization: Bearer` header |
| **UUID** | A universally unique identifier in the format defined by RFC 4122 (e.g., `d290f1ee-6c54-4b01-90e6-d701748f0851`) |
| **ValidationError** | An error response body that includes a `details` array listing each invalid field and the reason it failed validation |
| **ErrorResponse** | An error response body with `status`, `error`, and `message` fields |
| **Lambda** | An AWS Lambda function serving as the compute layer for each API operation |
| **SAM** | AWS Serverless Application Model — the IaC tool used to define and deploy Lambda, API Gateway, and IAM resources |
| **Cold Start** | The initialization latency incurred when a Lambda execution environment is created for the first time or after being idle |
| **IAM Execution Role** | The AWS IAM role assumed by a Lambda function at runtime, governing which AWS resources it may access |

---

## Requirements

### Requirement 1: User Registration (POST /users)

**User Story:** As a new user, I want to register an account by providing my name, email, and password so that I can access the platform.

#### Acceptance Criteria

**1.1** WHEN a caller sends a `POST /users` request with a valid `CreateUserRequest` body, THE SYSTEM SHALL create a new user account in the Cognito User Pool and return HTTP 201 with a `User` response body and a `Location` header containing the URI of the newly created user.

**1.2** WHEN the system creates a new user, THE SYSTEM SHALL generate a UUID as the user's `id` and record the creation timestamp as `createdAt` in ISO 8601 date-time format with timezone offset.

**1.3** WHEN a caller sends a `POST /users` request, THE SYSTEM SHALL treat this endpoint as public and require no JWT or authentication token.

**1.4** WHEN a caller sends a `POST /users` request and the `email` field is already associated with an existing user in the User Pool, THE SYSTEM SHALL return HTTP 409 with an `ErrorResponse` body where `status` is `409`, `error` is `"Conflict"`, and `message` states that a user with that email already exists.

**1.5** WHEN a caller sends a `POST /users` request and one or more required fields (`firstName`, `lastName`, `email`, `password`) are absent or fail validation rules, THE SYSTEM SHALL return HTTP 400 with a `ValidationError` body listing each invalid field and the specific constraint that was violated.

**1.6** WHEN the system creates a new user, THE SYSTEM SHALL never include the user's password in any response body.

---

### Requirement 2: User Retrieval (GET /users/{userId})

**User Story:** As an authenticated user, I want to retrieve account details by user ID so that I can view profile information.

#### Acceptance Criteria

**2.1** WHEN an authenticated caller sends a `GET /users/{userId}` request with a valid UUID, THE SYSTEM SHALL return HTTP 200 with the matching `User` response body containing `id`, `firstName`, `lastName`, `email`, and `createdAt`.

**2.2** WHEN a caller sends a `GET /users/{userId}` request without a JWT or with an invalid or expired JWT, THE SYSTEM SHALL return HTTP 401 before the Lambda is invoked.

> **Platform limitation (API Gateway HTTP API v2):** The JWT authorizer rejects the request and API Gateway returns the response directly, so the Lambda never runs and cannot shape the body. API Gateway HTTP API (`AWS::Serverless::HttpApi`) does **not** support `GatewayResponses` (that feature is exclusive to REST API, `AWS::Serverless::Api`). The 401 body is therefore the fixed API Gateway default `{"message":"Unauthorized"}` with `Content-Type: application/json`, which does **not** conform to the `ErrorResponse` schema. Clients must treat any `401` status as "unauthorized" based on the status code, not the body shape. Making the 401 body conform to `ErrorResponse` would require migrating to REST API or adding a Lambda authorizer — both out of scope for this version.

**2.3** WHEN an authenticated caller sends a `GET /users/{userId}` request and no user exists in the User Pool with the given `userId`, THE SYSTEM SHALL return HTTP 404 with an `ErrorResponse` body where `status` is `404`, `error` is `"Not Found"`, and `message` states that no user was found with the provided ID.

---

### Requirement 3: User Update (PUT /users/{userId})

**User Story:** As an authenticated user, I want to update my profile details so that my account information stays current.

#### Acceptance Criteria

**3.1** WHEN an authenticated caller sends a `PUT /users/{userId}` request with a valid `UpdateUserRequest` body containing at least one field, THE SYSTEM SHALL update the corresponding attributes of the user in the Cognito User Pool and return HTTP 200 with the updated `User` response body.

**3.2** WHEN a caller sends a `PUT /users/{userId}` request without a JWT or with an invalid or expired JWT, THE SYSTEM SHALL return HTTP 401 before the Lambda is invoked.

> **Platform limitation (API Gateway HTTP API v2):** Same as criterion 2.2 — API Gateway returns the fixed default `401` body `{"message":"Unauthorized"}`; HTTP API does not support `GatewayResponses`, so the body does not conform to `ErrorResponse`. Clients rely on the status code.

**3.3** WHEN an authenticated caller sends a `PUT /users/{userId}` request and no user exists in the User Pool with the given `userId`, THE SYSTEM SHALL return HTTP 404 with an `ErrorResponse` body where `status` is `404`, `error` is `"Not Found"`, and `message` states that no user was found with the provided ID.

**3.4** WHEN an authenticated caller sends a `PUT /users/{userId}` request and the `UpdateUserRequest` body contains no properties, THE SYSTEM SHALL return HTTP 400 with a `ValidationError` body indicating that at least one field must be provided.

**3.5** WHEN an authenticated caller sends a `PUT /users/{userId}` request and one or more provided fields fail validation rules, THE SYSTEM SHALL return HTTP 400 with a `ValidationError` body listing each invalid field and the specific constraint that was violated.

**3.6** WHEN an authenticated caller sends a `PUT /users/{userId}` request and the provided `email` is already associated with a different user in the User Pool, THE SYSTEM SHALL return HTTP 409 with an `ErrorResponse` body where `status` is `409`, `error` is `"Conflict"`, and `message` states that a user with that email already exists.

**3.7** WHEN an authenticated caller sends a `PUT /users/{userId}` request, THE SYSTEM SHALL ignore any `password` field in the request body and not modify the user's password.

---

### Requirement 4: User Deletion (DELETE /users/{userId})

**User Story:** As an authenticated user, I want to delete my account so that my data is permanently removed from the platform.

#### Acceptance Criteria

**4.1** WHEN an authenticated caller sends a `DELETE /users/{userId}` request with a valid UUID, THE SYSTEM SHALL permanently remove the user from the Cognito User Pool and return HTTP 204 with no response body.

**4.2** WHEN a caller sends a `DELETE /users/{userId}` request without a JWT or with an invalid or expired JWT, THE SYSTEM SHALL return HTTP 401 before the Lambda is invoked.

> **Platform limitation (API Gateway HTTP API v2):** Same as criterion 2.2 — API Gateway returns the fixed default `401` body `{"message":"Unauthorized"}`; HTTP API does not support `GatewayResponses`, so the body does not conform to `ErrorResponse`. Clients rely on the status code.

**4.3** WHEN an authenticated caller sends a `DELETE /users/{userId}` request and no user exists in the User Pool with the given `userId`, THE SYSTEM SHALL return HTTP 404 with an `ErrorResponse` body where `status` is `404`, `error` is `"Not Found"`, and `message` states that no user was found with the provided ID.

---

### Requirement 5: Input Validation Rules

**User Story:** As an API consumer, I want clear validation feedback so that I can submit correctly formed requests.

#### Acceptance Criteria

**5.1** WHEN any request body includes a `firstName` field, THE SYSTEM SHALL reject values with fewer than 1 or more than 100 characters with a `ValidationError` identifying `firstName` as the offending field.

**5.2** WHEN any request body includes a `lastName` field, THE SYSTEM SHALL reject values with fewer than 1 or more than 100 characters with a `ValidationError` identifying `lastName` as the offending field.

**5.3** WHEN any request body includes an `email` field, THE SYSTEM SHALL reject values that do not conform to RFC 5322 email address format with a `ValidationError` identifying `email` as the offending field.

**5.4** WHEN a `CreateUserRequest` includes a `password` field, THE SYSTEM SHALL reject values with fewer than 8 or more than 16 characters with a `ValidationError` identifying `password` as the offending field.

**5.5** WHEN any request includes a `{userId}` path parameter, THE SYSTEM SHALL reject values that are not valid UUIDs with a `ValidationError` identifying `userId` as the offending field.

---

### Requirement 6: Authentication and Authorization

**User Story:** As a platform operator, I want all user-modifying endpoints protected by JWT authentication so that only authenticated callers can read or change user data.

#### Acceptance Criteria

**6.1** WHEN a caller accesses any endpoint other than `POST /users`, THE SYSTEM SHALL enforce JWT authorization via the Cognito JWT authorizer configured on API Gateway and reject requests without a valid token before the Lambda function is invoked.

**6.2** WHEN API Gateway validates a JWT, THE SYSTEM SHALL verify the token against the Cognito User Pool issuer and reject tokens signed by any other issuer.

**6.3** WHEN a caller sends a `POST /users` request, THE SYSTEM SHALL allow the request to proceed without any JWT token, as this endpoint is explicitly public.

---

### Requirement 7: Data Storage

**User Story:** As a platform operator, I want all user data stored exclusively in Amazon Cognito so that there is no secondary database to maintain or synchronize.

#### Acceptance Criteria

**7.1** THE SYSTEM SHALL store all user profile data (`firstName`, `lastName`, `email`, `createdAt`) exclusively in the Cognito User Pool using Cognito user attributes.

**7.2** THE SYSTEM SHALL retrieve all user profile data exclusively from the Cognito User Pool; no separate database, cache, or file storage may be used as the primary record for user data.

**7.3** THE SYSTEM SHALL map the Cognito-assigned `sub` attribute to the `id` field exposed in all API responses.

---

### Requirement 8: Error Response Format

**User Story:** As an API consumer, I want consistent error response bodies so that I can handle errors programmatically.

#### Acceptance Criteria

**8.1** WHEN a Lambda function returns any HTTP 4xx response (400, 403, 404, 409), THE SYSTEM SHALL include a JSON body conforming to `ErrorResponse` with integer `status`, string `error`, and string `message` fields.

> **Exception — 401 from the JWT authorizer:** The `401 Unauthorized` responses described in criteria 2.2, 3.2, and 4.2 are produced by API Gateway (HTTP API v2) before any Lambda runs. API Gateway returns its fixed default body `{"message":"Unauthorized"}`, which does **not** conform to `ErrorResponse`. This is a known platform limitation of HTTP API (no `GatewayResponses` support) and is explicitly out of scope to remediate in this version. All error responses emitted *by the Lambda functions themselves* conform to `ErrorResponse`.

**8.2** WHEN the system returns HTTP 400 due to field-level validation failures, THE SYSTEM SHALL include a JSON body conforming to `ValidationError`, which extends `ErrorResponse` with a `details` array where each element contains a `field` name and an `issue` description.

**8.3** THE SYSTEM SHALL set the `Content-Type` response header to `application/json` for all responses that include a body.

---

### Requirement 9: Non-Functional: Lambda Cold Start Awareness

**User Story:** As a platform operator, I want the Lambda functions to be configured to minimize cold start impact on API latency.

#### Acceptance Criteria

**9.1** THE SYSTEM SHALL package each Lambda function as a self-contained JAR with no external runtime dependencies that require network resolution at startup, in order to minimize initialization time.

**9.2** WHERE AWS Lambda SnapStart is supported for Java 21, THE SYSTEM SHALL enable SnapStart on all Lambda functions to reduce cold start latency.

---

### Requirement 10: Non-Functional: IAM Least-Privilege

**User Story:** As a platform operator, I want each Lambda function's IAM execution role to grant only the minimum permissions required for its operation.

#### Acceptance Criteria

**10.1** THE SYSTEM SHALL define a dedicated IAM execution role for the Lambda functions that grants only the Cognito User Pool API actions required by each operation (e.g., `cognito-idp:AdminCreateUser`, `cognito-idp:AdminGetUser`, `cognito-idp:AdminUpdateUserAttributes`, `cognito-idp:AdminDeleteUser`).

**10.2** THE SYSTEM SHALL scope all IAM policy statements to the specific Cognito User Pool ARN; wildcard resource permissions are not permitted.

**10.3** THE SYSTEM SHALL define all IAM roles, Lambda functions, and API Gateway resources in an AWS SAM template so that infrastructure changes are version-controlled and repeatable.

---

### Requirement 12: Authorization — Owner and Admin Access Control

**User Story:** As a platform operator, I want `PUT /users/{userId}` and `DELETE /users/{userId}` restricted to the account owner or an administrator, so that users cannot modify or delete accounts that do not belong to them.

#### Acceptance Criteria

**12.1** WHEN an authenticated caller sends a `PUT /users/{userId}` or `DELETE /users/{userId}` request, THE SYSTEM SHALL allow the request to proceed only if the `sub` claim of the caller's Access Token matches the `{userId}` path parameter OR the caller belongs to the Cognito group named `admin`.

**12.2** WHEN an authenticated caller sends a `PUT /users/{userId}` or `DELETE /users/{userId}` request and neither condition in 12.1 is met, THE SYSTEM SHALL return HTTP 403 with an `ErrorResponse` body where `status` is `403`, `error` is `"Forbidden"`, and `message` states that the caller does not have permission to perform this action on the requested resource.

**12.3** WHEN the system evaluates group membership, THE SYSTEM SHALL read the `cognito:groups` claim from the caller's Access Token; no additional Cognito API call is required for this check.

**12.4** WHEN an authenticated caller sends a `GET /users/{userId}` request, THE SYSTEM SHALL NOT apply owner/admin restriction; any authenticated caller may retrieve any user's details.

---

### Requirement 11: Out of Scope

**User Story:** As a product team, I want the boundaries of this version clearly documented so that out-of-scope work is not accidentally implemented.

#### Acceptance Criteria

**11.1** THE SYSTEM SHALL NOT implement email verification flows in this version.

**11.2** THE SYSTEM SHALL NOT implement password reset or forgot-password flows in this version.

**11.3** THE SYSTEM SHALL NOT implement social login or federated identity provider flows in this version.

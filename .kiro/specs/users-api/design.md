# Technical Design Document — Users API

## 0. Overview

### API Summary

The Users API is a serverless HTTP API that provides CRUD operations for user accounts. Amazon Cognito User Pool is the sole system of record; no secondary database exists. The API is exposed through Amazon API Gateway (HTTP API), backed by AWS Lambda functions written in Java 21, and deployed via AWS SAM.

User registration (`POST /users`) is public. All other operations require a valid Cognito-issued JWT Access Token validated by an API Gateway JWT authorizer before the Lambda is ever invoked. `PUT /users/{userId}` and `DELETE /users/{userId}` additionally enforce owner/admin authorization inside Lambda (HTTP 403).

### Endpoints

| Method | Path | Success Code | Error Codes | Auth Required |
|--------|------|-------------|-------------|---------------|
| POST | `/users` | 201 | 400, 409 | No |
| GET | `/users/{userId}` | 200 | 401, 404 | Yes |
| PUT | `/users/{userId}` | 200 | 400, 401, 403, 404, 409 | Yes |
| DELETE | `/users/{userId}` | 204 | 401, 403, 404 | Yes |

### Component Interaction

```
Caller
  │
  ▼
API Gateway (HTTP API)
  │  ├─ JWT Authorizer (GET/PUT/DELETE routes only)
  │  │    └─ Validates Access Token: signature, expiry, issuer, client_id claim
  │  │         ├─ Invalid/missing token → 401 (returned by API Gateway, Lambda not invoked)
  │  │         └─ Valid token → route to Lambda (token claims forwarded in event context)
  │  └─ POST /users has no authorizer → always routes to Lambda
  │
  ▼
AWS Lambda (Java 21, one function per operation)
  │  ├─ Handler: parses API Gateway event, validates input, checks authorization, calls service
  │  ├─ Service: enforces business rules (conflict detection, owner/admin check), calls repository
  │  └─ Repository: wraps Cognito SDK calls (AdminCreateUser, AdminGetUser,
  │                  AdminUpdateUserAttributes, AdminDeleteUser, ListUsers)
  │
  ▼
Amazon Cognito User Pool
  (sole persistent store for all user data)
```

---

## 1. Project Structure

### Maven Project Layout

```
users-api/
├── pom.xml
├── template.yaml
├── src/
│   ├── main/
│   │   └── java/
│   │       └── com/example/usersapi/
│   │           ├── handler/
│   │           │   ├── CreateUserHandler.java
│   │           │   ├── GetUserHandler.java
│   │           │   ├── UpdateUserHandler.java
│   │           │   └── DeleteUserHandler.java
│   │           ├── service/
│   │           │   ├── UserService.java          (interface)
│   │           │   └── UserServiceImpl.java
│   │           ├── repository/
│   │           │   ├── UserRepository.java       (interface)
│   │           │   └── CognitoUserRepository.java
│   │           ├── model/
│   │           │   ├── User.java
│   │           │   ├── CreateUserRequest.java
│   │           │   ├── UpdateUserRequest.java
│   │           │   ├── ErrorResponse.java
│   │           │   ├── ValidationErrorResponse.java
│   │           │   └── ErrorDetail.java
│   │           ├── exception/
│   │           │   ├── ApiException.java
│   │           │   ├── ValidationException.java
│   │           │   ├── ConflictException.java
│   │           │   ├── NotFoundException.java
│   │           │   ├── ForbiddenException.java
│   │           │   └── UnauthorizedException.java
│   │           ├── validator/
│   │           │   └── UserRequestValidator.java
│   │           └── util/
│   │               ├── ResponseBuilder.java
│   │               └── JsonMapper.java
│   └── test/
│       └── java/
│           └── com/example/usersapi/
│               ├── handler/
│               ├── service/
│               └── repository/
```

### Package Responsibilities

| Package | Responsibility | Key Classes |
|---------|---------------|-------------|
| `handler` | Receives API Gateway proxy events, extracts JWT claims, delegates to service, builds HTTP responses | `CreateUserHandler`, `GetUserHandler`, `UpdateUserHandler`, `DeleteUserHandler` |
| `service` | Business rules: conflict detection, owner/admin authorization, validation coordination, orchestration | `UserService` (interface), `UserServiceImpl` |
| `repository` | All Cognito SDK calls; translates Cognito errors into domain exceptions | `UserRepository` (interface), `CognitoUserRepository` |
| `model` | Plain Java objects for request/response shapes matching the OpenAPI schemas | `User`, `CreateUserRequest`, `UpdateUserRequest`, `ErrorResponse`, `ErrorDetail` |
| `exception` | Typed domain exceptions used across service and repository layers | `ApiException`, `ValidationException`, `ConflictException`, `NotFoundException`, `ForbiddenException` |
| `validator` | Field-level validation logic against constraints from the OpenAPI spec | `UserRequestValidator` |
| `util` | Shared utilities: JSON serialization, HTTP response construction, and JWT claims extraction | `ResponseBuilder`, `JsonMapper`, `ClaimsParser` |

---

## 2. SAM Template Design

### Primary Design: One Function Per Operation

The `template.yaml` defines one `AWS::Serverless::Function` per API operation. This satisfies the requirements, provides independent deployment and scaling, and enables per-function least-privilege IAM policies.

> **Alternative considered:** A single "monolithic" Lambda handling all routes is simpler to deploy and has lower cold-start overhead, but it cannot be scoped to per-operation IAM permissions and complicates independent updates. It is rejected in favor of the one-function-per-operation design.

### Resource Overview

```
template.yaml
├── Parameters
│   ├── CognitoUserPoolId          (String)
│   ├── CognitoUserPoolArn         (String)
│   ├── CognitoUserPoolClientId    (String)
│   ├── CognitoIssuerUrl           (String)
│   └── StageName                  (String, default: "v1")
│
├── Globals
│   └── Function
│       ├── Runtime: java21
│       ├── SnapStart: PublishedVersions
│       ├── MemorySize: 512
│       ├── Timeout: 30
│       └── Environment:
│           ├── COGNITO_USER_POOL_ID: !Ref CognitoUserPoolId
│           └── AWS_REGION_NAME: !Ref AWS::Region
│
├── Resources
│   ├── UsersHttpApi                   (AWS::Serverless::HttpApi)
│   ├── CreateUserFunctionRole         (AWS::IAM::Role)
│   ├── GetUserFunctionRole            (AWS::IAM::Role)
│   ├── UpdateUserFunctionRole         (AWS::IAM::Role)
│   ├── DeleteUserFunctionRole         (AWS::IAM::Role)
│   ├── CreateUserFunction             (AWS::Serverless::Function)
│   ├── GetUserFunction                (AWS::Serverless::Function)
│   ├── UpdateUserFunction             (AWS::Serverless::Function)
│   └── DeleteUserFunction             (AWS::Serverless::Function)
│
└── Outputs
    ├── ApiEndpoint
    └── UserPoolId
```

### Cognito User Pool

**Assumption A1:** The Cognito User Pool is created externally (e.g., via a separate SAM/CloudFormation stack or console) and its ID, ARN, and client ID are passed as SAM parameters. This separates the identity store lifecycle from the API deployment lifecycle — common in production so that the User Pool is not accidentally deleted when the API stack is torn down.

If you want the User Pool defined in this same template, add an `AWS::Cognito::UserPool` resource and an `AWS::Cognito::UserPoolClient` resource, then replace the parameter references with `!Ref` and `!GetAtt` intrinsics. The key User Pool settings needed are:

- `UsernameAttributes: [email]` — email as the sign-in identifier; Cognito enforces email uniqueness natively on `AdminCreateUser`
- Custom attributes: `custom:firstName`, `custom:lastName` (mutable — see Section 5)
- `AdminCreateUserConfig.AllowAdminCreateUserOnly: true` — registration goes through `POST /users → AdminCreateUser`; the public Cognito SignUp endpoint is disabled
- Password policy: `MinimumLength: 8`, `RequireLowercase: true`, `RequireUppercase: true`, `RequireNumbers: true`, `RequireSymbols: true`
- An `admin` group for the owner/admin authorization check (see Section 8)

### Login by Email and `userId = sub`

The User Pool is configured with `UsernameAttributes: [email]`. This has two consequences:

**Registration (`POST /users`):** `AdminCreateUser` is called with `username = email`. Cognito generates the `sub` automatically and enforces email uniqueness natively — `UsernameExistsException` fires if the email is already taken.

**Authentication (client-side):** The caller calls `InitiateAuth` with `USERNAME=jane@example.com` and `PASSWORD=...`. Cognito resolves the email and issues Access + ID + Refresh tokens. The Access Token contains `sub = <UUID>`.

**`userId` = `sub`:** The `sub` is the stable, Cognito-generated UUID that the API exposes as `userId`. All server-side admin calls use `username = sub`:

```
AdminGetUser(username = sub)
AdminUpdateUserAttributes(username = sub)
AdminDeleteUser(username = sub)
```

Cognito accepts the `sub` as a username lookup key. This gives O(1) lookups for all operations using the `{userId}` path parameter, with no secondary email scan needed.

**`AllowAdminCreateUserOnly: true`:** The public Cognito SignUp endpoint is disabled. All registrations go through `POST /users`, which calls `AdminCreateUser` from Lambda, followed immediately by `AdminSetUserPassword(Permanent: true)` to skip the `FORCE_CHANGE_PASSWORD` state (Assumption A8).

### API Gateway HTTP API (`UsersHttpApi`)

Access Tokens issued by Cognito do not carry an `aud` claim. The API Gateway JWT authorizer for Cognito Access Tokens must therefore be configured with the **`client_id`** as the audience value, which Cognito places in the `client_id` claim of Access Tokens.

```yaml
UsersHttpApi:
  Type: AWS::Serverless::HttpApi
  Properties:
    StageName: !Ref StageName
    Auth:
      Authorizers:
        CognitoJwtAuthorizer:
          IdentitySource: $request.header.Authorization
          JwtConfiguration:
            Audience:
              - !Ref CognitoUserPoolClientId   # matches the client_id claim in Access Tokens
            Issuer: !Ref CognitoIssuerUrl       # https://cognito-idp.{region}.amazonaws.com/{userPoolId}
      DefaultAuthorizer: CognitoJwtAuthorizer
```

The `DefaultAuthorizer` applies JWT validation to all routes. The `POST /users` route overrides this with `AuthorizationType: NONE`.

### Route-to-Function Wiring

| Route | Function | Authorizer |
|-------|----------|-----------|
| `POST /users` | `CreateUserFunction` | None (public) |
| `GET /users/{userId}` | `GetUserFunction` | `CognitoJwtAuthorizer` |
| `PUT /users/{userId}` | `UpdateUserFunction` | `CognitoJwtAuthorizer` |
| `DELETE /users/{userId}` | `DeleteUserFunction` | `CognitoJwtAuthorizer` |

Each function declares its event in its SAM resource:

```yaml
CreateUserFunction:
  Type: AWS::Serverless::Function
  Properties:
    Handler: com.example.usersapi.handler.CreateUserHandler::handleRequest
    Role: !GetAtt CreateUserFunctionRole.Arn
    Events:
      CreateUser:
        Type: HttpApi
        Properties:
          ApiId: !Ref UsersHttpApi
          Method: POST
          Path: /users
          Auth:
            Authorizer: NONE

GetUserFunction:
  Type: AWS::Serverless::Function
  Properties:
    Handler: com.example.usersapi.handler.GetUserHandler::handleRequest
    Role: !GetAtt GetUserFunctionRole.Arn
    Events:
      GetUser:
        Type: HttpApi
        Properties:
          ApiId: !Ref UsersHttpApi
          Method: GET
          Path: /users/{userId}
          # Inherits DefaultAuthorizer: CognitoJwtAuthorizer

# UpdateUserFunction and DeleteUserFunction follow the same pattern
```

### IAM Execution Roles

One dedicated IAM role per function, each with only the Cognito actions that function requires. See Section 9 for the full policy definitions.

---

## 3. Lambda Handler Design

All handlers implement `RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse>` from the AWS Lambda Java SDK. The API Gateway HTTP API sends `APIGatewayV2HTTPEvent` payloads.

When a JWT authorizer validates an Access Token, API Gateway forwards the token claims to the Lambda in `event.getRequestContext().getAuthorizer().getJwt().getClaims()`. Handlers for `PUT` and `DELETE` extract `sub` and `cognito:groups` from this map to pass to the service layer.

### 3.1 `CreateUserHandler`

**Input:** `APIGatewayV2HTTPEvent` with JSON body matching `CreateUserRequest`.

**Processing:**
1. Deserialize body to `CreateUserRequest` using `JsonMapper`. If body is null, blank, or malformed JSON, return 400 `ValidationError`.
2. Call `UserRequestValidator.validateCreate(request)`. If violations exist, throw `ValidationException`.
3. Call `userService.createUser(request)`.
4. Return 201 with `User` body and `Location: {API_BASE_URL}/users/{id}` header.

**Exception mapping:**
- `ValidationException` → 400 `ValidationError` with `details` array
- `ConflictException` → 409 `ErrorResponse`
- Uncaught `Exception` → 500 (log full stack trace, return generic message)

### 3.2 `GetUserHandler`

**Input:** `APIGatewayV2HTTPEvent` with `userId` path parameter.

**Processing:**
1. Extract `userId` from `pathParameters`.
2. Call `UserRequestValidator.validateUserId(userId)`. If not a valid UUID, throw `ValidationException`.
3. Call `userService.getUserById(userId)`.
4. Return 200 with `User` body.

**Exception mapping:**
- `ValidationException` → 400 `ValidationError`
- `NotFoundException` → 404 `ErrorResponse`
- Note: 401 is handled entirely by API Gateway before Lambda is invoked.

### 3.3 `UpdateUserHandler`

**Input:** `APIGatewayV2HTTPEvent` with `userId` path parameter, JWT claims in request context, and JSON body matching `UpdateUserRequest`.

**Processing:**
1. Extract and validate `userId` (UUID format).
2. Extract `callerSub` from `requestContext.authorizer.jwt.claims.sub` and `callerGroups` from `cognito:groups`.
3. Deserialize body to `UpdateUserRequest`. If body is null/blank/malformed, return 400.
4. Call `UserRequestValidator.validateUpdate(request)`.
5. Call `userService.updateUser(userId, request, callerSub, callerGroups)`.
6. Return 200 with updated `User` body.

**Exception mapping:**
- `ValidationException` → 400 `ValidationError`
- `ForbiddenException` → 403 `ErrorResponse`
- `NotFoundException` → 404 `ErrorResponse`
- `ConflictException` → 409 `ErrorResponse`

### 3.4 `DeleteUserHandler`

**Input:** `APIGatewayV2HTTPEvent` with `userId` path parameter and JWT claims in request context.

**Processing:**
1. Extract and validate `userId` (UUID format).
2. Extract `callerSub` and `callerGroups` from request context claims.
3. Call `userService.deleteUser(userId, callerSub, callerGroups)`.
4. Return 204 with no body.

**Exception mapping:**
- `ValidationException` → 400 `ValidationError`
- `ForbiddenException` → 403 `ErrorResponse`
- `NotFoundException` → 404 `ErrorResponse`

### 3.5 JWT Claims Extraction (`ClaimsParser`)

The `PUT` and `DeleteUserHandler` need the caller's `sub` and group membership from the
JWT claims that API Gateway forwards in the event
(`requestContext.authorizer.jwt.claims`). This extraction is factored into a dedicated
utility, `com.example.usersapi.util.ClaimsParser`, rather than duplicated across handlers:

- `claims(event)` — returns the claims map, or an empty map if the event carries no authorizer context (null-safe).
- `callerSub(event)` — returns the `sub` claim, or `null` if absent.
- `callerGroups(event)` — returns the `cognito:groups` claim parsed into a `List<String>`, or an empty list if absent.

**`cognito:groups` parsing:** API Gateway serializes array claims as a string. Depending on
the path it arrives either as valid JSON (`["admin","users"]`) or in API Gateway's own
bracketed, space-separated form (`[admin users]`). `ClaimsParser.parseGroups` accepts both:
it first attempts JSON deserialization, then falls back to stripping the brackets and
splitting on whitespace/commas. This guards the owner/admin check (Requirement 12.3) against
both serialization formats.

> **Traceability note:** `ClaimsParser` was introduced during implementation (tasks 20 and 21)
> as a refactor to remove duplicated claim-parsing logic from `UpdateUserHandler` and
> `DeleteUserHandler`. It is covered by `ClaimsParserTest`. The test suite also includes
> `EventFixtures` (test-only helper under `src/test/.../handler/`) that builds
> `APIGatewayV2HTTPEvent` instances with configurable body, path parameters, and JWT claims,
> used by the handler unit tests. Neither class changes the approved behavior; they are
> documented here for full requirements-to-code traceability.

### Response Construction (`ResponseBuilder`)

`ResponseBuilder` constructs `APIGatewayV2HTTPResponse` objects with the correct status code, `Content-Type: application/json` header, and serialized body:

```java
ResponseBuilder.ok(Object body)
ResponseBuilder.created(Object body, String location)   // adds Location header
ResponseBuilder.noContent()
ResponseBuilder.error(int status, String error, String message)
ResponseBuilder.validationError(List<ErrorDetail> details)
```

---

## 4. Service Layer Design

### `UserService` Interface

```java
public interface UserService {
    User createUser(CreateUserRequest request);
    User getUserById(String userId);
    User updateUser(String userId, UpdateUserRequest request, String callerSub, List<String> callerGroups);
    void deleteUser(String userId, String callerSub, List<String> callerGroups);
}
```

### `UserServiceImpl`

**`createUser(CreateUserRequest request)`**
- Calls `userRepository.createUser(request)`.
- Repository throws `ConflictException` if the email already exists; propagates to handler.
- Returns the `User` with `id` set to the Cognito `sub`.

**`getUserById(String userId)`**
- Calls `userRepository.findById(userId)`.
- Repository throws `NotFoundException` if Cognito returns `UserNotFoundException`; propagates to handler.

**`updateUser(String userId, UpdateUserRequest request, String callerSub, List<String> callerGroups)`**
- Calls `assertOwnerOrAdmin(userId, callerSub, callerGroups)`. Throws `ForbiddenException` if the check fails.
- Calls `userRepository.findById(userId)` to verify existence. `NotFoundException` propagates if not found.
- If `request.getEmail()` is non-null and differs from the current email, calls `userRepository.existsByEmail(request.getEmail())`. If true, throws `ConflictException`.
- Calls `userRepository.updateUser(userId, request)`.
- Calls `userRepository.findById(userId)` again to retrieve and return the updated `User`.

**`deleteUser(String userId, String callerSub, List<String> callerGroups)`**
- Calls `assertOwnerOrAdmin(userId, callerSub, callerGroups)`. Throws `ForbiddenException` if the check fails.
- Calls `userRepository.findById(userId)` to verify existence. `NotFoundException` propagates.
- Calls `userRepository.deleteUser(userId)`.

**`assertOwnerOrAdmin(String userId, String callerSub, List<String> callerGroups)` (private)**
- Passes if `userId.equals(callerSub)` OR `callerGroups.contains("admin")`.
- Throws `ForbiddenException` otherwise.
- No Cognito API call required; group membership is read directly from the `cognito:groups` claim in the Access Token.

---

## 5. Repository Layer Design (Cognito Integration)

### `CognitoUserRepository`

Wraps the AWS SDK v2 `CognitoIdentityProviderClient`. The `USER_POOL_ID` is injected from the `COGNITO_USER_POOL_ID` environment variable.

### Cognito API Mapping

| Operation | Cognito API | Notes |
|-----------|------------|-------|
| `createUser` | `AdminCreateUser` + `AdminSetUserPassword` | `AdminCreateUser(username=email)` creates the user; Cognito generates `sub`. `AdminSetUserPassword(username=sub, Permanent: true)` removes `FORCE_CHANGE_PASSWORD` state so the user can authenticate immediately |
| `findById` | `AdminGetUser` | Looks up by Cognito username, which is the UUID |
| `existsByEmail` | `ListUsers` with filter `email = "..."` | Used to check email uniqueness before update |
| `updateUser` | `AdminUpdateUserAttributes` | Updates only the attributes present in the request |
| `deleteUser` | `AdminDeleteUser` | Permanently removes the user |

### Attribute Mapping

| API Model Field | Cognito Attribute | Notes |
|----------------|------------------|-------|
| `id` | `sub` | Cognito auto-generates this UUID on user creation; it is immutable |
| `firstName` | `custom:firstName` | Custom attribute; must be declared as mutable in the User Pool schema |
| `lastName` | `custom:lastName` | Custom attribute; must be declared as mutable in the User Pool schema |
| `email` | `email` (standard) | Standard Cognito attribute |
| `createdAt` | `UserCreateDate` (Cognito metadata) | Formatted as ISO 8601 with timezone offset in the response |

**Cognito `username` vs `sub`:** `AdminCreateUser` receives `username = email`. Cognito generates the `sub` automatically. The `sub` is what the API calls `userId`. All subsequent admin calls (`AdminGetUser`, `AdminUpdateUserAttributes`, `AdminDeleteUser`) use `username = sub`, which Cognito resolves as a direct O(1) lookup using the `{userId}` path parameter.

### Cognito Error Translation

| Cognito Exception | Domain Exception | Condition |
|-------------------|-----------------|-----------|
| `UsernameExistsException` | `ConflictException` | Email already registered |
| `AliasExistsException` | `ConflictException` | Email alias already in use |
| `UserNotFoundException` | `NotFoundException` | No user found for the given `sub` username |
| `InvalidParameterException` | `ValidationException` | Cognito rejected a parameter value |
| `InvalidPasswordException` | `ValidationException` | Password does not meet Cognito's policy |
| Any other `CognitoIdentityProviderException` | Re-thrown as `RuntimeException` | Logged; surfaced as 500 |

---

## 6. Exception Handling Strategy

### Exception Hierarchy

```
RuntimeException
└── ApiException (base, abstract — carries int status and String error)
    ├── ValidationException    (HTTP 400, carries List<ErrorDetail>)
    ├── ConflictException      (HTTP 409)
    ├── NotFoundException      (HTTP 404)
    ├── ForbiddenException     (HTTP 403)
    └── UnauthorizedException  (HTTP 401, rarely thrown from Lambda — see note)
```

### Exception-to-HTTP Mapping

| Exception | HTTP Status | `error` field | `message` example |
|-----------|------------|--------------|-------------------|
| `ValidationException` | 400 | `"Bad Request"` | `"Validation failed."` + `details` array |
| `ConflictException` | 409 | `"Conflict"` | `"A user with this email address already exists."` |
| `NotFoundException` | 404 | `"Not Found"` | `"No user found with the provided ID."` |
| `ForbiddenException` | 403 | `"Forbidden"` | `"You do not have permission to perform this action on the requested resource."` |
| `UnauthorizedException` | 401 | `"Unauthorized"` | `"A valid bearer token is required to access this resource."` |
| Uncaught `Exception` | 500 | `"Internal Server Error"` | `"An unexpected error occurred."` |

> **Note on 401 responses:** For routes protected by the JWT authorizer, API Gateway returns 401 before Lambda is invoked. `UnauthorizedException` is included in the hierarchy for completeness and future use.

> **Note on 403 vs 404:** For `PUT` and `DELETE`, the authorization check (`assertOwnerOrAdmin`) runs before the existence check (`findById`). This means a caller without permission receives 403 even if the target user does not exist, which avoids leaking information about which user IDs are valid to unauthorized callers.

---

## 7. Input Validation Strategy

### Approach

Custom validation is implemented in `UserRequestValidator` without a framework dependency (no Bean Validation / Hibernate Validator). This keeps the deployment artifact smaller and avoids framework cold-start initialization, consistent with Requirement 9.1.

### Validation Rules

| Field | Rule | Applies To |
|-------|------|-----------|
| `firstName` | Required for create; 1–100 characters | `CreateUserRequest`, `UpdateUserRequest` |
| `lastName` | Required for create; 1–100 characters | `CreateUserRequest`, `UpdateUserRequest` |
| `email` | Required for create; RFC 5322 format | `CreateUserRequest`, `UpdateUserRequest` |
| `password` | Required for create; 8–16 characters; must match pattern (lowercase, uppercase, digit, special char) | `CreateUserRequest` only |
| `userId` (path param) | Valid UUID (regex `^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`, case-insensitive) | All `{userId}` routes |
| `UpdateUserRequest` body | At least one of `firstName`, `lastName`, `email` must be non-null | `UpdateUserRequest` |

### Password Pattern

```
^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[!@#$%^&*()\-_=+\[\]{}|;:,.<>?]).{8,16}$
```

This pattern is validated in `UserRequestValidator` **and** declared in the OpenAPI spec schema, and is aligned with the Cognito User Pool password policy (see Section 2 and Decision D4).

### `UserRequestValidator` Methods

```java
void validateCreate(CreateUserRequest request);  // validates all four required fields
void validateUpdate(UpdateUserRequest request);  // at least one field + field constraints
void validateUserId(String userId);              // UUID format
```

Each method collects all violations before throwing a single `ValidationException`, so the response lists every invalid field at once.

---

## 8. Security and Authorization

### JWT Authorizer Configuration

| Property | Value |
|----------|-------|
| Token type | Cognito **Access Token** (not ID Token) |
| Token source | `$request.header.Authorization` (Bearer scheme) |
| Issuer | `https://cognito-idp.{region}.amazonaws.com/{userPoolId}` |
| Audience / client_id | Cognito User Pool Client ID (matches the `client_id` claim in Access Tokens — Cognito Access Tokens do not carry `aud`) |

API Gateway validates signature, expiry, issuer, and `client_id` before routing. No JWT validation code is needed inside Lambda.

### Public vs Protected Routes

| Route | Auth | Behavior when no/invalid token |
|-------|------|-------------------------------|
| `POST /users` | None | Always routed to `CreateUserFunction` |
| `GET /users/{userId}` | `CognitoJwtAuthorizer` | API Gateway returns 401 before Lambda |
| `PUT /users/{userId}` | `CognitoJwtAuthorizer` | API Gateway returns 401 before Lambda |
| `DELETE /users/{userId}` | `CognitoJwtAuthorizer` | API Gateway returns 401 before Lambda |

### Owner/Admin Authorization (403)

For `PUT` and `DELETE`, after API Gateway confirms the token is valid (401 cleared), Lambda enforces:

- **Owner check:** `sub` claim from the token equals `{userId}` path parameter.
- **Admin check:** `cognito:groups` claim from the token contains `"admin"`.

If neither condition is met → `ForbiddenException` → 403.

This check runs **before** the existence check to avoid leaking information about valid user IDs to unauthorized callers.

`GET /users/{userId}` has no owner/admin restriction (Requirement 12.4).

### 401 Response Body — Platform Limitation (HTTP API v2)

This API uses **API Gateway HTTP API** (`AWS::Serverless::HttpApi`, payload v2). When the `CognitoJwtAuthorizer` rejects a missing/invalid/expired token, API Gateway returns the `401` directly and the Lambda is never invoked, so the Lambda cannot shape the body.

**HTTP API does not support `GatewayResponses`.** The `GatewayResponses` resource and the `GatewayResponseDefault4XX` override are features of **REST API** (`AWS::Serverless::Api`) only. There is no supported mechanism on HTTP API to replace the authorizer's default 401 body. Consequently:

- The 401 body is the fixed API Gateway default: `{"message":"Unauthorized"}`, served with `Content-Type: application/json`.
- This body does **not** conform to the `ErrorResponse` schema.
- Clients MUST detect unauthorized access by the **HTTP 401 status code**, not by parsing the body.

This is an accepted limitation for this version (see requirements 2.2, 3.2, 4.2, and the exception noted in 8.1). All error responses emitted by the Lambda functions themselves (400, 403, 404, 409) do conform to `ErrorResponse` / `ValidationError`.

**Future options (out of scope):** to make the 401 body conform to `ErrorResponse`, either (a) migrate the API to REST API and configure `GatewayResponses`, or (b) replace the JWT authorizer with a Lambda authorizer that returns a custom denial payload. Both change the approved architecture and are deferred.

> **Prior-design correction:** An earlier revision of this section suggested configuring `UnauthorizedStatusCode` plus a `GatewayResponseDefault4XX` override. That guidance was incorrect for HTTP API and has been removed; those constructs do not exist on HTTP API v2.

---

## 9. IAM Roles

### One Role Per Function (Decision D3)

Each Lambda function has its own IAM execution role with only the Cognito actions it requires, all scoped to the specific User Pool ARN.

```yaml
# CreateUserFunctionRole
Actions: cognito-idp:AdminCreateUser, cognito-idp:AdminSetUserPassword

# GetUserFunctionRole
Actions: cognito-idp:AdminGetUser

# UpdateUserFunctionRole
Actions: cognito-idp:AdminGetUser, cognito-idp:AdminUpdateUserAttributes, cognito-idp:ListUsers

# DeleteUserFunctionRole
Actions: cognito-idp:AdminGetUser, cognito-idp:AdminDeleteUser
```

All roles include `AWSLambdaBasicExecutionRole` (managed policy) for CloudWatch Logs access, and scope the Cognito actions to `Resource: !Ref CognitoUserPoolArn`.

### Full Role Structure (example for `UpdateUserFunctionRole`)

```yaml
UpdateUserFunctionRole:
  Type: AWS::IAM::Role
  Properties:
    AssumeRolePolicyDocument:
      Version: "2012-10-17"
      Statement:
        - Effect: Allow
          Principal:
            Service: lambda.amazonaws.com
          Action: sts:AssumeRole
    ManagedPolicyArns:
      - arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole
    Policies:
      - PolicyName: CognitoAccess
        PolicyDocument:
          Version: "2012-10-17"
          Statement:
            - Effect: Allow
              Action:
                - cognito-idp:AdminGetUser
                - cognito-idp:AdminUpdateUserAttributes
                - cognito-idp:ListUsers
              Resource: !Ref CognitoUserPoolArn
```

The other three roles follow the same structure with their respective action lists.

---

## 10. Non-Functional Aspects

### Logging

All logging uses SLF4J with the AWS Lambda Log4j2 appender. Structured JSON output is recommended for CloudWatch Logs Insights queries.

| Layer | What is logged |
|-------|---------------|
| Handler | Incoming request (method, path, `requestId`); outgoing status; caught exceptions with stack trace; forbidden access attempts (callerSub, targetUserId) |
| Service | Business decision points (conflict detected, authorization outcome); never log passwords or full request bodies |
| Repository | Cognito API called (action, username); Cognito exceptions with full message |

**Correlation ID:** Each handler extracts `requestContext.requestId` and includes it in every log line and in an `X-Request-Id` response header.

### Metrics and Observability

Lambda publishes `Invocations`, `Errors`, `Duration`, and `Throttles` automatically. Additional custom metrics via EMF (Embedded Metric Format):

| Metric | Description |
|--------|-------------|
| `UserCreated` | Each successful `POST /users` |
| `UserNotFound` | Each `NotFoundException` |
| `ValidationFailure` | Each `ValidationException` |
| `ForbiddenAccess` | Each `ForbiddenException` |
| `CognitoError` | Each unexpected Cognito SDK error |

### Configuration via Environment Variables

| Variable | Source | Used By |
|----------|--------|---------|
| `COGNITO_USER_POOL_ID` | SAM parameter | `CognitoUserRepository` |
| `API_BASE_URL` | SAM parameter | `CreateUserHandler` (builds `Location` header) |
| `AWS_REGION` | Lambda runtime (auto-set) | Cognito client initialization |

---

## 11. Testing Strategy

### Unit Tests

All unit tests use JUnit 5 and Mockito.

| Class Under Test | Key Scenarios |
|-----------------|-------------|
| `CreateUserHandler` | Valid request → 201; missing fields → 400; conflict → 409; service exception → 500 |
| `GetUserHandler` | Valid userId → 200; invalid UUID → 400; not found → 404 |
| `UpdateUserHandler` | Owner updates own → 200; admin updates other → 200; non-owner → 403; not found → 404; email conflict → 409; empty body → 400 |
| `DeleteUserHandler` | Owner deletes own → 204; admin deletes other → 204; non-owner → 403; not found → 404 |
| `UserServiceImpl` | Each method: happy path, conflict detection, not-found propagation, owner/admin pass, non-owner fail |
| `CognitoUserRepository` | Mock `CognitoIdentityProviderClient`; verify correct SDK calls and exception translations |
| `UserRequestValidator` | Boundary values for all fields, UUID format, password pattern, empty update body |

### Integration Tests

- **LocalStack:** Run Cognito locally via LocalStack in Docker for CI. Deploy the SAM template against `--endpoint-url http://localhost:4566`.
- **Test User Pool:** Alternatively, use a dedicated AWS test User Pool. Clean up test data after each run.

**OpenAPI contract validation:** Use `swagger-request-validator` in integration tests to assert every response conforms to `docs/openapi.yaml`.

### SAM Local Testing

```bash
sam build
sam local start-api --env-vars env.json
```

---

## 12. Assumptions and Open Questions

### Assumptions

| ID | Assumption |
|----|-----------|
| A1 | The Cognito User Pool is created and managed outside this SAM stack. Its ID, ARN, and client ID are passed as SAM parameters. |
| A2 | The User Pool is configured with `UsernameAttributes: [email]`. Cognito therefore enforces email uniqueness natively on `AdminCreateUser`. The `existsByEmail` / `ListUsers` check is a secondary guard for the update scenario (changing email to one that already exists). |
| A3 | `AdminCreateUser` is called with `username = email`. Cognito generates the `sub`, which becomes the `userId` this API exposes. All subsequent admin calls (`AdminGetUser`, `AdminUpdateUserAttributes`, `AdminDeleteUser`) use `username = sub` — Cognito accepts the `sub` as a username lookup key, giving O(1) access with no secondary scan. |
| A5 | SnapStart (`PublishedVersions`) is enabled globally. All handlers must be safe to restore from a snapshot (no time-sensitive state captured during static initialization). |
| A6 | `custom:firstName` and `custom:lastName` are declared as mutable custom attributes in the User Pool schema before the first deployment. |
| A8 | `AdminSetUserPassword` is called immediately after `AdminCreateUser` with `Permanent: true` to prevent Cognito from placing the user in `FORCE_CHANGE_PASSWORD` state. This lets the user authenticate immediately after `POST /users` returns. |
| A9 | The `Location` header value is built from the `API_BASE_URL` environment variable (e.g., `https://api.example.com/v1`), producing `{API_BASE_URL}/users/{id}`. |

### Open Questions

| ID | Question |
|----|---------|
| Q2 | ~~Does the authorization model require an admin group in the User Pool?~~ **Resolved:** Yes. An `admin` group must exist in the User Pool. Members receive `cognito:groups: ["admin"]` in their Access Token, which `assertOwnerOrAdmin` reads to grant elevated access. See `docs/cognito-prerequisites.md` Section 3. |
| Q4 | What is the target cold-start latency budget? This determines whether SnapStart alone is sufficient or if Provisioned Concurrency is also needed. |
| Q5 | Are there rate limiting or throttling requirements on the API Gateway stage? |
| Q6 | Should the 401 response body from API Gateway's JWT authorizer be customized to match the `ErrorResponse` schema? |

---

## 13. Decisions

This section records decisions made in response to explicit product/architecture direction, so the rationale is traceable.

| ID | Decision | Rationale |
|----|----------|-----------|
| D1 | The JWT authorizer validates **Access Tokens**, not ID Tokens. The `Audience` field in the authorizer is set to the User Pool **Client ID**, which matches the `client_id` claim in Cognito Access Tokens. Cognito Access Tokens do not carry an `aud` claim. | Confirmed by product owner. Access Tokens are the correct token type for API authorization; ID Tokens are for identity assertion on the client side. |
| D2 | `PUT /users/{userId}` and `DELETE /users/{userId}` enforce **owner/admin authorization** inside Lambda (HTTP 403). A caller is authorized if their token's `sub` claim equals `{userId}`, or if their `cognito:groups` claim contains `"admin"`. `GET /users/{userId}` has no such restriction. | New requirement (Requirement 12) confirmed by product owner. The `cognito:groups` claim is read from the Access Token — no extra Cognito API call is needed. |
| D3 | Each Lambda function has its **own dedicated IAM execution role** with only the Cognito actions it requires, scoped to the User Pool ARN. | Confirmed by product owner. Satisfies Requirement 10 (least-privilege) and replaces the earlier shared-role design. |
| D4 | The **password policy** requires 8–16 characters with at least one lowercase letter, one uppercase letter, one digit, and one special character. The OpenAPI spec `pattern` and the Cognito User Pool `PasswordPolicy` are configured identically. The 16-character maximum is enforced in `UserRequestValidator` (Cognito has no upper bound). | Confirmed by product owner. Pattern: `^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[!@#$%^&*()\-_=+\[\]{}|;:,.<>?]).{8,16}$` |
| D5 | `AdminCreateUser` is called with `username = email`. Cognito generates the `sub`, which the API uses as `userId`. `UsernameAttributes: [email]` enables email-based login via `InitiateAuth` and enforces email uniqueness natively. All server-side admin calls use `username = sub` for O(1) lookups. | Replaces the earlier UUID-as-username design. `UsernameAttributes` cannot be changed on a live pool, and using `sub` as `userId` achieves the same result without pool recreation. |

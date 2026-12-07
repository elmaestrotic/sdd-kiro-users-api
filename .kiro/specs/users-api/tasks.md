# Implementation Plan: Users API

## Overview

Implement a serverless Users API on AWS Lambda (Java 21) backed by Amazon Cognito, deployed via AWS SAM. The API provides CRUD operations for user accounts: POST /users (public), GET/PUT/DELETE /users/{userId} (JWT-protected). Tasks are ordered by dependency across 10 phases.

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 1, "tasks": ["1"] },
    { "id": 2, "tasks": ["2", "3"] },
    { "id": 3, "tasks": ["4", "5", "6", "7", "8", "9"] },
    { "id": 4, "tasks": ["10", "11"] },
    { "id": 5, "tasks": ["12"] },
    { "id": 6, "tasks": ["13"] },
    { "id": 7, "tasks": ["14"] },
    { "id": 8, "tasks": ["15"] },
    { "id": 9, "tasks": ["16", "17"] },
    { "id": 10, "tasks": ["18", "19", "20", "21"] },
    { "id": 11, "tasks": ["22", "23", "24", "25", "26", "27"] },
    { "id": 12, "tasks": ["28"] },
    { "id": 13, "tasks": ["29"] },
    { "id": 14, "tasks": ["30"] }
  ]
}
```

## Tasks

- [x] 1. Verify Cognito User Pool configuration (no code deliverable — confirm UsernameAttributes=[email], custom:firstName/lastName as mutable attributes, password policy MinimumLength=8 with all char classes, AllowAdminCreateUserOnly=false; note Pool ID/ARN/ClientId/IssuerUrl for SAM template)

- [x] 2. Initialize Maven project — create users-api/pom.xml with groupId com.example, artifactId users-api, version 1.0.0, Java 21 via maven-compiler-plugin, dependencies (aws-lambda-java-core, aws-lambda-java-events, software.amazon.awssdk:cognitoidentityprovider, jackson-databind, slf4j-api, aws-lambda-java-log4j2, junit-jupiter, mockito-core), maven-shade-plugin for fat uber-JAR (Requirement 9.1)

- [x] 3. Create package skeleton — directories handler/, service/, repository/, model/, exception/, validator/, util/ under src/main/java/com/example/usersapi/ and mirrored under src/test/java/com/example/usersapi/

- [x] 4. Create User model — model/User.java with String id, firstName, lastName, email, createdAt; Jackson @JsonProperty; no password field (Requirement 1.6)

- [x] 5. Create CreateUserRequest model — model/CreateUserRequest.java with String firstName, lastName, email, password

- [x] 6. Create UpdateUserRequest model — model/UpdateUserRequest.java with optional String firstName, lastName, email; no password field (Requirement 3.7)

- [x] 7. Create ErrorDetail model — model/ErrorDetail.java with String field, String issue

- [x] 8. Create ErrorResponse model — model/ErrorResponse.java with int status, String error, String message

- [x] 9. Create ValidationErrorResponse model — model/ValidationErrorResponse.java extending ErrorResponse with List<ErrorDetail> details (matches ValidationError OpenAPI schema)

- [x] 10. Create exception hierarchy — ApiException.java (abstract, int status, String error), ValidationException (400 Bad Request, List<ErrorDetail>), ConflictException (409), NotFoundException (404), ForbiddenException (403), UnauthorizedException (401)

- [x] 11. Create JsonMapper — util/JsonMapper.java singleton ObjectMapper; fromJson throws ValidationException(field=body) if null/blank or malformed JSON; toJson throws RuntimeException on failure; FAIL_ON_UNKNOWN_PROPERTIES=false

- [x] 12. Create ResponseBuilder — util/ResponseBuilder.java static methods: ok(body,requestId)->200, created(body,location,requestId)->201+Location header, noContent(requestId)->204, error(status,error,message,requestId)->ErrorResponse body, validationError(details,requestId)->ValidationErrorResponse body; Content-Type application/json on all body responses; X-Request-Id header when requestId non-null (Requirement 8.3)

- [x] 13. Create UserRequestValidator — validator/UserRequestValidator.java (no framework dependency); validateCreate firstName 1-100 chars, lastName 1-100 chars, email RFC5322, password 8-16 chars with lowercase/uppercase/digit/special (see design.md D4); validateUpdate at least one field non-null; validateUserId UUID format; collect ALL violations before single throw

- [x] 14. Create UserRepository interface — repository/UserRepository.java with methods createUser(CreateUserRequest), findById(String), existsByEmail(String), updateUser(String,UpdateUserRequest), deleteUser(String)

- [x] 15. Create CognitoUserRepository — repository/CognitoUserRepository.java implementing UserRepository; constructor takes CognitoIdentityProviderClient and reads COGNITO_USER_POOL_ID env var; createUser: UUID as username (not email), AdminCreateUser with email/custom:firstName/custom:lastName, AdminSetUserPassword Permanent=true, findById to return User, map UsernameExistsException/AliasExistsException to ConflictException; findById: AdminGetUser map sub->id custom:firstName->firstName custom:lastName->lastName email->email UserCreateDate->createdAt ISO 8601 TZ offset UserNotFoundException->NotFoundException; existsByEmail: ListUsers with filter; updateUser: non-null fields only never password AdminUpdateUserAttributes; deleteUser: AdminDeleteUser; other CognitoIdentityProviderException: log re-throw RuntimeException

- [x] 16. Create UserService interface — service/UserService.java with createUser, getUserById, updateUser(userId,request,callerSub,callerGroups), deleteUser(userId,callerSub,callerGroups)

- [x] 17. Create UserServiceImpl — service/UserServiceImpl.java implements UserService via UserRepository constructor injection; createUser delegates let ConflictException propagate; getUserById delegates let NotFoundException propagate; updateUser: (1) assertOwnerOrAdmin, (2) findById, (3) email conflict check if changed, (4) updateUser, (5) findById and return; deleteUser: (1) assertOwnerOrAdmin, (2) findById, (3) deleteUser; private assertOwnerOrAdmin: pass if userId.equals(callerSub) OR callerGroups.contains("admin") else throw ForbiddenException("You do not have permission to perform this action on the requested resource.") (Requirement 12.1-12.3)

- [x] 18. Create CreateUserHandler — handler/CreateUserHandler.java implements RequestHandler<APIGatewayV2HTTPEvent,APIGatewayV2HTTPResponse>; eager constructor init (SnapStart); extract requestId; deserialize body via JsonMapper, validateCreate, createUser, return 201 with Location=API_BASE_URL+/users/+id; map ValidationException->400, ConflictException->409, Exception->500 with log

- [x] 19. Create GetUserHandler — handler/GetUserHandler.java; extract requestId, extract userId from pathParameters, validateUserId, getUserById, return 200; map ValidationException->400, NotFoundException->404

- [x] 20. Create UpdateUserHandler — handler/UpdateUserHandler.java; extract requestId, extract/validate userId, extract callerSub from claims.sub, extract callerGroups from cognito:groups claim (parse JSON array string to List<String> default empty), deserialize body, validateUpdate, updateUser, return 200; map ValidationException->400, ForbiddenException->403, NotFoundException->404, ConflictException->409

- [x] 21. Create DeleteUserHandler — handler/DeleteUserHandler.java; extract requestId, extract/validate userId, extract callerSub and callerGroups (same cognito:groups JSON array parse), deleteUser, return 204; map ValidationException->400, ForbiddenException->403, NotFoundException->404

- [x] 22. Create template.yaml — users-api/template.yaml; Parameters: CognitoUserPoolId, CognitoUserPoolArn, CognitoUserPoolClientId, CognitoIssuerUrl, StageName(default v1), ApiBaseUrl; Globals.Function: java21 SnapStart PublishedVersions 512MB 30s COGNITO_USER_POOL_ID and API_BASE_URL env vars; UsersHttpApi JWT authorizer Audience=[ClientId] Issuer=IssuerUrl DefaultAuthorizer=CognitoJwtAuthorizer custom 401 body {"status":401,"error":"Unauthorized","message":"A valid bearer token is required to access this resource."}; four IAM roles scoped to CognitoUserPoolArn with AWSLambdaBasicExecutionRole; four Lambda functions CreateUserFunction with Authorizer NONE; Outputs ApiEndpoint UserPoolId (Requirements 9.2, 10.1-10.3)

- [x] 23. Create env.json — users-api/env.json with placeholder COGNITO_USER_POOL_ID and API_BASE_URL for all four functions for sam local start-api; add env.json to .gitignore

- [x] 24. Unit test UserRequestValidator — src/test/java/com/example/usersapi/validator/UserRequestValidatorTest.java; boundary tests firstName/lastName (null/empty/1/100/101 chars), email format, password (7/8/16/17 chars missing char classes), userId UUID format, UpdateUserRequest all-null, multiple simultaneous violations in one throw

- [x] 25. Unit test CognitoUserRepository — src/test/java/com/example/usersapi/repository/CognitoUserRepositoryTest.java; mock CognitoIdentityProviderClient; verify all five methods use UUID as username, correct attribute mapping, all exception translations

- [x] 26. Unit test UserServiceImpl — src/test/java/com/example/usersapi/service/UserServiceImplTest.java; mock UserRepository; verify owner/admin auth (ForbiddenException thrown before repository calls), not-found/conflict propagation, email-unchanged skips existsByEmail

- [x] 27. Unit test each handler — src/test/java/com/example/usersapi/handler/ CreateUserHandlerTest.java (201+Location+X-Request-Id, 400 null/malformed, 409, 500), GetUserHandlerTest.java (200, 400 bad UUID, 404), UpdateUserHandlerTest.java (200 owner/admin, 403, 404, 409, 400 empty + cognito:groups JSON parse), DeleteUserHandlerTest.java (204 owner/admin, 403, 404); mock UserService; build APIGatewayV2HTTPEvent fixtures

- [ ] 28. Set up integration test infrastructure — add Maven profile integration to pom.xml; create samconfig.toml for LocalStack test env (--endpoint-url http://localhost:4566); add docker-compose.yml starting LocalStack with SERVICES=cognito-idp,lambda,apigateway; write README.md documenting setup

- [ ] 29. Write integration tests — src/test/java/com/example/usersapi/integration/ CreateUserIT.java, GetUserIT.java, UpdateUserIT.java, DeleteUserIT.java; use REST Assured or HttpClient; cover POST (201/400/409), GET (200/401/404/400), PUT (200/403/401/404/409), DELETE (204/403/401/404); assert Content-Type, Location, X-Request-Id headers; clean up via AdminDeleteUser after each test

- [ ] 30. Add OpenAPI contract validation — add swagger-request-validator-restassured dependency; wrap HTTP client in each integration test with validator pointing to docs/openapi.yaml; assert every request/response conforms to spec

## Notes

- Task 1 is a verification-only task with no code output.
- Tasks 4-10 (models and exceptions) run in parallel after Task 3.
- Tasks 18-21 (handlers) run in parallel after Tasks 12, 13, 17.
- Tasks 24-27 (unit tests) run in parallel after all handlers complete.
- Integration tests (28-30) require the SAM template (22) and all unit tests to pass first.

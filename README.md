# Users API — Spec-Driven Development with Kiro

A serverless **Users API** built end to end with **Spec-Driven Development (SDD)**: requirements → design → tasks → implementation, with an OpenAPI contract as the source of truth.

Built as the hands-on project for the course *Spec-Driven Development with AI: Kiro and GitHub Spec Kit*.

## Stack

- **Java 21** · AWS Lambda (SnapStart) · API Gateway HTTP API · Amazon Cognito
- **AWS SAM** for infrastructure as code
- **OpenAPI 3** contract, linted with **Spectral** and mocked with **Prism**
- **JUnit 5 + Mockito** unit tests

## Repository layout

```
.kiro/specs/users-api/   Requirements (EARS), technical design and task plan
docs/openapi.yaml        API contract (single source of truth)
docs/cognito-prerequisites.md
users-api/               Java source, tests and SAM template
deploy/                  PowerShell scripts: create Cognito, deploy, test, tear down
.spectral.yaml           Contract linting rules
```

## Endpoints

| Method | Path | Auth | Responses |
|---|---|---|---|
| POST | `/users` | Public | 201, 400, 409 |
| GET | `/users/{userId}` | JWT | 200, 400, 401, 404 |
| PUT | `/users/{userId}` | JWT (owner or `admin`) | 200, 400, 401, 403, 404, 409 |
| DELETE | `/users/{userId}` | JWT (owner or `admin`) | 204, 400, 401, 403, 404 |

`userId` is the Cognito `sub`. Users sign in with their email.

## Key design decisions

- One Lambda function and one least-privilege IAM role per operation.
- Cognito **access tokens** validated by the API Gateway JWT authorizer.
- Authorization rule: only the owner (`sub == userId`) or a member of the `admin` group can update or delete.
- Password policy is identical in the contract, the Java validator and Cognito.
- Self sign-up disabled in Cognito (`AllowAdminCreateUserOnly`); users are created only through `POST /users`.

Full rationale in `.kiro/specs/users-api/design.md`.

## Run it

```powershell
# Validate the contract
npx spectral lint docs/openapi.yaml

# Mock the API from the contract
prism mock docs/openapi.yaml

# Unit tests
cd users-api
mvn test
```

### Deploy to AWS (PowerShell)

Requires AWS CLI v2 (configured), AWS SAM CLI, Maven and a JDK.

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\deploy\01-crear-cognito.ps1
.\deploy\02-desplegar-api.ps1
.\deploy\03-probar-api.ps1
.\deploy\04-borrar-todo.ps1   # tear everything down
```

## Known limitation

When the token is missing or invalid, the 401 is returned by API Gateway (`{"message":"Unauthorized"}`), not by the `ErrorResponse` schema in the contract; HTTP APIs do not allow customizing that body.

## Author

**Alexander Narváez Berrío** — [LinkedIn](https://www.linkedin.com/in/alexnarvaez/) · [GitHub](https://github.com/elmaestrotic)

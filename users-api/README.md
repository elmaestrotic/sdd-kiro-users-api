# Users API

A serverless Users API running on AWS Lambda (Java 21), backed by Amazon Cognito for identity
storage and authentication, and deployed with the AWS SAM framework.

The API exposes CRUD operations for user accounts:

| Method | Path              | Auth            | Description              |
|--------|-------------------|-----------------|--------------------------|
| POST   | `/users`          | Public          | Register a new user      |
| GET    | `/users/{userId}` | JWT (Cognito)   | Fetch a user by id       |
| PUT    | `/users/{userId}` | JWT (owner/admin) | Update a user          |
| DELETE | `/users/{userId}` | JWT (owner/admin) | Delete a user          |

User identity is managed entirely by a Cognito User Pool. The Cognito `sub` is the `userId` this
API exposes. There is no separate database.

## Prerequisites

- **Java 21** (JDK 21) — the Lambda runtime and compile target
- **Maven** 3.9+ — build and test
- **Docker** — required for LocalStack (integration tests) and `sam local`
- **AWS SAM CLI** — build, local invocation, and deployment
- **AWS CLI** — managing Cognito resources and inspecting deployed stacks

A Cognito User Pool must exist before deploying. See
[docs/cognito-prerequisites.md](../docs/cognito-prerequisites.md) for the required pool settings,
custom attributes, `admin` group, and app client configuration, plus the SAM parameters to collect.

## Build

```bash
mvn clean package
```

This compiles the project and produces the shaded (uber) JAR used by the Lambda functions.

## Unit tests

Unit tests (`*Test.java`) run with surefire:

```bash
mvn test
```

Integration tests (`*IT.java`) are excluded from this phase.

## Integration tests

Integration tests (`*IT.java`) run against LocalStack via the `integration` Maven profile.

1. Start LocalStack (Cognito, Lambda, API Gateway) in the background:

   ```bash
   docker compose up -d
   ```

   LocalStack listens on `http://localhost:4566`. Point SAM/AWS CLI commands at it with
   `--endpoint-url http://localhost:4566` (see `samconfig.toml`).

2. Run the integration tests:

   ```bash
   mvn verify -Pintegration -Dit.live=true
   ```

   This runs unit tests (surefire) and then integration tests (failsafe).

   > **Important:** The integration tests are gated with
   > `@EnabledIfSystemProperty(named = "it.live", matches = "true")`. Without the
   > `-Dit.live=true` flag they are **skipped silently** and the build still passes
   > green without validating anything against a live environment. You MUST pass
   > `-Dit.live=true` **and** have LocalStack running (step 1) for the integration
   > tests to actually execute.
   >
   > Admin-role scenarios additionally require a pre-provisioned user in the Cognito
   > `admin` group, supplied via `-Dit.admin.email=<email> -Dit.admin.password=<pwd>`.
   > The API base URL and Cognito endpoint default to LocalStack
   > (`http://localhost:3000` and `http://localhost:4566`); override with
   > `-Dapi.base.url=...` if needed.

3. Stop LocalStack when done:

   ```bash
   docker compose down
   ```

## Run locally

Build the SAM artifacts and start the API locally:

```bash
sam build
sam local start-api --env-vars env.json
```

`env.json` supplies the per-function environment variables (`COGNITO_USER_POOL_ID`,
`API_BASE_URL`) for local invocation.

## Deploy

Deploy with SAM using a named config environment from `samconfig.toml`:

```bash
sam deploy --config-env <env>
```

The stack requires the following parameters (collect them as described in
[docs/cognito-prerequisites.md](../docs/cognito-prerequisites.md) §6):

- `CognitoUserPoolId` — the User Pool id
- `CognitoUserPoolArn` — the User Pool ARN (scopes the Lambda IAM roles)
- `CognitoUserPoolClientId` — app client id (JWT authorizer audience)
- `CognitoIssuerUrl` — `https://cognito-idp.{region}.amazonaws.com/{userPoolId}`
- `ApiBaseUrl` — API domain + stage, e.g. `https://api.example.com/v1`
- `StageName` — API stage (default `v1`)

Pass parameters on the command line if they are not in the config file:

```bash
sam deploy \
  --parameter-overrides \
    CognitoUserPoolId=<pool-id> \
    CognitoUserPoolArn=<pool-arn> \
    CognitoUserPoolClientId=<client-id> \
    CognitoIssuerUrl=https://cognito-idp.us-east-1.amazonaws.com/<pool-id> \
    ApiBaseUrl=https://api.example.com/v1
```

## Further reading

- [Cognito User Pool prerequisites](../docs/cognito-prerequisites.md) — required pool configuration,
  `admin` group, app client, and the SAM parameters to deploy this API.

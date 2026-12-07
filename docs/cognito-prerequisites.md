# Cognito User Pool — Prerequisites

This document describes the external Cognito User Pool configuration that must exist before deploying the Users API SAM stack. The pool is managed outside the stack (see design.md Assumption A1).

---

## 1. Username Strategy — `UsernameAttributes: [email]` with `sub` as `userId`

The User Pool is configured with `UsernameAttributes: [email]`. This means:

- Cognito uses the email address as the sign-in identifier for `InitiateAuth` / `USER_PASSWORD_AUTH`.
- `AdminCreateUser` is called with `username = email`. Cognito generates the `sub` automatically.
- **The `sub` Cognito generates is the `userId` this API exposes.** It is a UUID v4, stable and immutable for the life of the user in this pool.
- All server-side admin calls (`AdminGetUser`, `AdminUpdateUserAttributes`, `AdminDeleteUser`) use `username = sub` (the `userId` from the path parameter), which Cognito accepts as a lookup key.

**Why not a UUID as username (`AliasAttributes` approach):** `UsernameAttributes: [email]` is already set and cannot be changed on a live pool. Using `sub` as `userId` achieves the same O(1) server-side lookup without pool recreation. The only difference from the original design is that `AdminCreateUser` receives `username = email` instead of a generated UUID — Cognito then assigns the `sub`.

---

## 2. Required Pool Settings

Before deploying, confirm each setting on the User Pool:

- `UsernameAttributes: [email]` — email is the sign-in identifier; Cognito enforces email uniqueness on `AdminCreateUser`
- `custom:firstName` declared as a **mutable** custom attribute in the pool schema
- `custom:lastName` declared as a **mutable** custom attribute in the pool schema
- Password policy: `MinimumLength: 8`, `RequireLowercase: true`, `RequireUppercase: true`, `RequireNumbers: true`, `RequireSymbols: true` (the 16-character upper bound is enforced by `UserRequestValidator`, not Cognito)
- `AdminCreateUserConfig.AllowAdminCreateUserOnly: true` — registration goes through `POST /users → AdminCreateUser` in Lambda; the public Cognito SignUp endpoint must not be open

---

## 3. Admin Group

The authorization model (`PUT`/`DELETE` owner-or-admin check) requires an `admin` group in the User Pool. Members of this group get the `cognito:groups: ["admin"]` claim in their Access Token, which `UserServiceImpl.assertOwnerOrAdmin` reads.

Create the group before the first deployment:

```bash
aws cognito-idp create-group \
  --user-pool-id <USER_POOL_ID> \
  --group-name admin \
  --description "Users with full administrative access to the Users API"
```

Add admin users:

```bash
aws cognito-idp admin-add-user-to-group \
  --user-pool-id <USER_POOL_ID> \
  --username <sub-of-user> \
  --group-name admin
```

---

## 4. App Client Configuration

The App Client is used by callers to authenticate and obtain Access Tokens.

Required settings:

- **No client secret** — the client is used from mobile/browser or server-side flows that do not embed a secret
- **Auth flows to enable:**
  - `ALLOW_USER_PASSWORD_AUTH` — `USER_PASSWORD_AUTH` flow for `InitiateAuth`
  - `ALLOW_REFRESH_TOKEN_AUTH` — token refresh
  - `ALLOW_USER_SRP_AUTH` — SRP flow (recommended for production clients)
- **Read attributes:** `email`, `custom:firstName`, `custom:lastName`, `sub`
- **Write attributes:** `email`, `custom:firstName`, `custom:lastName`

The `CognitoUserPoolClientId` SAM parameter must be set to this client's ID. The JWT authorizer uses it as the `Audience` value (Cognito Access Tokens carry `client_id`, not `aud`).

---

## 5. `AdminSetUserPassword` after `AdminCreateUser`

`POST /users` calls `AdminCreateUser` followed immediately by `AdminSetUserPassword(Permanent: true)`. This is required (design.md Assumption A8) to move the user out of `FORCE_CHANGE_PASSWORD` state so they can authenticate immediately after registration without a password-reset flow.

The Lambda execution role for `CreateUserFunction` must include both `cognito-idp:AdminCreateUser` and `cognito-idp:AdminSetUserPassword` (see template.yaml `CreateUserFunctionRole`).

---

## 6. SAM Parameters to Collect

Record these before running `sam deploy`:

| SAM Parameter | Where to find it |
|---|---|
| `CognitoUserPoolId` | User Pool → General settings → Pool Id |
| `CognitoUserPoolArn` | User Pool → General settings → Pool ARN |
| `CognitoUserPoolClientId` | User Pool → App clients → App client id |
| `CognitoIssuerUrl` | `https://cognito-idp.{region}.amazonaws.com/{userPoolId}` |
| `ApiBaseUrl` | Your API domain + stage, e.g. `https://api.example.com/v1` |

# Development

How the code is organised and how it is changed. Running the application is described in the [README](../README.md);
what the API does is in [API.md](API.md); the rules a change must keep are in [REQUIREMENTS.md](REQUIREMENTS.md).

## Modules

The application follows hexagonal architecture. Dependencies point towards `core`.

| Module      | Content                                                          | Depends on    |
|-------------|------------------------------------------------------------------|---------------|
| `core`      | Domain, ports and use cases. Plain Kotlin without framework dependencies. | -             |
| `adapters`  | Adapters connecting the ports to the outside world.              | `core`        |
| `bootstrap` | Application entry point, dependency wiring and packaging.        | `core`, `adapters` |

Packages of the `core` module (`pl.szczeliniak.gifter.core`):

- `domain` - domain model and rules shared by the features: errors, text validation, ids, the current day in `Europe/Warsaw`, and `Secret` for values that must not be printed
- `port.inbound` - use case interfaces called by the adapters
- `usecase` - use case implementations
- `port.outbound` - what the use cases need from the outside, implemented by the adapters

Packages of the `adapters` module (`pl.szczeliniak.gifter.adapters`):

- `http` - inbound HTTP adapter based on Vert.x Web, including OpenAPI routing, common error handling, and the limits of attempts (counted in Redis, shared by all instances)
- `http.handlers` - one `OperationHandler` per operation of the contract, each in its own file, with its test in the same package of the test sources
- `persistence` - PostgreSQL connection pool (HikariCP, Jdbi) and Flyway migrations in `adapters/src/main/resources/db/migration`
- `mail` - SMTP adapter (Angus Mail), sending in the background, and the mails in Polish and English, each as HTML with a plain text version
- `security` - Argon2id password hashing and random tokens

Tests of an operation call it through `ContractCheck`, which fails when the response differs from the served specification: an undeclared status (every operation declares its errors, including `400`, `413` where it takes a body, and `500`), a wrong or undeclared field, or a body where none is expected. Errors must have the common `{"error": ...}` shape, which the specification describes as the `Error` schema, and the `X-Request-Id` header, which every response carries.

HTTP helpers for tests live in `adapters/src/testFixtures` and are available to other modules through `testFixtures(project(":adapters"))`.

What the modules share in the build (Kotlin on Java 25, ktlint, coverage, the log of the tests) is a convention plugin in `build-logic`. A module applies it with `id("gifter.kotlin-conventions")`, and the versions of its plugins are in `gradle/libs.versions.toml`.

## Adding an operation

Routes and request validation are built from the served specification when the application starts. To implement an operation:

1. Describe it in `adapters/src/main/resources/openapi.yaml`.
2. Implement `OperationHandler` with its `operationId` in the `adapters` module.
3. Declare the handler in `applicationModule()` of the `bootstrap` module: `singleOf(::SomeHandler) bind OperationHandler::class`.

Dependencies are wired with [Koin](https://insert-koin.io/), used in `bootstrap` only. Every handler runs on its own virtual thread, so it can call blocking code such as a database driver.

The application does not start when the operations and the handlers do not match.

Email addresses have no `format` in the contract, because its validation rejects non-ASCII domains.

## Logs and errors

Every request is logged when it arrives and when its response ends, for every endpoint: `--> POST /api/auth/login` and `<-- 200 POST /api/auth/login 12 ms`. Only the method, the path, the status and the time are written, never the query, the headers or the body, as they carry passwords, tokens and addresses. The checks of `/health` are logged at the debug level only.

Every response has an `X-Request-Id` header, and the same id is printed in square brackets in every log line of the request, including the logs of the handler and of the mails it sent. A caller may send its own `X-Request-Id` of up to 64 letters, digits, dots, dashes and underscores, which the application keeps. Anything else is replaced with a new id.

Outside `/api` the application provides:

| Path | Content |
|------|---------|
| `/health` | `200` `{"status":"UP"}`, or `503` `{"status":"DOWN"}` when the database is unreachable |
| `/openapi.yaml` | the served specification, only with `SWAGGER_ENABLED=true` |
| `/swagger-ui/` | Swagger UI, available without authentication, only with `SWAGGER_ENABLED=true` |

Errors are returned as JSON with the HTTP reason phrase, for example `404` `{"error":"Not Found"}`. A wrong password in `changePassword` and `deleteUser` adds `"code":"WRONG_PASSWORD"` to its `400`, which tells it apart from a body that breaks the contract; no other error has a `code`. A request that does not match the specification gets `400`, and a body over 64 KiB `413`. Details of errors are not exposed to the client, only logged. If an error occurs after the response has started, the connection is broken instead.

A use case refuses a request by throwing a `DomainException`, which becomes `400`, `401`, `403`, `404`, `409` or `410`.

Passwords and tokens must not reach the logs. Keep them in `Secret`, and do not put values sent by the user into error messages. Database errors are stripped of row contents and statement arguments.

## Stored data

Email addresses are trimmed and compared without regard to case, also when a non-ASCII domain is written in its ASCII form. Non-ASCII characters before the `@` are not accepted. Passwords are stored as Argon2id hashes, and login and mail tokens as SHA-256 hashes.

Expired tokens of a user are removed when a new one is made.

Logging uses SLF4J with Logback, configured in `bootstrap/src/main/resources/logback.xml`.

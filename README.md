# Gifter

[![vert.x](https://img.shields.io/badge/vert.x-5.2.5-purple.svg)](https://vertx.io)

## Modules

The application follows hexagonal architecture. Dependencies point towards `core`.

| Module      | Content                                                          | Depends on    |
|-------------|------------------------------------------------------------------|---------------|
| `core`      | Domain, ports and use cases. Plain Kotlin without framework dependencies. | -             |
| `adapters`  | Adapters connecting the ports to the outside world.              | `core`        |
| `bootstrap` | Application entry point, dependency wiring and packaging.        | `core`, `adapters` |

Packages of the `core` module (`pl.szczeliniak.gifter.core`):

- `domain` - domain model
- `port.inbound` - use case interfaces called by the adapters
- `usecase` - use case implementations

Packages of the `adapters` module (`pl.szczeliniak.gifter.adapters`):

- `http` - inbound HTTP adapter based on Vert.x Web, including OpenAPI routing and common error handling

HTTP helpers for tests live in `adapters/src/testFixtures` and are available to other modules through `testFixtures(project(":adapters"))`.

## Building

The project requires JDK 25, used both to build and to run the application.

To launch your tests:

```
./gradlew clean check
```

Test classes that start a real HTTP server are named `*IntegrationTest`, unit tests `*Test`. Both run in `check`.

`check` also verifies the code style with [ktlint](https://pinterest.github.io/ktlint/), configured through `.editorconfig`. To fix violations automatically:

```
./gradlew ktlintFormat
```

`check` fails when line coverage across all modules drops below 80% ([Kover](https://github.com/Kotlin/kotlinx-kover)). To generate the HTML report in `build/reports/kover/html/`:

```
./gradlew koverHtmlReport
```

GitHub Actions (`.github/workflows/check.yml`) runs on every pushed branch and published release. It runs `./gradlew check assemble` and then builds the Docker image for `linux/amd64` and `linux/arm64`, published to Docker Hub as `<DOCKERHUB_USERNAME>/gifter-backend`:

| Event                  | Published tags               |
|------------------------|------------------------------|
| Push to another branch | none, the image is only built |
| Push to `main`         | `main`                       |
| Published release      | the release tag and `latest` |

Publishing needs two secrets of the GitHub repository (Settings, Secrets and variables, Actions): `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN`, a Docker Hub access token with write permission.

Dependabot (`.github/dependabot.yml`) proposes updates of Gradle dependencies, GitHub Actions and Docker base images weekly. A new major Java version is not proposed, it has to be changed by hand.

To package your application:

```
./gradlew clean assemble
```

The fat JAR is written to `bootstrap/build/libs/` and can be run directly:

```
java -jar bootstrap/build/libs/gifter-1.0.0-SNAPSHOT-fat.jar
```

To run your application:

```
./gradlew clean run
```

The HTTP server listens on port 8888. Set the `HTTP_PORT` environment variable to use another one:

```
HTTP_PORT=9000 ./gradlew run
```

The application does not start when the value is not a number between 1 and 65535.

## Docker

The image is built from source, so only Docker is required:

```
docker build -t gifter .
docker run --rm -p 8888:8888 gifter
```

Alternatively, use Docker Compose. `HTTP_PORT` sets the port both on the host and in the container (default 8888). The port is published on `127.0.0.1` only, and the container health is checked with `/health`:

```
docker compose up --build
HTTP_PORT=9000 docker compose up --build
```

## API

The API is described by the OpenAPI specification in `adapters/src/main/resources/openapi.json`. Routes and request validation are built from it when the application starts.

The running application serves the specification at `/openapi.json` and the Swagger UI at `http://localhost:8888/swagger-ui/`. Both are available without authentication. To add an endpoint:

1. Describe the operation with a unique `operationId` in the specification.
2. Implement `OperationHandler` with the same `operationId` in the `adapters` module.
3. Register the handler in `MainVerticle`.

The application does not start when the operations and the handlers do not match.

| Method | Path           | Response                              |
|--------|----------------|---------------------------------------|
| `GET`  | `/hello/world` | `200` `{"message":"Hello, World!"}`   |
| `GET`  | `/health`      | `200` `{"status":"UP"}`               |

```
curl http://localhost:8888/hello/world
```

`/health` confirms that the server handles requests. It does not check external dependencies.

Errors are returned as JSON with the HTTP reason phrase, for example `404` `{"error":"Not Found"}`. A request that does not match the OpenAPI specification gets `400` `{"error":"Bad Request"}`. Details of errors are not exposed to the client, only logged. If an error occurs after the response has started, the connection is broken instead.

Logging uses SLF4J with Logback, configured in `bootstrap/src/main/resources/logback.xml`.

## Help

- [Vert.x Documentation](https://vertx.io/docs/)

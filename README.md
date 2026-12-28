# Gifter

[![vert.x](https://img.shields.io/badge/vert.x-5.2.5-purple.svg)](https://vertx.io)

## Building

The project requires JDK 25, used both to build and to run the application.

The tests need a running Docker, as they start PostgreSQL and Mailpit with [Testcontainers](https://testcontainers.com/).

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

GitHub Actions (`.github/workflows/check.yml`) runs on every pushed branch and published release. It runs `./gradlew check assemble`, scans the repository and the image for security problems, and then builds the Docker image for `linux/amd64` and `linux/arm64`, published to Docker Hub as `<DOCKERHUB_USERNAME>/gifter-backend`:

| Event                  | Published tags               |
|------------------------|------------------------------|
| Push to another branch | none, the image is only built |
| Push to `main`         | `main`                       |
| Published release      | the release tag and `latest` |

The layers of the image, the dependencies of the build above all, are kept between runs in the cache of GitHub Actions, so a run that changes only the sources does not download them again; a cache that cannot be used only makes the build slower. A failed `check` keeps the HTML reports of the tests for 7 days as the artifact `test-reports` of the run.

Publishing needs two secrets of the GitHub repository (Settings, Secrets and variables, Actions): `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN`, a Docker Hub access token with write permission.

Security checks ([Trivy](https://trivy.dev/)) fail the build on a finding of high or critical severity:

- the repository is scanned for secrets and misconfiguration (the Dockerfile, the compose file, the workflows);
- the image is built for `linux/amd64` and scanned for known vulnerabilities in the operating system and in the dependencies packed in the JAR. Only findings that have a fix are reported. One that cannot be fixed yet is listed in `.trivyignore.yaml` with a reason and an end date, after which it fails again.

The GitHub Actions are pinned to commits and the base images of the Dockerfile and of `compose.env.yaml` to digests, so what runs does not change without a commit. The tag stays in a comment, or in the image name, for reading. To move to a newer one, take the commit of the tag or the digest of the image, as Dependabot does.

Dependabot (`.github/dependabot.yml`) proposes updates of Gradle dependencies, GitHub Actions (with the pinned commits) and Docker base images (with the pinned digests) weekly. A new major Java version is not proposed, it has to be changed by hand.

To package your application:

```
./gradlew clean assemble
```

The fat JAR is written to `bootstrap/build/libs/` and can be run directly with `java -jar`.

The application needs all the variables of the Configuration section. `local.env` sets them for the services of `docker compose -f compose.env.yaml up -d`, so the JAR runs with:

```
set -a; source local.env; set +a
java -jar bootstrap/build/libs/gifter-1.0.0-SNAPSHOT-fat.jar
```

To run your application from Gradle, start the environment (database, Redis, Mailpit and Adminer) first:

```
docker compose -f compose.env.yaml up -d
./gradlew clean runLocal
```

The `runLocal` task reads the variables from `local.env`; a variable already set in your environment wins. With other ports of Compose, change `local.env`. In IntelliJ IDEA use the Gradle tool window: `bootstrap > Tasks > application > runLocal`, with Debug from its context menu, to run it with a debugger. To run the main class without Gradle, point the environment variables of its run configuration at `local.env`. Only one application may use `HTTP_PORT` at a time, so stop the application container (`docker compose -f compose.env.yaml -f compose.app.yaml down`) before running `runLocal`.

## Configuration

The application reads environment variables and has no defaults, except for the five variables at the end of the table, which may be left out. It does not start when a variable is missing or invalid, and lists every problem found.

| Variable            | Default                                   | Meaning |
|---------------------|-------------------------------------------|---------|
| `HTTP_PORT`         | required                                  | port of the HTTP server |
| `APP_URL`           | required                                  | address of the web application, used in links in mails |
| `DATABASE_URL`      | required                                  | PostgreSQL JDBC address, for example `jdbc:postgresql://localhost:5432/gifter` |
| `DATABASE_USER`     | required                                  | database user |
| `DATABASE_PASSWORD` | required, not empty                       | database password |
| `REDIS_URL`         | required                                  | Redis, where the [limits of attempts](#redis) are counted: `redis://host:6379` or `rediss://host:6379` (TLS), with `redis://:password@host:6379` for a password. The address is a secret and never logged |
| `SMTP_HOST`         | required                                  | mail server |
| `SMTP_PORT`         | required                                  | mail server port |
| `SMTP_SECURITY`     | required                                  | `NONE`, `STARTTLS` or `TLS` |
| `SMTP_USERNAME`     | required, may be empty                    | empty means no sign-in; set together with the password, and needs `STARTTLS` or `TLS` |
| `SMTP_PASSWORD`     | required, may be empty                    | |
| `SMTP_FROM`         | required                                  | sender of the mails, an email address |
| `TRUSTED_PROXY_HOPS` | `0`, may be left out                     | number of reverse proxies in front of the application, 0 to 10. See [Behind a reverse proxy](#behind-a-reverse-proxy) |
| `CORS_ORIGINS`      | empty, may be left out                    | origins of web applications that may call the API from a browser, separated by commas, for example `https://gifter.example.com,http://localhost:5173`. See [Browsers](#browsers) |
| `SWAGGER_ENABLED`   | `false`, may be left out                  | `true` serves `/openapi.yaml` and the Swagger UI, which belong to development and are best left off in production |
| `DATABASE_POOL_SIZE` | `10`, may be left out                   | connections the application keeps to the database, 1 to 100. Keep the total over all instances under the `max_connections` of the database |
| `REDIS_KEY_PREFIX`  | `gifter`, may be left out                 | start of the keys of the limits, for applications that share a Redis; 1 to 64 letters, digits, dots, dashes or underscores |

The database is migrated when the application starts. The application does not start without it. Queries are limited in the database too: a statement is ended after 25 seconds and a wait for a lock after 10 (the driver gives up after 30), and the request gets `503` with `Retry-After: 5` (any other database error is `500`). Migrations are not limited. The defaults send mails to [Mailpit](https://mailpit.axllent.org/), which delivers nothing and shows the mails at http://localhost:8025.

Mails are sent in the background: a request succeeds even when its mail cannot be delivered, and the failure is logged. A delivery that fails in a way that may pass (the server cannot be reached, or it answers with a `4xx` code) is tried again after 2 seconds and again after 10 more, three attempts in all. What the server refuses for good (a `5xx` code, an address it does not accept, a login it does not accept) is not tried again. Retries stop when the application closes. A failed attempt is logged with the kind of the mail, the attempt and the kind of the failure and its SMTP code, and never with the address of the recipient.

### Behind a reverse proxy

The application serves plain HTTP, so in production it runs behind a proxy such as Traefik that ends HTTPS. The limits of attempts per client (sign-in, mails) need the address of the client. Without a setting that is the address of the connection, which behind a proxy is the proxy itself: every client would share one limit, and 100 sign-in attempts from anybody in 15 minutes would block everybody.

Set `TRUSTED_PROXY_HOPS` to the number of proxies the request passes before it reaches the application, 1 for a single Traefik. The application then takes the client from `X-Forwarded-For`, counting that many entries from the end: each proxy appends the address it received the request from, so entries before them were written by the client and are ignored. When the header is shorter than expected or holds no address, the address of the connection is used. Leave the variable at `0` when clients connect directly, otherwise a client could pick its own address with the header. The application must not be reachable other than through the proxy when the variable is not `0`.

### Browsers

Every response carries `X-Content-Type-Options: nosniff` and `Referrer-Policy: no-referrer`, and answers under `/api` also `Cache-Control: no-store`, since they hold private data and tokens. When `APP_URL` is an `https` address the application takes it that it is reached over HTTPS too and adds `Strict-Transport-Security: max-age=31536000`.

A web application on another origin than the API can read its answers only when that origin is in `CORS_ORIGINS`, an exact list of origins (scheme, host and port, no path, no `*`). Several may be given, so a locally running web application can use a deployed API as well as the deployed web application. Without the variable no origin is allowed, which suits a web application served from the same origin as the API. Allowed origins may send `Authorization`, `Content-Type` and `X-Request-Id`, and read `X-Request-Id` and `Retry-After`. The login is a bearer token in a header, not a cookie, so credentials are never allowed. Anybody can still call the API outside a browser: CORS protects the user, not the server. In production set `SWAGGER_ENABLED=false` unless the documentation is meant to be public.

## Docker

The image is built from source, so only Docker is required:

```
docker build -t gifter .
docker run --rm -p 8888:8888 \
  -e HTTP_PORT=8888 -e APP_URL=http://localhost:5173 \
  -e DATABASE_URL=jdbc:postgresql://<database-host>:5432/gifter -e DATABASE_USER=gifter -e DATABASE_PASSWORD=gifter \
  -e REDIS_URL=redis://<redis-host>:6379 \
  -e SMTP_HOST=<mail-host> -e SMTP_PORT=1025 -e SMTP_SECURITY=NONE -e SMTP_USERNAME= -e SMTP_PASSWORD= -e SMTP_FROM=gifter@localhost \
  gifter
```

Replace `<database-host>`, `<redis-host>` and `<mail-host>` with the addresses of a database, a Redis and a mail server reachable from the container. Docker Compose runs them for you, the data of the database being kept in the `db-data` volume. `HTTP_PORT` sets the port both on the host and in the container (default 8888). The container health is checked with `/health`, both by the image (`HEALTHCHECK`) and by Compose:

```
docker compose -f compose.env.yaml up -d                                # the environment only
docker compose -f compose.env.yaml -f compose.app.yaml up --build       # the environment and the application
HTTP_PORT=9000 docker compose -f compose.env.yaml -f compose.app.yaml up --build
docker compose -f compose.env.yaml -f compose.app.yaml down             # stop everything
```

The application container listens for a debugger on port 5005 (JDWP), published on `127.0.0.1` only. In IntelliJ IDEA add a *Remote JVM Debug* run configuration for `localhost:5005` and attach it; the application does not wait for it. `DEBUG_SUSPEND=y` makes the JVM wait for the debugger before it starts, to debug the startup, and `DEBUG_PORT` changes the port on the host. A debugger gives full control of the JVM, so this belongs to development only.

`compose.env.yaml` holds the environment: the database, Redis, Mailpit and Adminer. `compose.app.yaml` adds the application container and is always used together with it (`-f compose.env.yaml -f compose.app.yaml`); the files are merged into one project, so one `db-data` volume.

Adminer, a web page for browsing the database, is at <http://localhost:8080/?pgsql=db&username=gifter&db=gifter>. Sign in with the password of `DATABASE_PASSWORD` (`gifter` by default); the server is `db` and the database `gifter`.

Compose runs Mailpit too (web page on <http://localhost:8025>) and sends the mails there, unless the `SMTP_*` variables of the Configuration section point at a real server. Compose has defaults of its own for the variables of the application, so these work without any setting. The application container always serves the specification and the Swagger UI (`SWAGGER_ENABLED=true`). It may use 512m of memory: the JVM takes 75% of it as its heap (`-XX:MaxRAMPercentage=75`) and exits when it runs out of memory (`-XX:+ExitOnOutOfMemoryError`), which the restart policy answers by starting it again. Compose also reads the variables below.

| Variable            | Default | Meaning |
|---------------------|---------|---------|
| `APP_URL`           | `http://localhost:5173` | address of the web application |
| `TRUSTED_PROXY_HOPS` | `0` | number of reverse proxies in front of the application, passed to it |
| `CORS_ORIGINS`      | empty   | origins of web applications allowed to call the API from a browser, passed to it |
| `REDIS_KEY_PREFIX`  | `gifter` | start of the keys of the limits in Redis, passed to it |
| `REDIS_PORT`        | `6379`  | port of Redis on the host, reachable from this machine only |
| `DATABASE_PASSWORD` | `gifter` | password of the database. PostgreSQL sets it only when it creates the `db-data` volume, so changing it later has no effect on an existing one |
| `ADMINER_PORT`      | `8080`  | port of the Adminer web page on the host, reachable from this machine only |
| `MAILPIT_PORT`      | `8025`  | port of the Mailpit web page on the host, reachable from this machine only |
| `MAILPIT_SMTP_PORT` | `1025`  | SMTP port of Mailpit on the host, reachable from this machine only. With another one, `./gradlew runLocal` needs a matching `SMTP_PORT` |
| `DATABASE_PORT`     | `5432`  | port of the database on the host, reachable from this machine only. With another one, `./gradlew runLocal` needs a matching `DATABASE_URL` |

Compose is meant for development on one machine. The database, the Adminer and Mailpit web pages and the SMTP port are published on `127.0.0.1` only, since the database has a well-known default password, Adminer gives access to it and Mailpit shows every mail, including the links that verify an address or reset a password, to anybody who reaches it. Do not publish them on another interface. A deployment elsewhere needs its own `DATABASE_PASSWORD`, a real mail server in the `SMTP_*` variables, and the proxy settings of [Behind a reverse proxy](#behind-a-reverse-proxy) and [Browsers](#browsers).

## API

The backend serves the `gifter-web` application under `/api`. The contract is `adapters/src/main/resources/openapi.yaml`;
[docs/API.md](docs/API.md) describes each operation: what it does, what it accepts and refuses, its errors and limits.
For work on the code see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) and [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md).

Outside `/api` the application provides:

| Path | Content |
|------|---------|
| `/health` | `200` `{"status":"UP"}`, or `503` `{"status":"DOWN"}` when the database is unreachable |
| `/openapi.yaml` | the served specification, only with `SWAGGER_ENABLED=true` |
| `/swagger-ui/` | Swagger UI, available without authentication, only with `SWAGGER_ENABLED=true` |

## Redis

The limits of attempts are listed in [docs/API.md](docs/API.md), section 6. The counts are kept in Redis, so all instances of the application count together and a restart of the application does not forget them. A restart of Redis does, as it keeps nothing on disk. When Redis does not answer, the requests are let through and the failure is logged (at most every 10 seconds), so the limits are off for as long as it is down. After a failure Redis is left alone for 5 seconds, so that an outage does not slow every request down by the time of the timeout, and then tried again; the return is logged once. The client address is the one of the connection, or with `TRUSTED_PROXY_HOPS` the one that the proxy forwarded (see [Behind a reverse proxy](#behind-a-reverse-proxy)).

## Help

- [Vert.x Documentation](https://vertx.io/docs/)

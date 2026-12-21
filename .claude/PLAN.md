# Plan: szkielet aplikacji w architekturze heksagonalnej

## Docelowy układ

| Moduł       | Zawartość                                                  | Zależy od     |
|-------------|------------------------------------------------------------|---------------|
| `core`      | domena, porty i przypadki użycia; czysty Kotlin, bez Vert.x | -             |
| `app`       | adaptery; na start wejściowy adapter HTTP (Vert.x Web)     | `core`        |
| `bootstrap` | `MainVerticle`, składanie zależności, uruchomienie, fat JAR | `core`, `app` |

Endpoint testowy: `GET /hello/world` -> `200`, `{"message":"Hello, World!"}`, port 8888.

## Kroki

- [x] 1. Podział Gradle na moduły `core`, `app`, `bootstrap`: `settings.gradle.kts`, wspólna konfiguracja, version catalog (`gradle/libs.versions.toml`); istniejący `MainVerticle` i test trafiają do `bootstrap`; README (budowanie i opis modułów); `./gradlew check`
- [x] 2. `core`: model `Greeting`, port wejściowy `GetHelloWorldUseCase`, implementacja i testy jednostkowe; README; `./gradlew check`
- [x] 3. `app`: adapter HTTP z routingiem `GET /hello/world` wywołującym port, testy z mockiem portu i weryfikacją wywołań; README; `./gradlew check`
- [x] 4. `bootstrap`: złożenie zależności w `MainVerticle`, test integracyjny endpointu, uruchomienie aplikacji i sprawdzenie przez `curl`; README (endpoint); `./gradlew check`

# Plan: ktlint i pokrycie testami

- [x] 5. ktlint: plugin `org.jlleitschuh.gradle.ktlint` we wszystkich modułach (wersja w `libs.versions.toml`), reguły zgodne z `.editorconfig`, poprawienie zgłoszonych naruszeń, `ktlintCheck` jako część `check`; README; `./gradlew check`
- [x] 6. Pokrycie testami: plugin Kover, wspólny raport dla `core`, `app` i `bootstrap`, próg 80% linii weryfikowany w `check`; README; `./gradlew check`
- [x] 7. Wspólna obsługa błędów HTTP w `app` (`http`), podpięta w `MainVerticle`: odpowiedź `{"error":"..."}` dla 404, 405 i 500, kody ustawione przez Vert.x zachowane, przy 500 bez szczegółów wyjątku (trafiają do logu przez SLF4J + Logback); testy z weryfikacją mocka i test integracyjny; README; `./gradlew check`

# Plan: drobnostki po review

- [x] 8. Nazwy: moduł `app` -> `adapters` (katalog, `settings.gradle.kts`, zależności, pakiet `pl.szczeliniak.gifter.app` -> `...adapters`), `TestMainVerticle` -> `MainVerticleTest`; README; `./gradlew check`
- [x] 9. Porządki: JUnit 5.14.0 w `libs.versions.toml`, usunięcie `vertx-lang-kotlin`, `.kotlin/` w `.gitignore`, `try/finally` przy appenderze logów w teście; README bez zdania o start.vertx.io i linków do forów; `./gradlew check`
- [x] 10. Ostrzeżenia: nowsza wersja MockK, a jeśli ostrzeżenie zostanie, testy na Javie 21 (toolchain); `DuplicatesStrategy.INCLUDE` dla `META-INF/*.kotlin_module` w `shadowJar`; README, jeśli zmienią się wymagania; `./gradlew check assemble` i uruchomienie fat JAR-a
- [x] 11. `HttpErrorHandler`: gdy odpowiedź jest już rozpoczęta (`headWritten()`), logowanie błędu i zerwanie połączenia; test; `./gradlew check`
- [x] 12. Wspólny pomocnik testów HTTP w `testFixtures` modułu `adapters`, użyty w trzech klasach testów; `./gradlew check`
- [x] 13. Port ze zmiennej `HTTP_PORT` (domyślnie 8888, błędna wartość przerywa start); testy; README; `./gradlew check`
- [x] 14. Ostrzeżenie Netty o DNS: `netty-resolver-dns-native-macos` (`osx-aarch_64`) jako `runtimeOnly`; `./gradlew check`
- [x] 15. CI: GitHub Actions z `./gradlew check assemble`; README; `./gradlew check`

# Plan: Java 25, poprawki po review i Docker

- [x] 16. Java 25: `jvmToolchain(25)`, target 25, usunięcie `languageVersion`/`apiVersion`; poprawienie ewentualnych ostrzeżeń; README (wymagania); `./gradlew check assemble`
- [x] 17. Test: zajęty port powoduje błąd wdrożenia `MainVerticle`; README (uruchomienie fat JAR-a przez `java -jar`); `./gradlew check`
- [x] 18. `Dockerfile` wieloetapowy (budowanie fat JAR-a i obraz uruchomieniowy, Amazon Corretto 25, użytkownik bez uprawnień roota) i `.dockerignore`; budowa obrazu i sprawdzenie endpointu przez `curl`; README
- [x] 19. `compose.yaml` z usługą aplikacji (port hosta i kontenera z `HTTP_PORT`, domyślnie 8888, `restart: unless-stopped`); sprawdzenie przez `docker compose up` i `curl`; README
- [x] 20. CI: budowanie obrazu Dockera i publikacja na Docker Hub (`main` z gałęzi `main`, `latest` i tag wydania po release); README

# Plan: braki w szkielecie

- [x] 21. `GET /health` w `adapters` (`http`): `200` `{"status":"UP"}`; test adaptera i test integracyjny; README; `./gradlew check`
- [x] 22. `compose.yaml`: port hosta tylko na `127.0.0.1`, healthcheck na `/health` (sprawdzić, czy obraz ma `curl`); sprawdzenie przez `docker compose up` (stan `healthy`); README
- [x] 23. Obraz `linux/amd64` i `linux/arm64`: etap budowania na platformie buildera (`--platform=$BUILDPLATFORM`), `platforms` w workflow; lokalne zbudowanie obu platform i `actionlint`; README
- [x] 24. Dependabot (`.github/dependabot.yml`): Gradle, GitHub Actions i Docker, raz w tygodniu; README

# Plan: API na podstawie specyfikacji OpenAPI

Podejście jak w `budget-backend`: `openapi.json` (3.1) jest źródłem tras i walidacji (`vertx-openapi`, `vertx-web-openapi-router`), handlery są wiązane po `operationId`. Bez generowania kodu. `core` bez zmian.

- [x] 25. `openapi.json` w zasobach `adapters` z `getHelloWorld` i `getHealth`; router budowany przez `RouterBuilder`, obecne adaptery stają się handlerami operacji; start przerywany, gdy operacja nie ma handlera lub handler nie ma operacji; format błędów bez zmian; testy adapterów i integracyjny; README; `./gradlew check assemble` i sprawdzenie przez `curl`
- [x] 26. Błędy walidacji żądania: `400` `{"error":"Bad Request"}` bez szczegółów wewnętrznych, szczegóły w logu; test na osobnej specyfikacji testowej z parametrem; README; `./gradlew check`
- [x] 27. Swagger UI: specyfikacja pod `/openapi.json`, UI pod `/swagger-ui/` z webjara przez `StaticHandler`; testy; README; `./gradlew check assemble` i sprawdzenie w uruchomionej aplikacji
- [x] 28. CI jak w `gifter-web`: `check.yml`, sekrety `DOCKERHUB_USERNAME`/`DOCKERHUB_TOKEN`, publikacja z `main` i release; README
- [x] 29. Aktualizacje: Gradle 9.9.4, JUnit 6.1.3, Kotlin 2.5.0

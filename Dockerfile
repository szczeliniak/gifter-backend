FROM --platform=$BUILDPLATFORM amazoncorretto:25@sha256:83f7ed2ed55120ab949ab43830485527d0597e5e2c3d76b280a2bd432d12d18e AS build
RUN yum install -y findutils && yum clean all
WORKDIR /workspace
COPY gradlew gradle.properties settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY build-logic build-logic
COPY core/build.gradle.kts core/
COPY adapters/build.gradle.kts adapters/
COPY bootstrap/build.gradle.kts bootstrap/
RUN ./gradlew --no-daemon --init-script gradle/resolve-dependencies.init.gradle.kts resolveDependencies
COPY . .
RUN ./gradlew :bootstrap:shadowJar --no-daemon

FROM amazoncorretto:25-al2023-headless@sha256:59de9f6a9d900e1563ca3996baf4c4e3cceefb4bef25df465a0f270b45ecfdf6
WORKDIR /app
COPY --from=build /workspace/bootstrap/build/libs/gifter-*-fat.jar gifter.jar
USER 10001
EXPOSE 8888
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "gifter.jar"]
HEALTHCHECK --interval=10s --timeout=3s --start-period=20s --start-interval=1s --retries=3 \
  CMD curl -fsS "http://localhost:${HTTP_PORT:-8888}/health" || exit 1

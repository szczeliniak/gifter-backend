# The JAR does not depend on the CPU architecture, so it is always built natively
FROM --platform=$BUILDPLATFORM amazoncorretto:25 AS build
# The Gradle wrapper script needs xargs, which the base image does not contain
RUN yum install -y findutils
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,target=/root/.gradle ./gradlew :bootstrap:shadowJar --no-daemon

FROM amazoncorretto:25-al2023-headless
WORKDIR /app
COPY --from=build /workspace/bootstrap/build/libs/gifter-*-fat.jar gifter.jar
USER 10001
EXPOSE 8888
ENTRYPOINT ["java", "-jar", "gifter.jar"]

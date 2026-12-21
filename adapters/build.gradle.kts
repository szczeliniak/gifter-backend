plugins {
  id("gifter.kotlin-conventions")
  `java-test-fixtures`
}

dependencies {
  testFixturesImplementation(platform(libs.vertx.bom))
  testFixturesImplementation(libs.vertx.openapi)
  implementation(project(":core"))
  implementation(platform(libs.vertx.bom))
  implementation(libs.vertx.web)
  implementation(libs.vertx.web.openapi.router)
  implementation(libs.vertx.openapi)
  implementation(libs.slf4j.api)
  implementation(libs.hikari)
  implementation(libs.jdbi.core)
  implementation(libs.flyway.core)
  implementation(libs.angus.mail)
  implementation(libs.password4j)
  implementation(libs.lettuce)
  runtimeOnly(libs.flyway.postgresql)
  runtimeOnly(libs.postgresql)
  testFixturesImplementation(libs.testcontainers.postgresql)
  testFixturesImplementation(project(":core"))
  runtimeOnly(libs.swagger.ui)
  testImplementation(libs.vertx.junit5)
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.mockk)
  testImplementation(libs.logback.classic)
  testRuntimeOnly(libs.junit.platform.launcher)
}

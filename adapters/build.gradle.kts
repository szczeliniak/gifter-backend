plugins {
  `java-test-fixtures`
}

dependencies {
  testFixturesImplementation(platform(libs.vertx.bom))
  testFixturesImplementation(libs.vertx.web)
  implementation(project(":core"))
  implementation(platform(libs.vertx.bom))
  implementation(libs.vertx.web)
  implementation(libs.vertx.web.openapi.router)
  implementation(libs.vertx.openapi)
  implementation(libs.slf4j.api)
  runtimeOnly(libs.swagger.ui)
  testImplementation(libs.vertx.junit5)
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.mockk)
  testImplementation(libs.logback.classic)
  testRuntimeOnly(libs.junit.platform.launcher)
}

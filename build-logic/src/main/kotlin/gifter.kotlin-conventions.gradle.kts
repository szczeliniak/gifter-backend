import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED
import org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED
import org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED

plugins {
  kotlin("jvm")
  id("org.jlleitschuh.gradle.ktlint")
  id("org.jetbrains.kotlinx.kover")
}

repositories {
  mavenCentral()
}

group = "pl.szczeliniak"
version = "1.0.0-SNAPSHOT"

kotlin {
  jvmToolchain(25)
  compilerOptions {
    allWarningsAsErrors.set(true)
  }
}

tasks.withType<Test> {
  useJUnitPlatform()
  testLogging {
    events = setOf(PASSED, SKIPPED, FAILED)
    exceptionFormat = TestExceptionFormat.FULL
  }
}

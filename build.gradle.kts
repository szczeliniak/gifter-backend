import org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED
import org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED
import org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
  base
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.shadow) apply false
  alias(libs.plugins.ktlint)
  alias(libs.plugins.kover)
}

// Coverage is measured across all modules, so tests of one module also count for the code of another
dependencies {
  subprojects.forEach { kover(project(it.path)) }
}

kover {
  reports {
    verify {
      rule {
        minBound(80)
      }
    }
  }
}

subprojects {
  apply(plugin = "org.jetbrains.kotlin.jvm")
  apply(plugin = "org.jlleitschuh.gradle.ktlint")
  apply(plugin = "org.jetbrains.kotlinx.kover")

  group = "pl.szczeliniak"
  version = "1.0.0-SNAPSHOT"

  configure<KotlinJvmProjectExtension> {
    jvmToolchain(25)
  }

  tasks.withType<Test> {
    useJUnitPlatform()
    testLogging {
      events = setOf(PASSED, SKIPPED, FAILED)
    }
  }
}

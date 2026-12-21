plugins {
  `kotlin-dsl`
}

repositories {
  mavenCentral()
  gradlePluginPortal()
}

dependencies {
  implementation(libs.kotlin.gradle.plugin)
  implementation(libs.ktlint.gradle.plugin)
  implementation(libs.kover.gradle.plugin)
}

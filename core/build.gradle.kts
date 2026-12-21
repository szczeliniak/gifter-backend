plugins {
  id("gifter.kotlin-conventions")
}

dependencies {
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.mockk)
  testRuntimeOnly(libs.junit.platform.launcher)
}

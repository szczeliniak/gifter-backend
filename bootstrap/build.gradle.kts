import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
  id("gifter.kotlin-conventions")
  application
  alias(libs.plugins.shadow)
}

val mainVerticleName = "pl.szczeliniak.gifter.MainVerticle"

application {
  mainClass.set("io.vertx.launcher.application.VertxApplication")
  applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

dependencies {
  implementation(project(":core"))
  implementation(project(":adapters"))
  implementation(platform(libs.vertx.bom))
  implementation(libs.vertx.launcher.application)
  implementation(libs.vertx.web)
  implementation(libs.koin.core)
  implementation(libs.slf4j.api)
  runtimeOnly(libs.logback.classic)
  runtimeOnly(variantOf(libs.netty.resolver.dns.native.macos) { classifier("osx-aarch_64") })
  testImplementation(testFixtures(project(":adapters")))
  testImplementation(libs.vertx.junit5)
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.mockk)
  testImplementation(libs.logback.classic)
  testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<ShadowJar> {
  archiveBaseName.set("gifter")
  archiveClassifier.set("fat")
  manifest {
    attributes(mapOf("Main-Verticle" to mainVerticleName, "Enable-Native-Access" to "ALL-UNNAMED"))
  }
  filesMatching(listOf("META-INF/services/**", "META-INF/*.kotlin_module")) {
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
  }
  mergeServiceFiles()
}

tasks.withType<JavaExec> {
  args = listOf(mainVerticleName)
}

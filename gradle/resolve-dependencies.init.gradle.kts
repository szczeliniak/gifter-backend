allprojects {
  tasks.register("resolveDependencies") {
    doLast {
      configurations
        .filter { it.isCanBeResolved && !it.name.contains("test", ignoreCase = true) }
        .forEach { runCatching { it.resolve() } }
    }
  }
}

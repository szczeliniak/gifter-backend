plugins {
  id("gifter.root-conventions")
}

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

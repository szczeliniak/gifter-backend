package pl.szczeliniak.gifter.core.port.outbound

fun interface HealthCheck {
  fun isHealthy(): Boolean
}

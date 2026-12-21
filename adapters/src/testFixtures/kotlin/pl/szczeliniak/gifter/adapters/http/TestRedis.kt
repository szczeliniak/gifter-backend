package pl.szczeliniak.gifter.adapters.http

import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait

private const val REDIS_PORT = 6379

object TestRedis {
  private val container by lazy {
    GenericContainer("redis:8-alpine")
      .withExposedPorts(REDIS_PORT)
      .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1))
      .apply { start() }
  }

  fun uri(): String = "redis://${container.host}:${container.getMappedPort(REDIS_PORT)}"
}

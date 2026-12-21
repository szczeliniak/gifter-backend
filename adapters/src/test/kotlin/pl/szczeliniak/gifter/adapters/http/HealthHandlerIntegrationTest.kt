package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.core.port.outbound.HealthCheck
import java.util.concurrent.Executors

@ExtendWith(VertxExtension::class)
class HealthHandlerIntegrationTest {
  private val healthCheck = mockk<HealthCheck>()

  @Test
  fun `reports up when the dependencies are reachable`(vertx: Vertx) {
    var virtualThread = false
    every { healthCheck.isHealthy() } answers {
      virtualThread = Thread.currentThread().isVirtual
      true
    }

    val (status, body) = health(vertx)

    assertEquals(200, status)
    assertEquals(JsonObject().put("status", "UP"), JsonObject(body))
    assertTrue(virtualThread, "the check may block, so it must not run on the event loop")
    verify(exactly = 1) { healthCheck.isHealthy() }
  }

  @Test
  fun `reports down when a dependency is unreachable`(vertx: Vertx) {
    every { healthCheck.isHealthy() } returns false

    val (status, body) = health(vertx)

    assertEquals(503, status)
    assertEquals(JsonObject().put("status", "DOWN"), JsonObject(body))
    verify(exactly = 1) { healthCheck.isHealthy() }
  }

  @Test
  fun `answers with an error when the check fails`(vertx: Vertx) {
    every { healthCheck.isHealthy() } throws IllegalStateException("broken check")

    assertEquals(500, health(vertx).status)
    verify(exactly = 1) { healthCheck.isHealthy() }
  }

  private fun health(vertx: Vertx): HttpResult {
    val router = Router.router(vertx)
    HealthHandler(healthCheck = healthCheck, executor = Executors.newVirtualThreadPerTaskExecutor()).register(router)
    val server =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0, TEST_HOST)
        .awaitResult()
    return httpCall(vertx = vertx, port = server.actualPort(), path = "/health")
  }
}

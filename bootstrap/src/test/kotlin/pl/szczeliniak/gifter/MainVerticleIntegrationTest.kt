package pl.szczeliniak.gifter

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.adapters.http.HttpResult
import pl.szczeliniak.gifter.adapters.http.awaitResult
import pl.szczeliniak.gifter.adapters.http.httpCall
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.ExecutionException

@ExtendWith(VertxExtension::class)
class MainVerticleIntegrationTest {
  @Test
  fun `serves hello world endpoint`(vertx: Vertx) {
    val (status, body) = get(vertx = vertx, path = "/hello/world")

    assertEquals(200, status)
    assertEquals(JsonObject().put("message", "Hello, World!"), JsonObject(body))
  }

  @Test
  fun `serves health endpoint`(vertx: Vertx) {
    val (status, body) = get(vertx = vertx, path = "/health")

    assertEquals(200, status)
    assertEquals(JsonObject().put("status", "UP"), JsonObject(body))
  }

  @Test
  fun `serves the specification and the Swagger UI`(vertx: Vertx) {
    assertEquals(200, get(vertx = vertx, path = "/openapi.json").status)
    assertEquals(200, get(vertx = vertx, path = "/swagger-ui/").status)
  }

  @Test
  fun `returns JSON error for unknown path`(vertx: Vertx) {
    val (status, body) = get(vertx = vertx, path = "/unknown")

    assertEquals(404, status)
    assertEquals(JsonObject().put("error", "Not Found"), JsonObject(body))
  }

  @Test
  fun `logs the port the server listens on`(vertx: Vertx) {
    val logger = LoggerFactory.getLogger(MainVerticle::class.java) as Logger
    val logs = ListAppender<ILoggingEvent>().apply { start() }
    logger.addAppender(logs)
    val verticle = MainVerticle(port = 0)

    try {
      vertx.deployVerticle(verticle).awaitResult()
    } finally {
      logger.detachAppender(logs)
    }

    assertEquals(listOf("HTTP server started on port ${verticle.actualPort}"), logs.list.map { it.formattedMessage })
  }

  @Test
  fun `fails to deploy when the port is taken`(vertx: Vertx) {
    // A plain socket, because servers of the same Vert.x instance share a port instead of conflicting
    ServerSocket().use { socket ->
      socket.bind(InetSocketAddress("0.0.0.0", 0))

      val error =
        assertThrows(ExecutionException::class.java) {
          vertx.deployVerticle(MainVerticle(port = socket.localPort)).awaitResult()
        }

      assertInstanceOf(BindException::class.java, error.cause)
    }
  }

  private fun get(
    vertx: Vertx,
    path: String,
  ): HttpResult {
    val verticle = MainVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    return httpCall(vertx = vertx, port = verticle.actualPort, path = path)
  }
}

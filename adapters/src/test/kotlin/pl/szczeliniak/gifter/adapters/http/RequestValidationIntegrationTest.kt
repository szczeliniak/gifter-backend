package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.slf4j.LoggerFactory

@ExtendWith(VertxExtension::class)
class RequestValidationIntegrationTest {
  private val getItem = operationHandler("getItem")
  private val createAccount = operationHandler("createAccount")
  private val logger = LoggerFactory.getLogger(HttpErrorHandler::class.java) as Logger
  private val logs = ListAppender<ILoggingEvent>()
  private var port = 0

  @BeforeEach
  fun startServer(vertx: Vertx) {
    logs.start()
    logger.addAppender(logs)
    port = startRouter(vertx = vertx, handlers = listOf(getItem, createAccount))
  }

  @AfterEach
  fun detachAppender() {
    logger.detachAppender(logs)
  }

  @Test
  fun `passes a valid request to the handler`(vertx: Vertx) {
    assertEquals(200, httpCall(vertx = vertx, port = port, path = "/api/items/1").status)

    verify(exactly = 1) { getItem.handle(any()) }
    assertEquals(0, logs.list.size)
  }

  @Test
  fun `rejects an invalid request without exposing details`(vertx: Vertx) {
    val (status, body) = httpCall(vertx = vertx, port = port, path = "/api/items/abc")

    assertEquals(400, status)
    assertEquals(JsonObject().put("error", "Bad Request"), JsonObject(body))
    verify(exactly = 0) { getItem.handle(any()) }

    val entry = logs.list.single()
    assertEquals(Level.WARN, entry.level)
    assertTrue(entry.formattedMessage.startsWith("Request GET /api/items/abc rejected: "), entry.formattedMessage)
    assertTrue(entry.formattedMessage.contains("integer"), entry.formattedMessage)
  }
}

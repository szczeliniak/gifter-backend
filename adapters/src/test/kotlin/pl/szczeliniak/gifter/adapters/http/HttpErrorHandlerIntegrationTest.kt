package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Handler
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.ErrorCode
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.GoneException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import java.sql.SQLException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@ExtendWith(VertxExtension::class)
class HttpErrorHandlerIntegrationTest {
  private val operation = mockk<Handler<RoutingContext>>()
  private val logger = LoggerFactory.getLogger(HttpErrorHandler::class.java) as Logger
  private val logs = ListAppender<ILoggingEvent>()
  private var port = 0

  @BeforeEach
  fun startServer(vertx: Vertx) {
    logs.start()
    logger.addAppender(logs)

    val router = Router.router(vertx)
    HttpErrorHandler().register(router)
    router.get("/operation").handler(operation)
    router.get("/bad-request").handler { it.fail(400) }
    router.get("/lock-timeout").handler { it.fail(RuntimeException("wrapped", SQLException("secret lock text", "55P03"))) }
    router.get("/statement-timeout").handler { it.fail(RuntimeException("wrapped", SQLException("secret statement text", "57014"))) }
    router.get("/coded").handler { it.fail(InvalidInputException(message = "secret detail", code = ErrorCode.WRONG_PASSWORD)) }
    router.get("/unique-violation").handler { it.fail(RuntimeException("wrapped", SQLException("duplicate", "23505"))) }
    router.get("/fails-while-streaming").handler {
      it.response().setChunked(true).write("partial")
      it.fail(IllegalStateException("broken stream"))
    }
    router.get("/fails-after-end").handler {
      it.response().end("done")
      it.fail(IllegalStateException("late failure"))
    }
    port =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0, TEST_HOST)
        .awaitResult()
        .actualPort()
  }

  @AfterEach
  fun detachAppender() {
    logger.detachAppender(logs)
  }

  @Test
  fun `returns 404 for unknown path`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.GET, path = "/unknown", expected = 404, reason = "Not Found")

    verify(exactly = 0) { operation.handle(any()) }
    assertEquals(0, logs.list.size)
  }

  @Test
  fun `returns 405 for unsupported method`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.POST, path = "/operation", expected = 405, reason = "Method Not Allowed")

    verify(exactly = 0) { operation.handle(any()) }
  }

  @Test
  fun `keeps status set by a handler`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.GET, path = "/bad-request", expected = 400, reason = "Bad Request")

    assertEquals(0, logs.list.size)
  }

  @Test
  fun `hides exception details and logs them`(vertx: Vertx) {
    every { operation.handle(any()) } throws IllegalStateException("secret detail")

    assertError(vertx = vertx, method = HttpMethod.GET, path = "/operation", expected = 500, reason = "Internal Server Error")

    verify(exactly = 1) { operation.handle(any()) }
    assertEquals(listOf("secret detail"), logs.list.map { it.throwableProxy.message })
  }

  @Test
  fun `answers a refused request with the status of its reason`(vertx: Vertx) {
    val refusals =
      listOf(
        Triple(first = InvalidInputException("invalid"), second = 400, third = "Bad Request"),
        Triple(first = UnauthorizedException("who"), second = 401, third = "Unauthorized"),
        Triple(first = ForbiddenException("not yours"), second = 403, third = "Forbidden"),
        Triple(first = NotFoundException("missing"), second = 404, third = "Not Found"),
        Triple(first = ConflictException("taken"), second = 409, third = "Conflict"),
        Triple(first = GoneException("expired"), second = 410, third = "Gone"),
      )
    every { operation.handle(any()) } throwsMany refusals.map { it.first }

    refusals.forEach { (_, status, reason) ->
      assertError(vertx = vertx, method = HttpMethod.GET, path = "/operation", expected = status, reason = reason)
    }

    verify(exactly = refusals.size) { operation.handle(any()) }
    assertEquals(refusals.map { it.first.message }, logs.list.map { it.argumentArray.last() })
  }

  @Test
  fun `answers 503 with Retry-After for a lock or statement timeout, logging a warning without the database text`(vertx: Vertx) {
    listOf("/lock-timeout" to "55P03", "/statement-timeout" to "57014").forEach { (path, state) ->
      logs.list.clear()

      val result = httpCall(vertx = vertx, port = port, path = path)

      assertEquals(503, result.status)
      assertEquals("5", result.retryAfter)
      assertEquals(JsonObject().put("error", "Service Unavailable"), JsonObject(result.body))
      assertEquals(1, logs.list.size)
      assertEquals(Level.WARN, logs.list.single().level)
      assertEquals(
        state,
        logs.list
          .single()
          .argumentArray
          .last(),
      )
      assertEquals(null, logs.list.single().throwableProxy)
      assertEquals(
        false,
        logs.list
          .single()
          .formattedMessage
          .contains("secret"),
      )
    }
  }

  @Test
  fun `adds the code of a refusal that has one, and nothing else of it`(vertx: Vertx) {
    val result = httpCall(vertx = vertx, port = port, path = "/coded")

    assertEquals(400, result.status)
    assertEquals(JsonObject().put("error", "Bad Request").put("code", "WRONG_PASSWORD"), JsonObject(result.body))
    assertEquals(listOf("secret detail"), logs.list.map { it.argumentArray.last() })
  }

  @Test
  fun `keeps 500 for other database errors`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.GET, path = "/unique-violation", expected = 500, reason = "Internal Server Error")

    assertEquals(Level.ERROR, logs.list.single().level)
  }

  @Test
  fun `breaks the connection when the response is already started`(vertx: Vertx) {
    assertThrows(ExecutionException::class.java) { httpCall(vertx = vertx, port = port, path = "/fails-while-streaming") }

    assertEquals(listOf("broken stream"), loggedFailures())
  }

  @Test
  fun `leaves a completed response untouched`(vertx: Vertx) {
    val result = httpCall(vertx = vertx, port = port, path = "/fails-after-end")

    assertEquals(200, result.status)
    assertEquals("done", result.body)

    assertEquals(listOf("late failure"), loggedFailures())
  }

  private fun loggedFailures(): List<String> {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (logs.list.isEmpty() && System.nanoTime() < deadline) {
      Thread.sleep(10)
    }
    return logs.list.map { it.throwableProxy.message }
  }

  private fun assertError(
    vertx: Vertx,
    method: HttpMethod,
    path: String,
    expected: Int,
    reason: String,
  ) {
    val (status, body) = httpCall(vertx = vertx, port = port, path = path, method = method)

    assertEquals(expected, status)
    assertEquals(JsonObject().put("error", reason), JsonObject(body))
  }
}

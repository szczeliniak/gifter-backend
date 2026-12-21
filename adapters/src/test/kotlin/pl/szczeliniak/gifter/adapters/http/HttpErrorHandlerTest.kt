package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.core.port.inbound.GetHelloWorldUseCase
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@ExtendWith(VertxExtension::class)
class HttpErrorHandlerTest {
  private val useCase = mockk<GetHelloWorldUseCase>()
  private val logger = LoggerFactory.getLogger(HttpErrorHandler::class.java) as Logger
  private val logs = ListAppender<ILoggingEvent>()
  private var port = 0

  @BeforeEach
  fun startServer(vertx: Vertx) {
    logs.start()
    logger.addAppender(logs)

    val router = Router.router(vertx)
    HttpErrorHandler().register(router)
    HelloWorldHttpAdapter(useCase).register(router)
    router.get("/bad-request").handler { it.fail(400) }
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
        .listen(0)
        .awaitResult()
        .actualPort()
  }

  @AfterEach
  fun detachAppender() {
    logger.detachAppender(logs)
  }

  @Test
  fun `returns 404 for unknown path`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.GET, path = "/unknown", status = 404, reason = "Not Found")

    verify(exactly = 0) { useCase.getHelloWorld() }
    assertEquals(0, logs.list.size)
  }

  @Test
  fun `returns 405 for unsupported method`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.POST, path = "/hello/world", status = 405, reason = "Method Not Allowed")

    verify(exactly = 0) { useCase.getHelloWorld() }
  }

  @Test
  fun `keeps status set by a handler`(vertx: Vertx) {
    assertError(vertx = vertx, method = HttpMethod.GET, path = "/bad-request", status = 400, reason = "Bad Request")

    assertEquals(0, logs.list.size)
  }

  @Test
  fun `hides exception details and logs them`(vertx: Vertx) {
    every { useCase.getHelloWorld() } throws IllegalStateException("secret detail")

    assertError(vertx = vertx, method = HttpMethod.GET, path = "/hello/world", status = 500, reason = "Internal Server Error")

    verify(exactly = 1) { useCase.getHelloWorld() }
    assertEquals(listOf("secret detail"), logs.list.map { it.throwableProxy.message })
  }

  @Test
  fun `breaks the connection when the response is already started`(vertx: Vertx) {
    assertThrows(ExecutionException::class.java) { httpCall(vertx = vertx, port = port, path = "/fails-while-streaming") }

    assertEquals(listOf("broken stream"), loggedFailures())
  }

  @Test
  fun `leaves a completed response untouched`(vertx: Vertx) {
    assertEquals(HttpResult(status = 200, body = "done"), httpCall(vertx = vertx, port = port, path = "/fails-after-end"))

    assertEquals(listOf("late failure"), loggedFailures())
  }

  // The failure may be logged shortly after the client receives the response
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
    status: Int,
    reason: String,
  ) {
    val (actualStatus, body) = httpCall(vertx = vertx, port = port, path = path, method = method)

    assertEquals(status, actualStatus)
    assertEquals(JsonObject().put("error", reason), JsonObject(body))
  }
}

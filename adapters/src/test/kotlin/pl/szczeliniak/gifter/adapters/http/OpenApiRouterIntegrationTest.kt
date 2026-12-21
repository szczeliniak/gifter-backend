package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.util.concurrent.ExecutionException

@ExtendWith(VertxExtension::class)
class OpenApiRouterIntegrationTest {
  private val hello = handler("getHelloWorld")
  private val health = handler("getHealth")

  @Test
  fun `routes requests to the handler of the operation`(vertx: Vertx) {
    val port = start(vertx)

    val (status, body) = httpCall(vertx = vertx, port = port, path = "/hello/world")

    assertEquals(200, status)
    assertEquals("getHelloWorld", JsonObject(body).getString("handledBy"))
    verify(exactly = 1) { hello.handle(any()) }
    verify(exactly = 0) { health.handle(any()) }
  }

  @Test
  fun `does not call handlers for a method missing in the specification`(vertx: Vertx) {
    val port = start(vertx)

    val (status, _) = httpCall(vertx = vertx, port = port, path = "/hello/world", method = HttpMethod.POST)

    assertEquals(405, status)
    verify(exactly = 0) { hello.handle(any()) }
  }

  @Test
  fun `fails when an operation has no handler`(vertx: Vertx) {
    assertMismatch(vertx = vertx, handlers = listOf(hello))
  }

  @Test
  fun `fails when a handler has no operation`(vertx: Vertx) {
    assertMismatch(vertx = vertx, handlers = listOf(hello, health, handler("unknown")))
  }

  @Test
  fun `fails when an operation has two handlers`(vertx: Vertx) {
    assertMismatch(vertx = vertx, handlers = listOf(hello, hello, health))
  }

  private fun handler(id: String): OperationHandler {
    val handler = mockk<OperationHandler>()
    every { handler.operationId } returns id
    every { handler.handle(any()) } answers {
      firstArg<RoutingContext>().json(JsonObject().put("handledBy", id))
    }
    return handler
  }

  private fun start(vertx: Vertx): Int {
    val router = OpenApiRouter(listOf(hello, health)).create(vertx).awaitResult()
    return vertx
      .createHttpServer()
      .requestHandler(router)
      .listen(0)
      .awaitResult()
      .actualPort()
  }

  private fun assertMismatch(
    vertx: Vertx,
    handlers: List<OperationHandler>,
  ) {
    val error = assertThrows(ExecutionException::class.java) { OpenApiRouter(handlers).create(vertx).awaitResult() }

    assertInstanceOf(IllegalArgumentException::class.java, error.cause)
  }
}

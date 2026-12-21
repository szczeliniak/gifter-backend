package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.time.Clock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@ExtendWith(VertxExtension::class)
class OpenApiRouterIntegrationTest {
  private val getItem = operationHandler("getItem")
  private val createAccount = operationHandler("createAccount")

  @Test
  fun `routes requests under api to the handler of the operation`(vertx: Vertx) {
    val port = start(vertx)

    val (status, body) = httpCall(vertx = vertx, port = port, path = "/api/items/1")

    assertEquals(200, status)
    assertEquals("getItem", JsonObject(body).getString("handledBy"))
    verify(exactly = 1) { getItem.handle(any()) }
    verify(exactly = 0) { createAccount.handle(any()) }
  }

  @Test
  fun `serves no operation outside api`(vertx: Vertx) {
    val port = start(vertx)

    assertEquals(404, httpCall(vertx = vertx, port = port, path = "/items/1").status)
    verify(exactly = 0) { getItem.handle(any()) }
  }

  @Test
  fun `rejects a method missing in the specification`(vertx: Vertx) {
    val port = start(vertx)

    val (status, body) = httpCall(vertx = vertx, port = port, path = "/api/items/1", method = HttpMethod.POST)

    assertEquals(405, status)
    assertEquals(JsonObject().put("error", "Method Not Allowed"), JsonObject(body))
    verify(exactly = 0) { getItem.handle(any()) }
  }

  @Test
  fun `rejects a body that does not match the specification`(vertx: Vertx) {
    val port = start(vertx)

    assertEquals(400, post(vertx = vertx, port = port, json = """{"email":5}""").status)
    verify(exactly = 0) { createAccount.handle(any()) }
  }

  @Test
  fun `rejects a missing body`(vertx: Vertx) {
    val port = start(vertx)

    assertEquals(400, httpCall(vertx = vertx, port = port, path = "/api/accounts", method = HttpMethod.POST).status)
    verify(exactly = 0) { createAccount.handle(any()) }
  }

  @Test
  fun `rejects a too large body`(vertx: Vertx) {
    val port = start(vertx)
    val json = """{"email":"${"a".repeat(70_000)}@example.com"}"""

    assertEquals(413, post(vertx = vertx, port = port, json = json).status)
    verify(exactly = 0) { createAccount.handle(any()) }
  }

  @Test
  fun `runs handlers on virtual threads without queueing requests`(vertx: Vertx) {
    val released = CountDownLatch(1)
    val entered = CountDownLatch(1)
    every { getItem.handle(any()) } answers {
      entered.countDown()
      val inTime = released.await(3, TimeUnit.SECONDS)
      OperationResponse(status = if (inTime && Thread.currentThread().isVirtual) 200 else 500)
    }
    every { createAccount.handle(any()) } answers {
      released.countDown()
      OperationResponse(status = 201)
    }
    val port = start(vertx)

    val blocked = CompletableFuture.supplyAsync { httpCall(vertx = vertx, port = port, path = "/api/items/1") }
    assertTrue(entered.await(3, TimeUnit.SECONDS))
    val (status, body) = post(vertx = vertx, port = port, json = """{"email":"jan@example.com"}""")

    assertEquals(201, status)
    assertEquals("", body)
    assertEquals(200, blocked.get(5, TimeUnit.SECONDS).status)
    verify(exactly = 1) { getItem.handle(any()) }
    verify(exactly = 1) { createAccount.handle(any()) }
  }

  @Test
  fun `turns a failure of a handler into an error response`(vertx: Vertx) {
    every { getItem.handle(any()) } throws IllegalStateException("secret detail")
    val port = start(vertx)

    val (status, body) = httpCall(vertx = vertx, port = port, path = "/api/items/1")

    assertEquals(500, status)
    assertEquals(JsonObject().put("error", "Internal Server Error"), JsonObject(body))
    verify(exactly = 1) { getItem.handle(any()) }
  }

  @Test
  fun `fails when an operation has no handler`(vertx: Vertx) {
    assertMismatch(vertx = vertx, handlers = listOf(getItem))
  }

  @Test
  fun `fails when a handler has no operation`(vertx: Vertx) {
    assertMismatch(vertx = vertx, handlers = listOf(getItem, createAccount, operationHandler("unknown")))
  }

  @Test
  fun `fails when an operation has two handlers`(vertx: Vertx) {
    assertMismatch(vertx = vertx, handlers = listOf(getItem, getItem, createAccount))
  }

  private fun start(vertx: Vertx): Int = startRouter(vertx = vertx, handlers = listOf(getItem, createAccount))

  private fun post(
    vertx: Vertx,
    port: Int,
    json: String,
  ): HttpResult = httpCall(vertx = vertx, port = port, path = "/api/accounts", method = HttpMethod.POST, json = json)

  private fun assertMismatch(
    vertx: Vertx,
    handlers: List<OperationHandler>,
  ) {
    val error =
      assertThrows(
        ExecutionException::class.java,
      ) {
        OpenApiRouter(
          handlers = handlers,
          executor = Runnable::run,
          authentication = mockk(),
          rateLimiter = InMemoryRateLimiter(Clock.systemUTC()),
        ).create(vertx).awaitResult()
      }

    assertInstanceOf(IllegalArgumentException::class.java, error.cause)
  }
}

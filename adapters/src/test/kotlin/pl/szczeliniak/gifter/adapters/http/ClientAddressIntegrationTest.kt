package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.vertx.core.Vertx
import io.vertx.ext.web.RoutingContext
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.util.concurrent.atomic.AtomicReference

@ExtendWith(VertxExtension::class)
class ClientAddressIntegrationTest {
  private val seen = AtomicReference<String>()
  private val getItem =
    mockk<OperationHandler> {
      every { operationId } returns "getItem"
      every { handle(any()) } answers {
        seen.set(firstArg<RoutingContext>().client())
        OperationResponse(status = 204)
      }
    }

  @Test
  fun `uses the address the trusted proxy appended, not the ones the client wrote`(vertx: Vertx) {
    val port =
      startRouter(
        vertx = vertx,
        handlers = listOf(getItem, operationHandler("createAccount")),
        settings = HttpSettings(trustedProxyHops = 1),
      )
    val headers = mapOf("X-Forwarded-For" to "6.6.6.6, 203.0.113.9")

    assertEquals(204, httpCall(vertx = vertx, port = port, path = "/api/items/1", headers = headers).status)

    assertEquals("203.0.113.9", seen.get())
  }
}

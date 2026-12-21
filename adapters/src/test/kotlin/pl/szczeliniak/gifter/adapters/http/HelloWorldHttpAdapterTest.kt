package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.core.domain.Greeting
import pl.szczeliniak.gifter.core.port.inbound.GetHelloWorldUseCase

@ExtendWith(VertxExtension::class)
class HelloWorldHttpAdapterTest {
  private val useCase = mockk<GetHelloWorldUseCase>()
  private var port = 0

  @BeforeEach
  fun startServer(vertx: Vertx) {
    val router = Router.router(vertx)
    HelloWorldHttpAdapter(useCase).register(router)
    port =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0)
        .awaitResult()
        .actualPort()
  }

  @Test
  fun `returns greeting provided by the use case`(vertx: Vertx) {
    every { useCase.getHelloWorld() } returns Greeting("test message")

    val (status, body) = httpCall(vertx = vertx, port = port, path = "/hello/world", method = HttpMethod.GET)

    assertEquals(200, status)
    assertEquals(JsonObject().put("message", "test message"), JsonObject(body))
    verify(exactly = 1) { useCase.getHelloWorld() }
  }

  @Test
  fun `does not call the use case for unsupported method`(vertx: Vertx) {
    val (status, _) = httpCall(vertx = vertx, port = port, path = "/hello/world", method = HttpMethod.POST)

    assertEquals(405, status)
    verify(exactly = 0) { useCase.getHelloWorld() }
  }
}

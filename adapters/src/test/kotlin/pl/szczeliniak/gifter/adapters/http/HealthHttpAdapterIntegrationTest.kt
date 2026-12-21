package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(VertxExtension::class)
class HealthHttpAdapterIntegrationTest {
  @Test
  fun `reports that the server is up`(vertx: Vertx) {
    val router = Router.router(vertx)
    router.get("/health").handler(HealthHttpAdapter()::handle)
    val server =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0)
        .awaitResult()

    val (status, body) = httpCall(vertx = vertx, port = server.actualPort(), path = "/health")

    assertEquals(200, status)
    assertEquals(JsonObject().put("status", "UP"), JsonObject(body))
  }
}

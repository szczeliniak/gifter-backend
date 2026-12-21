package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(VertxExtension::class)
class SwaggerUiIntegrationTest {
  private var port = 0

  @BeforeEach
  fun startServer(vertx: Vertx) {
    val router = Router.router(vertx)
    SwaggerUi().register(router)
    port =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0)
        .awaitResult()
        .actualPort()
  }

  @Test
  fun `serves the specification`(vertx: Vertx) {
    val (status, body) = httpCall(vertx = vertx, port = port, path = "/openapi.json")

    assertEquals(200, status)
    assertEquals("Gifter API", JsonObject(body).getJsonObject("info").getString("title"))
  }

  @Test
  fun `serves the user interface`(vertx: Vertx) {
    val (status, body) = httpCall(vertx = vertx, port = port, path = "/swagger-ui/")

    assertEquals(200, status)
    assertTrue(body.contains("swagger-initializer.js"), body)
    assertEquals(200, httpCall(vertx = vertx, port = port, path = "/swagger-ui/swagger-ui-bundle.js").status)
  }

  @Test
  fun `points the user interface at the specification`(vertx: Vertx) {
    val (status, body) = httpCall(vertx = vertx, port = port, path = "/swagger-ui/swagger-initializer.js")

    assertEquals(200, status)
    assertTrue(body.contains("url: \"../openapi.json\""), body)
  }

  @Test
  fun `redirects to the path with a trailing slash`(vertx: Vertx) {
    assertEquals(302 to "/swagger-ui/", redirect(vertx))
  }

  private fun redirect(vertx: Vertx): Pair<Int, String> {
    val client = vertx.createHttpClient()
    val result =
      client
        .request(HttpMethod.GET, port, "localhost", "/swagger-ui")
        .compose { it.send() }
        .map { it.statusCode() to it.getHeader("location").orEmpty() }
        .awaitResult()
    client.close().awaitResult()
    return result
  }
}

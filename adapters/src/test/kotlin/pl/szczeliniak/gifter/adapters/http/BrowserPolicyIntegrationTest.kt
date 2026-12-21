package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(VertxExtension::class)
class BrowserPolicyIntegrationTest {
  private val web = "https://gifter.example.com"
  private val local = "http://localhost:5173"

  private fun start(
    vertx: Vertx,
    settings: HttpSettings,
  ) = startRouter(vertx = vertx, handlers = listOf(operationHandler("getItem"), operationHandler("createAccount")), settings = settings)

  private fun get(
    vertx: Vertx,
    port: Int,
    path: String,
    origin: String? = null,
  ) = httpCall(vertx = vertx, port = port, path = path, headers = origin?.let { mapOf("Origin" to it) }.orEmpty())

  @Test
  fun `tells browsers not to guess, leak or keep the answers of the API`(vertx: Vertx) {
    val port = start(vertx = vertx, settings = HttpSettings())

    val api = get(vertx = vertx, port = port, path = "/api/items/1")
    val missing = get(vertx = vertx, port = port, path = "/api/unknown")
    val health = get(vertx = vertx, port = port, path = "/health")

    listOf(api, missing).forEach {
      assertEquals("nosniff", it.headers["x-content-type-options"])
      assertEquals("no-referrer", it.headers["referrer-policy"])
      assertEquals("no-store", it.headers["cache-control"], it.status.toString())
    }
    assertEquals("nosniff", health.headers["x-content-type-options"])
    assertNull(health.headers["cache-control"])
  }

  @Test
  fun `asks for HTTPS only when the server is reached over it`(vertx: Vertx) {
    val plain = get(vertx = vertx, port = start(vertx = vertx, settings = HttpSettings()), path = "/health")
    val secure = get(vertx = vertx, port = start(vertx = vertx, settings = HttpSettings(hsts = true)), path = "/health")

    assertNull(plain.headers["strict-transport-security"])
    assertEquals("max-age=31536000", secure.headers["strict-transport-security"])
  }

  @Test
  fun `lets only the listed origins read the answers`(vertx: Vertx) {
    val port = start(vertx = vertx, settings = HttpSettings(corsOrigins = listOf(web, local)))

    val allowed = listOf(web, local).map { get(vertx = vertx, port = port, path = "/api/items/1", origin = it) }
    val foreign = get(vertx = vertx, port = port, path = "/api/items/1", origin = "https://evil.example.com")
    val none = get(vertx = vertx, port = port, path = "/api/items/1")

    assertEquals(listOf(web, local), allowed.map { it.headers["access-control-allow-origin"] })
    allowed.forEach {
      assertEquals("X-Request-Id,Retry-After", it.headers["access-control-expose-headers"]?.replace(", ", ","))
      assertNull(it.headers["access-control-allow-credentials"])
    }
    assertNull(foreign.headers["access-control-allow-origin"])
    assertNull(none.headers["access-control-allow-origin"])
  }

  @Test
  fun `answers a preflight request before the specification refuses the method`(vertx: Vertx) {
    val port = start(vertx = vertx, settings = HttpSettings(corsOrigins = listOf(web)))

    val result =
      httpCall(
        vertx = vertx,
        port = port,
        path = "/api/accounts",
        method = HttpMethod.OPTIONS,
        headers =
          mapOf(
            "Origin" to web,
            "Access-Control-Request-Method" to "POST",
            "Access-Control-Request-Headers" to "authorization,content-type",
          ),
      )

    assertEquals(204, result.status)
    assertEquals(web, result.headers["access-control-allow-origin"])
    assertTrue(result.headers["access-control-allow-methods"].orEmpty().contains("POST"), result.headers.toString())
    val allowed = result.headers["access-control-allow-headers"].orEmpty().lowercase()
    assertTrue("authorization" in allowed && "content-type" in allowed, allowed)
    assertEquals("600", result.headers["access-control-max-age"])
  }

  @Test
  fun `refuses a preflight request of a foreign origin`(vertx: Vertx) {
    val port = start(vertx = vertx, settings = HttpSettings(corsOrigins = listOf(web)))

    val result =
      httpCall(
        vertx = vertx,
        port = port,
        path = "/api/accounts",
        method = HttpMethod.OPTIONS,
        headers = mapOf("Origin" to "https://evil.example.com", "Access-Control-Request-Method" to "POST"),
      )

    assertNull(result.headers["access-control-allow-origin"])
    assertFalse(result.status == 204, result.status.toString())
  }

  @Test
  fun `serves the specification and the Swagger UI unless they are switched off`(vertx: Vertx) {
    val on = start(vertx = vertx, settings = HttpSettings())
    val off = start(vertx = vertx, settings = HttpSettings(swaggerEnabled = false))

    listOf("/openapi.yaml", "/swagger-ui/").forEach {
      assertEquals(200, get(vertx = vertx, port = on, path = it).status, it)
      assertEquals(404, get(vertx = vertx, port = off, path = it).status, it)
    }
    assertEquals(200, get(vertx = vertx, port = off, path = "/health").status)
  }
}

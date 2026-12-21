package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.ext.web.RoutingContext
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.time.Clock
import java.util.UUID
import java.util.concurrent.Executors

@ExtendWith(VertxExtension::class)
class AuthenticationIntegrationTest {
  private val userId = UUID.randomUUID()
  private val authentication = mockk<AuthenticationUseCase>()
  private val privateOperation = operationHandler("private")
  private val publicOperation = operationHandler("public")
  private var port = 0

  @BeforeEach
  fun start(vertx: Vertx) {
    val api =
      OpenApiRouter(
        handlers = listOf(privateOperation, publicOperation, operationHandler("readable")),
        executor = Executors.newVirtualThreadPerTaskExecutor(),
        authentication = authentication,
        rateLimiter = InMemoryRateLimiter(Clock.systemUTC()),
        specification = "openapi-security-test.yaml",
      )
    val health = HealthHandler(healthCheck = { true }, executor = Executors.newVirtualThreadPerTaskExecutor())
    val router = HttpRouter(apiRouter = api, health = health).create(vertx).awaitResult()
    port =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0, TEST_HOST)
        .awaitResult()
        .actualPort()
  }

  @Test
  fun `tells the handler who is signed in`(vertx: Vertx) {
    var seen: UUID? = null
    var virtualThread = false
    every { authentication.authenticate(Secret("good")) } answers {
      virtualThread = Thread.currentThread().isVirtual
      userId
    }
    every { privateOperation.handle(any()) } answers {
      seen = firstArg<RoutingContext>().userId()
      OperationResponse(200)
    }

    val result = call(vertx = vertx, authorization = "bearer good")

    assertEquals(200, result.status)
    assertEquals(userId, seen)
    assertTrue(virtualThread, "the check reads the database, so it must not run on the event loop")
    verify(exactly = 1) { authentication.authenticate(Secret("good")) }
    verify(exactly = 1) { privateOperation.handle(any()) }
  }

  @Test
  fun `refuses a request without a valid token, before looking at its input`(vertx: Vertx) {
    every { authentication.authenticate(Secret("old")) } throws UnauthorizedException("expired")

    listOf(null, "", "Bearer", "Bearer ", "Basic old", "old", "Bearer old").forEach {
      assertEquals(401, call(vertx = vertx, authorization = it, path = "/api/private/abc", json = "{}").status, "$it")
    }

    verify(exactly = 1) { authentication.authenticate(Secret("old")) }
    verify(exactly = 0) { privateOperation.handle(any()) }
  }

  @Test
  fun `validates the input of a signed-in request`(vertx: Vertx) {
    every { authentication.authenticate(Secret("good")) } returns userId

    assertEquals(400, call(vertx = vertx, authorization = "Bearer good", json = "{}").status)
    verify(exactly = 0) { privateOperation.handle(any()) }
  }

  @Test
  fun `needs no login for an operation without security`(vertx: Vertx) {
    assertEquals(200, httpCall(vertx = vertx, port = port, path = "/api/public").status)

    verify(exactly = 0) { authentication.authenticate(any()) }
    verify(exactly = 1) { publicOperation.handle(any()) }
  }

  private fun call(
    vertx: Vertx,
    authorization: String?,
    path: String = "/api/private/1",
    json: String = """{"name":"a"}""",
  ) = httpCall(
    vertx = vertx,
    port = port,
    path = path,
    method = HttpMethod.POST,
    json = json,
    headers = authorization?.let { mapOf("Authorization" to it) }.orEmpty(),
  )
}

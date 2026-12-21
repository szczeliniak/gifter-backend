package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors

@ExtendWith(VertxExtension::class)
class WriteLimitIntegrationTest {
  private var now = Instant.parse("2026-12-21T10:00:00Z")
  private val clock = mockk<Clock> { every { instant() } answers { now } }
  private val authentication = mockk<AuthenticationUseCase>()
  private val writing = operationHandler("private")
  private val reading = operationHandler("readable")
  private val open = operationHandler("public")
  private var port = 0

  @BeforeEach
  fun start(vertx: Vertx) {
    every { authentication.authenticate(Secret("ala")) } returns UUID.randomUUID()
    every { authentication.authenticate(Secret("ola")) } returns UUID.randomUUID()
    val api =
      OpenApiRouter(
        handlers = listOf(writing, reading, open),
        executor = Executors.newVirtualThreadPerTaskExecutor(),
        authentication = authentication,
        specification = "openapi-security-test.yaml",
        rateLimiter = InMemoryRateLimiter(clock),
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

  private fun write(
    vertx: Vertx,
    token: String,
  ) = httpCall(
    vertx = vertx,
    port = port,
    path = "/api/private/1",
    method = HttpMethod.POST,
    json = """{"name":"a"}""",
    headers = mapOf("Authorization" to "Bearer $token"),
  )

  @Test
  fun `lets a user change 120 things a minute, then asks them to wait`(vertx: Vertx) {
    val statuses = List(121) { write(vertx = vertx, token = "ala").status }

    assertEquals(List(120) { 200 } + 429, statuses)
    val refused = write(vertx = vertx, token = "ala")
    assertEquals(429, refused.status)
    assertEquals(true, (refused.retryAfter?.toInt() ?: 0) in 1..60)
    verify(exactly = 120) { writing.handle(any()) }
  }

  @Test
  fun `counts each user on their own and starts again when the minute is over`(vertx: Vertx) {
    repeat(121) { write(vertx = vertx, token = "ala") }

    assertEquals(200, write(vertx = vertx, token = "ola").status)
    assertEquals(429, write(vertx = vertx, token = "ala").status)
    now = now.plusSeconds(61)
    assertEquals(200, write(vertx = vertx, token = "ala").status)
  }

  @Test
  fun `counts neither reading nor what needs no login`(vertx: Vertx) {
    repeat(121) { write(vertx = vertx, token = "ala") }

    repeat(130) {
      assertEquals(
        200,
        httpCall(vertx = vertx, port = port, path = "/api/readable", headers = mapOf("Authorization" to "Bearer ala")).status,
      )
      assertEquals(200, httpCall(vertx = vertx, port = port, path = "/api/public").status)
    }

    verify(exactly = 130) { reading.handle(any()) }
    verify(exactly = 130) { open.handle(any()) }
  }
}

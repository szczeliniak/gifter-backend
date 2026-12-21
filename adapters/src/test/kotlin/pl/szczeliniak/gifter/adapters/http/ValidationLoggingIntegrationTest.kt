package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.util.UUID

private const val SHORT = "m4rk3r"
private const val MARKER = "$SHORT-of-a-value"

private class Violation(
  val what: String,
  val method: HttpMethod,
  val path: String,
  val json: String? = null,
  val headers: Map<String, String> = emptyMap(),
)

@ExtendWith(VertxExtension::class)
class ValidationLoggingIntegrationTest {
  private val root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
  private val logs = ListAppender<ILoggingEvent>()
  private val authentication =
    mockk<AuthenticationUseCase> {
      every { authenticate(Secret("token-1")) } returns SIGNED_IN_USER_ID
      every { authenticate(Secret(MARKER)) } throws UnauthorizedException("Invalid token")
    }

  @BeforeEach
  fun attach() {
    logs.start()
    root.addAppender(logs)
  }

  @AfterEach
  fun detach() {
    root.detachAppender(logs)
  }

  private val signedIn = mapOf("Authorization" to "Bearer token-1")
  private val itemId = UUID.randomUUID()

  private val violations =
    listOf(
      Violation(
        "a password that is too short",
        HttpMethod.POST,
        "/auth/register",
        """{"name":"Ala","email":"ala@example.com","password":"$SHORT"}""",
      ),
      Violation(
        "a name that is too long",
        HttpMethod.POST,
        "/auth/register",
        """{"name":"$MARKER${"x".repeat(120)}","email":"ala@example.com","password":"password1"}""",
      ),
      Violation(
        "an address that is too long",
        HttpMethod.POST,
        "/auth/register",
        """{"name":"Ala","email":"$MARKER${"a".repeat(260)}@example.com","password":"password1"}""",
      ),
      Violation(
        "a name of the wrong type",
        HttpMethod.POST,
        "/auth/register",
        """{"name":{"k":"$MARKER"},"email":"ala@example.com","password":"password1"}""",
      ),
      Violation("a field that is missing", HttpMethod.POST, "/auth/register", """{"name":"$MARKER","password":"password1"}"""),
      Violation("a body that is not JSON", HttpMethod.POST, "/auth/register", """{"name":"$MARKER""""),
      Violation(
        "a kind out of the enumeration",
        HttpMethod.POST,
        "/wishlist-items",
        """{"userId":"$itemId","name":"$MARKER","description":"","kind":"$MARKER"}""",
        signedIn,
      ),
      Violation("a date that is not a date", HttpMethod.POST, "/wishlist-items/$itemId/reservations", """{"date":"$MARKER"}""", signedIn),
      Violation(
        "a date that is longer than any date",
        HttpMethod.POST,
        "/wishlist-items/$itemId/reservations",
        """{"date":"2026-01-01$MARKER"}""",
        signedIn,
      ),
      Violation("a limit that is not a number", HttpMethod.GET, "/gifts?limit=$MARKER", headers = signedIn),
      Violation("a limit out of range", HttpMethod.GET, "/gifts?limit=101&offset=$MARKER", headers = signedIn),
      Violation("a status out of the enumeration", HttpMethod.GET, "/reservations?status=$MARKER", headers = signedIn),
      Violation("a token that is not known", HttpMethod.GET, "/gifts", headers = mapOf("Authorization" to "Bearer $MARKER")),
    )

  @Test
  fun `rejects requests that break the contract without quoting their values in the logs`(vertx: Vertx) {
    val port = startApplicationApi(vertx = vertx, handlers = emptyList(), authentication = authentication)

    val statuses =
      violations.map {
        it.what to
          httpCall(vertx = vertx, port = port, path = "/api" + it.path, method = it.method, json = it.json, headers = it.headers).status
      }

    assertTrue(statuses.all { (_, status) -> status in 400..499 }, "$statuses")
    val rejected = logs.list.filter { it.formattedMessage.contains("rejected") }
    assertTrue(
      rejected.size >= violations.size - 1,
      "${rejected.size} of ${violations.size}: ${logs.list.map { it.loggerName + " " + it.level + " " + it.formattedMessage }}",
    )
    val leaked =
      logs.list.filter { event ->
        listOfNotNull(
          event.formattedMessage,
          event.throwableProxy?.message,
          event.throwableProxy?.cause?.message,
        ).any { it.contains(SHORT) }
      }
    assertEquals(emptyList<String>(), leaked.map { it.formattedMessage })
  }
}

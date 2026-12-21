package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.AccountLimits
import pl.szczeliniak.gifter.adapters.http.RateAttempt
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.TooManyRequestsException
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.Login
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.time.Duration
import java.time.Instant
import java.util.UUID

@ExtendWith(VertxExtension::class)
class LoginHandlerIntegrationTest {
  private val authentication = mockk<AuthenticationUseCase>()
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(LoginHandler(authentication = authentication, limiter = limiter)),
        authentication = authentication,
      )
  }

  @Test
  fun `signs in and answers with the token and the user`() {
    val user =
      User(
        id = UUID.fromString("6f9619ff-8b86-4d01-b42d-00c04fc964ff"),
        email = "ala@example.com",
        name = "Ala",
        passwordHash = Secret("hash"),
        color = Color.PINK,
        bio = "",
        verified = true,
        createdAt = Instant.EPOCH,
      )
    every { authentication.login(email = "ala@example.com", password = Secret("password1")) } returns
      Login(token = Secret("token-1"), user = user)

    val result = login("""{"email":"ala@example.com","password":"password1"}""")

    assertEquals(200, result.status)
    val expected = """{"token":"token-1","user":{"id":"6f9619ff-8b86-4d01-b42d-00c04fc964ff","name":"Ala","color":"PINK"}}"""
    assertEquals(JsonObject(expected), JsonObject(result.body))
    verify(exactly = 1) { authentication.login(email = "ala@example.com", password = Secret("password1")) }
  }

  @Test
  fun `reports wrong credentials and an unverified address`() {
    every { authentication.login(email = "a@example.com", password = any()) } throws UnauthorizedException("wrong")
    every { authentication.login(email = "b@example.com", password = any()) } throws ForbiddenException("unverified")

    assertEquals(401, login("""{"email":"a@example.com","password":"x"}""").status)
    assertEquals(403, login("""{"email":"b@example.com","password":"x"}""").status)
    verify(exactly = 1) { authentication.login(email = "a@example.com", password = Secret("x")) }
    verify(exactly = 1) { authentication.login(email = "b@example.com", password = Secret("x")) }
  }

  @Test
  fun `counts attempts per client and address, however the address is written`() {
    every { authentication.login(email = any(), password = any()) } throws UnauthorizedException("wrong")

    login("""{"email":" Jan@xn--d-uga0v4h.pl","password":"x"}""")

    val client = "127.0.0.1"
    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.loginByClient, key = client),
          RateAttempt(limit = AccountLimits.loginByClientAndEmail, key = "$client jan@łódź.pl"),
          RateAttempt(limit = AccountLimits.loginByEmail, key = "jan@łódź.pl"),
        ),
      )
    }
    verify(exactly = 1) { authentication.login(email = " Jan@xn--d-uga0v4h.pl", password = Secret("x")) }
  }

  @Test
  fun `answers too many attempts with the time to wait, without trying`() {
    every { limiter.acquireAll(any()) } throws
      TooManyRequestsException(retryAfter = Duration.ofMillis(89_001), limit = AccountLimits.loginByEmail)

    val result = login("""{"email":"ala@example.com","password":"x"}""")

    assertEquals(429, result.status)
    assertEquals("90", result.retryAfter)
    verify(exactly = 0) { authentication.login(email = any(), password = any()) }
  }

  @Test
  fun `refuses an address longer than any before counting it`() {
    val result = login("""{"email":"${"a".repeat(250)}@b.pl","password":"x"}""")

    assertEquals(400, result.status)
    verify(exactly = 0) { limiter.acquireAll(any()) }
    verify(exactly = 0) { authentication.login(email = any(), password = any()) }
  }

  private fun login(json: String) = api.call(operationId = "login", path = "/auth/login", json = json)

  @Test
  fun `refuses a password longer than 256 characters before checking it`() {
    val result = login("""{"email":"a@example.com","password":"${"a".repeat(257)}"}""")

    assertEquals(400, result.status)
    verify(exactly = 0) { authentication.login(email = any(), password = any()) }
    verify(exactly = 0) { limiter.acquireAll(any()) }
  }
}

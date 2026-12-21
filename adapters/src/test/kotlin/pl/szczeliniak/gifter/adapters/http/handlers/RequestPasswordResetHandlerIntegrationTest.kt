package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.AccountLimits
import pl.szczeliniak.gifter.adapters.http.RateAttempt
import pl.szczeliniak.gifter.adapters.http.RateLimiter
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.core.port.inbound.PasswordResetUseCase

@ExtendWith(VertxExtension::class)
class RequestPasswordResetHandlerIntegrationTest {
  private val passwordReset = mockk<PasswordResetUseCase>(relaxUnitFun = true)
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(RequestPasswordResetHandler(passwordReset = passwordReset, limiter = limiter)),
        authentication = mockk(),
      )
  }

  @Test
  fun `accepts a request for a password reset`() {
    val result = api.call(operationId = "requestPasswordReset", path = "/auth/forgot-password", json = """{"email":"ala@example.com"}""")

    assertEquals(204, result.status)
    verify(exactly = 1) { passwordReset.requestReset("ala@example.com") }
  }

  @Test
  fun `limits the mails per client and address, before the address is checked`() {
    api.call(operationId = "requestPasswordReset", path = "/auth/forgot-password", json = """{"email":"not an address "}""")

    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.mailByClient("requestPasswordReset"), key = "127.0.0.1"),
          RateAttempt(limit = AccountLimits.mailByEmail("requestPasswordReset"), key = "not an address"),
        ),
      )
    }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
  }
}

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
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase

@ExtendWith(VertxExtension::class)
class ResendVerificationHandlerIntegrationTest {
  private val registration = mockk<RegistrationUseCase>(relaxUnitFun = true)
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(ResendVerificationHandler(registration = registration, limiter = limiter)),
        authentication = mockk(),
      )
  }

  @Test
  fun `accepts a request for a new link`() {
    val result =
      api.call(operationId = "resendVerification", path = "/auth/resend-verification", json = """{"email":"ala@example.com"}""")

    assertEquals(204, result.status)
    verify(exactly = 1) { registration.resendVerification("ala@example.com") }
  }

  @Test
  fun `limits the mails per client and address, before the address is checked`() {
    api.call(operationId = "resendVerification", path = "/auth/resend-verification", json = """{"email":"not an address "}""")

    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.mailByClient("resendVerification"), key = "127.0.0.1"),
          RateAttempt(limit = AccountLimits.mailByEmail("resendVerification"), key = "not an address"),
        ),
      )
    }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
  }
}

package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class ResendFriendRequestHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val requests = mockk<FriendRequestUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private val requestId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(ResendFriendRequestHandler(requests = requests, limiter = limiter)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `resends an invitation, counting the mail against the limits of the address and of the sender`() {
    val before = slot<(String) -> Unit>()
    every { requests.resend(userId = userId, requestId = "$requestId", beforeSending = capture(before)) } answers
      { before.captured("New@Example.com") }

    val result = api.call(operationId = "resendFriendRequest", path = "/friends/requests/$requestId/resend")

    assertEquals(204, result.status)
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { requests.resend(userId = userId, requestId = "$requestId", beforeSending = any()) }
    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.mailByClient("resendFriendRequest"), key = "127.0.0.1"),
          RateAttempt(limit = AccountLimits.mailByEmail("resendFriendRequest"), key = "new@example.com"),
          RateAttempt(limit = AccountLimits.invitationByUser, key = "$userId"),
          RateAttempt(limit = AccountLimits.invitationByRecipient, key = "new@example.com"),
        ),
      )
    }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
  }

  @Test
  fun `answers 404 for a request that is not the sender's and 409 within the hour`() {
    every { requests.resend(userId = userId, requestId = "other", beforeSending = any()) } throws NotFoundException("unknown")
    every { requests.resend(userId = userId, requestId = "$requestId", beforeSending = any()) } throws ConflictException("too soon")

    assertEquals(404, api.call(operationId = "resendFriendRequest", path = "/friends/requests/other/resend").status)
    assertEquals(409, api.call(operationId = "resendFriendRequest", path = "/friends/requests/$requestId/resend").status)

    verify(exactly = 1) { requests.resend(userId = userId, requestId = "other", beforeSending = any()) }
    verify(exactly = 1) { requests.resend(userId = userId, requestId = "$requestId", beforeSending = any()) }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
  }
}

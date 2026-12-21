package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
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
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.TooManyRequestsException
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase
import java.time.Duration

@ExtendWith(VertxExtension::class)
class CreateFriendRequestHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val requests = mockk<FriendRequestUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val limiter = mockk<RateLimiter>(relaxUnitFun = true)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(CreateFriendRequestHandler(requests = requests, limiter = limiter)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `invites by address, counting the attempt`() {
    val result = api.call(operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"New@Example.com"}""")

    assertEquals(201, result.status)
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.mailByClient("createFriendRequest"), key = "127.0.0.1"),
          RateAttempt(limit = AccountLimits.mailByEmail("createFriendRequest"), key = "new@example.com"),
          RateAttempt(limit = AccountLimits.invitationByUser, key = "$userId"),
          RateAttempt(limit = AccountLimits.invitationByRecipient, key = "new@example.com"),
        ),
      )
    }
    verify(exactly = 0) { limiter.acquire(limit = any(), key = any()) }
    verify(exactly = 1) { requests.invite(userId = userId, email = "New@Example.com") }
  }

  @Test
  fun `answers a conflict, and refuses an invitation over the limit`() {
    every { requests.invite(userId = userId, email = "friend@example.com") } throws ConflictException("friends")

    val conflict = api.call(operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"friend@example.com"}""")
    every { limiter.acquireAll(any()) } throws
      TooManyRequestsException(retryAfter = Duration.ofSeconds(5), limit = AccountLimits.invitationByUser)
    val limited = api.call(operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"a@example.com"}""")

    assertEquals(409, conflict.status)
    assertEquals(429, limited.status)
    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { requests.invite(userId = userId, email = "friend@example.com") }
    verify(exactly = 0) { requests.invite(userId = userId, email = "a@example.com") }
  }

  @Test
  fun `refuses an address that has received too many invitations from anybody`() {
    every { limiter.acquireAll(any()) } throws
      TooManyRequestsException(retryAfter = Duration.ofHours(2), limit = AccountLimits.invitationByRecipient)

    val result = api.call(operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":" Victim@Example.com"}""")

    assertEquals(429, result.status)
    assertEquals("7200", result.retryAfter)
    verify(exactly = 1) {
      limiter.acquireAll(
        listOf(
          RateAttempt(limit = AccountLimits.mailByClient("createFriendRequest"), key = "127.0.0.1"),
          RateAttempt(limit = AccountLimits.mailByEmail("createFriendRequest"), key = "victim@example.com"),
          RateAttempt(limit = AccountLimits.invitationByUser, key = "$userId"),
          RateAttempt(limit = AccountLimits.invitationByRecipient, key = "victim@example.com"),
        ),
      )
    }
    verify(exactly = 0) { requests.invite(userId = any(), email = any()) }
  }
}

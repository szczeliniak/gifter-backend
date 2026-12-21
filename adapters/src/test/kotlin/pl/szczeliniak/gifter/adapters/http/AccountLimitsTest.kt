package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.vertx.ext.web.RoutingContext
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Clock
import java.util.UUID

class AccountLimitsTest {
  private val limiter = InMemoryRateLimiter(Clock.systemUTC())

  private fun from(address: String) = mockk<RoutingContext> { every { get<String>("client") } returns address }

  @Test
  fun `counts the mails of an address across clients, and refuses the fourth in an hour`() {
    repeat(3) { limiter.mail(context = from("10.0.0.$it"), operationId = "register", email = "ala@example.com") }

    val error =
      assertThrows(TooManyRequestsException::class.java) {
        limiter.mail(context = from("10.0.0.9"), operationId = "register", email = "ala@example.com")
      }

    assertEquals("Limit register by email exceeded", error.message)
  }

  @Test
  fun `counts the mails of a client across addresses, and refuses the twenty-first in an hour`() {
    repeat(20) { limiter.mail(context = from("10.0.0.1"), operationId = "register", email = "ala$it@example.com") }

    val error =
      assertThrows(TooManyRequestsException::class.java) {
        limiter.mail(context = from("10.0.0.1"), operationId = "register", email = "ola@example.com")
      }

    assertEquals("Limit register by client exceeded", error.message)
  }

  @Test
  fun `names the limit of the client when both are over, and does not count the address then`() {
    repeat(20) { limiter.mail(context = from("10.0.0.1"), operationId = "register", email = "ala$it@example.com") }

    assertThrows(TooManyRequestsException::class.java) {
      limiter.mail(context = from("10.0.0.1"), operationId = "register", email = "new@example.com")
    }

    repeat(3) { assertDoesNotThrow { limiter.mail(context = from("10.0.1.$it"), operationId = "register", email = "new@example.com") } }
  }

  @Test
  fun `keeps the operations apart`() {
    repeat(3) { limiter.mail(context = from("10.0.0.1"), operationId = "register", email = "ala@example.com") }

    assertDoesNotThrow { limiter.mail(context = from("10.0.0.1"), operationId = "resendVerification", email = "ala@example.com") }
  }

  private val sender = UUID.fromString("6f9619ff-8b86-4d01-b42d-00c04fc964ff")

  private fun invite(
    client: String,
    email: String,
    user: UUID = sender,
    operationId: String = "createFriendRequest",
  ) = limiter.invitationMail(context = from(client), operationId = operationId, userId = user, email = email)

  @Test
  fun `counts an invitation against the mail limits and the invitation limits, the mail limit of the address first`() {
    repeat(3) { invite(client = "10.0.0.$it", email = "a@example.com") }

    val error = assertThrows(TooManyRequestsException::class.java) { invite(client = "10.0.1.1", email = "a@example.com") }

    assertEquals("Limit createFriendRequest by email exceeded", error.message)
    repeat(17) { assertDoesNotThrow { invite(client = "10.0.2.$it", email = "b$it@example.com") } }
    val over = assertThrows(TooManyRequestsException::class.java) { invite(client = "10.0.3.1", email = "c@example.com") }
    assertEquals("Limit invitation by user exceeded", over.message)
  }

  @Test
  fun `counts the invitations an address receives from all senders`() {
    repeat(5) { invite(client = "10.0.0.$it", email = "victim@example.com", user = UUID.randomUUID(), operationId = "op$it") }

    val error =
      assertThrows(TooManyRequestsException::class.java) {
        invite(client = "10.0.9.9", email = "victim@example.com", user = UUID.randomUUID(), operationId = "other")
      }

    assertEquals("Limit invitation by recipient exceeded", error.message)
  }
}

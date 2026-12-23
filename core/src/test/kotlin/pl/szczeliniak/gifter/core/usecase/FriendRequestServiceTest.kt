package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.AcceptResult
import pl.szczeliniak.gifter.core.domain.AddRequestResult
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.FriendRequests
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.ReceivedFriendRequest
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class FriendRequestServiceTest {
  private val now = Instant.parse("2026-12-21T10:00:00Z")
  private val requestId = UUID.randomUUID()
  private val me = user(name = "Ala", email = "ala@example.com")
  private val other = user(name = "Ola", email = "ola@example.com")
  private val users =
    mockk<UserRepository> {
      every { findById(me.id) } returns me
      every { findByEmail("ola@example.com") } returns other
    }
  private val friends = mockk<FriendRepository>(relaxUnitFun = true)
  private val mailer = mockk<Mailer>(relaxUnitFun = true)
  private val service =
    FriendRequestService(
      users = users,
      friends = friends,
      mailer = mailer,
      ids = { requestId },
      clock = Clock.fixed(now, ZoneOffset.UTC),
    )
  private val invitation = FriendRequest(id = requestId, senderId = me.id, recipientEmail = "ola@example.com", createdAt = now)

  @Test
  fun `lists the sent and the received requests`() {
    val sent = listOf(invitation)
    val request = PageRequest(limit = 10, offset = 20)
    val received =
      Page(
        items =
          listOf(
            ReceivedFriendRequest(
              id = UUID.randomUUID(),
              sender = Person(id = other.id, name = "Ola", email = "ola@example.com", color = Color.PINK, bio = "Hej"),
            ),
          ),
        total = 21,
        request = request,
      )
    every { friends.requestsSentBy(me.id) } returns sent
    every { friends.requestsReceivedBy(email = "ala@example.com", request = request) } returns received

    assertEquals(FriendRequests(sent = sent, received = received), service.requests(userId = me.id, request = request))

    verify(exactly = 1) { friends.requestsSentBy(me.id) }
    verify(exactly = 1) { friends.requestsReceivedBy(email = "ala@example.com", request = request) }
  }

  @Test
  fun `invites a person with an account without mailing`() {
    every { friends.areFriends(userId = me.id, otherId = other.id) } returns false
    every { friends.requestExists(senderId = other.id, recipientEmail = "ala@example.com") } returns false
    every { friends.addRequest(invitation) } returns AddRequestResult.ADDED

    service.invite(userId = me.id, email = " Ola@Example.com ")

    verify(exactly = 1) { friends.areFriends(userId = me.id, otherId = other.id) }
    verify(exactly = 1) { friends.requestExists(senderId = other.id, recipientEmail = "ala@example.com") }
    verify(exactly = 1) { friends.addRequest(invitation) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `mails an invitation to an account that cannot be signed in to yet`() {
    every { users.findByEmail("ola@example.com") } returns other.copy(verified = false)
    every { friends.areFriends(userId = me.id, otherId = other.id) } returns false
    every { friends.requestExists(senderId = other.id, recipientEmail = "ala@example.com") } returns false
    every { friends.addRequest(invitation) } returns AddRequestResult.ADDED

    service.invite(userId = me.id, email = "ola@example.com")

    verify(exactly = 1) { friends.addRequest(invitation) }
    verify(exactly = 1) { mailer.send(Mail.Invitation(recipient = "ola@example.com", inviterName = "Ala")) }
  }

  @Test
  fun `invites an address without an account by mail`() {
    val stranger = invitation.copy(recipientEmail = "new@example.com")
    every { users.findByEmail("new@example.com") } returns null
    every { friends.addRequest(stranger) } returns AddRequestResult.ADDED

    service.invite(userId = me.id, email = "new@example.com")

    verify(exactly = 1) { friends.addRequest(stranger) }
    verify(exactly = 1) { mailer.send(Mail.Invitation(recipient = "new@example.com", inviterName = "Ala")) }
    verify(exactly = 0) { friends.areFriends(userId = any(), otherId = any()) }
  }

  @Test
  fun `refuses to invite oneself, a friend, or somebody with a pending request`() {
    every { friends.areFriends(userId = me.id, otherId = other.id) } returnsMany listOf(true, false, false)
    every { friends.requestExists(senderId = other.id, recipientEmail = "ala@example.com") } returnsMany
      listOf(true, false)
    every { friends.addRequest(invitation) } returns AddRequestResult.DUPLICATE

    listOf("ala@example.com", "ola@example.com", "ola@example.com", "ola@example.com").forEach {
      assertThrows(ConflictException::class.java, { service.invite(userId = me.id, email = it) }, it)
    }

    verify(exactly = 3) { friends.areFriends(userId = me.id, otherId = other.id) }
    verify(exactly = 2) { friends.requestExists(senderId = other.id, recipientEmail = "ala@example.com") }
    verify(exactly = 1) { friends.addRequest(invitation) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `refuses something that is not an address`() {
    assertThrows(InvalidInputException::class.java) { service.invite(userId = me.id, email = "nobody") }

    verify(exactly = 0) { friends.addRequest(any()) }
  }

  @Test
  fun `sends an invitation again after an hour, to an address that has no account`() {
    val old = invitation.copy(recipientEmail = "new@example.com", createdAt = now.minusSeconds(3_600), lastSentAt = now.minusSeconds(3_600))
    val asked = mutableListOf<String>()
    every { friends.findRequest(requestId) } returns old
    every { friends.markSent(id = requestId, sentAt = now, notAfter = now.minusSeconds(3_600)) } returns true
    every { users.findByEmail("new@example.com") } returns null

    service.resend(userId = me.id, requestId = "$requestId") { asked += it }

    assertEquals(listOf("new@example.com"), asked)
    verify(exactly = 1) { friends.findRequest(requestId) }
    verify(exactly = 1) { friends.markSent(id = requestId, sentAt = now, notAfter = now.minusSeconds(3_600)) }
    verify(exactly = 1) { mailer.send(Mail.Invitation(recipient = "new@example.com", inviterName = "Ala")) }
  }

  @Test
  fun `does not mail a resent invitation to somebody who can sign in, though it counts as sent`() {
    val old = invitation.copy(lastSentAt = now.minusSeconds(7_200))
    every { friends.findRequest(requestId) } returns old
    every { friends.markSent(id = requestId, sentAt = now, notAfter = now.minusSeconds(3_600)) } returns true
    every { users.findByEmail("ola@example.com") } returns other

    service.resend(userId = me.id, requestId = "$requestId") {}

    verify(exactly = 1) { friends.markSent(id = requestId, sentAt = now, notAfter = now.minusSeconds(3_600)) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `refuses to send an invitation again within the hour, before asking for the limits and without marking it`() {
    every { friends.findRequest(requestId) } returns invitation.copy(lastSentAt = now.minusSeconds(3_599))
    val asked = mutableListOf<String>()

    assertThrows(ConflictException::class.java) { service.resend(userId = me.id, requestId = "$requestId") { asked += it } }

    assertEquals(emptyList<String>(), asked)
    verify(exactly = 0) { friends.markSent(id = any(), sentAt = any(), notAfter = any()) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `leaves an invitation unsent when the limits refuse it`() {
    every { friends.findRequest(requestId) } returns invitation.copy(lastSentAt = now.minusSeconds(7_200))

    assertThrows(ConflictException::class.java) {
      service.resend(userId = me.id, requestId = "$requestId") { throw ConflictException("limit") }
    }

    verify(exactly = 0) { friends.markSent(id = any(), sentAt = any(), notAfter = any()) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `answers 404 for a request of somebody else, an unknown one, and one deleted meanwhile, and 409 when another resend came first`() {
    val unknown = UUID.randomUUID()
    every { friends.findRequest(unknown) } returns null
    every { friends.findRequest(requestId) } returnsMany
      listOf(
        invitation.copy(senderId = other.id),
        invitation.copy(lastSentAt = now.minusSeconds(7_200)),
        null,
        invitation.copy(lastSentAt = now.minusSeconds(7_200)),
        invitation.copy(lastSentAt = now),
      )
    every { friends.markSent(id = requestId, sentAt = now, notAfter = now.minusSeconds(3_600)) } returns false

    assertThrows(NotFoundException::class.java) { service.resend(userId = me.id, requestId = "$unknown") {} }
    assertThrows(NotFoundException::class.java) { service.resend(userId = me.id, requestId = "$requestId") {} }
    assertThrows(NotFoundException::class.java) { service.resend(userId = me.id, requestId = "$requestId") {} }
    assertThrows(ConflictException::class.java) { service.resend(userId = me.id, requestId = "$requestId") {} }

    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `accepts a request addressed to the user, and no other`() {
    every { friends.acceptRequest(id = requestId, recipientId = me.id, recipientEmail = "ala@example.com", acceptedAt = now) } returnsMany
      listOf(AcceptResult.ACCEPTED, AcceptResult.UNKNOWN)

    service.accept(userId = me.id, requestId = "$requestId")
    assertThrows(NotFoundException::class.java) { service.accept(userId = me.id, requestId = "$requestId") }
    assertThrows(NotFoundException::class.java) { service.accept(userId = me.id, requestId = "nonsense") }

    verify(exactly = 2) { friends.acceptRequest(id = requestId, recipientId = me.id, recipientEmail = "ala@example.com", acceptedAt = now) }
  }

  @Test
  fun `refuses an invitation when too many wait for an answer, and an accept when one of the two has too many friends`() {
    every { users.findByEmail("new@example.com") } returns null
    val stranger = invitation.copy(recipientEmail = "new@example.com")
    every { friends.addRequest(stranger) } returns AddRequestResult.FULL
    every { friends.acceptRequest(id = requestId, recipientId = me.id, recipientEmail = "ala@example.com", acceptedAt = now) } returns
      AcceptResult.FULL

    assertThrows(ConflictException::class.java) { service.invite(userId = me.id, email = "new@example.com") }
    assertThrows(ConflictException::class.java) { service.accept(userId = me.id, requestId = "$requestId") }

    verify(exactly = 1) { friends.addRequest(stranger) }
    verify(exactly = 1) { friends.acceptRequest(id = requestId, recipientId = me.id, recipientEmail = "ala@example.com", acceptedAt = now) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `declines a received request and cancels a sent one`() {
    val received = invitation.copy(senderId = other.id, recipientEmail = "ala@example.com")
    every { friends.findRequest(requestId) } returnsMany listOf(invitation, received)
    every { friends.deleteRequest(requestId) } returns true

    repeat(2) { service.remove(userId = me.id, requestId = "$requestId") }

    verify(exactly = 2) { friends.findRequest(requestId) }
    verify(exactly = 2) { friends.deleteRequest(requestId) }
  }

  @Test
  fun `treats the requests of other people as unknown`() {
    val between = invitation.copy(senderId = other.id, recipientEmail = "third@example.com")
    every { friends.findRequest(requestId) } returnsMany listOf(null, between)

    repeat(2) { assertThrows(NotFoundException::class.java) { service.remove(userId = me.id, requestId = "$requestId") } }
    assertThrows(NotFoundException::class.java) { service.remove(userId = me.id, requestId = "nonsense") }

    verify(exactly = 2) { friends.findRequest(requestId) }
    verify(exactly = 0) { friends.deleteRequest(any()) }
  }

  private fun user(
    name: String,
    email: String,
  ) = User(
    id = UUID.randomUUID(),
    email = email,
    name = name,
    passwordHash = Secret("hash"),
    color = Color.PINK,
    bio = "",
    verified = true,
    createdAt = Instant.EPOCH,
  )
}

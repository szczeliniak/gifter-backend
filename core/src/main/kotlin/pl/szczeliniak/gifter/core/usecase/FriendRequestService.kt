package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.AcceptResult
import pl.szczeliniak.gifter.core.domain.AddRequestResult
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.FriendRequests
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.normalizeEmail
import pl.szczeliniak.gifter.core.domain.parseId
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.IdGenerator
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Duration
import java.util.UUID

private val RESEND_PAUSE = Duration.ofHours(1)

class FriendRequestService(
  private val users: UserRepository,
  private val friends: FriendRepository,
  private val mailer: Mailer,
  private val ids: IdGenerator,
  private val clock: Clock,
) : FriendRequestUseCase {
  override fun requests(
    userId: UUID,
    request: PageRequest,
  ): FriendRequests {
    val user = users.require(userId)
    return FriendRequests(
      sent = friends.requestsSentBy(userId),
      received = friends.requestsReceivedBy(email = user.email, request = request),
    )
  }

  override fun invite(
    userId: UUID,
    email: String,
  ) {
    val user = users.require(userId)
    val address = normalizeEmail(email)
    if (address == user.email) throw ConflictException("Cannot invite oneself")
    val invited = users.findByEmail(address)
    if (invited != null) {
      if (friends.areFriends(userId = userId, otherId = invited.id)) throw ConflictException("Already friends")
      if (friends.requestExists(senderId = invited.id, recipientEmail = user.email)) {
        throw ConflictException("The other person has already invited the user")
      }
    }
    val request = FriendRequest(id = ids.newId(), senderId = userId, recipientEmail = address, createdAt = clock.instant())
    when (friends.addRequest(request)) {
      AddRequestResult.ADDED -> Unit
      AddRequestResult.DUPLICATE -> throw ConflictException("Already invited")
      AddRequestResult.FULL -> throw ConflictException("Too many invitations are waiting for an answer")
    }
    if (invited == null || !invited.verified) mailer.send(Mail.Invitation(recipient = address, inviterName = user.name))
  }

  override fun resend(
    userId: UUID,
    requestId: String,
    beforeSending: (String) -> Unit,
  ) {
    val user = users.require(userId)
    val request = friends.findRequest(parseId(requestId))?.takeIf { it.senderId == userId } ?: throw NotFoundException("Unknown request")
    val now = clock.instant()
    val earliest = now - RESEND_PAUSE
    if (request.lastSentAt > earliest) throw ConflictException("The invitation was sent less than an hour ago")
    beforeSending(request.recipientEmail)
    if (!friends.markSent(id = request.id, sentAt = now, notAfter = earliest)) {
      if (friends.findRequest(request.id) == null) throw NotFoundException("Unknown request")
      throw ConflictException("The invitation was sent less than an hour ago")
    }
    val invited = users.findByEmail(request.recipientEmail)
    if (invited == null || !invited.verified) mailer.send(Mail.Invitation(recipient = request.recipientEmail, inviterName = user.name))
  }

  override fun accept(
    userId: UUID,
    requestId: String,
  ) {
    val user = users.require(userId)
    val result =
      friends.acceptRequest(
        id = parseId(requestId),
        recipientId = userId,
        recipientEmail = user.email,
        acceptedAt = clock.instant(),
      )
    when (result) {
      AcceptResult.ACCEPTED -> Unit
      AcceptResult.UNKNOWN -> throw NotFoundException("Unknown request")
      AcceptResult.FULL -> throw ConflictException("One of the two has the most friends there may be")
    }
  }

  override fun remove(
    userId: UUID,
    requestId: String,
  ) {
    val user = users.require(userId)
    val id = parseId(requestId)
    val request = friends.findRequest(id)
    if (request == null || (request.senderId != userId && request.recipientEmail != user.email) || !friends.deleteRequest(id)) {
      throw NotFoundException("Unknown request")
    }
  }
}

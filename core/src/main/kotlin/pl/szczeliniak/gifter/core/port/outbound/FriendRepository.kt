package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.AcceptResult
import pl.szczeliniak.gifter.core.domain.AddRequestResult
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.ReceivedFriendRequest
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

interface FriendRepository {
  fun areFriends(
    userId: UUID,
    otherId: UUID,
  ): Boolean

  fun friendsOf(userId: UUID): List<Person>

  fun removeFriendship(
    userId: UUID,
    friendId: UUID,
    at: Instant,
    today: LocalDate,
  ): Boolean

  fun addRequest(request: FriendRequest): AddRequestResult

  fun requestExists(
    senderId: UUID,
    recipientEmail: String,
  ): Boolean

  fun findRequest(id: UUID): FriendRequest?

  fun requestsSentBy(userId: UUID): List<FriendRequest>

  fun requestsReceivedBy(
    email: String,
    request: PageRequest,
  ): Page<ReceivedFriendRequest>

  fun markSent(
    id: UUID,
    sentAt: Instant,
    notAfter: Instant,
  ): Boolean

  fun deleteRequest(id: UUID): Boolean

  fun acceptRequest(
    id: UUID,
    recipientId: UUID,
    recipientEmail: String,
    acceptedAt: Instant,
  ): AcceptResult
}

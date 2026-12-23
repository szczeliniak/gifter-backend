package pl.szczeliniak.gifter.core.domain

import java.time.Instant
import java.util.UUID

data class Person(
  val id: UUID,
  val name: String,
  val email: String,
  val color: Color,
  val bio: String,
)

fun User.toPerson() = Person(id = id, name = name, email = email, color = color, bio = bio)

data class FriendRequest(
  val id: UUID,
  val senderId: UUID,
  val recipientEmail: String,
  val createdAt: Instant,
  val lastSentAt: Instant = createdAt,
)

data class ReceivedFriendRequest(
  val id: UUID,
  val sender: Person,
)

data class FriendRequests(
  val sent: List<FriendRequest>,
  val received: Page<ReceivedFriendRequest>,
)

data class FriendSummary(
  val friend: Person,
  val wishCount: Int,
)

data class Dashboard(
  val friends: List<FriendSummary>,
  val wishlistCount: Int,
  val reservationCount: Int,
)

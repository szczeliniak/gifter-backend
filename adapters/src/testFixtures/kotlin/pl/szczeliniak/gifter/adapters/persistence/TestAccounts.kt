package pl.szczeliniak.gifter.adapters.persistence

import pl.szczeliniak.gifter.core.domain.AcceptResult
import pl.szczeliniak.gifter.core.domain.AddRequestResult
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import java.time.Instant
import java.util.UUID

val TEST_TIME: Instant = Instant.parse("2026-12-21T10:00:00Z")

fun Database.addUser(
  name: String = "Ala",
  bio: String = "",
  passwordHash: Secret = Secret("hash"),
): User {
  val user =
    User(
      id = UUID.randomUUID(),
      email = "${UUID.randomUUID()}@example.com",
      name = name,
      passwordHash = passwordHash,
      color = Color.SAGE,
      bio = bio,
      verified = true,
      createdAt = TEST_TIME,
    )
  check(JdbiUserRepository(this).add(user))
  return user
}

fun Database.befriend(
  one: User,
  other: User,
) {
  val friends = JdbiFriendRepository(this)
  if (friends.areFriends(userId = one.id, otherId = other.id)) return
  val request = FriendRequest(id = UUID.randomUUID(), senderId = one.id, recipientEmail = other.email, createdAt = TEST_TIME)
  check(friends.addRequest(request) == AddRequestResult.ADDED)
  check(
    friends.acceptRequest(id = request.id, recipientId = other.id, recipientEmail = other.email, acceptedAt = TEST_TIME) ==
      AcceptResult.ACCEPTED,
  )
}

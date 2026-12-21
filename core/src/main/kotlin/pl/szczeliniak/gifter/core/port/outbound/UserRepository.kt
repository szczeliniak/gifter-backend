package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import java.time.Instant
import java.util.UUID

interface UserRepository {
  fun add(user: User): Boolean

  fun findByEmail(email: String): User?

  fun findById(userId: UUID): User?

  fun updateProfile(
    userId: UUID,
    name: String,
    color: Color,
    bio: String,
  )

  fun markVerified(userId: UUID)

  fun deleteUnverifiedCreatedBefore(cutoff: Instant)

  fun changePassword(
    userId: UUID,
    currentHash: Secret,
    newHash: Secret,
  ): Boolean

  fun deleteAccount(
    userId: UUID,
    passwordHash: Secret,
  ): Boolean

  fun resetPassword(
    userId: UUID,
    newHash: Secret,
    tokenHash: String,
  ): Boolean
}

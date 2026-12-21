package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import java.util.UUID

interface ProfileUseCase {
  fun profile(
    userId: UUID,
    profileId: String,
  ): User

  fun update(
    userId: UUID,
    profileId: String,
    name: String,
    color: Color,
    bio: String,
  )

  fun deleteAccount(
    userId: UUID,
    profileId: String,
    password: Secret,
  )

  fun changePassword(
    userId: UUID,
    profileId: String,
    currentPassword: Secret,
    newPassword: String,
  )
}

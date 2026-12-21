package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ErrorCode
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.newPassword
import pl.szczeliniak.gifter.core.domain.optionalText
import pl.szczeliniak.gifter.core.domain.requiredText
import pl.szczeliniak.gifter.core.port.inbound.ProfileUseCase
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.util.UUID

private const val NAME_LENGTH = 100
private const val BIO_LENGTH = 200

class ProfileService(
  private val users: UserRepository,
  private val passwords: PasswordHasher,
) : ProfileUseCase {
  override fun profile(
    userId: UUID,
    profileId: String,
  ): User {
    requireOwn(userId = userId, profileId = profileId)
    return users.require(userId)
  }

  override fun update(
    userId: UUID,
    profileId: String,
    name: String,
    color: Color,
    bio: String,
  ) {
    requireOwn(userId = userId, profileId = profileId)
    users.updateProfile(
      userId = userId,
      name = requiredText(field = "name", value = name, maxLength = NAME_LENGTH),
      color = color,
      bio = optionalText(field = "bio", value = bio, maxLength = BIO_LENGTH),
    )
  }

  override fun changePassword(
    userId: UUID,
    profileId: String,
    currentPassword: Secret,
    newPassword: String,
  ) {
    requireOwn(userId = userId, profileId = profileId)
    val accepted = newPassword(newPassword)
    withPassword(userId = userId, password = currentPassword, failure = "Wrong current password") { hash ->
      users.changePassword(userId = userId, currentHash = hash, newHash = passwords.hash(accepted))
    }
  }

  override fun deleteAccount(
    userId: UUID,
    profileId: String,
    password: Secret,
  ) {
    requireOwn(userId = userId, profileId = profileId)
    withPassword(userId = userId, password = password, failure = "Wrong password") { hash ->
      users.deleteAccount(userId = userId, passwordHash = hash)
    }
  }

  private fun withPassword(
    userId: UUID,
    password: Secret,
    failure: String,
    action: (hash: Secret) -> Boolean,
  ) {
    val hash = users.require(userId).passwordHash
    if (!passwords.verify(password = password, hash = hash) ||
      !action(hash)
    ) {
      throw InvalidInputException(message = failure, code = ErrorCode.WRONG_PASSWORD)
    }
  }

  private fun requireOwn(
    userId: UUID,
    profileId: String,
  ) {
    if (!profileId.equals(other = userId.toString(), ignoreCase = true)) throw ForbiddenException("Not the own profile")
  }
}

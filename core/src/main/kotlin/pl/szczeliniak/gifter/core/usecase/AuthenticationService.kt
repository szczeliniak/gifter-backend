package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.AccessToken
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Login
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.normalizeEmail
import pl.szczeliniak.gifter.core.domain.tokenHash
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import pl.szczeliniak.gifter.core.port.outbound.AccessTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Duration
import java.util.UUID

private val LOGIN_VALIDITY = Duration.ofDays(30)

private val UNVERIFIED_ACCOUNT_VALIDITY = Duration.ofDays(7)

class AuthenticationService(
  private val users: UserRepository,
  private val tokens: AccessTokenRepository,
  private val emailTokens: EmailTokenRepository,
  private val passwords: PasswordHasher,
  private val tokenGenerator: TokenGenerator,
  private val clock: Clock,
) : AuthenticationUseCase {
  private val decoyHash = passwords.hash(Secret("no account has this password"))

  override fun login(
    email: String,
    password: Secret,
  ): Login {
    val user = findUser(email)
    val matches = passwords.verify(password = password, hash = user?.passwordHash ?: decoyHash)
    if (user == null || !matches) throw UnauthorizedException("Wrong email address or password")
    if (!user.verified) throw ForbiddenException("The email address is not verified")

    val token = tokenGenerator.newToken()
    val now = clock.instant()
    tokens.deleteExpired(userId = user.id, now = now)
    val stored = AccessToken(hash = tokenHash(token), userId = user.id, expiresAt = now + LOGIN_VALIDITY)
    if (!tokens.add(token = stored, passwordHash = user.passwordHash)) {
      throw UnauthorizedException("The password has just been changed")
    }
    return Login(token = token, user = user)
  }

  override fun authenticate(token: Secret): UUID {
    val stored = tokens.find(tokenHash(token))
    if (stored == null || !clock.instant().isBefore(stored.expiresAt)) {
      throw UnauthorizedException("Unknown or expired login token")
    }
    return stored.userId
  }

  override fun logout(token: Secret) {
    tokens.delete(tokenHash(token))
  }

  override fun removeExpired() {
    val now = clock.instant()
    tokens.deleteAllExpired(now)
    emailTokens.deleteAllExpired(now)
    users.deleteUnverifiedCreatedBefore(now - UNVERIFIED_ACCOUNT_VALIDITY)
  }

  private fun findUser(email: String): User? =
    try {
      users.findByEmail(normalizeEmail(email))
    } catch (_: InvalidInputException) {
      null
    }
}

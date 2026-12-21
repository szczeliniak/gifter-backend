package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.newPassword
import pl.szczeliniak.gifter.core.domain.normalizeEmail
import pl.szczeliniak.gifter.core.domain.tokenHash
import pl.szczeliniak.gifter.core.port.inbound.PasswordResetUseCase
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Duration

private val RESET_VALIDITY = Duration.ofHours(1)

class PasswordResetService(
  private val users: UserRepository,
  private val tokens: EmailTokenRepository,
  private val passwords: PasswordHasher,
  tokenGenerator: TokenGenerator,
  private val mailer: Mailer,
  clock: Clock,
) : PasswordResetUseCase {
  private val emailTokens = EmailTokens(tokens = tokens, tokenGenerator = tokenGenerator, clock = clock)

  override fun requestReset(email: String) {
    val user = users.findByEmail(normalizeEmail(email)) ?: return
    val token = emailTokens.issue(userId = user.id, purpose = EmailTokenPurpose.PASSWORD_RESET, validity = RESET_VALIDITY)
    mailer.send(Mail.PasswordReset(recipient = user.email, token = token))
  }

  override fun reset(
    token: Secret,
    password: String,
  ) {
    val accepted = newPassword(password)
    val userId = emailTokens.check(token = token, purpose = EmailTokenPurpose.PASSWORD_RESET).userId
    if (!users.resetPassword(userId = userId, newHash = passwords.hash(accepted), tokenHash = tokenHash(token))) {
      throw NotFoundException("Unknown token")
    }
  }
}

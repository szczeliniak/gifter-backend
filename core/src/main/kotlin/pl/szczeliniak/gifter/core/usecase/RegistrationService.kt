package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.newPassword
import pl.szczeliniak.gifter.core.domain.normalizeEmail
import pl.szczeliniak.gifter.core.domain.requiredText
import pl.szczeliniak.gifter.core.port.inbound.RegistrationUseCase
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.IdGenerator
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Duration
import kotlin.random.Random

private const val NAME_LENGTH = 100
private val VERIFICATION_VALIDITY = Duration.ofHours(24)

class RegistrationService(
  private val users: UserRepository,
  private val tokens: EmailTokenRepository,
  private val passwords: PasswordHasher,
  tokenGenerator: TokenGenerator,
  private val ids: IdGenerator,
  private val mailer: Mailer,
  private val clock: Clock,
  private val random: Random,
) : RegistrationUseCase {
  private val emailTokens = EmailTokens(tokens = tokens, tokenGenerator = tokenGenerator, clock = clock)

  override fun register(
    name: String,
    email: String,
    password: String,
  ) {
    val user =
      User(
        id = ids.newId(),
        name = requiredText(field = "name", value = name, maxLength = NAME_LENGTH),
        email = normalizeEmail(email),
        passwordHash = passwords.hash(newPassword(password)),
        color = Color.entries.random(random),
        bio = "",
        verified = false,
        createdAt = clock.instant(),
      )
    if (!users.add(user)) throw ConflictException("The email address is already taken")
    sendVerification(user)
  }

  override fun verifyEmail(token: Secret) {
    val userId = emailTokens.check(token = token, purpose = EmailTokenPurpose.VERIFICATION).userId
    users.markVerified(userId)
    tokens.deleteAll(userId = userId, purpose = EmailTokenPurpose.VERIFICATION)
  }

  override fun resendVerification(email: String) {
    val user = users.findByEmail(normalizeEmail(email))
    if (user != null && !user.verified) sendVerification(user)
  }

  private fun sendVerification(user: User) {
    val token =
      emailTokens.issue(userId = user.id, purpose = EmailTokenPurpose.VERIFICATION, validity = VERIFICATION_VALIDITY)
    mailer.send(Mail.Verification(recipient = user.email, token = token))
  }
}

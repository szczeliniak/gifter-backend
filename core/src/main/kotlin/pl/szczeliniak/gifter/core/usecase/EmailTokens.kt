package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.EmailToken
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.GoneException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.tokenHash
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import java.time.Clock
import java.time.Duration
import java.util.UUID

internal class EmailTokens(
  private val tokens: EmailTokenRepository,
  private val tokenGenerator: TokenGenerator,
  private val clock: Clock,
) {
  fun issue(
    userId: UUID,
    purpose: EmailTokenPurpose,
    validity: Duration,
  ): Secret {
    val token = tokenGenerator.newToken()
    val now = clock.instant()
    tokens.deleteExpired(userId = userId, now = now)
    tokens.add(EmailToken(hash = tokenHash(token), userId = userId, purpose = purpose, expiresAt = now + validity))
    return token
  }

  fun check(
    token: Secret,
    purpose: EmailTokenPurpose,
  ): EmailToken {
    val stored = tokens.find(hash = tokenHash(token), purpose = purpose) ?: throw NotFoundException("Unknown token")
    if (!clock.instant().isBefore(stored.expiresAt)) throw GoneException("The token has expired")
    return stored
  }
}

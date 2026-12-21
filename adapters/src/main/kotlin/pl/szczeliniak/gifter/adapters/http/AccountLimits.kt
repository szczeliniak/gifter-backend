package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.normalizeEmail
import java.time.Duration
import java.util.UUID

private val QUARTER = Duration.ofMinutes(15)
private val HOUR = Duration.ofHours(1)

private const val KEY_LENGTH = 254

internal object AccountLimits {
  val loginByClient = RateLimit(name = "login by client", attempts = 100, period = QUARTER)
  val loginByClientAndEmail = RateLimit(name = "login by client and email", attempts = 10, period = QUARTER)
  val loginByEmail = RateLimit(name = "login by email", attempts = 100, period = HOUR)
  val invitationByUser = RateLimit(name = "invitation by user", attempts = 20, period = Duration.ofDays(1))
  val invitationByRecipient = RateLimit(name = "invitation by recipient", attempts = 5, period = Duration.ofDays(1))
  val writes = RateLimit(name = "writes", attempts = 120, period = Duration.ofMinutes(1))
  val passwordChange = RateLimit(name = "password change", attempts = 5, period = QUARTER)

  fun mailByClient(operationId: String) = RateLimit(name = "$operationId by client", attempts = 20, period = HOUR)

  fun mailByEmail(operationId: String) = RateLimit(name = "$operationId by email", attempts = 3, period = HOUR)
}

private fun emailKey(email: String): String =
  try {
    normalizeEmail(email)
  } catch (_: InvalidInputException) {
    email.trim().lowercase().take(KEY_LENGTH)
  }

internal fun RateLimiter.login(
  context: RoutingContext,
  email: String,
) {
  val client = context.client()
  val address = emailKey(email)
  acquireAll(
    listOf(
      RateAttempt(limit = AccountLimits.loginByClient, key = client),
      RateAttempt(limit = AccountLimits.loginByClientAndEmail, key = "$client $address"),
      RateAttempt(limit = AccountLimits.loginByEmail, key = address),
    ),
  )
}

internal fun RateLimiter.mail(
  context: RoutingContext,
  operationId: String,
  email: String,
) {
  acquireAll(
    listOf(
      RateAttempt(limit = AccountLimits.mailByClient(operationId), key = context.client()),
      RateAttempt(limit = AccountLimits.mailByEmail(operationId), key = emailKey(email)),
    ),
  )
}

internal fun RateLimiter.invitationMail(
  context: RoutingContext,
  operationId: String,
  userId: UUID,
  email: String,
) {
  val address = emailKey(email)
  acquireAll(
    listOf(
      RateAttempt(limit = AccountLimits.mailByClient(operationId), key = context.client()),
      RateAttempt(limit = AccountLimits.mailByEmail(operationId), key = address),
      RateAttempt(limit = AccountLimits.invitationByUser, key = userId.toString()),
      RateAttempt(limit = AccountLimits.invitationByRecipient, key = address),
    ),
  )
}

internal fun RateLimiter.write(userId: UUID) {
  acquire(limit = AccountLimits.writes, key = userId.toString())
}

internal fun RateLimiter.passwordChange(userId: UUID) {
  acquire(limit = AccountLimits.passwordChange, key = userId.toString())
}

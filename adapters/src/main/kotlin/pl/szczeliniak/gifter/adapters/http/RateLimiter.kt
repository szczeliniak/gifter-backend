package pl.szczeliniak.gifter.adapters.http

import java.time.Duration

data class RateLimit(
  val name: String,
  val attempts: Int,
  val period: Duration,
)

class TooManyRequestsException(
  val retryAfter: Duration,
  limit: RateLimit,
) : RuntimeException("Limit ${limit.name} exceeded")

data class RateAttempt(
  val limit: RateLimit,
  val key: String,
)

interface RateLimiter {
  fun acquire(
    limit: RateLimit,
    key: String,
  )

  fun acquireAll(attempts: List<RateAttempt>) {
    attempts.forEach { acquire(limit = it.limit, key = it.key) }
  }
}

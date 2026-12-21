package pl.szczeliniak.gifter.adapters.http

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

private val CLEANUP_INTERVAL = Duration.ofMinutes(1)

class InMemoryRateLimiter(
  private val clock: Clock,
) : RateLimiter {
  private data class Window(
    val count: Int,
    val end: Instant,
  )

  private val windows = ConcurrentHashMap<Pair<String, String>, Window>()

  @Volatile
  private var nextCleanup = Instant.MIN

  override fun acquire(
    limit: RateLimit,
    key: String,
  ) {
    val now = clock.instant()
    forgetExpired(now)
    val window =
      windows.compute(limit.name to key) { _, current ->
        if (current == null || !now.isBefore(current.end)) {
          Window(count = 1, end = now + limit.period)
        } else {
          current.copy(count = minOf(a = current.count, b = limit.attempts) + 1)
        }
      }!!
    if (window.count > limit.attempts) {
      throw TooManyRequestsException(retryAfter = Duration.between(now, window.end), limit = limit)
    }
  }

  val size: Int get() = windows.size

  private fun forgetExpired(now: Instant) {
    if (now.isBefore(nextCleanup)) return
    nextCleanup = now + CLEANUP_INTERVAL
    windows.values.removeIf { !now.isBefore(it.end) }
  }
}

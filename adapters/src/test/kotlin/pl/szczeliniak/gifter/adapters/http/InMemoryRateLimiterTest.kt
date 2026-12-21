package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant

class InMemoryRateLimiterTest {
  private var now = Instant.parse("2026-12-21T10:00:00Z")
  private val clock = mockk<Clock> { every { instant() } answers { now } }
  private val limiter = InMemoryRateLimiter(clock)
  private val limit = RateLimit(name = "test", attempts = 2, period = Duration.ofMinutes(10))

  @Test
  fun `refuses attempts over the limit until the period ends`() {
    repeat(2) { limiter.acquire(limit = limit, key = "a") }
    now += Duration.ofMinutes(4)

    val error = assertThrows(TooManyRequestsException::class.java) { limiter.acquire(limit = limit, key = "a") }
    assertEquals(Duration.ofMinutes(6), error.retryAfter)
    now += Duration.ofMinutes(6)

    assertDoesNotThrow { limiter.acquire(limit = limit, key = "a") }
  }

  @Test
  fun `counts each key and each limit on its own`() {
    repeat(2) { limiter.acquire(limit = limit, key = "a") }

    assertDoesNotThrow { limiter.acquire(limit = limit, key = "b") }
    assertDoesNotThrow { limiter.acquire(limit = limit.copy(name = "other"), key = "a") }
  }

  @Test
  fun `counts several attempts in order up to the first one that is refused`() {
    val narrow = limit.copy(name = "narrow", attempts = 1)
    val last = limit.copy(name = "last", attempts = 1)
    val attempts =
      listOf(
        RateAttempt(limit = limit, key = "a"),
        RateAttempt(limit = narrow, key = "a"),
        RateAttempt(limit = last, key = "a"),
      )
    limiter.acquireAll(attempts.take(2))

    val error = assertThrows(TooManyRequestsException::class.java) { limiter.acquireAll(attempts) }

    assertEquals("Limit narrow exceeded", error.message)
    assertDoesNotThrow { limiter.acquire(limit = last, key = "a") }
  }

  @Test
  fun `forgets the keys whose period has ended`() {
    listOf("a", "b", "c").forEach { limiter.acquire(limit = limit, key = it) }
    now += Duration.ofMinutes(10)

    limiter.acquire(limit = limit, key = "d")

    assertEquals(1, limiter.size)
  }
}

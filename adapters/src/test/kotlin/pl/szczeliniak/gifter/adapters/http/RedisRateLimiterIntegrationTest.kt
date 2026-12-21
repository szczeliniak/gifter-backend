package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.lettuce.core.RedisClient
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.core.domain.Secret
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class RedisRateLimiterIntegrationTest {
  private val prefix = "test-${UUID.randomUUID()}"
  private val limiters = mutableListOf<RedisRateLimiter>()
  private val limit = RateLimit(name = "test limit", attempts = 2, period = Duration.ofMinutes(10))
  private val logger = LoggerFactory.getLogger(RedisRateLimiter::class.java) as Logger
  private val logs = ListAppender<ILoggingEvent>()

  @BeforeEach
  fun attach() {
    logs.start()
    logger.addAppender(logs)
  }

  @AfterEach
  fun close() {
    logger.detachAppender(logs)
    limiters.forEach { it.close() }
  }

  private fun limiter(
    uri: String = TestRedis.uri(),
    clock: Clock = Clock.systemUTC(),
  ) = RedisRateLimiter(config = RedisConfig(url = Secret(uri), keyPrefix = prefix), clock = clock).also { limiters += it }

  @Test
  fun `refuses attempts over the limit and tells how long the window lasts`() {
    val limiter = limiter()
    repeat(2) { limiter.acquire(limit = limit, key = "a") }

    val error = assertThrows(TooManyRequestsException::class.java) { limiter.acquire(limit = limit, key = "a") }

    assertTrue(error.retryAfter > Duration.ofMinutes(9) && error.retryAfter <= Duration.ofMinutes(10), "${error.retryAfter}")
  }

  @Test
  fun `keeps counting when Redis has forgotten the script, without letting an attempt through or logging a failure`() {
    val limiter = limiter()
    limiter.acquire(limit = limit, key = "a")
    flushScripts()

    limiter.acquire(limit = limit, key = "a")
    flushScripts()

    val error = assertThrows(TooManyRequestsException::class.java) { limiter.acquire(limit = limit, key = "a") }
    assertTrue(error.retryAfter > Duration.ofMinutes(9), "${error.retryAfter}")
    assertEquals(emptyList<ILoggingEvent>(), logs.list)
  }

  private fun flushScripts() {
    val client = RedisClient.create(TestRedis.uri())
    try {
      client.connect().use { it.sync().scriptFlush() }
    } finally {
      client.shutdown()
    }
  }

  @Test
  fun `counts several attempts in order up to the first one that is refused, and tells which`() {
    val limiter = limiter()
    val wide = limit.copy(name = "wide", attempts = 5)
    val narrow = limit.copy(name = "narrow", attempts = 1, period = Duration.ofMinutes(5))
    val last = limit.copy(name = "last", attempts = 1)
    val attempts =
      listOf(RateAttempt(limit = wide, key = "a"), RateAttempt(limit = narrow, key = "a"), RateAttempt(limit = last, key = "a"))
    limiter.acquireAll(attempts.take(2))

    val error = assertThrows(TooManyRequestsException::class.java) { limiter.acquireAll(attempts) }

    assertEquals("Limit narrow exceeded", error.message)
    assertTrue(error.retryAfter > Duration.ofMinutes(4) && error.retryAfter <= Duration.ofMinutes(5), "${error.retryAfter}")
    assertDoesNotThrow { limiter.acquire(limit = last, key = "a") }
    assertThrows(TooManyRequestsException::class.java) { limiter.acquire(limit = wide.copy(attempts = 1), key = "a") }
  }

  @Test
  fun `asks Redis once for several attempts`() {
    val limiter = limiter()

    assertDoesNotThrow { limiter.acquireAll(emptyList()) }
    assertDoesNotThrow {
      limiter.acquireAll(listOf(RateAttempt(limit = limit, key = "a"), RateAttempt(limit = limit.copy(name = "other"), key = "a")))
    }

    val client = RedisClient.create(TestRedis.uri())
    client.connect().use { assertEquals(2, it.sync().keys("$prefix:limit:*").size) }
    client.shutdown()
  }

  @Test
  fun `lets attempts through again when the window has ended`() {
    val limiter = limiter()
    val short = limit.copy(period = Duration.ofMillis(300))
    repeat(2) { limiter.acquire(limit = short, key = "a") }
    assertThrows(TooManyRequestsException::class.java) { limiter.acquire(limit = short, key = "a") }

    Thread.sleep(400)

    assertDoesNotThrow { limiter.acquire(limit = short, key = "a") }
  }

  @Test
  fun `counts each key and each limit on its own`() {
    val limiter = limiter()
    repeat(2) { limiter.acquire(limit = limit, key = "a") }

    assertDoesNotThrow { limiter.acquire(limit = limit, key = "b") }
    assertDoesNotThrow { limiter.acquire(limit = limit.copy(name = "other"), key = "a") }
  }

  @Test
  fun `lets exactly the attempts of the limit through when many come at once`() {
    val limiter = limiter()
    val many = limit.copy(attempts = 10)
    val executor = Executors.newFixedThreadPool(8)
    val start = CountDownLatch(1)

    val results =
      List(60) {
        executor.submit(
          Callable {
            start.await()
            runCatching { limiter.acquire(limit = many, key = "crowd") }.exceptionOrNull()
          },
        )
      }
    start.countDown()
    val refusals = results.map { it.get() }
    executor.shutdown()

    assertEquals(10, refusals.count { it == null })
    assertTrue(refusals.filterNotNull().all { it is TooManyRequestsException })
  }

  @Test
  fun `shares the counts between instances of the application`() {
    val one = limiter()
    val other = limiter()
    one.acquire(limit = limit, key = "shared")
    other.acquire(limit = limit, key = "shared")

    assertThrows(TooManyRequestsException::class.java) { one.acquire(limit = limit, key = "shared") }
    assertThrows(TooManyRequestsException::class.java) { other.acquire(limit = limit, key = "shared") }
  }

  @Test
  fun `keeps no address in the keys, and gives each key an expiry`() {
    limiter().acquire(limit = limit, key = "ala@example.com")

    val client = RedisClient.create(TestRedis.uri())
    client.connect().use { connection ->
      val keys = connection.sync().keys("$prefix:limit:*")
      assertEquals(1, keys.size)
      assertTrue(keys.single().startsWith("$prefix:limit:${limit.name}:"), keys.single())
      assertFalse(keys.single().contains("ala") || keys.single().contains("example"), keys.single())
      assertTrue(connection.sync().pttl(keys.single()) in 1..limit.period.toMillis())
    }
    client.shutdown()
  }

  @Test
  fun `lets the attempts through when the store does not answer, and says so once in a while without the key`() {
    var now = Instant.parse("2026-12-21T10:00:00Z")
    val clock = mockk<Clock> { every { instant() } answers { now } }
    val limiter = limiter(uri = "redis://:secret-password@127.0.0.1:1", clock = clock)

    repeat(5) { assertDoesNotThrow { limiter.acquire(limit = limit, key = "ala@example.com") } }
    val first = logs.list.map { it.formattedMessage }
    now += Duration.ofSeconds(11)
    assertDoesNotThrow { limiter.acquire(limit = limit, key = "ala@example.com") }

    assertEquals(1, first.size, "$first")
    assertEquals(2, logs.list.size)
    assertTrue(logs.list.none { listOf("ala", "secret-password", "127.0.0.1").any { secret -> it.formattedMessage.contains(secret) } })
    assertTrue(logs.list.all { it.throwableProxy == null })
  }
}

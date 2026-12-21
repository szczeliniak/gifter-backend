package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.core.domain.Secret
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val KEY_AFTER_OUTAGE = "after"

class RedisRateLimiterOutageIntegrationTest {
  private var now = Instant.parse("2026-12-21T10:00:00Z")
  private val clock = mockk<Clock> { every { instant() } answers { now } }
  private val limit = RateLimit(name = "outage", attempts = 1, period = Duration.ofMinutes(10))
  private val logger = LoggerFactory.getLogger(RedisRateLimiter::class.java) as Logger
  private val logs = ListAppender<ILoggingEvent>()
  private val closers = mutableListOf<AutoCloseable>()

  @BeforeEach
  fun attach() {
    logs.start()
    logger.addAppender(logs)
  }

  @AfterEach
  fun close() {
    logger.detachAppender(logs)
    closers.reversed().forEach { it.close() }
  }

  private fun limiter(port: Int) =
    RedisRateLimiter(
      config = RedisConfig(url = Secret("redis://$TEST_HOST:$port"), keyPrefix = "test-${UUID.randomUUID()}"),
      clock = clock,
    ).also { closers += it }

  @Test
  fun `leaves a store that does not answer alone for a while, and tries it once after that`() {
    val silent = SilentServer().also { closers += it }
    val limiter = limiter(silent.port)

    limiter.acquire(limit = limit, key = "a")
    val afterFirst = silent.connections.get()
    val started = System.nanoTime()
    repeat(5) { assertDoesNotThrow { limiter.acquire(limit = limit, key = "a") } }
    val skipped = Duration.ofNanos(System.nanoTime() - started)

    assertTrue(afterFirst >= 1, "$afterFirst")
    assertTrue(skipped < Duration.ofMillis(250), "$skipped")
    assertEquals(afterFirst, silent.connections.get())

    now += Duration.ofSeconds(6)
    limiter.acquire(limit = limit, key = "a")
    val afterProbe = silent.connections.get()
    repeat(3) { limiter.acquire(limit = limit, key = "a") }

    assertTrue(afterProbe > afterFirst, "$afterFirst, $afterProbe")
    assertEquals(afterProbe, silent.connections.get())
  }

  @Test
  fun `counts again after the store comes back, and says so once`() {
    val redis = URI(TestRedis.uri())
    val proxy = Proxy(upstreamHost = redis.host, upstreamPort = redis.port).also { closers += it }
    val limiter = limiter(proxy.port)
    limiter.acquire(limit = limit, key = "before")
    assertThrowsLimit { limiter.acquire(limit = limit, key = "before") }

    proxy.stop()
    repeat(3) { assertDoesNotThrow { limiter.acquire(limit = limit, key = "during") } }
    proxy.start()

    val deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos()
    var counting = false
    while (!counting && System.nanoTime() < deadline) {
      now += Duration.ofSeconds(6)
      counting = runCatching { limiter.acquire(limit = limit, key = KEY_AFTER_OUTAGE) }.isSuccess && refuses(limiter)
      if (!counting) Thread.sleep(300)
    }

    assertTrue(counting, "the limiter did not count again within 20 seconds")
    assertEquals(1, logs.list.count { it.formattedMessage.contains("did not answer") })
    assertEquals(1, logs.list.count { it.formattedMessage.contains("answers again") })
  }

  private fun refuses(limiter: RedisRateLimiter) =
    runCatching { limiter.acquire(limit = limit, key = KEY_AFTER_OUTAGE) }.exceptionOrNull() is TooManyRequestsException

  private fun assertThrowsLimit(action: () -> Unit) = assertTrue(runCatching(action).exceptionOrNull() is TooManyRequestsException)
}

private class SilentServer : AutoCloseable {
  private val server = ServerSocket(0, 50, InetAddress.getByName(TEST_HOST))
  private val held = CopyOnWriteArrayList<Socket>()
  val connections = AtomicInteger()
  val port: Int get() = server.localPort

  init {
    thread(isDaemon = true) {
      while (!server.isClosed) {
        try {
          held += server.accept()
          connections.incrementAndGet()
        } catch (_: IOException) {
          return@thread
        }
      }
    }
  }

  override fun close() {
    server.close()
    held.forEach { it.close() }
  }
}

private class Proxy(
  private val upstreamHost: String,
  private val upstreamPort: Int,
) : AutoCloseable {
  private var server = open(0)
  private val sockets = CopyOnWriteArrayList<Socket>()
  val port: Int get() = server.localPort

  private fun open(at: Int): ServerSocket =
    ServerSocket().apply {
      reuseAddress = true
      bind(InetSocketAddress(InetAddress.getByName(TEST_HOST), at))
    }

  init {
    accept(server)
  }

  private fun accept(listening: ServerSocket) {
    thread(isDaemon = true) {
      while (!listening.isClosed) {
        try {
          val client = listening.accept()
          val upstream = Socket(upstreamHost, upstreamPort)
          sockets += client
          sockets += upstream
          pump(from = client, to = upstream)
          pump(from = upstream, to = client)
        } catch (_: IOException) {
          return@thread
        }
      }
    }
  }

  private fun pump(
    from: Socket,
    to: Socket,
  ) {
    thread(isDaemon = true) {
      quietly { from.getInputStream().transferTo(to.getOutputStream()) }
      quietly { from.close() }
      quietly { to.close() }
    }
  }

  private val fixedPort = server.localPort

  fun stop() {
    server.close()
    sockets.forEach { quietly { it.close() } }
    sockets.clear()
  }

  fun start() {
    server = open(fixedPort)
    accept(server)
  }

  override fun close() = stop()
}

private fun quietly(action: () -> Unit) {
  try {
    action()
  } catch (_: IOException) {
    return
  }
}

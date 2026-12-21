package pl.szczeliniak.gifter.adapters.http

import io.lettuce.core.ClientOptions
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisCommandExecutionException
import io.lettuce.core.RedisException
import io.lettuce.core.RedisURI
import io.lettuce.core.ScriptOutputType
import io.lettuce.core.SocketOptions
import io.lettuce.core.api.sync.RedisCommands
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

private val CONNECT_TIMEOUT = Duration.ofMillis(500)
private val COMMAND_TIMEOUT = Duration.ofMillis(500)
private val WARNING_INTERVAL = Duration.ofSeconds(10)

private val PAUSE_AFTER_FAILURE = Duration.ofSeconds(5)

private const val COUNT_SCRIPT = """
for i = 1, #KEYS do
  local period = tonumber(ARGV[2 * i - 1])
  local count = redis.call('INCR', KEYS[i])
  if count == 1 then redis.call('PEXPIRE', KEYS[i], period) end
  local left = redis.call('PTTL', KEYS[i])
  if left < 0 then
    redis.call('PEXPIRE', KEYS[i], period)
    left = period
  end
  if count > tonumber(ARGV[2 * i]) then return {i, left} end
end
return {0, 0}
"""

private const val NO_SCRIPT = "NOSCRIPT"

class RedisRateLimiter(
  config: RedisConfig,
  private val clock: Clock = Clock.systemUTC(),
) : RateLimiter,
  Closeable {
  private val prefix = "${config.keyPrefix}:limit:"

  private val scriptDigest = MessageDigest.getInstance("SHA-1").digest(COUNT_SCRIPT.toByteArray()).toHexString()
  private val keyDigest = MessageDigest.getInstance("SHA-256")
  private val logger = LoggerFactory.getLogger(RedisRateLimiter::class.java)
  private val client =
    RedisClient
      .create(RedisURI.create(config.url.value).also { it.timeout = COMMAND_TIMEOUT })
      .also {
        it.options =
          ClientOptions
            .builder()
            .socketOptions(SocketOptions.builder().connectTimeout(CONNECT_TIMEOUT).build())
            .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
            .build()
      }

  private val commands: RedisCommands<String, String> by lazy { client.connect().sync() }

  @Volatile
  private var warnedAt = Instant.MIN

  private val retryAt = AtomicReference(Instant.MIN)

  override fun acquire(
    limit: RateLimit,
    key: String,
  ) = acquireAll(listOf(RateAttempt(limit = limit, key = key)))

  override fun acquireAll(attempts: List<RateAttempt>) {
    if (attempts.isEmpty() || !mayTry()) return
    val answer =
      try {
        countAttempts(attempts)
      } catch (failure: RedisException) {
        retryAt.set(clock.instant() + PAUSE_AFTER_FAILURE)
        warn(failure)
        return
      }
    if (retryAt.getAndSet(Instant.MIN) !=
      Instant.MIN
    ) {
      logger.info("The store of the limits answers again, so the requests are limited again")
    }
    val refused = (answer[0] as Number).toInt()
    val left = (answer[1] as Number).toLong()
    if (refused > 0) throw TooManyRequestsException(retryAfter = Duration.ofMillis(left), limit = attempts[refused - 1].limit)
  }

  private fun countAttempts(attempts: List<RateAttempt>): List<Any> =
    try {
      evaluate(attempts)
    } catch (failure: RedisCommandExecutionException) {
      if (failure.message?.startsWith(NO_SCRIPT) != true) throw failure
      commands.scriptLoad(COUNT_SCRIPT)
      evaluate(attempts)
    }

  private fun evaluate(attempts: List<RateAttempt>): List<Any> =
    commands.evalsha(
      scriptDigest,
      ScriptOutputType.MULTI,
      attempts.map { redisKey(limit = it.limit, key = it.key) }.toTypedArray(),
      *attempts.flatMap { listOf("${it.limit.period.toMillis()}", "${it.limit.attempts}") }.toTypedArray(),
    )

  private fun mayTry(): Boolean {
    val pausedUntil = retryAt.get()
    if (pausedUntil == Instant.MIN) return true
    val now = clock.instant()
    return now >= pausedUntil && retryAt.compareAndSet(pausedUntil, now + PAUSE_AFTER_FAILURE)
  }

  private fun redisKey(
    limit: RateLimit,
    key: String,
  ): String = prefix + limit.name + ":" + (keyDigest.clone() as MessageDigest).digest(key.toByteArray()).toHexString()

  private fun warn(failure: RedisException) {
    val now = clock.instant()
    if (now < warnedAt + WARNING_INTERVAL) return
    warnedAt = now
    logger.warn("The store of the limits did not answer, so the requests are not limited: {}", failure.javaClass.simpleName)
  }

  override fun close() {
    client.shutdown()
  }
}

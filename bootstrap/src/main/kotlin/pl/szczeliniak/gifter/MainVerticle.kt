package pl.szczeliniak.gifter

import io.vertx.core.Future
import io.vertx.core.VerticleBase
import io.vertx.core.http.HttpServer
import io.vertx.core.http.HttpServerOptions
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.adapters.http.HttpRouter
import pl.szczeliniak.gifter.adapters.mail.BackgroundMailer
import pl.szczeliniak.gifter.adapters.persistence.Database
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

private val SHUTDOWN_TIME = Duration.ofSeconds(8)
private val CLEANUP_INTERVAL = Duration.ofHours(1)

private val IDLE_TIMEOUT = Duration.ofSeconds(60)
private const val ALL_ADDRESSES = "0.0.0.0"

class MainVerticle(
  private val config: AppConfig,
  private val modules: List<Module> = listOf(applicationModule(config)),
  private val cleanupInterval: Duration = CLEANUP_INTERVAL,
  private val idleTimeout: Duration = IDLE_TIMEOUT,
  private val host: String = ALL_ADDRESSES,
) : VerticleBase() {
  constructor() : this(config = loadConfig(System.getenv()))

  private val logger = LoggerFactory.getLogger(MainVerticle::class.java)
  private lateinit var koin: KoinApplication
  private lateinit var server: HttpServer

  var actualPort: Int = 0
    private set

  override fun start(): Future<*> {
    koin = koinApplication { modules(modules) }

    val migrated: Future<Unit?> = vertx.executeBlocking { koin.koin.get<Database>().migrate() }

    return migrated
      .compose { listen() }
      .onSuccess { scheduleCleanup() }
      .onFailure { koin.close() }
  }

  private fun listen(): Future<Unit> =
    koin.koin
      .get<HttpRouter>()
      .create(vertx)
      .compose { router ->
        vertx
          .createHttpServer(HttpServerOptions().setIdleTimeout(idleTimeout.toMillis().toInt()).setIdleTimeoutUnit(TimeUnit.MILLISECONDS))
          .requestHandler(router)
          .listen(config.httpPort, host)
      }.map { listening ->
        server = listening
        actualPort = server.actualPort()
        logger.info("HTTP server started on port {}", actualPort)
      }

  private fun scheduleCleanup() {
    vertx.setPeriodic(cleanupInterval.toMillis(), cleanupInterval.toMillis()) {
      vertx
        .executeBlocking<Unit> { koin.koin.get<AuthenticationUseCase>().removeExpired() }
        .onFailure { logger.warn("Removing what expired failed: {}", it.message) }
    }
  }

  override fun stop(): Future<*> {
    val deadline = System.nanoTime() + SHUTDOWN_TIME.toNanos()

    return server
      .shutdown(SHUTDOWN_TIME.toSeconds(), TimeUnit.SECONDS)
      .eventually { vertx.executeBlocking { close(deadline) } }
  }

  private fun close(deadline: Long) {
    val executor = koin.koin.get<ExecutorService>()
    executor.shutdown()
    if (!executor.awaitTermination(maxOf(a = deadline - System.nanoTime(), b = 0), TimeUnit.NANOSECONDS)) {
      logger.warn("Interrupting the requests that did not finish in time")
      executor.shutdownNow()
    }
    koin.koin.get<BackgroundMailer>().close(Duration.ofNanos(maxOf(a = deadline - System.nanoTime(), b = 0)))
    koin.close()
  }
}

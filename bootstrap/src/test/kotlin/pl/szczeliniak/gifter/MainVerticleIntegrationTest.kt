package pl.szczeliniak.gifter

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.koin.dsl.bind
import org.koin.dsl.module
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.adapters.http.HttpResult
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.TEST_HOST
import pl.szczeliniak.gifter.adapters.http.awaitResult
import pl.szczeliniak.gifter.adapters.http.httpCall
import pl.szczeliniak.gifter.adapters.persistence.TestDatabase
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import pl.szczeliniak.gifter.core.port.outbound.HealthCheck
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@ExtendWith(VertxExtension::class)
class MainVerticleIntegrationTest {
  @Test
  fun `serves health endpoint`(vertx: Vertx) {
    val (status, body) = get(vertx = vertx, path = "/health")

    assertEquals(200, status)
    assertEquals(JsonObject().put("status", "UP"), JsonObject(body))
  }

  @Test
  fun `serves the specification and the Swagger UI`(vertx: Vertx) {
    assertEquals(200, get(vertx = vertx, path = "/openapi.yaml").status)
    assertEquals(200, get(vertx = vertx, path = "/swagger-ui/").status)
  }

  @Test
  fun `logs the port the server listens on`(vertx: Vertx) {
    val logger = LoggerFactory.getLogger(MainVerticle::class.java) as Logger
    val logs = ListAppender<ILoggingEvent>().apply { start() }
    logger.addAppender(logs)
    val verticle = testVerticle(port = 0)

    try {
      vertx.deployVerticle(verticle).awaitResult()
    } finally {
      logger.detachAppender(logs)
    }

    assertEquals(listOf("HTTP server started on port ${verticle.actualPort}"), logs.list.map { it.formattedMessage })
  }

  @Test
  fun `fails to deploy when the port is taken`(vertx: Vertx) {
    ServerSocket().use { socket ->
      socket.bind(InetSocketAddress(TEST_HOST, 0))

      val error =
        assertThrows(ExecutionException::class.java) {
          vertx.deployVerticle(testVerticle(port = socket.localPort)).awaitResult()
        }

      assertInstanceOf(BindException::class.java, error.cause)
    }
  }

  @Test
  fun `fails to deploy when the database is unreachable`(vertx: Vertx) {
    val unreachable = TestDatabase.config().copy(url = "jdbc:postgresql://localhost:1/gifter")
    val config = testConfig(0).copy(database = unreachable)

    assertThrows(ExecutionException::class.java) {
      vertx.deployVerticle(MainVerticle(config = config)).awaitResult()
    }
  }

  @Test
  fun `finishes the requests in progress and refuses new ones when stopping`(vertx: Vertx) {
    val entered = CountDownLatch(1)
    val released = CountDownLatch(1)
    val healthCheck = mockk<HealthCheck>()
    every { healthCheck.isHealthy() } answers {
      entered.countDown()
      released.await(3, TimeUnit.SECONDS)
    }
    val override = module { single<HealthCheck> { healthCheck } }
    val verticle = MainVerticle(config = testConfig(0), modules = listOf(applicationModule(testConfig(0)), override))
    val deployment = vertx.deployVerticle(verticle).awaitResult()
    val inProgress = CompletableFuture.supplyAsync { httpCall(vertx = vertx, port = verticle.actualPort, path = "/health") }
    assertTrue(entered.await(3, TimeUnit.SECONDS))

    val undeployment = vertx.undeploy(deployment)
    Thread.sleep(300)

    assertThrows(ExecutionException::class.java) { httpCall(vertx = vertx, port = verticle.actualPort, path = "/health") }
    released.countDown()
    assertEquals(200, inProgress.get(5, TimeUnit.SECONDS).status)
    undeployment.awaitResult()
    verify(exactly = 1) { healthCheck.isHealthy() }
  }

  @Test
  fun `removes what expired periodically until undeployed`(vertx: Vertx) {
    val runs = AtomicInteger()
    val authentication = mockk<AuthenticationUseCase>()
    every { authentication.removeExpired() } answers { runs.incrementAndGet() }
    val override = module { single<AuthenticationUseCase> { authentication } }
    val verticle =
      MainVerticle(
        config = testConfig(0),
        modules = listOf(applicationModule(testConfig(0)), override),
        cleanupInterval = Duration.ofMillis(50),
      )
    val deployment = vertx.deployVerticle(verticle).awaitResult()
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (runs.get() < 2 && System.nanoTime() < deadline) Thread.sleep(20)

    vertx.undeploy(deployment).awaitResult()
    val atStop = runs.get()
    Thread.sleep(300)

    assertTrue(atStop >= 2, "$atStop")
    assertEquals(atStop, runs.get())
    verify(atLeast = 2) { authentication.removeExpired() }
  }

  @Test
  fun `closes a connection that stays silent, and keeps serving`(vertx: Vertx) {
    val verticle = MainVerticle(config = testConfig(0), idleTimeout = Duration.ofMillis(500), host = TEST_HOST)
    vertx.deployVerticle(verticle).awaitResult()

    Socket(TEST_HOST, verticle.actualPort).use { silent ->
      silent.soTimeout = 5_000
      val started = System.nanoTime()
      assertEquals(-1, silent.getInputStream().read())
      assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(4))
    }
    assertEquals(200, httpCall(vertx = vertx, port = verticle.actualPort, path = "/health").status)
  }

  @Test
  fun `collects the operation handlers from the modules`(vertx: Vertx) {
    val handler = mockk<OperationHandler>()
    every { handler.operationId } returns "unknown"
    val handlers = module { single { handler } bind OperationHandler::class }
    val verticle = MainVerticle(config = testConfig(0), modules = listOf(applicationModule(testConfig(0)), handlers))

    val error = assertThrows(ExecutionException::class.java) { vertx.deployVerticle(verticle).awaitResult() }

    assertTrue(error.cause!!.message!!.contains("unknown"), error.cause!!.message)
    verify(exactly = 1) { handler.operationId }
  }

  @Test
  fun `stops the executor of the handlers when undeployed`(vertx: Vertx) {
    val executor = executor(finishesInTime = true)

    deployAndUndeploy(vertx = vertx, executor = executor)

    verify(exactly = 1) { executor.shutdown() }
    verify(exactly = 1) { executor.awaitTermination(match { it in 1..TimeUnit.SECONDS.toNanos(8) }, TimeUnit.NANOSECONDS) }
    verify(exactly = 0) { executor.shutdownNow() }
  }

  @Test
  fun `interrupts the handlers that do not finish in time`(vertx: Vertx) {
    val executor = executor(finishesInTime = false)

    deployAndUndeploy(vertx = vertx, executor = executor)

    verify(exactly = 1) { executor.shutdownNow() }
  }

  private fun executor(finishesInTime: Boolean): ExecutorService {
    val executor = mockk<ExecutorService>(relaxUnitFun = true)
    every { executor.awaitTermination(any(), any()) } returns finishesInTime
    every { executor.shutdownNow() } returns emptyList()
    return executor
  }

  private fun deployAndUndeploy(
    vertx: Vertx,
    executor: ExecutorService,
  ) {
    val override = module { single<ExecutorService> { executor } }
    val verticle = MainVerticle(config = testConfig(0), modules = listOf(applicationModule(testConfig(0)), override))
    val deployment = vertx.deployVerticle(verticle).awaitResult()

    vertx.undeploy(deployment).awaitResult()
  }

  private fun get(
    vertx: Vertx,
    path: String,
  ): HttpResult {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    return httpCall(vertx = vertx, port = verticle.actualPort, path = path)
  }
}

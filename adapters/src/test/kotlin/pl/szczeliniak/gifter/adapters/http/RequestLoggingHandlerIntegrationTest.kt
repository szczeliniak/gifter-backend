package pl.szczeliniak.gifter.adapters.http

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.vertx.core.Vertx
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import pl.szczeliniak.gifter.adapters.http.handlers.GetFriendsHandler
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@ExtendWith(VertxExtension::class)
class RequestLoggingHandlerIntegrationTest {
  private val friends = mockk<FriendUseCase>()
  private val requestLogger = LoggerFactory.getLogger(RequestLoggingHandler::class.java) as Logger
  private val errorLogger = LoggerFactory.getLogger(HttpErrorHandler::class.java) as Logger
  private val logs = ListAppender<ILoggingEvent>()
  private lateinit var vertx: Vertx
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    this.vertx = vertx
    logs.start()
    requestLogger.addAppender(logs)
    errorLogger.addAppender(logs)
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(GetFriendsHandler(friends)),
        authentication = signedInAuthentication(),
        headers = SIGNED_IN,
        executor = Executors.newVirtualThreadPerTaskExecutor(),
      )
  }

  @AfterEach
  fun detach() {
    requestLogger.detachAppender(logs)
    errorLogger.detachAppender(logs)
    requestLogger.level = null
  }

  @Test
  fun `logs the request when it arrives and the response when it ends, both with the id of the request`() {
    every { friends.friends(userId = any(), request = any()) } returns
      Page(items = emptyList(), total = 0, request = PageRequest(limit = 50, offset = 0))

    val result = api.call(operationId = "getFriends", path = "/friends")

    val id = requireNotNull(result.requestId)
    val requests = logs.list.filter { it.loggerName == RequestLoggingHandler::class.java.name }
    assertEquals(2, requests.size)
    assertEquals("--> GET /api/friends", requests[0].formattedMessage)
    assertTrue(Regex("<-- 200 GET /api/friends \\d+ ms").matches(requests[1].formattedMessage), requests[1].formattedMessage)
    assertEquals(listOf(id, id), requests.map { it.mdcPropertyMap["requestId"] })
  }

  @Test
  fun `writes no query, header or body`() {
    val result = httpCall(vertx = vertx, port = api.port, path = "/unknown?token=secret", headers = SIGNED_IN)

    assertEquals(404, result.status)
    assertEquals(
      listOf("--> GET /unknown", "<-- 404 GET /unknown"),
      logs.list
        .filter {
          it.loggerName == RequestLoggingHandler::class.java.name
        }.map { it.formattedMessage.substringBefore(" ms").replace(Regex(" \\d+$"), "") },
    )
    assertFalse(logs.list.any { "secret" in it.formattedMessage || "token-1" in it.formattedMessage })
    val id = requireNotNull(result.requestId)
    assertEquals(listOf(id, id), logs.list.map { it.mdcPropertyMap["requestId"] })
  }

  @Test
  fun `writes the bytes of a path that are not printable ASCII as question marks`() {
    Socket("127.0.0.1", api.port).use { socket ->
      socket.soTimeout = 5_000
      socket.getOutputStream().write("GET /unzażółć HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".toByteArray())
      socket.getInputStream().readAllBytes()
    }

    val deadline = System.currentTimeMillis() + 5_000
    while (logs.list.size < 2 && System.currentTimeMillis() < deadline) Thread.sleep(10)
    val messages = logs.list.map { it.formattedMessage }
    assertEquals(2, messages.size)
    assertTrue(Regex("--> GET /unza\\?+").matches(messages.first()), messages.first())
    assertTrue(Regex("<-- 404 GET /unza\\?+ \\d+ ms").matches(messages.last()), messages.last())
  }

  @Test
  fun `uses the id of the caller when it is safe, and a new one when it is not`() {
    every { friends.friends(userId = any(), request = any()) } returns
      Page(items = emptyList(), total = 0, request = PageRequest(limit = 50, offset = 0))

    val kept = httpCall(vertx = vertx, port = api.port, path = "/api/friends", headers = SIGNED_IN + (REQUEST_ID_HEADER to "client-1"))
    assertEquals("client-1", kept.requestId)

    listOf("bad id", "a".repeat(65), "x;y").forEach {
      val replaced = httpCall(vertx = vertx, port = api.port, path = "/api/friends", headers = SIGNED_IN + (REQUEST_ID_HEADER to it))
      assertEquals(
        replaced.requestId,
        java.util.UUID
          .fromString(replaced.requestId)
          .toString(),
      )
    }
    assertEquals("client-1", logs.list.first().mdcPropertyMap["requestId"])
  }

  @Test
  fun `gives the id to the logs written while the handler works on its own thread`() {
    val seen = AtomicReference<String?>()
    val thread = AtomicReference<Thread>()
    every { friends.friends(userId = any(), request = any()) } answers {
      seen.set(MDC.get("requestId"))
      thread.set(Thread.currentThread())
      Page(items = emptyList(), total = 0, request = PageRequest(limit = 50, offset = 0))
    }

    val result = api.call(operationId = "getFriends", path = "/friends")

    assertEquals(result.requestId, seen.get())
    assertTrue(thread.get().isVirtual)
  }

  @Test
  fun `gives the id to the log of a failure, and logs the response with its status`() {
    every { friends.friends(userId = any(), request = any()) } throws IllegalStateException("boom")

    val result = httpCall(vertx = vertx, port = api.port, path = "/api/friends", headers = SIGNED_IN)

    assertEquals(500, result.status)
    val id = requireNotNull(result.requestId)
    val failure = logs.list.single { it.loggerName == HttpErrorHandler::class.java.name }
    assertEquals(id, failure.mdcPropertyMap["requestId"])
    val response = logs.list.last { it.loggerName == RequestLoggingHandler::class.java.name }
    assertTrue(response.formattedMessage.startsWith("<-- 500 GET /api/friends "), response.formattedMessage)
    assertEquals(id, response.mdcPropertyMap["requestId"])
  }

  @Test
  fun `logs the checks of the health only at the debug level`() {
    assertEquals(200, httpCall(vertx = vertx, port = api.port, path = "/health").status)
    assertEquals(0, logs.list.size)

    requestLogger.level = Level.DEBUG
    val result = httpCall(vertx = vertx, port = api.port, path = "/health")

    assertEquals(200, result.status)
    assertEquals(listOf(Level.DEBUG, Level.DEBUG), logs.list.map { it.level })
    assertEquals(listOf(result.requestId, result.requestId), logs.list.map { it.mdcPropertyMap["requestId"] })
  }
}

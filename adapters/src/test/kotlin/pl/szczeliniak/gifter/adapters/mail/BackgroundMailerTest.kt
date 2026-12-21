package pl.szczeliniak.gifter.adapters.mail

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.mail.MessagingException
import jakarta.mail.SendFailedException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import java.net.ConnectException
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class BackgroundMailerTest {
  private val delegate = mockk<Mailer>()
  private val mailer = BackgroundMailer(delegate)
  private val mail = Mail.Invitation(recipient = "a@example.com", inviterName = "Ala")

  @Test
  fun `returns before the mail is sent and waits for it when closed`() {
    val release = CountDownLatch(1)
    val sent = CountDownLatch(1)
    every { delegate.send(mail) } answers {
      release.await(3, TimeUnit.SECONDS)
      sent.countDown()
    }

    mailer.send(mail)
    assertTrue(sent.count == 1L)
    release.countDown()
    mailer.close(Duration.ofSeconds(3))

    assertTrue(sent.count == 0L)
    verify(exactly = 1) { delegate.send(mail) }
  }

  @Test
  fun `sends the mail with the logs of the request that asked for it`() {
    val seen = AtomicReference<String?>()
    every { delegate.send(mail) } answers { seen.set(MDC.get("requestId")) }

    MDC.put("requestId", "request-1")
    try {
      mailer.send(mail)
    } finally {
      MDC.remove("requestId")
    }
    mailer.close(Duration.ofSeconds(3))

    assertEquals("request-1", seen.get())
    verify(exactly = 1) { delegate.send(mail) }
  }

  @Test
  fun `does not let a failed delivery reach the caller`() {
    every { delegate.send(mail) } throws IllegalStateException("server down")

    mailer.send(mail)
    mailer.close(Duration.ofSeconds(3))

    verify(exactly = 1) { delegate.send(mail) }
  }

  @Test
  fun `gives up on a mail that takes too long`() {
    val interrupted = CountDownLatch(1)
    every { delegate.send(mail) } answers {
      runCatching { Thread.sleep(10_000) }.onFailure { interrupted.countDown() }
    }

    mailer.send(mail)
    mailer.close(Duration.ofMillis(100))

    assertTrue(interrupted.await(3, TimeUnit.SECONDS))
    verify(exactly = 1) { delegate.send(mail) }
  }

  private val unreachable = MessagingException("Could not connect to SMTP host", ConnectException("refused"))

  private fun retrying(waits: MutableList<Duration>) = BackgroundMailer(delegate = delegate, pause = { waits.add(it).let { false } })

  @Test
  fun `sends again after a failure that may pass, with the pauses of the retries`() {
    val waits = mutableListOf<Duration>()
    val retrying = retrying(waits)
    every { delegate.send(mail) } throws unreachable andThenThrows unreachable andThen Unit

    retrying.send(mail)
    retrying.close(Duration.ofSeconds(3))

    assertEquals(listOf(Duration.ofSeconds(2), Duration.ofSeconds(10)), waits)
    verify(exactly = 3) { delegate.send(mail) }
  }

  @Test
  fun `stops after the second attempt when it works`() {
    val waits = mutableListOf<Duration>()
    val retrying = retrying(waits)
    every { delegate.send(mail) } throws unreachable andThen Unit

    retrying.send(mail)
    retrying.close(Duration.ofSeconds(3))

    assertEquals(listOf(Duration.ofSeconds(2)), waits)
    verify(exactly = 2) { delegate.send(mail) }
  }

  @Test
  fun `gives up after three attempts, without a pause after the last one`() {
    val waits = mutableListOf<Duration>()
    val retrying = retrying(waits)
    every { delegate.send(mail) } throws unreachable

    retrying.send(mail)
    retrying.close(Duration.ofSeconds(3))

    assertEquals(2, waits.size)
    verify(exactly = 3) { delegate.send(mail) }
  }

  @Test
  fun `does not retry what the server refused for good`() {
    val waits = mutableListOf<Duration>()
    val retrying = retrying(waits)
    every { delegate.send(mail) } throws SendFailedException("Invalid Addresses")

    retrying.send(mail)
    retrying.close(Duration.ofSeconds(3))

    assertEquals(emptyList<Duration>(), waits)
    verify(exactly = 1) { delegate.send(mail) }
  }

  @Test
  fun `leaves the pause and the retries when the application closes meanwhile`() {
    val waiting = CountDownLatch(1)
    val closing = BackgroundMailer(delegate = delegate, pauses = listOf(Duration.ofMinutes(5), Duration.ofMinutes(5)))
    every { delegate.send(mail) } answers {
      waiting.countDown()
      throw unreachable
    }

    closing.send(mail)
    assertTrue(waiting.await(3, TimeUnit.SECONDS))
    val started = System.nanoTime()
    closing.close(Duration.ofSeconds(5))

    assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(4))
    verify(exactly = 1) { delegate.send(mail) }
  }

  @Test
  fun `logs each failed attempt without the address of the recipient`() {
    val logger = LoggerFactory.getLogger(BackgroundMailer::class.java) as Logger
    val appender = ListAppender<ILoggingEvent>().apply { start() }
    logger.addAppender(appender)
    try {
      val retrying = retrying(mutableListOf())
      every { delegate.send(mail) } throws MessagingException("550 a@example.com refused", ConnectException("a@example.com"))

      retrying.send(mail)
      retrying.close(Duration.ofSeconds(3))
    } finally {
      logger.detachAppender(appender)
    }

    val lines = appender.list.map { it.formattedMessage }
    assertEquals(3, lines.size)
    assertTrue(lines[0].contains("attempt 1 of 3, will retry"))
    assertTrue(lines[2].contains("attempt 3 of 3:"))
    assertTrue(lines.none { it.contains("example.com") })
    assertTrue(appender.list.all { it.throwableProxy == null })
  }
}

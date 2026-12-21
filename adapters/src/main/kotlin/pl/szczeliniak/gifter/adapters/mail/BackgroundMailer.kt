package pl.szczeliniak.gifter.adapters.mail

import org.slf4j.LoggerFactory
import org.slf4j.MDC
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

fun interface Pause {
  fun await(time: Duration): Boolean
}

private val RETRY_PAUSES = listOf(Duration.ofSeconds(2), Duration.ofSeconds(10))

class BackgroundMailer(
  private val delegate: Mailer,
  private val pauses: List<Duration> = RETRY_PAUSES,
  pause: Pause? = null,
) : Mailer {
  private val logger = LoggerFactory.getLogger(BackgroundMailer::class.java)
  private val executor = Executors.newVirtualThreadPerTaskExecutor()
  private val closing = CountDownLatch(1)
  private val pause = pause ?: Pause { closing.await(it.toNanos(), TimeUnit.NANOSECONDS) }

  override fun send(mail: Mail) {
    val context = MDC.getCopyOfContextMap()
    executor.execute {
      context?.let(MDC::setContextMap)
      try {
        deliver(mail)
      } finally {
        MDC.clear()
      }
    }
  }

  private fun deliver(mail: Mail) {
    val kind = mail.javaClass.simpleName
    val attempts = pauses.size + 1
    for (attempt in 1..attempts) {
      val failure = runCatching { delegate.send(mail) }.exceptionOrNull() ?: return
      val retry = attempt < attempts && isTransient(failure)
      logger.error(
        "Sending a {} mail failed, attempt {} of {}{}: {}",
        kind,
        attempt,
        attempts,
        if (retry) ", will retry" else "",
        describe(failure),
      )
      if (!retry) return
      if (pause.await(pauses[attempt - 1])) {
        logger.warn("Giving up on a {} mail, the application is closing", kind)
        return
      }
    }
  }

  fun close(timeout: Duration) {
    closing.countDown()
    executor.shutdown()
    if (!executor.awaitTermination(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
      logger.warn("Giving up on the mails that were not sent in time")
      executor.shutdownNow()
    }
  }
}

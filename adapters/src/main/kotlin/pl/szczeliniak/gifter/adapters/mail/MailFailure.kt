package pl.szczeliniak.gifter.adapters.mail

import jakarta.mail.MessagingException
import jakarta.mail.SendFailedException
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException
import org.eclipse.angus.mail.smtp.SMTPSendFailedException
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException
import java.io.IOException

private const val TEMPORARY_FIRST = 400
private const val PERMANENT_FIRST = 500
private const val SMTP_LAST = 599

internal fun isTransient(failure: Throwable): Boolean {
  val chain = chainOf(failure)
  val code = chain.firstNotNullOfOrNull(::smtpCode)
  return when {
    code != null -> code in TEMPORARY_FIRST until PERMANENT_FIRST
    chain.any { it is SendFailedException } -> false
    chain.any { it is jakarta.mail.AuthenticationFailedException } -> false
    else ->
      chain.any { it is IOException } ||
        (failure is MessagingException && chain.none { it is jakarta.mail.internet.AddressException })
  }
}

internal fun describe(failure: Throwable): String {
  val chain = chainOf(failure)
  val code = chain.firstNotNullOfOrNull(::smtpCode)
  return chain.joinToString(" <- ") { it.javaClass.simpleName } + (code?.let { " (SMTP $it)" } ?: "")
}

private fun smtpCode(failure: Throwable): Int? =
  when (failure) {
    is SMTPSendFailedException -> failure.returnCode
    is SMTPAddressFailedException -> failure.returnCode
    is SMTPSenderFailedException -> failure.returnCode
    else -> null
  }?.takeIf { it in TEMPORARY_FIRST..SMTP_LAST }

private fun chainOf(failure: Throwable): List<Throwable> {
  val seen = LinkedHashSet<Throwable>()
  val queue = ArrayDeque(listOf(failure))
  while (queue.isNotEmpty() && seen.size < MAX_CHAIN) {
    val current = queue.removeFirst()
    if (!seen.add(current)) continue
    current.cause?.let(queue::addLast)
    (current as? MessagingException)?.nextException?.let(queue::addLast)
  }
  return seen.toList()
}

private const val MAX_CHAIN = 16

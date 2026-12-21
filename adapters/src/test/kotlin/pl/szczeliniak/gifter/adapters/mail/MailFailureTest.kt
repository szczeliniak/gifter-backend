package pl.szczeliniak.gifter.adapters.mail

import jakarta.mail.AuthenticationFailedException
import jakarta.mail.MessagingException
import jakarta.mail.SendFailedException
import jakarta.mail.internet.AddressException
import jakarta.mail.internet.InternetAddress
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException
import org.eclipse.angus.mail.smtp.SMTPSendFailedException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.ConnectException
import java.net.SocketTimeoutException

class MailFailureTest {
  private val address = InternetAddress("ala@example.com")

  private fun sendFailed(code: Int) =
    SMTPSendFailedException(
      "RCPT",
      code,
      "$code ala@example.com",
      SMTPAddressFailedException(address, "RCPT", code, "$code ala@example.com"),
      emptyArray(),
      arrayOf(address),
      emptyArray(),
    )

  @Test
  fun `retries a server that cannot be reached, or answers with a temporary code`() {
    assertTrue(isTransient(MessagingException("Could not connect to SMTP host", ConnectException("refused"))))
    assertTrue(isTransient(MessagingException("timeout", SocketTimeoutException("slow"))))
    assertTrue(isTransient(MessagingException("Not connected")))
    assertTrue(isTransient(sendFailed(421)))
    assertTrue(isTransient(sendFailed(450)))
    assertTrue(isTransient(sendFailed(499)))
    assertTrue(isTransient(SendFailedException("Invalid Addresses", SMTPAddressFailedException(address, "RCPT", 451, "try later"))))
  }

  @Test
  fun `does not retry what the server refused for good, or what is wrong with the mail`() {
    assertFalse(isTransient(sendFailed(550)))
    assertFalse(isTransient(sendFailed(500)))
    assertFalse(isTransient(SendFailedException("Invalid Addresses", SMTPAddressFailedException(address, "RCPT", 553, "no such user"))))
    assertFalse(isTransient(SendFailedException("Invalid Addresses")))
    assertFalse(isTransient(AuthenticationFailedException("535 bad login")))
    assertFalse(isTransient(MessagingException("bad", AddressException("no @"))))
    assertFalse(isTransient(IllegalStateException("template")))
  }

  @Test
  fun `a code of the server decides, even next to a connection error`() {
    assertFalse(
      isTransient(MessagingException("failed", SMTPSendFailedException("MAIL", 554, "refused", ConnectException("x"), null, null, null))),
    )
  }

  @Test
  fun `describes a failure by its kinds and the code, without any text it carries`() {
    val text = describe(sendFailed(450))

    assertEquals("SMTPSendFailedException <- SMTPAddressFailedException (SMTP 450)", text)
    assertFalse(text.contains("ala@example.com"))
    assertEquals(
      "MessagingException <- ConnectException",
      describe(MessagingException("host mail.example.com", ConnectException("refused"))),
    )
  }

  @Test
  fun `survives a chain that leads back to itself`() {
    val first = MessagingException("a")
    val second = MessagingException("b", first)
    first.setNextException(second)

    assertTrue(isTransient(first))
    assertEquals("MessagingException <- MessagingException", describe(first))
  }
}

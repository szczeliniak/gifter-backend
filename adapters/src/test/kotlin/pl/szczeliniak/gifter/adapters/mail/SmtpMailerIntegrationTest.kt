package pl.szczeliniak.gifter.adapters.mail

import jakarta.mail.MessagingException
import jakarta.mail.internet.AddressException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.Secret
import java.util.UUID

class SmtpMailerIntegrationTest {
  private val appUrl = "http://localhost:5173"

  @Test
  fun `delivers a mail with Polish characters`() {
    val recipient = "${UUID.randomUUID()}@example.com"
    val mail = Mail.Invitation(recipient = recipient, inviterName = "Zażółć Gęślą")

    mailer(TestMailServer.config()).send(mail)

    val received = TestMailServer.mailsTo(recipient).single()
    val expected = MailTemplates(appUrl).content(mail)
    assertEquals("gifter@localhost", received.getJsonObject("From").getString("Address"))
    assertEquals(expected.subject, received.getString("Subject"))
    assertEquals(expected.text.trim(), received.getString("Text").replace(oldValue = "\r\n", newValue = "\n").trim())
  }

  @Test
  fun `delivers the text and the HTML version of the same mail`() {
    val recipient = "${UUID.randomUUID()}@example.com"
    val mail = Mail.Invitation(recipient = recipient, inviterName = "<b>Ala</b>")

    mailer(TestMailServer.config()).send(mail)

    val received = TestMailServer.mailsTo(recipient).single()
    val html = received.getString("HTML")
    assertTrue(html.contains("href=\"$appUrl/register\""), html)
    assertTrue(html.contains("&lt;b&gt;Ala&lt;/b&gt;") && !html.contains("<b>Ala</b>"), html)
    assertTrue(html.contains("Załóż konto") && html.contains("Create an account"), html)
    assertTrue(received.getString("Text").contains("<b>Ala</b>"), received.getString("Text"))
  }

  @Test
  fun `attaches the logo inline to the HTML version`() {
    val recipient = "${UUID.randomUUID()}@example.com"

    mailer(TestMailServer.config()).send(invitation(recipient))

    val received = TestMailServer.mailsTo(recipient).single()
    val inline = received.getJsonArray("Inline")
    assertEquals(1, inline.size())
    assertEquals("gifter-logo", inline.getJsonObject(0).getString("ContentID"))
    assertTrue(received.getString("HTML").contains("src=\"cid:gifter-logo\""), received.getString("HTML"))
  }

  @Test
  fun `writes a non-ASCII domain in the form mail servers understand`() {
    val name = UUID.randomUUID()

    mailer(TestMailServer.config()).send(Mail.Invitation(recipient = "$name@łódź.pl", inviterName = "Ala"))

    assertEquals(1, TestMailServer.mailsTo("$name@xn--d-uga0v4h.pl").size)
  }

  @Test
  fun `signs in with the credentials`() {
    val recipient = "${UUID.randomUUID()}@example.com"
    val credentials = SmtpCredentials(username = "mailer", password = Secret("password"))

    mailer(TestMailServer.config().copy(credentials = credentials)).send(invitation(recipient))

    assertEquals("mailer", TestMailServer.mailsTo(recipient).single().getString("Username"))
  }

  @Test
  fun `sends nothing when the server does not offer the required encryption`() {
    val recipient = "${UUID.randomUUID()}@example.com"

    listOf(SmtpSecurity.STARTTLS, SmtpSecurity.TLS).forEach { security ->
      val mailer = mailer(TestMailServer.config().copy(security = security))

      assertThrows(MessagingException::class.java, { mailer.send(invitation(recipient)) }, security.name)
    }
    assertTrue(TestMailServer.mailsTo(recipient).isEmpty())
  }

  @Test
  fun `fails when the server is unreachable`() {
    val mailer = mailer(TestMailServer.config().copy(port = 1))

    assertThrows(MessagingException::class.java) { mailer.send(invitation("a@example.com")) }
  }

  @Test
  fun `rejects an address that would add headers to the mail`() {
    val mailer = mailer(TestMailServer.config())

    assertThrows(AddressException::class.java) { mailer.send(invitation("a@example.com\r\nBcc: b@example.com")) }
  }

  private fun mailer(config: SmtpConfig) = SmtpMailer(config = config, appUrl = appUrl)

  private fun invitation(recipient: String) = Mail.Invitation(recipient = recipient, inviterName = "Ala")
}

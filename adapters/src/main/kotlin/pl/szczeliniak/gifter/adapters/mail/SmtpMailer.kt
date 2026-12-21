package pl.szczeliniak.gifter.adapters.mail

import jakarta.activation.DataHandler
import jakarta.mail.Authenticator
import jakarta.mail.Message
import jakarta.mail.PasswordAuthentication
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import jakarta.mail.util.ByteArrayDataSource
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import java.net.IDN
import java.time.Duration
import java.util.Properties

private val TIMEOUT = Duration.ofSeconds(10)
private val LOGO = logo()

class SmtpMailer(
  private val config: SmtpConfig,
  appUrl: String,
) : Mailer {
  private val templates = MailTemplates(appUrl)
  private val session = Session.getInstance(properties(), config.credentials?.let(::authenticator))

  override fun send(mail: Mail) {
    val content = templates.content(mail)
    val message =
      MimeMessage(session).apply {
        setFrom(address(config.from))
        setRecipient(Message.RecipientType.TO, address(mail.recipient))
        setSubject(content.subject, Charsets.UTF_8.name())
        setContent(
          MimeMultipart("alternative").apply {
            addBodyPart(MimeBodyPart().apply { setText(content.text, Charsets.UTF_8.name()) })
            addBodyPart(MimeBodyPart().apply { setContent(htmlWithLogo(content.html)) })
          },
        )
      }
    Transport.send(message)
  }

  private fun htmlWithLogo(html: String): MimeMultipart =
    MimeMultipart("related").apply {
      addBodyPart(MimeBodyPart().apply { setContent(html, "text/html; charset=UTF-8") })
      addBodyPart(
        MimeBodyPart().apply {
          dataHandler = DataHandler(ByteArrayDataSource(LOGO, "image/svg+xml"))
          contentID = "<$LOGO_CONTENT_ID>"
          disposition = MimeBodyPart.INLINE
        },
      )
    }

  private fun address(email: String): InternetAddress {
    val domain = email.substringAfterLast('@')
    return InternetAddress(email.removeSuffix(domain) + IDN.toASCII(domain), true)
  }

  private fun properties(): Properties =
    Properties().apply {
      put("mail.transport.protocol", "smtp")
      put("mail.smtp.host", config.host)
      put("mail.smtp.port", config.port.toString())
      listOf("connectiontimeout", "timeout", "writetimeout").forEach {
        put("mail.smtp.$it", TIMEOUT.toMillis().toString())
      }
      put("mail.smtp.auth", (config.credentials != null).toString())
      put("mail.smtp.starttls.enable", (config.security == SmtpSecurity.STARTTLS).toString())
      put("mail.smtp.starttls.required", (config.security == SmtpSecurity.STARTTLS).toString())
      put("mail.smtp.ssl.enable", (config.security == SmtpSecurity.TLS).toString())
      put("mail.smtp.ssl.checkserveridentity", "true")
    }

  private fun authenticator(credentials: SmtpCredentials): Authenticator =
    object : Authenticator() {
      override fun getPasswordAuthentication() = PasswordAuthentication(credentials.username, credentials.password.value)
    }
}

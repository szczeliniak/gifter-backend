package pl.szczeliniak.gifter.adapters.mail

import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.Secret
import java.net.URLEncoder

internal data class MailContent(
  val subject: String,
  val text: String,
  val html: String,
)

internal class MailTemplates(
  private val appUrl: String,
) {
  fun content(mail: Mail): MailContent =
    when (mail) {
      is Mail.Verification -> verification(mail)
      is Mail.PasswordReset -> passwordReset(mail)
      is Mail.Invitation -> invitation(mail)
    }

  private fun verification(mail: Mail.Verification): MailContent =
    bilingual(
      subject = "Gifter: potwierdź adres e-mail / Confirm your email address",
      link = link(page = "verify-email", token = mail.token),
      polish =
        MailMessage(
          greeting = "Cześć,",
          intro = "potwierdź swój adres e-mail, aby korzystać z Gifter:",
          button = "Potwierdź adres e-mail",
          note = "Jeśli to nie Ty zakładasz konto, nie klikaj w link i zignoruj tę wiadomość.",
        ),
      english =
        MailMessage(
          greeting = "Hi,",
          intro = "confirm your email address to start using Gifter:",
          button = "Confirm email address",
          note = "If you did not create an account, do not open the link and ignore this message.",
        ),
    )

  private fun passwordReset(mail: Mail.PasswordReset): MailContent =
    bilingual(
      subject = "Gifter: ustaw nowe hasło / Set a new password",
      link = link(page = "reset-password", token = mail.token),
      polish =
        MailMessage(
          greeting = "Cześć,",
          intro = "tutaj ustawisz nowe hasło do Gifter:",
          button = "Ustaw nowe hasło",
          note = "Jeśli to nie Ty o to prosisz, zignoruj tę wiadomość. Hasło się nie zmieni.",
        ),
      english =
        MailMessage(
          greeting = "Hi,",
          intro = "set a new password for Gifter here:",
          button = "Set a new password",
          note = "If you did not ask for this, ignore this message. Your password stays unchanged.",
        ),
    )

  private fun invitation(mail: Mail.Invitation): MailContent =
    bilingual(
      subject = "Gifter: zaproszenie / You are invited",
      link = "$appUrl/register",
      polish =
        MailMessage(
          greeting = "Cześć,",
          intro = "${mail.inviterName} zaprasza Cię do znajomych w Gifter. Załóż konto na ten adres e-mail, aby zobaczyć zaproszenie:",
          button = "Załóż konto",
        ),
      english =
        MailMessage(
          greeting = "Hi,",
          intro =
            "${mail.inviterName} invites you to be friends on Gifter. " +
              "Create an account with this email address to see the invitation:",
          button = "Create an account",
        ),
    )

  private fun link(
    page: String,
    token: Secret,
  ): String = "$appUrl/$page?token=${URLEncoder.encode(token.value, Charsets.UTF_8)}"

  private fun bilingual(
    subject: String,
    link: String,
    polish: MailMessage,
    english: MailMessage,
  ): MailContent =
    MailContent(
      subject = subject,
      text = "${text(message = polish, link = link)}\n\n---\n\n${text(message = english, link = link)}\n",
      html = renderHtml(subject = subject, link = link, polish = polish, english = english),
    )

  private fun text(
    message: MailMessage,
    link: String,
  ): String = "${message.greeting}\n\n${message.intro}\n$link" + message.note?.let { "\n\n$it" }.orEmpty()
}

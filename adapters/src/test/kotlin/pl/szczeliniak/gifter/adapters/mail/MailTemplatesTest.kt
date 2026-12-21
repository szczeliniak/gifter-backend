package pl.szczeliniak.gifter.adapters.mail

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.Secret

class MailTemplatesTest {
  private val templates = MailTemplates("https://gifter.example.com")

  @Test
  fun `links to the pages of the application in both languages`() {
    val token = Secret("a b&c")
    val mails =
      mapOf(
        Mail.Verification(recipient = "a@b.pl", token = token) to "/verify-email?token=a+b%26c",
        Mail.PasswordReset(recipient = "a@b.pl", token = token) to "/reset-password?token=a+b%26c",
        Mail.Invitation(recipient = "a@b.pl", inviterName = "Ala") to "/register",
      )

    mails.forEach { (mail, path) ->
      val text = templates.content(mail).text
      val (polish, english) = text.split("\n---\n")

      assertTrue(polish.contains("https://gifter.example.com$path\n"), text)
      assertTrue(english.contains("https://gifter.example.com$path\n"), text)
      val named = mail is Mail.Invitation
      assertEquals(named, polish.contains("Ala"), text)
      assertEquals(named, english.contains("Ala"), text)
    }
  }

  @Test
  fun `has an HTML version with the same link on the button of each language and under them`() {
    val token = Secret("a b&c")
    val mails =
      mapOf(
        Mail.Verification(recipient = "a@b.pl", token = token) to "/verify-email?token=a+b%26c",
        Mail.PasswordReset(recipient = "a@b.pl", token = token) to "/reset-password?token=a+b%26c",
        Mail.Invitation(recipient = "a@b.pl", inviterName = "Ala") to "/register",
      )

    mails.forEach { (mail, path) ->
      val html = templates.content(mail).html

      assertEquals(3, html.split("href=\"https://gifter.example.com$path\"").size - 1, html)
      assertTrue(html.contains("<div lang=\"pl\">") && html.contains("<div lang=\"en\">"), html)
      assertTrue(html.startsWith("<!DOCTYPE html>"), html)
    }
  }

  @Test
  fun `shows the logo from an inline image instead of an emoji`() {
    val html = templates.content(Mail.Verification(recipient = "a@b.pl", token = Secret("t"))).html

    assertTrue(html.contains("src=\"cid:$LOGO_CONTENT_ID\""), html)
    assertFalse(html.contains("&#127873;"), html)
    assertTrue(String(logo(), Charsets.UTF_8).startsWith("<svg"))
  }

  @Test
  fun `escapes what a user typed in the HTML and prints it as it is in the text`() {
    val name = "<script>alert(\"x\")</script> & Co"

    val content = templates.content(Mail.Invitation(recipient = "a@b.pl", inviterName = name))

    assertFalse(content.html.contains("<script>"), content.html)
    assertTrue(content.html.contains("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp; Co"), content.html)
    assertTrue(content.text.contains(name), content.text)
  }

  @Test
  fun `leaves no place of a template unfilled in any mail`() {
    listOf(
      Mail.Verification(recipient = "a@b.pl", token = Secret("t")),
      Mail.PasswordReset(recipient = "a@b.pl", token = Secret("t")),
      Mail.Invitation(recipient = "a@b.pl", inviterName = "Ala"),
    ).forEach { assertFalse(templates.content(it).html.contains("{{"), it.toString()) }
  }

  @Test
  fun `fills the places of a template in one pass and refuses a missing value`() {
    assertEquals("a {{b}} b", fill(template = "{{x}} {{y}}", values = mapOf("x" to "a", "y" to "{{b}} b")))
    assertEquals("a {{b}} b", fill(template = "{{x}} {{y}}", values = mapOf("x" to "a", "y" to "{{b}} b", "b" to "z")))
    assertThrows(IllegalStateException::class.java) { fill(template = "{{x}}", values = emptyMap()) }
  }

  @Test
  fun `escapes the characters that can start a tag or end an attribute`() {
    assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;&#39;", escapeHtml("<a href=\"x\">&'"))
  }

  @Test
  fun `has a subject in both languages`() {
    val content = templates.content(Mail.Invitation(recipient = "a@b.pl", inviterName = "Ala"))

    assertEquals("Gifter: zaproszenie / You are invited", content.subject)
  }
}

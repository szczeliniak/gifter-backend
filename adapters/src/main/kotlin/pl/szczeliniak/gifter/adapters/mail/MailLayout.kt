package pl.szczeliniak.gifter.adapters.mail

internal class MailMessage(
  val greeting: String,
  val intro: String,
  val button: String,
  val note: String? = null,
)

internal const val LOGO_CONTENT_ID = "gifter-logo"

private val PLACEHOLDER = Regex("""\{\{(\w+)}}""")

internal fun escapeHtml(value: String): String =
  value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&#39;")

internal fun fill(
  template: String,
  values: Map<String, String>,
): String =
  PLACEHOLDER.replace(template) { place ->
    values[place.groupValues[1]] ?: error("The mail template has no value for ${place.value}")
  }

private fun template(name: String): String =
  checkNotNull(MailMessage::class.java.getResourceAsStream("/mail/$name.html")) { "Missing mail template $name" }
    .use { it.readBytes().toString(Charsets.UTF_8) }

private val LAYOUT = template("layout")
private val SECTION = template("section")
private val NOTE = template("note")

internal fun renderHtml(
  subject: String,
  link: String,
  polish: MailMessage,
  english: MailMessage,
): String =
  fill(
    template = LAYOUT,
    values =
      mapOf(
        "subject" to escapeHtml(subject),
        "preheader" to escapeHtml(polish.intro),
        "polish" to section(message = polish, language = "pl", link = link),
        "english" to section(message = english, language = "en", link = link),
        "link" to escapeHtml(link),
        "logo" to LOGO_CONTENT_ID,
      ),
  )

private fun section(
  message: MailMessage,
  language: String,
  link: String,
): String =
  fill(
    template = SECTION,
    values =
      mapOf(
        "language" to language,
        "greeting" to escapeHtml(message.greeting),
        "intro" to escapeHtml(message.intro),
        "link" to escapeHtml(link),
        "button" to escapeHtml(message.button),
        "note" to message.note?.let { fill(template = NOTE, values = mapOf("text" to escapeHtml(it))) }.orEmpty(),
      ),
  )

internal fun logo(): ByteArray =
  checkNotNull(MailMessage::class.java.getResourceAsStream("/mail/logo.svg")) { "Missing mail logo" }
    .use { it.readBytes() }

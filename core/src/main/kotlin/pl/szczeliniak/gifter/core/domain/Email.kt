package pl.szczeliniak.gifter.core.domain

import java.net.IDN
import java.text.Normalizer

private const val MAX_LENGTH = 254

private val LOCAL_PART = Regex("[a-z0-9!#$%&'*+/=?^_`{|}~-]+(\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*")

fun normalizeEmail(value: String): String {
  val email = value.trim().lowercase()
  val local = email.substringBeforeLast(delimiter = '@', missingDelimiterValue = "")
  val domain = email.substringAfterLast('@')
  val asciiDomain = runCatching { IDN.toASCII(domain, IDN.USE_STD3_ASCII_RULES) }.getOrNull()
  val valid =
    email.length <= MAX_LENGTH &&
      LOCAL_PART.matches(local) &&
      asciiDomain != null &&
      '.' in asciiDomain &&
      asciiDomain.split('.').all { it.isNotEmpty() } &&
      keepsDomain(domain = domain, asciiDomain = asciiDomain)
  if (!valid) throw InvalidInputException("email is not a valid address")
  return "$local@${IDN.toUnicode(asciiDomain)}"
}

private fun keepsDomain(
  domain: String,
  asciiDomain: String,
): Boolean {
  val typed = Normalizer.normalize(domain, Normalizer.Form.NFC).split('.')
  val converted = asciiDomain.split('.')
  return typed.size == converted.size &&
    typed.zip(converted).all { (label, ascii) -> label == ascii || label == IDN.toUnicode(ascii) }
}

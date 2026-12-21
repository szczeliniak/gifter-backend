package pl.szczeliniak.gifter.core.domain

private val DIRECTION_CONTROLS: Set<Char> =
  buildSet {
    addAll(setOf('\u200E', '\u200F', '\u061C'))
    addAll('\u202A'..'\u202E')
    addAll('\u2066'..'\u2069')
  }

fun requiredText(
  field: String,
  value: String,
  maxLength: Int,
): String {
  val text = optionalText(field = field, value = value, maxLength = maxLength)
  if (text.isEmpty()) throw InvalidInputException("$field is required")
  if (text.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) {
    throw InvalidInputException("$field must be a single line")
  }
  if (text.any { it in DIRECTION_CONTROLS }) throw InvalidInputException("$field contains a forbidden character")
  return text
}

fun optionalText(
  field: String,
  value: String,
  maxLength: Int,
): String {
  val text = value.trim()
  if ('\u0000' in text) throw InvalidInputException("$field contains a forbidden character")
  if (text.codePointCount(beginIndex = 0, endIndex = text.length) > maxLength) {
    throw InvalidInputException("$field is longer than $maxLength characters")
  }
  return text
}

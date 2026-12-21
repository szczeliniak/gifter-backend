package pl.szczeliniak.gifter.core.domain

private const val MIN_LENGTH = 8
private const val MAX_LENGTH = 256

fun newPassword(value: String): Secret {
  val length = value.codePointCount(beginIndex = 0, endIndex = value.length)
  if (length < MIN_LENGTH) throw InvalidInputException("password is shorter than $MIN_LENGTH characters")
  if (length > MAX_LENGTH) throw InvalidInputException("password is longer than $MAX_LENGTH characters")
  return Secret(value)
}

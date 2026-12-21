package pl.szczeliniak.gifter.core.domain

sealed class DomainException(
  message: String,
) : RuntimeException(message)

enum class ErrorCode {
  WRONG_PASSWORD,
}

class InvalidInputException(
  message: String,
  val code: ErrorCode? = null,
) : DomainException(message)

class UnauthorizedException(
  message: String,
) : DomainException(message)

class ForbiddenException(
  message: String,
) : DomainException(message)

class NotFoundException(
  message: String,
) : DomainException(message)

class ConflictException(
  message: String,
) : DomainException(message)

class GoneException(
  message: String,
) : DomainException(message)

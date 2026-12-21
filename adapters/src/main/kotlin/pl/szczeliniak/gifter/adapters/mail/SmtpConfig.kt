package pl.szczeliniak.gifter.adapters.mail

import pl.szczeliniak.gifter.core.domain.Secret

enum class SmtpSecurity { NONE, STARTTLS, TLS }

data class SmtpCredentials(
  val username: String,
  val password: Secret,
)

data class SmtpConfig(
  val host: String,
  val port: Int,
  val security: SmtpSecurity,
  val credentials: SmtpCredentials?,
  val from: String,
)

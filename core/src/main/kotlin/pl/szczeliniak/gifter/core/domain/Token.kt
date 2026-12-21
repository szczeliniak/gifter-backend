package pl.szczeliniak.gifter.core.domain

import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

enum class EmailTokenPurpose { VERIFICATION, PASSWORD_RESET }

data class EmailToken(
  val hash: String,
  val userId: UUID,
  val purpose: EmailTokenPurpose,
  val expiresAt: Instant,
)

fun tokenHash(token: Secret): String = MessageDigest.getInstance("SHA-256").digest(token.value.toByteArray()).toHexString()

data class AccessToken(
  val hash: String,
  val userId: UUID,
  val expiresAt: Instant,
)

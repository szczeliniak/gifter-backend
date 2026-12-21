package pl.szczeliniak.gifter.core.domain

sealed interface Mail {
  val recipient: String

  data class Verification(
    override val recipient: String,
    val token: Secret,
  ) : Mail

  data class PasswordReset(
    override val recipient: String,
    val token: Secret,
  ) : Mail

  data class Invitation(
    override val recipient: String,
    val inviterName: String,
  ) : Mail
}

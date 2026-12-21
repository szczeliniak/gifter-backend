package pl.szczeliniak.gifter.adapters.security

import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import java.security.SecureRandom
import java.util.Base64

private const val TOKEN_BYTES = 32

class RandomTokenGenerator : TokenGenerator {
  private val random = SecureRandom()

  override fun newToken(): Secret {
    val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
    return Secret(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
  }
}

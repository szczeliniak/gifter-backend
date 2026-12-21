package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Login
import pl.szczeliniak.gifter.core.domain.Secret
import java.util.UUID

interface AuthenticationUseCase {
  fun login(
    email: String,
    password: Secret,
  ): Login

  fun authenticate(token: Secret): UUID

  fun logout(token: Secret)

  fun removeExpired()
}

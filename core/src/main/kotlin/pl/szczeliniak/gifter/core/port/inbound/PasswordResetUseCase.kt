package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Secret

interface PasswordResetUseCase {
  fun requestReset(email: String)

  fun reset(
    token: Secret,
    password: String,
  )
}

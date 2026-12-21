package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Secret

interface RegistrationUseCase {
  fun register(
    name: String,
    email: String,
    password: String,
  )

  fun verifyEmail(token: Secret)

  fun resendVerification(email: String)
}

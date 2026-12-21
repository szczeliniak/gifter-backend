package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.Secret

interface PasswordHasher {
  fun hash(password: Secret): Secret

  fun verify(
    password: Secret,
    hash: Secret,
  ): Boolean
}

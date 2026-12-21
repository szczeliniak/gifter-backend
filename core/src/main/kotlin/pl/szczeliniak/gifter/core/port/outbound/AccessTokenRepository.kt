package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.AccessToken
import pl.szczeliniak.gifter.core.domain.Secret
import java.time.Instant
import java.util.UUID

interface AccessTokenRepository {
  fun add(
    token: AccessToken,
    passwordHash: Secret,
  ): Boolean

  fun find(hash: String): AccessToken?

  fun delete(hash: String)

  fun deleteAllExpired(now: Instant)

  fun deleteExpired(
    userId: UUID,
    now: Instant,
  )
}

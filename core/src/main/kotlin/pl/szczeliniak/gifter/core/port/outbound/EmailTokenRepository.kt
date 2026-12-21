package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.EmailToken
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import java.time.Instant
import java.util.UUID

interface EmailTokenRepository {
  fun add(token: EmailToken)

  fun find(
    hash: String,
    purpose: EmailTokenPurpose,
  ): EmailToken?

  fun deleteAll(
    userId: UUID,
    purpose: EmailTokenPurpose,
  )

  fun deleteAllExpired(now: Instant)

  fun deleteExpired(
    userId: UUID,
    now: Instant,
  )
}

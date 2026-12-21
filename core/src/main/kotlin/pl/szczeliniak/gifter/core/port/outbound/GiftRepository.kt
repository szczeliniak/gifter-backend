package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.GiftCounts
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import java.util.UUID

interface GiftRepository {
  fun giftsOf(
    userId: UUID,
    request: PageRequest,
  ): Page<Gift>

  fun countsOf(userId: UUID): GiftCounts
}

package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import java.util.UUID

interface GiftUseCase {
  fun gifts(
    userId: UUID,
    request: PageRequest,
  ): Page<Gift>
}

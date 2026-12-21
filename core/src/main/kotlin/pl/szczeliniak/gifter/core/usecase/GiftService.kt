package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.port.inbound.GiftUseCase
import pl.szczeliniak.gifter.core.port.outbound.GiftRepository
import java.util.UUID

class GiftService(
  private val gifts: GiftRepository,
) : GiftUseCase {
  override fun gifts(
    userId: UUID,
    request: PageRequest,
  ): Page<Gift> = gifts.giftsOf(userId = userId, request = request)
}

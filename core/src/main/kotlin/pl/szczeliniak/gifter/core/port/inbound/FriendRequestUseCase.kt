package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.FriendRequests
import pl.szczeliniak.gifter.core.domain.PageRequest
import java.util.UUID

interface FriendRequestUseCase {
  fun requests(
    userId: UUID,
    request: PageRequest,
  ): FriendRequests

  fun invite(
    userId: UUID,
    email: String,
  )

  fun resend(
    userId: UUID,
    requestId: String,
    beforeSending: (String) -> Unit,
  )

  fun accept(
    userId: UUID,
    requestId: String,
  )

  fun remove(
    userId: UUID,
    requestId: String,
  )
}

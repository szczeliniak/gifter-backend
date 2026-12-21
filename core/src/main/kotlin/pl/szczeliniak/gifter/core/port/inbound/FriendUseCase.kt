package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import java.util.UUID

interface FriendUseCase {
  fun friends(
    userId: UUID,
    request: PageRequest,
  ): Page<Person>

  fun remove(
    userId: UUID,
    friendId: String,
  )
}

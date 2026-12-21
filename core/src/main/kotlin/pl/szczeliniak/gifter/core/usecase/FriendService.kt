package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.parseId
import pl.szczeliniak.gifter.core.domain.today
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import java.time.Clock
import java.util.UUID

class FriendService(
  private val friends: FriendRepository,
  private val clock: Clock,
) : FriendUseCase {
  override fun friends(
    userId: UUID,
    request: PageRequest,
  ): Page<Person> = Page.of(all = friends.friendsOf(userId), request = request)

  override fun remove(
    userId: UUID,
    friendId: String,
  ) {
    if (!friends.removeFriendship(
        userId = userId,
        friendId = parseId(friendId),
        at = clock.instant(),
        today = clock.today(),
      )
    ) {
      throw NotFoundException("Not a friend")
    }
  }
}

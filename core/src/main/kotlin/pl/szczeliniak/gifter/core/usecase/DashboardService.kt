package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.Dashboard
import pl.szczeliniak.gifter.core.domain.FriendSummary
import pl.szczeliniak.gifter.core.domain.today
import pl.szczeliniak.gifter.core.port.inbound.DashboardUseCase
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.time.Clock
import java.util.UUID

class DashboardService(
  private val friends: FriendRepository,
  private val items: WishlistRepository,
  private val reservations: ReservationRepository,
  private val clock: Clock,
) : DashboardUseCase {
  override fun dashboard(userId: UUID): Dashboard {
    val counts = items.wishCountsOfFriends(userId)
    return Dashboard(
      friends = friends.friendsOf(userId).map { FriendSummary(friend = it, wishCount = counts[it.id] ?: 0) },
      wishlistCount = items.wishCount(userId),
      reservationCount = reservations.liveCount(userId = userId, today = clock.today()),
    )
  }
}

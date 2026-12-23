package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Dashboard
import pl.szczeliniak.gifter.core.domain.FriendSummary
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class DashboardServiceTest {
  private val userId = UUID.randomUUID()
  private val friends = mockk<FriendRepository>()
  private val items = mockk<WishlistRepository>()
  private val reservations = mockk<ReservationRepository>()

  private val service =
    DashboardService(
      friends = friends,
      items = items,
      reservations = reservations,
      clock = Clock.fixed(Instant.parse("2026-12-20T23:30:00Z"), ZoneOffset.UTC),
    )

  @Test
  fun `counts wishes of the person and of each friend, and the live reservations`() {
    val ola = Person(id = UUID.randomUUID(), name = "Ola", email = "ola@example.com", color = Color.MINT, bio = "Hej")
    val ela = Person(id = UUID.randomUUID(), name = "Ela", email = "ela@example.com", color = Color.PINK, bio = "")
    every { friends.friendsOf(userId) } returns listOf(ela, ola)
    every { items.wishCountsOfFriends(userId) } returns mapOf(ola.id to 3)
    every { items.wishCount(userId) } returns 4
    every { reservations.liveCount(userId = userId, today = LocalDate.parse("2026-12-21")) } returns 2

    val dashboard = service.dashboard(userId)

    assertEquals(
      Dashboard(
        friends = listOf(FriendSummary(friend = ela, wishCount = 0), FriendSummary(friend = ola, wishCount = 3)),
        wishlistCount = 4,
        reservationCount = 2,
      ),
      dashboard,
    )
    verify(exactly = 1) { friends.friendsOf(userId) }
    verify(exactly = 1) { items.wishCountsOfFriends(userId) }
    verify(exactly = 1) { items.wishCount(userId) }
    verify(exactly = 1) { reservations.liveCount(userId = userId, today = LocalDate.parse("2026-12-21")) }
  }
}

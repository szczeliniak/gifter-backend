package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class FriendServiceTest {
  private val userId = UUID.randomUUID()
  private val friendId = UUID.randomUUID()
  private val repository = mockk<FriendRepository>()

  private val now = Instant.parse("2026-12-20T23:30:00Z")
  private val today = LocalDate.parse("2026-12-21")
  private val service = FriendService(friends = repository, clock = Clock.fixed(now, ZoneOffset.UTC))

  @Test
  fun `lists the friends of the user`() {
    val friends = listOf(Person(id = friendId, name = "Ola", email = "ola@example.com", color = Color.MINT, bio = "Hej"))
    every { repository.friendsOf(userId) } returns friends

    val request = PageRequest(limit = 50, offset = 0)
    assertEquals(Page(items = friends, total = 1, request = request), service.friends(userId = userId, request = request))

    verify(exactly = 1) { repository.friendsOf(userId) }
  }

  @Test
  fun `cuts the page out of the ordered friends and keeps the number of all of them`() {
    val all = (1..5).map { Person(id = UUID.randomUUID(), name = "F$it", email = "f$it@example.com", color = Color.MINT, bio = "") }
    every { repository.friendsOf(userId) } returns all

    val middle = service.friends(userId = userId, request = PageRequest(limit = 2, offset = 2))
    val past = service.friends(userId = userId, request = PageRequest(limit = 2, offset = 10))

    assertEquals(all.subList(2, 4), middle.items)
    assertEquals(emptyList<Person>(), past.items)
    assertEquals(listOf(5, 5), listOf(middle.total, past.total))
    verify(exactly = 2) { repository.friendsOf(userId) }
  }

  @Test
  fun `ends a friendship`() {
    every { repository.removeFriendship(userId = userId, friendId = friendId, at = now, today = today) } returns true

    service.remove(userId = userId, friendId = "$friendId")

    verify(exactly = 1) { repository.removeFriendship(userId = userId, friendId = friendId, at = now, today = today) }
  }

  @Test
  fun `treats somebody who is not a friend, or a malformed id, as unknown`() {
    every { repository.removeFriendship(userId = userId, friendId = friendId, at = now, today = today) } returns false

    assertThrows(NotFoundException::class.java) { service.remove(userId = userId, friendId = "$friendId") }
    assertThrows(NotFoundException::class.java) { service.remove(userId = userId, friendId = "nonsense") }

    verify(exactly = 1) { repository.removeFriendship(userId = userId, friendId = friendId, at = now, today = today) }
  }
}

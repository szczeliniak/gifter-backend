package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.AddItemResult
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.GiftCounts
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.ItemChange
import pl.szczeliniak.gifter.core.domain.ListedItem
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.GiftRepository
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class WishlistServiceTest {
  private val now = Instant.parse("2026-12-21T10:00:00Z")
  private val userId = UUID.randomUUID()
  private val friendId = UUID.randomUUID()
  private val itemId = UUID.randomUUID()
  private val items = mockk<WishlistRepository>(relaxUnitFun = true)
  private val users = mockk<UserRepository>()
  private val friends = mockk<FriendRepository>()
  private val reservations = mockk<ReservationRepository>()
  private val gifts = mockk<GiftRepository>()
  private val today = LocalDate.parse("2026-12-21")
  private val service =
    WishlistService(
      items = items,
      users = users,
      friends = friends,
      reservations = reservations,
      gifts = gifts,
      ids = { itemId },
      clock = Clock.fixed(now, ZoneOffset.UTC),
    )
  private val wish =
    WishlistItem(
      id = itemId,
      ownerId = userId,
      authorId = userId,
      name = "Książka",
      description = "Zażółć",
      kind = WishlistItemKind.WISH,
      createdAt = now,
    )

  @Test
  fun `lists the own wishes`() {
    val request = PageRequest(limit = 5, offset = 10)
    val page = Page(items = listOf(wish), total = 11, request = request)
    every { items.wishesOf(ownerId = userId, request = request) } returns page

    assertEquals(page, service.myWishes(userId = userId, request = request))

    verify(exactly = 1) { items.wishesOf(ownerId = userId, request = request) }
  }

  @Test
  fun `shows the list of a friend with the suggestions`() {
    val friend = user(friendId)
    val suggestion = wish.copy(id = UUID.randomUUID(), ownerId = friendId, kind = WishlistItemKind.SUGGESTION)
    val theirs = wish.copy(ownerId = friendId, authorId = friendId)
    every { users.findById(friendId) } returns friend
    every { friends.areFriends(userId = userId, otherId = friendId) } returns true
    val request = PageRequest(limit = 2, offset = 4)
    every { items.itemsOf(ownerId = friendId, request = request) } returns
      Page(items = listOf(theirs, suggestion), total = 9, request = request)
    every { reservations.reservedItems(ownerId = friendId, today = today) } returns setOf(suggestion.id)
    every { gifts.countsOf(friendId) } returns GiftCounts(received = 4, given = 6)

    val list = service.friendList(userId = userId, ownerId = "$friendId", request = request)

    assertEquals(Person(id = friendId, name = "F", email = "f@example.com", color = Color.PINK, bio = ""), list.owner)
    assertEquals(
      Page(
        items = listOf(ListedItem(item = theirs, reserved = false), ListedItem(item = suggestion, reserved = true)),
        total = 9,
        request = request,
      ),
      list.items,
    )
    assertEquals(4, list.receivedCount)
    assertEquals(6, list.givenCount)
    verify(exactly = 1) { gifts.countsOf(friendId) }
    verify(exactly = 1) { items.itemsOf(ownerId = friendId, request = request) }
    verify(exactly = 1) { reservations.reservedItems(ownerId = friendId, today = today) }
    verify(exactly = 1) { friends.areFriends(userId = userId, otherId = friendId) }
  }

  @Test
  fun `refuses the own list, and answers the same 404 for a stranger's list and an unknown user`() {
    val stranger = UUID.randomUUID()
    val unknown = UUID.randomUUID()
    every { users.findById(stranger) } returns user(stranger)
    every { users.findById(unknown) } returns null
    every { friends.areFriends(userId = userId, otherId = stranger) } returns false

    assertThrows(ForbiddenException::class.java) {
      service.friendList(userId = userId, ownerId = "$userId", request = PageRequest(limit = 5, offset = 0))
    }
    val refused =
      listOf(stranger, unknown).map { id ->
        assertThrows(NotFoundException::class.java) {
          service.friendList(userId = userId, ownerId = "$id", request = PageRequest(limit = 5, offset = 0))
        }.message
      }
    assertEquals(listOf("Unknown user", "Unknown user"), refused)
    assertThrows(NotFoundException::class.java) {
      service.friendList(userId = userId, ownerId = "nonsense", request = PageRequest(limit = 5, offset = 0))
    }

    verify(exactly = 0) { items.itemsOf(ownerId = any(), request = any()) }
    verify(exactly = 1) { friends.areFriends(userId = userId, otherId = stranger) }
    verify(exactly = 0) { friends.areFriends(userId = userId, otherId = unknown) }
  }

  @Test
  fun `adds a wish to the own list, trimming the texts`() {
    every { items.add(wish) } returns AddItemResult.ADDED

    service.add(userId = userId, ownerId = "$userId", name = "  Książka ", description = " Zażółć\n", kind = WishlistItemKind.WISH)

    verify(exactly = 1) { items.add(wish) }
    verify(exactly = 0) { friends.areFriends(userId = any(), otherId = any()) }
  }

  @Test
  fun `adds a suggestion to the list of a friend, keeping the author`() {
    val suggestion = wish.copy(ownerId = friendId, kind = WishlistItemKind.SUGGESTION)
    every { items.addSuggestion(suggestion) } returns AddItemResult.ADDED

    service.add(userId = userId, ownerId = "$friendId", name = "Książka", description = "Zażółć", kind = WishlistItemKind.SUGGESTION)

    verify(exactly = 1) { items.addSuggestion(suggestion) }
    verify(exactly = 0) { users.findById(any()) }
    verify(exactly = 0) { items.add(any()) }
  }

  @Test
  fun `refuses what does not fit the kind of the item or the friendship`() {
    every { items.addSuggestion(wish.copy(ownerId = friendId, description = "", kind = WishlistItemKind.SUGGESTION)) } returns
      AddItemResult.NOT_FRIENDS
    val stranger = UUID.randomUUID()
    every { items.addSuggestion(wish.copy(ownerId = stranger, description = "", kind = WishlistItemKind.SUGGESTION)) } returns
      AddItemResult.NOT_FRIENDS

    fun add(
      owner: UUID,
      kind: WishlistItemKind,
    ) = service.add(userId = userId, ownerId = "$owner", name = "Książka", description = "", kind = kind)

    assertThrows(ForbiddenException::class.java) { add(owner = friendId, kind = WishlistItemKind.WISH) }
    assertThrows(ForbiddenException::class.java) { add(owner = userId, kind = WishlistItemKind.SUGGESTION) }
    val notFriend = assertThrows(NotFoundException::class.java) { add(owner = friendId, kind = WishlistItemKind.SUGGESTION) }
    val unknown = assertThrows(NotFoundException::class.java) { add(owner = stranger, kind = WishlistItemKind.SUGGESTION) }
    assertEquals(unknown.message, notFriend.message)
    assertThrows(NotFoundException::class.java) {
      service.add(userId = userId, ownerId = "x", name = "Książka", description = "", kind = WishlistItemKind.WISH)
    }

    verify(exactly = 0) { items.add(any()) }
    verify(exactly = 1) { items.addSuggestion(wish.copy(ownerId = friendId, description = "", kind = WishlistItemKind.SUGGESTION)) }
    verify(exactly = 1) { items.addSuggestion(wish.copy(ownerId = stranger, description = "", kind = WishlistItemKind.SUGGESTION)) }
    verify(exactly = 0) { users.findById(any()) }
  }

  @Test
  fun `refuses a wish or a suggestion when the list is full`() {
    val suggestion = wish.copy(ownerId = friendId, kind = WishlistItemKind.SUGGESTION)
    every { items.add(wish) } returns AddItemResult.FULL
    every { items.addSuggestion(suggestion) } returns AddItemResult.FULL

    assertThrows(ConflictException::class.java) {
      service.add(userId = userId, ownerId = "$userId", name = "Książka", description = "Zażółć", kind = WishlistItemKind.WISH)
    }
    assertThrows(ConflictException::class.java) {
      service.add(userId = userId, ownerId = "$friendId", name = "Książka", description = "Zażółć", kind = WishlistItemKind.SUGGESTION)
    }

    verify(exactly = 1) { items.add(wish) }
    verify(exactly = 1) { items.addSuggestion(suggestion) }
  }

  @Test
  fun `refuses invalid texts`() {
    listOf("" to "", "   " to "", "a\nb" to "", "a".repeat(101) to "", "Książka" to "a".repeat(501)).forEach { (name, description) ->
      assertThrows(InvalidInputException::class.java) {
        service.add(userId = userId, ownerId = "$userId", name = name, description = description, kind = WishlistItemKind.WISH)
      }
    }
    every { items.add(any()) } returns AddItemResult.ADDED
    service.add(
      userId = userId,
      ownerId = "$userId",
      name = "😀".repeat(100),
      description = "x\ny".repeat(100),
      kind = WishlistItemKind.WISH,
    )

    verify(exactly = 1) { items.add(any()) }
  }

  @Test
  fun `updates and deletes an item of the author`() {
    every { items.find(itemId) } returns wish
    every { items.update(id = itemId, name = "Nowa", description = "", today = today) } returns ItemChange.DONE
    every { items.delete(id = itemId, today = today) } returns ItemChange.DONE

    service.update(userId = userId, itemId = "$itemId", name = " Nowa ", description = "")
    service.delete(userId = userId, itemId = "$itemId")

    verify(exactly = 2) { items.find(itemId) }
    verify(exactly = 1) { items.update(id = itemId, name = "Nowa", description = "", today = today) }
    verify(exactly = 1) { items.delete(id = itemId, today = today) }
  }

  @Test
  fun `treats the items of others and unknown ones as unknown`() {
    val suggestionForMe = wish.copy(authorId = friendId, kind = WishlistItemKind.SUGGESTION)
    every { items.find(itemId) } returnsMany listOf(suggestionForMe, null, suggestionForMe, null)

    repeat(2) {
      assertThrows(NotFoundException::class.java) { service.update(userId = userId, itemId = "$itemId", name = "Nowa", description = "") }
      assertThrows(NotFoundException::class.java) { service.delete(userId = userId, itemId = "$itemId") }
    }
    assertThrows(NotFoundException::class.java) { service.delete(userId = userId, itemId = "nonsense") }

    verify(exactly = 4) { items.find(itemId) }
    verify(exactly = 0) { items.update(id = any(), name = any(), description = any(), today = any()) }
    verify(exactly = 0) { items.delete(id = any(), today = any()) }
  }

  @Test
  fun `refuses to change or delete a suggestion that is reserved`() {
    every { items.find(itemId) } returns wish
    every { items.update(id = itemId, name = "Nowa", description = "", today = today) } returns ItemChange.RESERVED
    every { items.delete(id = itemId, today = today) } returns ItemChange.RESERVED

    assertThrows(ConflictException::class.java) { service.update(userId = userId, itemId = "$itemId", name = "Nowa", description = "") }
    assertThrows(ConflictException::class.java) { service.delete(userId = userId, itemId = "$itemId") }

    verify(exactly = 1) { items.update(id = itemId, name = "Nowa", description = "", today = today) }
    verify(exactly = 1) { items.delete(id = itemId, today = today) }
  }

  @Test
  fun `reports an item that vanished meanwhile as unknown`() {
    every { items.find(itemId) } returns wish
    every { items.update(id = itemId, name = "Nowa", description = "", today = today) } returns ItemChange.GONE
    every { items.delete(id = itemId, today = today) } returns ItemChange.GONE

    assertThrows(NotFoundException::class.java) { service.update(userId = userId, itemId = "$itemId", name = "Nowa", description = "") }
    assertThrows(NotFoundException::class.java) { service.delete(userId = userId, itemId = "$itemId") }

    verify(exactly = 1) { items.update(id = itemId, name = "Nowa", description = "", today = today) }
    verify(exactly = 1) { items.delete(id = itemId, today = today) }
  }

  private fun user(id: UUID) =
    User(
      id = id,
      email = "f@example.com",
      name = "F",
      passwordHash = Secret("h"),
      color = Color.PINK,
      bio = "",
      verified = true,
      createdAt = now,
    )
}

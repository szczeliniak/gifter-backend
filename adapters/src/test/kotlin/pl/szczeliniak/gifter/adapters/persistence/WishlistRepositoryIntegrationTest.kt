package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.AddItemResult
import pl.szczeliniak.gifter.core.domain.ItemChange
import pl.szczeliniak.gifter.core.domain.Limits
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WishlistRepositoryIntegrationTest {
  private lateinit var database: Database
  private val items by lazy { JdbiWishlistRepository(database) }
  private val at = Instant.parse("2026-12-21T10:00:00Z")
  private val day = LocalDate.parse("2026-12-21")
  private val reservations by lazy { JdbiReservationRepository(database) }

  @BeforeAll
  fun open() {
    database = Database(TestDatabase.emptyConfig())
    database.migrate()
  }

  @AfterAll
  fun close() {
    database.close()
  }

  @Test
  fun `stores and finds an item`() {
    val owner = user()
    val item = wish(owner = owner, name = "Książka", description = "Zażółć 🎁")
    items.add(item)

    assertEquals(item, items.find(item.id))
    assertNull(items.find(UUID.randomUUID()))
  }

  @Test
  fun `lists the wishes of one owner, oldest first, without suggestions`() {
    val owner = user()
    val friend = user()
    val later = wish(owner = owner, name = "B").copy(createdAt = at.plusSeconds(10))
    val earlier = wish(owner = owner, name = "A")
    listOf(later, earlier, wish(owner = user(), name = "Other")).forEach(items::add)
    items.add(earlier.copy(id = UUID.randomUUID(), authorId = friend.id, kind = WishlistItemKind.SUGGESTION))

    assertEquals(listOf(earlier, later), items.wishesOf(ownerId = owner.id, request = EVERYTHING).items)
  }

  @Test
  fun `lists the wishes and the suggestions of one owner, oldest first`() {
    val owner = user()
    val friend = user()
    val wish = wish(owner = owner, name = "A")
    val suggestion =
      wish.copy(id = UUID.randomUUID(), authorId = friend.id, kind = WishlistItemKind.SUGGESTION, createdAt = at.plusSeconds(5))
    val other = wish(owner = friend, name = "Other")
    listOf(suggestion, wish, other).forEach(items::add)

    assertEquals(listOf(wish, suggestion), items.itemsOf(ownerId = owner.id, request = EVERYTHING).items)
    assertEquals(listOf(other), items.itemsOf(ownerId = friend.id, request = EVERYTHING).items)
  }

  @Test
  fun `pages the wishes and the items of an owner, and the total never counts what the page leaves out`() {
    val owner = user()
    val friend = user()
    val wishes = (0L..3L).map { wish(owner = owner, name = "W$it").copy(createdAt = at.plusSeconds(it * 2)) }
    val suggestions =
      (0L..1L).map {
        wish(owner = owner, name = "S$it").copy(
          authorId = friend.id,
          kind = WishlistItemKind.SUGGESTION,
          createdAt =
            at.plusSeconds(
              it * 2 + 1,
            ),
        )
      }
    (wishes + suggestions + wish(owner = user(), name = "Other")).forEach(items::add)

    fun wishPage(offset: Int) = items.wishesOf(ownerId = owner.id, request = PageRequest(limit = 3, offset = offset))

    fun itemPage(offset: Int) = items.itemsOf(ownerId = owner.id, request = PageRequest(limit = 4, offset = offset))

    assertEquals(wishes.take(3), wishPage(0).items)
    assertEquals(wishes.drop(3), wishPage(3).items)
    assertEquals(listOf(4, 4, 4), listOf(0, 3, 30).map { wishPage(it).total })
    assertEquals(emptyList<WishlistItem>(), wishPage(30).items)
    assertEquals(setOf(WishlistItemKind.WISH), (wishPage(0).items + wishPage(3).items).map { it.kind }.toSet())
    assertEquals(listOf("W0", "S0", "W1", "S1"), itemPage(0).items.map { it.name })
    assertEquals(listOf("W2", "W3"), itemPage(4).items.map { it.name })
    assertEquals(listOf(6, 6, 6), listOf(0, 4, 30).map { itemPage(it).total })
    assertEquals(
      Page(items = emptyList<WishlistItem>(), total = 0, request = PageRequest(limit = 4, offset = 0)),
      items.itemsOf(ownerId = UUID.randomUUID(), request = PageRequest(limit = 4, offset = 0)),
    )
  }

  @Test
  fun `counts the wishes of an owner and of each of their friends, without suggestions`() {
    val me = user()
    val ola = user()
    val ela = user()
    val stranger = user()
    val alone = user()
    listOf(ola, ela).forEach { befriend(me, it) }
    listOf(wish(ola, "a"), wish(ola, "b"), wish(ela, "c"), wish(stranger, "d"), wish(me, "e")).forEach(items::add)
    items.add(wish(ola, "s").copy(authorId = me.id, kind = WishlistItemKind.SUGGESTION))
    items.add(wish(me, "t").copy(authorId = ola.id, kind = WishlistItemKind.SUGGESTION))

    assertEquals(mapOf(ola.id to 2, ela.id to 1), items.wishCountsOfFriends(me.id))
    assertEquals(1, items.wishCount(me.id))
    assertEquals(2, items.wishCount(ola.id))
    assertEquals(0, items.wishCount(alone.id))
    assertEquals(emptyMap<UUID, Int>(), items.wishCountsOfFriends(alone.id))
  }

  private fun befriend(
    one: User,
    other: User,
  ) = database.befriend(one = one, other = other)

  @Test
  fun `adds a suggestion only for a friend of the owner`() {
    val owner = user()
    val friend = user()
    val stranger = user()
    befriend(owner, friend)
    val suggestion = wish(owner = owner, name = "Sugestia").copy(authorId = friend.id, kind = WishlistItemKind.SUGGESTION)
    val refused = suggestion.copy(id = UUID.randomUUID(), authorId = stranger.id)

    assertEquals(AddItemResult.ADDED, items.addSuggestion(suggestion))
    assertEquals(AddItemResult.NOT_FRIENDS, items.addSuggestion(refused))

    assertEquals(suggestion, items.find(suggestion.id))
    assertNull(items.find(refused.id))
  }

  @Test
  fun `refuses a suggestion for an owner who does not exist as for one who is not a friend`() {
    val author = user()
    val unknownOwner = UUID.randomUUID()
    val suggestion =
      wish(owner = author, name = "Sugestia").copy(ownerId = unknownOwner, authorId = author.id, kind = WishlistItemKind.SUGGESTION)

    assertEquals(AddItemResult.NOT_FRIENDS, items.addSuggestion(suggestion))

    assertNull(items.find(suggestion.id))
  }

  @Test
  fun `refuses a suggestion once the friendship has ended`() {
    val owner = user()
    val friend = user()
    befriend(owner, friend)
    val before = wish(owner = owner, name = "Przed").copy(authorId = friend.id, kind = WishlistItemKind.SUGGESTION)
    val after = before.copy(id = UUID.randomUUID(), name = "Po")
    assertEquals(AddItemResult.ADDED, items.addSuggestion(before))

    assertTrue(JdbiFriendRepository(database).removeFriendship(userId = owner.id, friendId = friend.id, at = at, today = day))

    assertEquals(AddItemResult.NOT_FRIENDS, items.addSuggestion(after))
    assertNull(items.find(before.id))
    assertNull(items.find(after.id))
  }

  @Test
  fun `updates and deletes an item once`() {
    val item = wish(owner = user(), name = "Stara")
    items.add(item)

    assertEquals(ItemChange.DONE, items.update(id = item.id, name = "Nowa", description = "Opis", today = day))
    assertEquals(item.copy(name = "Nowa", description = "Opis"), items.find(item.id))
    assertEquals(ItemChange.DONE, items.delete(id = item.id, today = day))
    assertEquals(ItemChange.GONE, items.delete(id = item.id, today = day))
    assertEquals(ItemChange.GONE, items.update(id = item.id, name = "x", description = "", today = day))
    assertNull(items.find(item.id))
  }

  @Test
  fun `leaves a suggestion with a live reservation as it is, and a reserved wish changeable`() {
    val owner = user()
    val friend = user()
    val wish = wish(owner = owner, name = "Życzenie")
    val suggestion = wish.copy(id = UUID.randomUUID(), authorId = friend.id, kind = WishlistItemKind.SUGGESTION)
    listOf(wish, suggestion).forEach(items::add)
    befriend(owner, friend)
    listOf(wish, suggestion).forEach {
      reservations.reserve(
        reservation =
          Reservation(
            id = UUID.randomUUID(),
            itemId = it.id,
            reserverId = friend.id,
            recipientId = owner.id,
            name = it.name,
            description = "",
            date = day,
            createdAt = at,
          ),
        today = day,
      )
    }

    assertEquals(ItemChange.RESERVED, items.update(id = suggestion.id, name = "Nowa", description = "", today = day))
    assertEquals(ItemChange.RESERVED, items.delete(id = suggestion.id, today = day))
    assertEquals(suggestion, items.find(suggestion.id))
    assertEquals(ItemChange.DONE, items.update(id = wish.id, name = "Nowa", description = "", today = day))
    assertEquals(ItemChange.DONE, items.delete(id = wish.id, today = day))
    assertEquals(ItemChange.DONE, items.update(id = suggestion.id, name = "Nowa", description = "", today = day.plusDays(4)))
  }

  @Test
  fun `keeps to the most wishes and suggestions a list may have, also when many are added at once`() {
    val limited = JdbiWishlistRepository(database = database, limits = Limits(wishes = 3, suggestionsPerList = 2))
    val owner = user()
    val friend = user()
    val second = user()
    befriend(owner, friend)
    befriend(owner, second)

    fun wishOf(who: User) = wish(owner = who, name = "W")

    fun suggestion(author: User) = wish(owner = owner, name = "S").copy(authorId = author.id, kind = WishlistItemKind.SUGGESTION)

    assertEquals(List(3) { AddItemResult.ADDED }, List(3) { limited.add(wishOf(owner)) })
    assertEquals(AddItemResult.FULL, limited.add(wishOf(owner)))
    assertEquals(AddItemResult.ADDED, limited.addSuggestion(suggestion(friend)))
    assertEquals(AddItemResult.ADDED, limited.addSuggestion(suggestion(second)))
    assertEquals(AddItemResult.FULL, limited.addSuggestion(suggestion(friend)))
    assertEquals(AddItemResult.ADDED, limited.add(wishOf(friend)))
    assertEquals(3, limited.wishCount(owner.id))
    assertEquals(5, limited.itemsOf(ownerId = owner.id, request = EVERYTHING).total)

    val racer = user()
    val executor = Executors.newFixedThreadPool(8)
    val results = executor.invokeAll(List(8) { Callable { limited.add(wishOf(racer)) } }).map { it.get() }
    executor.close()

    assertEquals(3, results.count { it == AddItemResult.ADDED })
    assertEquals(5, results.count { it == AddItemResult.FULL })
    assertEquals(3, limited.wishCount(racer.id))
  }

  @Test
  fun `keeps to the most suggestions when friends add them at once`() {
    val limited = JdbiWishlistRepository(database = database, limits = Limits(suggestionsPerList = 2))
    val owner = user()
    val authors = List(6) { user().also { author -> befriend(owner, author) } }
    val executor = Executors.newFixedThreadPool(6)

    val results =
      executor
        .invokeAll(
          authors.map { author ->
            Callable {
              limited.addSuggestion(
                wish(owner = owner, name = "S").copy(authorId = author.id, kind = WishlistItemKind.SUGGESTION),
              )
            }
          },
        ).map { it.get() }
    executor.close()

    assertEquals(2, results.count { it == AddItemResult.ADDED })
    assertEquals(4, results.count { it == AddItemResult.FULL })
    assertEquals(2, limited.itemsOf(ownerId = owner.id, request = EVERYTHING).total)
  }

  @Test
  fun `refuses a suggestion for oneself and a wish added by somebody else`() {
    val owner = user()
    val item = wish(owner = owner, name = "Stara")
    items.add(item)

    assertThrows(RuntimeException::class.java) {
      items.add(item.copy(id = UUID.randomUUID(), kind = WishlistItemKind.SUGGESTION))
    }
    assertThrows(RuntimeException::class.java) { items.add(item.copy(id = UUID.randomUUID(), authorId = user().id)) }
  }

  private fun wish(
    owner: User,
    name: String,
    description: String = "",
  ) = WishlistItem(
    id = UUID.randomUUID(),
    ownerId = owner.id,
    authorId = owner.id,
    name = name,
    description = description,
    kind = WishlistItemKind.WISH,
    createdAt = at,
  )

  private fun user() = database.addUser()
}

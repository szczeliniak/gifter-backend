package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.GiftCounts
import pl.szczeliniak.gifter.core.domain.GiftDirection
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GiftRepositoryIntegrationTest {
  private lateinit var database: Database
  private val items by lazy { JdbiWishlistRepository(database) }
  private val reservations by lazy { JdbiReservationRepository(database) }
  private val gifts by lazy { JdbiGiftRepository(database) }
  private val at = Instant.parse("2026-12-21T10:00:00Z")
  private val day = LocalDate.parse("2026-12-21")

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
  fun `turns a reservation into a gift for both people, and removes the item and the reservation`() {
    val owner = user("Ola")
    val giver = user("Ala")
    val (item, reservation) = reserved(owner = owner, giver = giver, date = day)

    val giftId = UUID.randomUUID()
    assertTrue(reservations.confirm(id = reservation.id, giftId = giftId, at = at, today = day))

    val created =
      database.jdbi.withHandle<Instant, RuntimeException> {
        it
          .createQuery("SELECT created_at FROM gifts WHERE id = :id")
          .bind("id", giftId)
          .map { rows, _ -> rows.getObject("created_at", java.time.OffsetDateTime::class.java).toInstant() }
          .one()
      }
    assertEquals(at, created)
    assertEquals(null, items.find(item.id))
    assertEquals(null, reservations.find(reservation.id))
    assertEquals(
      emptyList<Any>(),
      reservations.reservationsOf(userId = giver.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING).items,
    )
    assertEquals(emptySet<UUID>(), reservations.reservedItems(ownerId = owner.id, today = day))
    val given = gifts.giftsOf(userId = giver.id, request = EVERYTHING).items.single()
    val received = gifts.giftsOf(userId = owner.id, request = EVERYTHING).items.single()
    assertEquals(Gift(given.id, GiftDirection.GIVEN, "Ola", "Książka", "Zażółć 🎁", day), given)
    assertEquals(Gift(given.id, GiftDirection.RECEIVED, "Ala", "Książka", "Zażółć 🎁", day), received)
    assertEquals(GiftCounts(received = 0, given = 1), gifts.countsOf(giver.id))
    assertEquals(GiftCounts(received = 1, given = 0), gifts.countsOf(owner.id))
  }

  @Test
  fun `confirms from the handover date through the third day after it, dating the gift the day of the confirmation`() {
    val owner = user("Ola")
    val giver = user("Ala")
    val (_, reservation) = reserved(owner = owner, giver = giver, date = day.plusDays(5))

    assertFalse(reservations.confirm(id = reservation.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day.plusDays(4)))
    assertFalse(reservations.confirm(id = reservation.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day.plusDays(9)))
    assertEquals(emptyList<Gift>(), gifts.giftsOf(userId = giver.id, request = EVERYTHING).items)
    assertTrue(reservations.confirm(id = reservation.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day.plusDays(8)))

    assertEquals(
      day.plusDays(8),
      gifts
        .giftsOf(userId = giver.id, request = EVERYTHING)
        .items
        .single()
        .date,
    )
  }

  @Test
  fun `does not confirm a cancelled reservation, and confirms a reservation of a deleted item`() {
    val owner = user("Ola")
    val giver = user("Ala")
    val (_, cancelled) = reserved(owner = owner, giver = giver, date = day)
    val (deleted, kept) = reserved(owner = owner, giver = giver, date = day)
    reservations.cancel(id = cancelled.id, at = at, today = day)
    items.delete(id = deleted.id, today = day)

    assertFalse(reservations.confirm(id = cancelled.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day))
    assertTrue(reservations.confirm(id = kept.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day))
    assertFalse(reservations.confirm(id = UUID.randomUUID(), giftId = UUID.randomUUID(), at = Instant.now(), today = day))

    assertEquals(1, gifts.giftsOf(userId = giver.id, request = EVERYTHING).items.size)
  }

  @Test
  fun `lets only one of several equal confirmations through`() {
    val owner = user("Ola")
    val giver = user("Ala")
    val (_, reservation) = reserved(owner = owner, giver = giver, date = day)
    val executor = Executors.newFixedThreadPool(4)

    val results =
      executor
        .invokeAll(
          List(4) { Callable { reservations.confirm(id = reservation.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day) } },
        ).map { it.get() }
    executor.close()

    assertEquals(1, results.count { it })
    assertEquals(1, gifts.giftsOf(userId = giver.id, request = EVERYTHING).items.size)
  }

  @Test
  fun `lists the newest gifts first, and keeps the counts and the gift when the other account is gone`() {
    val owner = user("Ola")
    val giver = user("Ala")
    val first = reserved(owner = owner, giver = giver, date = day.minusDays(1)).second
    val second = reserved(owner = owner, giver = giver, date = day).second
    reservations.confirm(id = first.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day.minusDays(1))
    reservations.confirm(id = second.id, giftId = UUID.randomUUID(), at = Instant.now(), today = day)

    assertEquals(listOf(day, day.minusDays(1)), gifts.giftsOf(userId = owner.id, request = EVERYTHING).items.map { it.date })

    database.jdbi.useHandle<RuntimeException> { it.createUpdate("DELETE FROM users WHERE id = :id").bind("id", giver.id).execute() }

    assertEquals(listOf(null, null), gifts.giftsOf(userId = owner.id, request = EVERYTHING).items.map { it.otherPersonName })
    assertEquals(GiftCounts(received = 2, given = 0), gifts.countsOf(owner.id))
  }

  @Test
  fun `pages the gifts, newest first, with the number of all of them`() {
    val owner = user("Ola")
    val giver = user("Ala")
    val days = (0L..4L).map { day.minusDays(it) }
    days.forEach {
      val reservation = reserved(owner = owner, giver = giver, date = it).second
      reservations.confirm(id = reservation.id, giftId = UUID.randomUUID(), at = Instant.now(), today = it)
    }

    fun page(
      limit: Int,
      offset: Int,
    ) = gifts.giftsOf(userId = owner.id, request = PageRequest(limit = limit, offset = offset))

    assertEquals(days.take(2), page(limit = 2, offset = 0).items.map { it.date })
    assertEquals(days.drop(2).take(2), page(limit = 2, offset = 2).items.map { it.date })
    assertEquals(days.drop(4), page(limit = 2, offset = 4).items.map { it.date })
    assertEquals(
      listOf(5, 5, 5),
      listOf(page(limit = 2, offset = 0), page(limit = 2, offset = 4), page(limit = 2, offset = 40)).map {
        it.total
      },
    )
    assertEquals(emptyList<Gift>(), page(limit = 2, offset = 40).items)
    assertEquals(
      Page(items = emptyList<Gift>(), total = 0, request = PageRequest(limit = 2, offset = 0)),
      gifts.giftsOf(userId = UUID.randomUUID(), request = PageRequest(limit = 2, offset = 0)),
    )
  }

  private fun reserved(
    owner: User,
    giver: User,
    date: LocalDate,
  ): Pair<WishlistItem, Reservation> {
    val item =
      WishlistItem(
        id = UUID.randomUUID(),
        ownerId = owner.id,
        authorId = owner.id,
        name = "Książka",
        description = "Zażółć 🎁",
        kind = WishlistItemKind.WISH,
        createdAt = at,
      )
    items.add(item)
    database.befriend(one = giver, other = owner)
    val reservation =
      Reservation(
        id = UUID.randomUUID(),
        itemId = item.id,
        reserverId = giver.id,
        recipientId = owner.id,
        name = item.name,
        description = item.description,
        date = date,
        createdAt = at,
      )
    reservations.reserve(reservation = reservation, today = day.minusDays(30))
    return item to reservation
  }

  private fun user(name: String) = database.addUser(name = name)
}

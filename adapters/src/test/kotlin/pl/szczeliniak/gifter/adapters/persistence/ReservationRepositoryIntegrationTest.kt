package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Limits
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReservationRecord
import pl.szczeliniak.gifter.core.domain.ReservationStatus
import pl.szczeliniak.gifter.core.domain.ReserveResult
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.domain.reservationStatus
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReservationRepositoryIntegrationTest {
  private lateinit var database: Database
  private val users by lazy { JdbiUserRepository(database) }
  private val items by lazy { JdbiWishlistRepository(database) }
  private val reservations by lazy { JdbiReservationRepository(database) }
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
  fun `stores a reservation with the name and description of the item, and finds it`() {
    val (owner, item) = itemOfNewOwner()
    val reservation = reservation(item = item, reserver = user(), date = day.plusDays(2))

    assertEquals(ReserveResult.RESERVED, reservations.reserve(reservation = reservation, today = day))

    assertEquals(reservation, reservations.find(reservation.id))
    assertEquals(setOf(item.id), reservations.reservedItems(ownerId = owner.id, today = day))
    assertNull(reservations.find(UUID.randomUUID()))
  }

  @Test
  fun `refuses a second live reservation, and an item that is gone`() {
    val (_, item) = itemOfNewOwner()
    val first = reservation(item = item, reserver = user(), date = day)
    val gone = first.copy(id = UUID.randomUUID(), itemId = UUID.randomUUID())

    assertEquals(ReserveResult.RESERVED, reservations.reserve(reservation = first, today = day))
    assertEquals(
      ReserveResult.TAKEN,
      reservations.reserve(reservation = reservation(item = item, reserver = user(), date = day), today = day),
    )
    assertEquals(ReserveResult.GONE, reservations.reserve(reservation = gone, today = day))
    assertNull(reservations.find(gone.id))
  }

  @Test
  fun `refuses a reservation between people who are not friends`() {
    val (owner, item) = itemOfNewOwner()
    val stranger = user()
    val attempt = reservation(item = item, reserver = stranger, date = day)
    JdbiFriendRepository(database).removeFriendship(userId = owner.id, friendId = stranger.id, at = at, today = day)

    assertEquals(ReserveResult.GONE, reservations.reserve(reservation = attempt, today = day))

    assertNull(reservations.find(attempt.id))
    assertEquals(emptySet<UUID>(), reservations.reservedItems(ownerId = owner.id, today = day))
  }

  @Test
  fun `keeps a reservation live through the three days after its date, and frees the item on the fourth`() {
    val (owner, item) = itemOfNewOwner()
    val date = day.plusDays(5)
    val first = reservation(item = item, reserver = user(), date = date)
    reservations.reserve(reservation = first, today = day)

    (0L..3L).forEach {
      assertEquals(setOf(item.id), reservations.reservedItems(ownerId = owner.id, today = date.plusDays(it)), "D+$it")
    }
    assertEquals(emptySet<UUID>(), reservations.reservedItems(ownerId = owner.id, today = date.plusDays(4)))
    val second = reservation(item = item, reserver = user(), date = date.plusDays(10))
    assertEquals(ReserveResult.TAKEN, reservations.reserve(reservation = second, today = date.plusDays(3)))
    assertEquals(ReserveResult.RESERVED, reservations.reserve(reservation = second, today = date.plusDays(4)))
  }

  @Test
  fun `lets only one of many attempts at one item succeed`() {
    val (_, item) = itemOfNewOwner()
    val attempts = List(8) { reservation(item = item, reserver = user(), date = day) }
    val executor = Executors.newFixedThreadPool(attempts.size)

    val results =
      executor
        .invokeAll(attempts.map { attempt -> Callable { reservations.reserve(reservation = attempt, today = day) } })
        .map { it.get() }
    executor.close()

    assertEquals(1, results.count { it == ReserveResult.RESERVED })
    assertEquals(attempts.size - 1, results.count { it == ReserveResult.TAKEN })
    assertEquals(1, attempts.count { reservations.find(it.id) != null })
  }

  @Test
  fun `changes the date only while the reservation is live and its item exists`() {
    val (_, item) = itemOfNewOwner()
    val reservation = reservation(item = item, reserver = user(), date = day)
    reservations.reserve(reservation = reservation, today = day)

    assertTrue(reservations.changeDate(id = reservation.id, date = day.plusDays(30), today = day))
    assertEquals(day.plusDays(30), reservations.find(reservation.id)?.date)
    assertFalse(reservations.changeDate(id = reservation.id, date = day.plusDays(40), today = day.plusDays(34)))
    assertTrue(reservations.changeDate(id = reservation.id, date = day.plusDays(40), today = day.plusDays(33)))
    assertEquals(day.plusDays(40), reservations.find(reservation.id)?.date)

    items.delete(id = item.id, today = day)
    assertFalse(reservations.changeDate(id = reservation.id, date = day.plusDays(41), today = day))
    assertEquals(reservation.copy(date = day.plusDays(40)), reservations.find(reservation.id))
  }

  @Test
  fun `cancels once, and frees the item`() {
    val (owner, item) = itemOfNewOwner()
    val reservation = reservation(item = item, reserver = user(), date = day)
    reservations.reserve(reservation = reservation, today = day)

    assertTrue(reservations.cancel(id = reservation.id, at = at, today = day))
    assertFalse(reservations.cancel(id = reservation.id, at = at, today = day))
    assertFalse(reservations.changeDate(id = reservation.id, date = day.plusDays(1), today = day))
    assertEquals(emptySet<UUID>(), reservations.reservedItems(ownerId = owner.id, today = day))
    assertEquals(
      ReserveResult.RESERVED,
      reservations.reserve(reservation = reservation(item = item, reserver = user(), date = day), today = day),
    )
  }

  @Test
  fun `cannot cancel an expired reservation, and keeps a reservation of a deleted item`() {
    val (_, item) = itemOfNewOwner()
    val reservation = reservation(item = item, reserver = user(), date = day)
    reservations.reserve(reservation = reservation, today = day)

    assertFalse(reservations.cancel(id = reservation.id, at = at, today = day.plusDays(4)))
    items.delete(id = item.id, today = day)

    assertEquals(reservation, reservations.find(reservation.id))
    assertTrue(reservations.cancel(id = reservation.id, at = at, today = day))
  }

  @Test
  fun `lists the reservations of one person by date, with the recipient and what became of the item`() {
    val (owner, item) = itemOfNewOwner()
    val (_, other) = itemOfNewOwner()
    val reserver = user()
    val later = reservation(item = item, reserver = reserver, date = day.plusDays(9))
    val sooner = reservation(item = other, reserver = reserver, date = day.plusDays(2))
    val foreign = reservation(item = item, reserver = user(), date = day)
    listOf(later, sooner).forEach { reservations.reserve(reservation = it, today = day) }
    reservations.cancel(id = sooner.id, at = at, today = day)
    items.delete(id = other.id, today = day)

    val listed = reservations.reservationsOf(userId = reserver.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING).items

    assertEquals(listOf(sooner, later), listed.map { it.reservation })
    assertEquals(listOf(true, false), listed.map { it.cancelled })
    assertEquals(listOf(false, true), listed.map { it.itemExists })
    assertEquals(listOf("Ala", "Ala"), listed.map { it.recipientName })
    assertEquals(listOf(Color.SAGE, Color.SAGE), listed.map { it.recipientColor })
    assertEquals(
      emptyList<Reservation>(),
      reservations.reservationsOf(userId = owner.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING).items.map {
        it.reservation
      } -
        foreign,
    )
  }

  @Test
  fun `filters in the database by the same states as the status of a reservation, on every day around the date`() {
    val reserver = user()
    val handover = day.plusDays(5)
    val dates = listOf(handover, handover.plusDays(1), handover.plusDays(3), handover.plusDays(4), day.plusDays(60))
    val made =
      dates.map {
        val (_, item) = itemOfNewOwner()
        reservation(item = item, reserver = reserver, date = it).also { reservation ->
          reservations.reserve(reservation = reservation, today = day)
        }
      }
    val cancelled = made.last()
    reservations.cancel(id = cancelled.id, at = at, today = day)

    (0L..70L).forEach { offset ->
      val today = day.plusDays(offset)
      val expected =
        made.groupBy({ reservationStatus(date = it.date, cancelled = it.id == cancelled.id, today = today) }, { it.id })

      fun ids(filter: ReservationFilter) =
        reservations
          .reservationsOf(userId = reserver.id, filter = filter, today = today, request = EVERYTHING)
          .items
          .map { it.reservation.id }
          .toSet()

      val live = listOf(ReservationStatus.ACTIVE, ReservationStatus.PENDING).flatMap { expected[it].orEmpty() }.toSet()
      assertEquals(live, ids(ReservationFilter.ACTIVE), "ACTIVE on $today")
      assertEquals(expected[ReservationStatus.EXPIRED].orEmpty().toSet(), ids(ReservationFilter.EXPIRED), "EXPIRED on $today")
      assertEquals(expected[ReservationStatus.CANCELLED].orEmpty().toSet(), ids(ReservationFilter.CANCELLED), "CANCELLED on $today")
      assertEquals(made.map { it.id }.toSet(), ids(ReservationFilter.ALL), "ALL on $today")
    }
  }

  @Test
  fun `pages the reservations of a filter, with the number of all that match`() {
    val reserver = user()
    val made =
      (1L..5L).map {
        val (_, item) = itemOfNewOwner()
        reservation(item = item, reserver = reserver, date = day.plusDays(it)).also { reservation ->
          reservations.reserve(reservation = reservation, today = day)
        }
      }
    reservations.cancel(id = made[0].id, at = at, today = day)

    fun page(
      filter: ReservationFilter,
      offset: Int,
    ) = reservations.reservationsOf(userId = reserver.id, filter = filter, today = day, request = PageRequest(limit = 2, offset = offset))

    assertEquals(made.drop(1).take(2).map { it.id }, page(filter = ReservationFilter.ACTIVE, offset = 0).items.map { it.reservation.id })
    assertEquals(made.drop(4).map { it.id }, page(filter = ReservationFilter.ACTIVE, offset = 3).items.map { it.reservation.id })
    assertEquals(listOf(4, 4), listOf(0, 3).map { page(filter = ReservationFilter.ACTIVE, offset = it).total })
    assertEquals(
      Page(items = emptyList<ReservationRecord>(), total = 4, request = PageRequest(limit = 2, offset = 20)),
      page(filter = ReservationFilter.ACTIVE, offset = 20),
    )
    assertEquals(1, page(filter = ReservationFilter.CANCELLED, offset = 0).total)
    assertEquals(0, page(filter = ReservationFilter.EXPIRED, offset = 0).total)
  }

  @Test
  fun `answers that the item is gone when the database refuses the insert for a reference that vanished meanwhile`() {
    val own = Database(TestDatabase.emptyConfig()).also { it.migrate() }
    own.use {
      raiseOnInsert(database = own, state = "23503")
      val repository = JdbiReservationRepository(own)
      val owner = own.addUser()
      val reserver = own.addUser()
      own.befriend(one = reserver, other = owner)
      val item = itemOf(owner = owner, database = own)

      val result = repository.reserve(reservation = reservationOf(item = item, reserver = reserver), today = day)

      assertEquals(ReserveResult.GONE, result)
      assertEquals(
        emptyList<ReservationRecord>(),
        repository.reservationsOf(userId = reserver.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING).items,
      )
    }
  }

  @Test
  fun `answers that the item is gone when the reference vanishes on the last try after two deadlocks`() {
    val own = Database(TestDatabase.emptyConfig()).also { it.migrate() }
    own.use {
      val repository = JdbiReservationRepository(own)
      val owner = own.addUser()
      val reserver = own.addUser()
      own.befriend(one = reserver, other = owner)
      val item = itemOf(owner = owner, database = own)
      raiseOnInsert(database = own, state = "23503", times = 1, deadlocksFirst = 2)

      val result = repository.reserve(reservation = reservationOf(item = item, reserver = reserver), today = day)

      assertEquals(ReserveResult.GONE, result)
      assertEquals(0, repository.liveCount(userId = reserver.id, today = day))
    }
  }

  @Test
  fun `tries again once when the database ends the transaction because of a deadlock, but not forever`() {
    val own = Database(TestDatabase.emptyConfig()).also { it.migrate() }
    own.use {
      val repository = JdbiReservationRepository(own)
      val owner = own.addUser()
      val reserver = own.addUser()
      own.befriend(one = reserver, other = owner)
      val item = itemOf(owner = owner, database = own)
      raiseOnInsert(database = own, state = "40P01", times = 1)

      assertEquals(ReserveResult.RESERVED, repository.reserve(reservation = reservationOf(item = item, reserver = reserver), today = day))

      raiseOnInsert(database = own, state = "40P01", times = 100)
      val other = itemOf(owner = owner, database = own)
      assertThrows(RuntimeException::class.java) {
        repository.reserve(reservation = reservationOf(item = other, reserver = reserver), today = day)
      }
      assertEquals(1, repository.liveCount(userId = reserver.id, today = day))
    }
  }

  @Test
  fun `never fails when the recipient is deleted while the item is reserved`() {
    val own = Database(TestDatabase.emptyConfig()).also { it.migrate() }
    own.use {
      val repository = JdbiReservationRepository(own)
      val outcomes = mutableListOf<Any>()
      repeat(30) {
        val owner = own.addUser()
        val reserver = own.addUser()
        own.befriend(one = reserver, other = owner)
        val item = itemOf(owner = owner, database = own)
        val reservation = reservationOf(item = item, reserver = reserver)
        val start = java.util.concurrent.CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        val reserving =
          executor.submit(
            Callable {
              start.await()
              runCatching { repository.reserve(reservation = reservation, today = day) }
            },
          )
        val deleting =
          executor.submit(
            Callable {
              start.await()
              runCatching {
                own.jdbi.useHandle<RuntimeException> { h ->
                  h.createUpdate("DELETE FROM users WHERE id = :id").bind("id", owner.id).execute()
                }
              }
            },
          )
        start.countDown()
        outcomes += reserving.get()
        outcomes += deleting.get()
        executor.close()
      }

      val failures = outcomes.filterIsInstance<Result<*>>().mapNotNull { it.exceptionOrNull() }
      assertEquals(emptyList<Throwable>(), failures)
      assertTrue(
        outcomes.filterIsInstance<Result<*>>().mapNotNull { it.getOrNull() }.filterIsInstance<ReserveResult>().all {
          it ==
            ReserveResult.RESERVED ||
            it == ReserveResult.GONE
        },
      )
    }
  }

  @Test
  fun `keeps to the most live reservations a person may have, also when many are made at once`() {
    val limited = JdbiReservationRepository(database = database, limits = Limits(liveReservations = 3))
    val reserver = user()

    fun attempt(date: LocalDate = day) = reservation(item = itemOfNewOwner().second, reserver = reserver, date = date)

    val first = List(3) { attempt() }
    assertEquals(List(3) { ReserveResult.RESERVED }, first.map { limited.reserve(reservation = it, today = day) })
    assertEquals(ReserveResult.FULL, limited.reserve(reservation = attempt(), today = day))
    assertTrue(limited.cancel(id = first[0].id, at = at, today = day))
    assertEquals(ReserveResult.RESERVED, limited.reserve(reservation = attempt(), today = day))
    assertEquals(ReserveResult.RESERVED, limited.reserve(reservation = attempt(), today = day.plusDays(4)))
    assertEquals(
      ReserveResult.RESERVED,
      limited.reserve(reservation = reservation(item = itemOfNewOwner().second, reserver = user(), date = day), today = day),
    )
    val taken = first[1]
    assertEquals(
      ReserveResult.TAKEN,
      limited.reserve(reservation = taken.copy(id = UUID.randomUUID(), reserverId = reserver.id), today = day),
    )

    val racer = user()
    val racing = List(8) { reservation(item = itemOfNewOwner().second, reserver = racer, date = day) }
    val executor = Executors.newFixedThreadPool(8)
    val results = executor.invokeAll(racing.map { r -> Callable { limited.reserve(reservation = r, today = day) } }).map { it.get() }
    executor.close()

    assertEquals(3, results.count { it == ReserveResult.RESERVED })
    assertEquals(5, results.count { it == ReserveResult.FULL })
    assertEquals(3, limited.liveCount(userId = racer.id, today = day))
  }

  @Test
  fun `counts the live reservations of one person, also of deleted items`() {
    val (_, first) = itemOfNewOwner()
    val (_, second) = itemOfNewOwner()
    val (_, third) = itemOfNewOwner()
    val reserver = user()
    val live = reservation(item = first, reserver = reserver, date = day)
    val deleted = reservation(item = second, reserver = reserver, date = day.plusDays(2))
    val cancelled = reservation(item = third, reserver = reserver, date = day)
    listOf(live, deleted, cancelled).forEach { reservations.reserve(reservation = it, today = day) }
    reservations.cancel(id = cancelled.id, at = at, today = day)
    items.delete(id = second.id, today = day)
    reservations.reserve(reservation = reservation(item = first, reserver = user(), date = day), today = day)

    assertEquals(2, reservations.liveCount(userId = reserver.id, today = day))
    assertEquals(2, reservations.liveCount(userId = reserver.id, today = day.plusDays(3)))
    assertEquals(1, reservations.liveCount(userId = reserver.id, today = day.plusDays(4)))
    assertEquals(0, reservations.liveCount(userId = reserver.id, today = day.plusDays(6)))
    assertEquals(0, reservations.liveCount(userId = user().id, today = day))
  }

  private fun raiseOnInsert(
    database: Database,
    state: String,
    times: Int = Int.MAX_VALUE,
    deadlocksFirst: Int = 0,
  ) {
    database.jdbi.useHandle<RuntimeException> {
      it.execute("DROP SEQUENCE IF EXISTS raised")
      it.execute("CREATE SEQUENCE raised")
      it.execute("DROP TRIGGER IF EXISTS raise_on_insert ON reservations")
      it.execute(
        """
        CREATE OR REPLACE FUNCTION raise_on_insert() RETURNS trigger AS $$
        DECLARE
          raised_so_far bigint := nextval('raised');
        BEGIN
          IF raised_so_far <= $deadlocksFirst THEN
            RAISE EXCEPTION 'raised' USING ERRCODE = '40P01';
          ELSIF raised_so_far <= ${deadlocksFirst.toLong() + times} THEN
            RAISE EXCEPTION 'raised' USING ERRCODE = '$state';
          END IF;
          RETURN NEW;
        END $$ LANGUAGE plpgsql
        """.trimIndent(),
      )
      it.execute("CREATE TRIGGER raise_on_insert BEFORE INSERT ON reservations FOR EACH ROW EXECUTE FUNCTION raise_on_insert()")
    }
  }

  private fun itemOf(
    owner: User,
    database: Database,
  ): WishlistItem {
    val item =
      WishlistItem(
        id = UUID.randomUUID(),
        ownerId = owner.id,
        authorId = owner.id,
        name = "Książka",
        description = "",
        kind = WishlistItemKind.WISH,
        createdAt = at,
      )
    JdbiWishlistRepository(database).add(item)
    return item
  }

  private fun reservationOf(
    item: WishlistItem,
    reserver: User,
  ) = Reservation(
    id = UUID.randomUUID(),
    itemId = item.id,
    reserverId = reserver.id,
    recipientId = item.ownerId,
    name = item.name,
    description = item.description,
    date = day,
    createdAt = at,
  )

  private fun reservation(
    item: WishlistItem,
    reserver: User,
    date: LocalDate,
  ): Reservation {
    befriend(reserver = reserver, ownerId = item.ownerId)
    return Reservation(
      id = UUID.randomUUID(),
      itemId = item.id,
      reserverId = reserver.id,
      recipientId = item.ownerId,
      name = item.name,
      description = item.description,
      date = date,
      createdAt = at,
    )
  }

  private fun befriend(
    reserver: User,
    ownerId: UUID,
  ) = database.befriend(one = reserver, other = checkNotNull(users.findById(ownerId)))

  private fun itemOfNewOwner(): Pair<User, WishlistItem> {
    val owner = user()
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
    return owner to item
  }

  private fun user() = database.addUser()
}

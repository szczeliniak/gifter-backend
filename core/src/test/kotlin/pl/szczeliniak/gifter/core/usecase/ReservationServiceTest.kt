package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReservationRecord
import pl.szczeliniak.gifter.core.domain.ReservationStatus
import pl.szczeliniak.gifter.core.domain.ReserveResult
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class ReservationServiceTest {
  private val now = Instant.parse("2026-12-20T23:30:00Z")
  private val today = LocalDate.parse("2026-12-21")
  private val userId = UUID.randomUUID()
  private val ownerId = UUID.randomUUID()
  private val itemId = UUID.randomUUID()
  private val reservationId = UUID.randomUUID()
  private val items = mockk<WishlistRepository>()
  private val reservations = mockk<ReservationRepository>()
  private val service =
    ReservationService(
      reservations = reservations,
      items = items,
      ids = { reservationId },
      clock = Clock.fixed(now, ZoneOffset.UTC),
    )
  private val item =
    WishlistItem(
      id = itemId,
      ownerId = ownerId,
      authorId = ownerId,
      name = "Książka",
      description = "Zażółć",
      kind = WishlistItemKind.WISH,
      createdAt = now,
    )
  private val stored =
    Reservation(
      id = reservationId,
      itemId = itemId,
      reserverId = userId,
      recipientId = ownerId,
      name = "Książka",
      description = "Zażółć",
      date = today,
      createdAt = now,
    )

  @Test
  fun `reserves an item of a friend, keeping its name and description`() {
    every { items.find(itemId) } returns item
    every { reservations.reserve(reservation = stored.copy(date = today.plusDays(10)), today = today) } returns ReserveResult.RESERVED

    service.reserve(userId = userId, itemId = "$itemId", date = "2026-12-31")

    verify(exactly = 1) { items.find(itemId) }
    verify(exactly = 1) { reservations.reserve(reservation = stored.copy(date = today.plusDays(10)), today = today) }
  }

  private val lastSecond = Instant.parse("2026-12-21T22:59:59Z")
  private val afterMidnight = Instant.parse("2026-12-21T23:00:01Z")

  private fun serviceAcrossMidnight() =
    ReservationService(
      reservations = reservations,
      items = items,
      ids = { reservationId },
      clock = JumpingClock(before = lastSecond, after = afterMidnight),
    )

  @Test
  fun `reads the day once for a reservation, so the date check and the write agree across midnight`() {
    every { items.find(itemId) } returns item
    every { reservations.reserve(reservation = any(), today = any()) } returns ReserveResult.RESERVED

    serviceAcrossMidnight().reserve(userId = userId, itemId = "$itemId", date = "2026-12-21")

    verify(exactly = 1) { reservations.reserve(reservation = stored.copy(createdAt = afterMidnight), today = today) }
  }

  @Test
  fun `reads the day once for changing the date, confirming and cancelling across midnight`() {
    every { reservations.find(reservationId) } returns stored
    every { reservations.changeDate(id = any(), date = any(), today = any()) } returns true
    every { reservations.confirm(id = any(), giftId = any(), at = any(), today = any()) } returns true
    every { reservations.cancel(id = any(), at = any(), today = any()) } returns true

    serviceAcrossMidnight().changeDate(userId = userId, itemId = "$itemId", reservationId = "$reservationId", date = "2026-12-21")
    serviceAcrossMidnight().confirm(userId = userId, itemId = "$itemId", reservationId = "$reservationId")
    serviceAcrossMidnight().cancel(userId = userId, itemId = "$itemId", reservationId = "$reservationId")

    verify(exactly = 1) { reservations.changeDate(id = reservationId, date = today, today = today) }
    verify(exactly = 1) { reservations.confirm(id = reservationId, giftId = reservationId, at = afterMidnight, today = today) }
    verify(exactly = 1) { reservations.cancel(id = reservationId, at = afterMidnight, today = today) }
  }

  @Test
  fun `accepts the first and the last day of the range, counted in Warsaw`() {
    every { items.find(itemId) } returns item
    every { reservations.reserve(reservation = any(), today = today) } returns ReserveResult.RESERVED

    service.reserve(userId = userId, itemId = "$itemId", date = "2026-12-21")
    service.reserve(userId = userId, itemId = "$itemId", date = "2027-06-21")

    verify(exactly = 1) { reservations.reserve(reservation = stored, today = today) }
    verify(exactly = 1) { reservations.reserve(reservation = stored.copy(date = LocalDate.parse("2027-06-21")), today = today) }
  }

  @Test
  fun `refuses a date out of range or not a day`() {
    every { items.find(itemId) } returns item

    listOf("2026-12-20", "2027-06-22", "2026-02-30", "2026-12-2x", "").forEach {
      assertThrows(InvalidInputException::class.java, { service.reserve(userId = userId, itemId = "$itemId", date = it) }, it)
    }

    verify(exactly = 0) { reservations.reserve(reservation = any(), today = any()) }
  }

  @Test
  fun `treats the own items and unknown ones as unknown`() {
    val own = item.copy(ownerId = userId, authorId = userId)
    every { items.find(itemId) } returnsMany listOf(own, null)

    repeat(2) { assertThrows(NotFoundException::class.java) { service.reserve(userId = userId, itemId = "$itemId", date = "2026-12-31") } }
    assertThrows(NotFoundException::class.java) { service.reserve(userId = userId, itemId = "nonsense", date = "2026-12-31") }

    verify(exactly = 2) { items.find(itemId) }
    verify(exactly = 0) { reservations.reserve(reservation = any(), today = any()) }
  }

  @Test
  fun `refuses a reservation when the person has too many live ones`() {
    every { items.find(itemId) } returns item
    every { reservations.reserve(reservation = any(), today = today) } returns ReserveResult.FULL

    assertThrows(ConflictException::class.java) { service.reserve(userId = userId, itemId = "$itemId", date = "2026-12-31") }

    verify(exactly = 1) { reservations.reserve(reservation = any(), today = today) }
  }

  @Test
  fun `refuses an item that is reserved, and one that vanished meanwhile`() {
    every { items.find(itemId) } returns item
    every { reservations.reserve(reservation = any(), today = today) } returnsMany listOf(ReserveResult.TAKEN, ReserveResult.GONE)

    assertThrows(ConflictException::class.java) { service.reserve(userId = userId, itemId = "$itemId", date = "2026-12-31") }
    assertThrows(NotFoundException::class.java) { service.reserve(userId = userId, itemId = "$itemId", date = "2026-12-31") }

    verify(exactly = 2) { reservations.reserve(reservation = any(), today = today) }
  }

  @Test
  fun `changes the date and cancels`() {
    every { reservations.find(reservationId) } returns stored
    every { reservations.changeDate(id = reservationId, date = LocalDate.parse("2027-01-05"), today = today) } returns true
    every { reservations.cancel(id = reservationId, at = now, today = today) } returns true

    service.changeDate(userId = userId, itemId = "$itemId", reservationId = "$reservationId", date = "2027-01-05")
    service.cancel(userId = userId, itemId = "$itemId", reservationId = "$reservationId")

    verify(exactly = 2) { reservations.find(reservationId) }
    verify(exactly = 1) { reservations.changeDate(id = reservationId, date = LocalDate.parse("2027-01-05"), today = today) }
    verify(exactly = 1) { reservations.cancel(id = reservationId, at = now, today = today) }
  }

  @Test
  fun `confirms a reservation of the person, dating the gift today`() {
    every { reservations.find(reservationId) } returns stored
    every { reservations.confirm(id = reservationId, giftId = reservationId, at = now, today = today) } returns true

    service.confirm(userId = userId, itemId = "$itemId", reservationId = "$reservationId")

    verify(exactly = 1) { reservations.find(reservationId) }
    verify(exactly = 1) { reservations.confirm(id = reservationId, giftId = reservationId, at = now, today = today) }
  }

  @Test
  fun `refuses to confirm too early or too late, and for reservations of others`() {
    every { reservations.find(reservationId) } returnsMany listOf(stored, stored.copy(reserverId = ownerId), null)
    every { reservations.confirm(id = reservationId, giftId = reservationId, at = now, today = today) } returns false

    assertThrows(ConflictException::class.java) { service.confirm(userId = userId, itemId = "$itemId", reservationId = "$reservationId") }
    repeat(2) {
      assertThrows(NotFoundException::class.java) { service.confirm(userId = userId, itemId = "$itemId", reservationId = "$reservationId") }
    }

    verify(exactly = 3) { reservations.find(reservationId) }
    verify(exactly = 1) { reservations.confirm(id = reservationId, giftId = reservationId, at = now, today = today) }
  }

  @Test
  fun `refuses to change or cancel a reservation that is no longer live`() {
    every { reservations.find(reservationId) } returns stored
    every { reservations.changeDate(id = reservationId, date = LocalDate.parse("2027-01-05"), today = today) } returns false
    every { reservations.cancel(id = reservationId, at = now, today = today) } returns false

    assertThrows(ConflictException::class.java) {
      service.changeDate(userId = userId, itemId = "$itemId", reservationId = "$reservationId", date = "2027-01-05")
    }
    assertThrows(ConflictException::class.java) { service.cancel(userId = userId, itemId = "$itemId", reservationId = "$reservationId") }
    assertThrows(InvalidInputException::class.java) {
      service.changeDate(userId = userId, itemId = "$itemId", reservationId = "$reservationId", date = "2030-01-05")
    }

    verify(exactly = 1) { reservations.changeDate(id = reservationId, date = LocalDate.parse("2027-01-05"), today = today) }
    verify(exactly = 1) { reservations.cancel(id = reservationId, at = now, today = today) }
  }

  @Test
  fun `treats the reservations of others, for another item, and unknown ones as unknown`() {
    every { reservations.find(reservationId) } returnsMany
      listOf(stored.copy(reserverId = ownerId), stored.copy(itemId = UUID.randomUUID()), null, null)

    repeat(2) {
      assertThrows(NotFoundException::class.java) {
        service.changeDate(userId = userId, itemId = "$itemId", reservationId = "$reservationId", date = "2027-01-05")
      }
      assertThrows(NotFoundException::class.java) { service.cancel(userId = userId, itemId = "$itemId", reservationId = "$reservationId") }
    }
    assertThrows(NotFoundException::class.java) { service.cancel(userId = userId, itemId = "$itemId", reservationId = "nonsense") }
    assertThrows(NotFoundException::class.java) { service.cancel(userId = userId, itemId = "nonsense", reservationId = "$reservationId") }

    verify(exactly = 4) { reservations.find(reservationId) }
    verify(exactly = 0) { reservations.changeDate(id = any(), date = any(), today = any()) }
    verify(exactly = 0) { reservations.cancel(id = any(), at = any(), today = any()) }
  }

  private val request = PageRequest(limit = 10, offset = 20)

  private fun record(
    date: LocalDate,
    cancelled: Boolean = false,
    itemExists: Boolean = true,
  ) = ReservationRecord(
    reservation = stored.copy(date = date),
    cancelled = cancelled,
    recipientName = "Ola",
    recipientColor = Color.MINT,
    itemExists = itemExists,
  )

  private fun stubList(
    on: LocalDate,
    filter: ReservationFilter,
    vararg records: ReservationRecord,
    total: Int = records.size,
  ) = every { reservations.reservationsOf(userId = userId, filter = filter, today = on, request = request) } returns
    Page(items = records.toList(), total = total, request = request)

  @Test
  fun `derives the status from the handover date, through D, D+3 and D+4`() {
    val date = LocalDate.parse("2027-01-10")

    val expected =
      listOf(
        Triple("2026-12-21", ReservationStatus.ACTIVE, Triple(true, true, false)),
        Triple("2027-01-09", ReservationStatus.ACTIVE, Triple(true, true, false)),
        Triple("2027-01-10", ReservationStatus.ACTIVE, Triple(true, true, true)),
        Triple("2027-01-11", ReservationStatus.PENDING, Triple(true, true, true)),
        Triple("2027-01-13", ReservationStatus.PENDING, Triple(true, true, true)),
        Triple("2027-01-14", ReservationStatus.EXPIRED, Triple(false, false, false)),
      )
    expected.forEach { (day, status, can) ->
      stubList(LocalDate.parse(day), ReservationFilter.ALL, record(date))
      val item = serviceOn(day).list(userId = userId, filter = ReservationFilter.ALL, request = request).items.single()
      assertEquals(status, item.status, day)
      assertEquals(can, Triple(item.canChangeDate, item.canCancel, item.canConfirm), day)
      assertEquals("Ola", item.recipientName)
      assertEquals(Color.MINT, item.recipientColor)
      verify(exactly = 1) {
        reservations.reservationsOf(userId = userId, filter = ReservationFilter.ALL, today = LocalDate.parse(day), request = request)
      }
    }
  }

  @Test
  fun `counts the day in Warsaw when the date changes there`() {
    val date = LocalDate.parse("2027-01-10")
    stubList(date, ReservationFilter.ALL, record(date))
    stubList(date.plusDays(1), ReservationFilter.ALL, record(date))

    fun statusAt(instant: String) =
      ReservationService(
        reservations = reservations,
        items = items,
        ids = { reservationId },
        clock = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC),
      ).list(userId = userId, filter = ReservationFilter.ALL, request = request)
        .items
        .single()
        .status

    assertEquals(ReservationStatus.ACTIVE, statusAt("2027-01-10T22:59:00Z"))
    assertEquals(ReservationStatus.PENDING, statusAt("2027-01-10T23:00:00Z"))
    verify(exactly = 1) { reservations.reservationsOf(userId = userId, filter = ReservationFilter.ALL, today = date, request = request) }
    verify(exactly = 1) {
      reservations.reservationsOf(userId = userId, filter = ReservationFilter.ALL, today = date.plusDays(1), request = request)
    }
  }

  @Test
  fun `leaves the filter to the repository and keeps the size of the whole list`() {
    val on = LocalDate.parse("2027-01-12")
    val gone = record(date = on.plusDays(5), itemExists = false)
    stubList(on, ReservationFilter.ACTIVE, gone, total = 45)

    val page = serviceOn("2027-01-12").list(userId = userId, filter = ReservationFilter.ACTIVE, request = request)

    assertEquals(45, page.total)
    assertEquals(request, page.request)
    assertEquals(listOf(false), page.items.map { it.canChangeDate })
    verify(exactly = 1) { reservations.reservationsOf(userId = userId, filter = ReservationFilter.ACTIVE, today = on, request = request) }
    verify(exactly = 0) { reservations.reservationsOf(userId = userId, filter = ReservationFilter.ALL, today = any(), request = any()) }
  }

  private fun serviceOn(day: String) =
    ReservationService(
      reservations = reservations,
      items = items,
      ids = { reservationId },
      clock = Clock.fixed(Instant.parse("${day}T12:00:00Z"), ZoneOffset.UTC),
    )
}

private class JumpingClock(
  private val before: Instant,
  private val after: Instant,
  private val zone: ZoneId = ZoneOffset.UTC,
  private val reads: AtomicInteger = AtomicInteger(),
) : Clock() {
  override fun getZone(): ZoneId = zone

  override fun withZone(zone: ZoneId): Clock = JumpingClock(before = before, after = after, zone = zone, reads = reads)

  override fun instant(): Instant = if (reads.getAndIncrement() == 0) before else after
}

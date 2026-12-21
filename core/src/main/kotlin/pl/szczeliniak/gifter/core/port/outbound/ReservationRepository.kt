package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReservationRecord
import pl.szczeliniak.gifter.core.domain.ReserveResult
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

interface ReservationRepository {
  fun reserve(
    reservation: Reservation,
    today: LocalDate,
  ): ReserveResult

  fun find(id: UUID): Reservation?

  fun changeDate(
    id: UUID,
    date: LocalDate,
    today: LocalDate,
  ): Boolean

  fun cancel(
    id: UUID,
    at: Instant,
    today: LocalDate,
  ): Boolean

  fun confirm(
    id: UUID,
    giftId: UUID,
    at: Instant,
    today: LocalDate,
  ): Boolean

  fun reservationsOf(
    userId: UUID,
    filter: ReservationFilter,
    today: LocalDate,
    request: PageRequest,
  ): Page<ReservationRecord>

  fun liveCount(
    userId: UUID,
    today: LocalDate,
  ): Int

  fun reservedItems(
    ownerId: UUID,
    today: LocalDate,
  ): Set<UUID>
}

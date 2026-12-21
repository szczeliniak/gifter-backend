package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.ListedReservation
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import java.util.UUID

interface ReservationUseCase {
  fun list(
    userId: UUID,
    filter: ReservationFilter,
    request: PageRequest,
  ): Page<ListedReservation>

  fun reserve(
    userId: UUID,
    itemId: String,
    date: String,
  )

  fun changeDate(
    userId: UUID,
    itemId: String,
    reservationId: String,
    date: String,
  )

  fun confirm(
    userId: UUID,
    itemId: String,
    reservationId: String,
  )

  fun cancel(
    userId: UUID,
    itemId: String,
    reservationId: String,
  )
}

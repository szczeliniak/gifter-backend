package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.ListedReservation
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReserveResult
import pl.szczeliniak.gifter.core.domain.parseId
import pl.szczeliniak.gifter.core.domain.reservationStatus
import pl.szczeliniak.gifter.core.domain.today
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import pl.szczeliniak.gifter.core.port.outbound.IdGenerator
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

private const val MONTHS_AHEAD = 6L

class ReservationService(
  private val reservations: ReservationRepository,
  private val items: WishlistRepository,
  private val ids: IdGenerator,
  private val clock: Clock,
) : ReservationUseCase {
  override fun list(
    userId: UUID,
    filter: ReservationFilter,
    request: PageRequest,
  ): Page<ListedReservation> {
    val today = clock.today()
    return reservations
      .reservationsOf(userId = userId, filter = filter, today = today, request = request)
      .map {
        val status = reservationStatus(date = it.reservation.date, cancelled = it.cancelled, today = today)
        ListedReservation(
          reservation = it.reservation,
          status = status,
          recipientName = it.recipientName,
          recipientColor = it.recipientColor,
          canChangeDate = status.live && it.itemExists,
          canCancel = status.live,
          canConfirm = status.live && !today.isBefore(it.reservation.date),
        )
      }
  }

  override fun reserve(
    userId: UUID,
    itemId: String,
    date: String,
  ) {
    val today = clock.today()
    val item = items.find(parseId(itemId))?.takeIf { it.ownerId != userId } ?: throw NotFoundException("Unknown item")
    val handover = handoverDate(value = date, today = today)
    val reservation =
      Reservation(
        id = ids.newId(),
        itemId = item.id,
        reserverId = userId,
        recipientId = item.ownerId,
        name = item.name,
        description = item.description,
        date = handover,
        createdAt = clock.instant(),
      )
    when (reservations.reserve(reservation = reservation, today = today)) {
      ReserveResult.RESERVED -> Unit
      ReserveResult.TAKEN -> throw ConflictException("Already reserved")
      ReserveResult.GONE -> throw NotFoundException("Unknown item")
      ReserveResult.FULL -> throw ConflictException("Too many reservations are live")
    }
  }

  override fun changeDate(
    userId: UUID,
    itemId: String,
    reservationId: String,
    date: String,
  ) {
    val today = clock.today()
    val reservation = own(userId = userId, itemId = itemId, reservationId = reservationId)
    if (!reservations.changeDate(id = reservation.id, date = handoverDate(value = date, today = today), today = today)) {
      throw ConflictException("The reservation cannot be changed")
    }
  }

  override fun confirm(
    userId: UUID,
    itemId: String,
    reservationId: String,
  ) {
    val today = clock.today()
    val reservation = own(userId = userId, itemId = itemId, reservationId = reservationId)
    if (!reservations.confirm(id = reservation.id, giftId = ids.newId(), at = clock.instant(), today = today)) {
      throw ConflictException("The reservation cannot be confirmed")
    }
  }

  override fun cancel(
    userId: UUID,
    itemId: String,
    reservationId: String,
  ) {
    val today = clock.today()
    val reservation = own(userId = userId, itemId = itemId, reservationId = reservationId)
    if (!reservations.cancel(id = reservation.id, at = clock.instant(), today = today)) {
      throw ConflictException("The reservation cannot be cancelled")
    }
  }

  private fun own(
    userId: UUID,
    itemId: String,
    reservationId: String,
  ): Reservation {
    val id = parseId(itemId)
    return reservations.find(parseId(reservationId))?.takeIf { it.reserverId == userId && it.itemId == id }
      ?: throw NotFoundException("Unknown reservation")
  }

  private fun handoverDate(
    value: String,
    today: LocalDate,
  ): LocalDate {
    val date =
      try {
        LocalDate.parse(value)
      } catch (_: DateTimeParseException) {
        throw InvalidInputException("date is not a valid day")
      }
    if (date.isBefore(today) || date.isAfter(today.plusMonths(MONTHS_AHEAD))) {
      throw InvalidInputException("date must be from today up to six months ahead")
    }
    return date
  }
}

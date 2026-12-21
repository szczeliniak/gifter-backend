package pl.szczeliniak.gifter.core.domain

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

const val CONFIRMATION_DAYS = 3L

data class Reservation(
  val id: UUID,
  val itemId: UUID,
  val reserverId: UUID,
  val recipientId: UUID,
  val name: String,
  val description: String,
  val date: LocalDate,
  val createdAt: Instant,
)

enum class ReservationStatus {
  ACTIVE,
  PENDING,
  EXPIRED,
  CANCELLED,
  ;

  val live: Boolean get() = this == ACTIVE || this == PENDING
}

enum class ReservationFilter { ALL, ACTIVE, EXPIRED, CANCELLED }

enum class ReserveResult { RESERVED, TAKEN, GONE, FULL }

fun reservationStatus(
  date: LocalDate,
  cancelled: Boolean,
  today: LocalDate,
): ReservationStatus =
  when {
    cancelled -> ReservationStatus.CANCELLED
    !today.isAfter(date) -> ReservationStatus.ACTIVE
    !today.isAfter(date.plusDays(CONFIRMATION_DAYS)) -> ReservationStatus.PENDING
    else -> ReservationStatus.EXPIRED
  }

data class ReservationRecord(
  val reservation: Reservation,
  val cancelled: Boolean,
  val recipientName: String,
  val recipientColor: Color,
  val itemExists: Boolean,
)

data class ListedReservation(
  val reservation: Reservation,
  val status: ReservationStatus,
  val recipientName: String,
  val recipientColor: Color,
  val canChangeDate: Boolean,
  val canCancel: Boolean,
  val canConfirm: Boolean,
)

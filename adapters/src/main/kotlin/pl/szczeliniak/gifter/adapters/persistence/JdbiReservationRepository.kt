package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Handle
import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.CONFIRMATION_DAYS
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Limits
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReservationRecord
import pl.szczeliniak.gifter.core.domain.ReserveResult
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

private data class Confirmed(
  val itemId: UUID,
  val giverId: UUID,
  val receiverId: UUID,
  val name: String,
  val description: String,
)

private const val ATTEMPTS = 3

class JdbiReservationRepository(
  database: Database,
  private val limits: Limits = Limits(),
) : ReservationRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun reserve(
    reservation: Reservation,
    today: LocalDate,
  ): ReserveResult {
    var attempt = 1
    while (true) {
      try {
        return tryReserve(reservation = reservation, today = today)
      } catch (failure: RuntimeException) {
        when {
          isForeignKeyViolation(failure) -> return ReserveResult.GONE
          isDeadlock(failure) && attempt < ATTEMPTS -> attempt++
          else -> throw failure
        }
      }
    }
  }

  private fun tryReserve(
    reservation: Reservation,
    today: LocalDate,
  ): ReserveResult =
    jdbi.write { handle ->
      lockUser(handle = handle, id = reservation.reserverId)
      val recipient =
        handle
          .createQuery("SELECT true FROM users WHERE id = :id FOR KEY SHARE")
          .bind("id", reservation.recipientId)
          .hasRow()
      val friends = recipient && lockFriendship(handle = handle, a = reservation.reserverId, b = reservation.recipientId)
      val exists =
        friends &&
          handle
            .createQuery("SELECT true FROM wishlist_items WHERE id = :id FOR UPDATE")
            .bind("id", reservation.itemId)
            .hasRow()
      when {
        !exists -> ReserveResult.GONE
        hasLiveReservation(handle = handle, itemId = reservation.itemId, today = today) -> ReserveResult.TAKEN
        liveCount(handle = handle, userId = reservation.reserverId, today = today) >= limits.liveReservations -> ReserveResult.FULL
        else -> {
          handle
            .createUpdate(
              """
              INSERT INTO reservations
                (id, item_id, reserver_id, recipient_id, name, description, handover_date, created_at)
              VALUES (:id, :itemId, :reserverId, :recipientId, :name, :description, :date, :createdAt)
              """,
            ).bind("id", reservation.id)
            .bind("itemId", reservation.itemId)
            .bind("reserverId", reservation.reserverId)
            .bind("recipientId", reservation.recipientId)
            .bind("name", reservation.name)
            .bind("description", reservation.description)
            .bind("date", reservation.date)
            .bind("createdAt", reservation.createdAt)
            .execute()
          ReserveResult.RESERVED
        }
      }
    }

  override fun find(id: UUID): Reservation? =
    jdbi.read {
      it
        .createQuery("SELECT * FROM reservations WHERE id = :id")
        .bind("id", id)
        .map { rows, _ -> reservation(rows) }
        .firstOrNull()
    }

  override fun changeDate(
    id: UUID,
    date: LocalDate,
    today: LocalDate,
  ): Boolean =
    jdbi.write {
      it
        .createUpdate(
          """
          UPDATE reservations r SET handover_date = :date
          WHERE r.id = :id AND $LIVE_RESERVATION AND EXISTS (SELECT 1 FROM wishlist_items i WHERE i.id = r.item_id)
          """,
        ).bind("date", date)
        .bind("id", id)
        .bind("today", today)
        .execute()
    } == 1

  override fun cancel(
    id: UUID,
    at: Instant,
    today: LocalDate,
  ): Boolean =
    jdbi.write {
      it
        .createUpdate("UPDATE reservations r SET cancelled_at = :at WHERE r.id = :id AND $LIVE_RESERVATION")
        .bind("at", at)
        .bind("id", id)
        .bind("today", today)
        .execute()
    } == 1

  override fun confirm(
    id: UUID,
    giftId: UUID,
    at: Instant,
    today: LocalDate,
  ): Boolean =
    jdbi.write { handle ->
      val row =
        handle
          .createQuery(
            """
            DELETE FROM reservations r
            WHERE r.id = :id AND $LIVE_RESERVATION AND r.handover_date <= :today
            RETURNING r.item_id, r.reserver_id, r.recipient_id, r.name, r.description
            """,
          ).bind("id", id)
          .bind("today", today)
          .map { rows, _ ->
            Confirmed(
              itemId = rows.getObject("item_id", UUID::class.java),
              giverId = rows.getObject("reserver_id", UUID::class.java),
              receiverId = rows.getObject("recipient_id", UUID::class.java),
              name = rows.getString("name"),
              description = rows.getString("description"),
            )
          }.firstOrNull()
      if (row != null) {
        handle
          .createUpdate(
            """
            INSERT INTO gifts (id, giver_id, receiver_id, name, description, gift_date, created_at)
            VALUES (:id, :giver, :receiver, :name, :description, :today, :at)
            """,
          ).bind("id", giftId)
          .bind("giver", row.giverId)
          .bind("receiver", row.receiverId)
          .bind("name", row.name)
          .bind("description", row.description)
          .bind("at", at)
          .bind("today", today)
          .execute()
        handle.createUpdate("DELETE FROM wishlist_items WHERE id = :id").bind("id", row.itemId).execute()
      }
      row != null
    }

  override fun reservationsOf(
    userId: UUID,
    filter: ReservationFilter,
    today: LocalDate,
    request: PageRequest,
  ): Page<ReservationRecord> =
    jdbi.paged(
      sql =
        """
        SELECT r.*, r.cancelled_at IS NOT NULL AS cancelled, u.name AS recipient_name, u.color AS recipient_color,
               EXISTS (SELECT 1 FROM wishlist_items i WHERE i.id = r.item_id) AS item_exists,
               count(*) OVER() AS total_count
        FROM reservations r JOIN users u ON u.id = r.recipient_id
        WHERE r.reserver_id = :userId AND ${inState(filter)}
        ORDER BY r.handover_date, r.created_at, r.id
        """,
      request = request,
      bind = { it.bind("userId", userId).bind("today", today) },
      map = { rows ->
        ReservationRecord(
          reservation = reservation(rows),
          cancelled = rows.getBoolean("cancelled"),
          recipientName = rows.getString("recipient_name"),
          recipientColor = Color.valueOf(rows.getString("recipient_color")),
          itemExists = rows.getBoolean("item_exists"),
        )
      },
    )

  override fun liveCount(
    userId: UUID,
    today: LocalDate,
  ): Int = jdbi.read { liveCount(handle = it, userId = userId, today = today) }

  private fun liveCount(
    handle: Handle,
    userId: UUID,
    today: LocalDate,
  ): Int =
    handle
      .createQuery("SELECT count(*) FROM reservations r WHERE r.reserver_id = :userId AND $LIVE_RESERVATION")
      .bind("userId", userId)
      .bind("today", today)
      .mapTo(Int::class.java)
      .one()

  override fun reservedItems(
    ownerId: UUID,
    today: LocalDate,
  ): Set<UUID> =
    jdbi.read {
      it
        .createQuery(
          """
          SELECT i.id FROM wishlist_items i
          WHERE i.owner_id = :ownerId AND EXISTS (SELECT 1 FROM reservations r WHERE r.item_id = i.id AND $LIVE_RESERVATION)
          """,
        ).bind("ownerId", ownerId)
        .bind("today", today)
        .mapTo(UUID::class.java)
        .set()
    }

  private fun reservation(rows: ResultSet) =
    Reservation(
      id = rows.getObject("id", UUID::class.java),
      itemId = rows.getObject("item_id", UUID::class.java),
      reserverId = rows.getObject("reserver_id", UUID::class.java),
      recipientId = rows.getObject("recipient_id", UUID::class.java),
      name = rows.getString("name"),
      description = rows.getString("description"),
      date = rows.getObject("handover_date", LocalDate::class.java),
      createdAt = rows.getObject("created_at", OffsetDateTime::class.java).toInstant(),
    )
}

private fun inState(filter: ReservationFilter): String =
  when (filter) {
    ReservationFilter.ALL -> "true"
    ReservationFilter.ACTIVE -> LIVE_RESERVATION
    ReservationFilter.EXPIRED -> "r.cancelled_at IS NULL AND NOT (r.handover_date + $CONFIRMATION_DAYS >= :today)"
    ReservationFilter.CANCELLED -> "r.cancelled_at IS NOT NULL"
  }

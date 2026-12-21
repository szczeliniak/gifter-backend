package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Handle
import org.jdbi.v3.core.Jdbi
import org.jdbi.v3.core.result.ResultIterable
import org.jdbi.v3.core.statement.Query
import pl.szczeliniak.gifter.adapters.sqlState
import pl.szczeliniak.gifter.core.domain.CONFIRMATION_DAYS
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID

internal inline fun <T> Jdbi.read(crossinline block: (Handle) -> T): T = withHandle<T, RuntimeException> { block(it) }

internal inline fun <T> Jdbi.write(crossinline block: (Handle) -> T): T = inTransaction<T, RuntimeException> { block(it) }

internal fun <T : Any> Jdbi.paged(
  sql: String,
  request: PageRequest,
  bind: (Query) -> Unit = {},
  map: (ResultSet) -> T,
): Page<T> =
  read { handle ->
    val rows =
      handle
        .createQuery("$sql LIMIT :limit OFFSET :offset")
        .also(bind)
        .bind("limit", request.limit)
        .bind("offset", request.offset)
        .map { row, _ -> row.getInt("total_count") to map(row) }
        .list()
    val total =
      rows.firstOrNull()?.first
        ?: if (request.offset == 0) {
          0
        } else {
          handle
            .createQuery("SELECT count(*) FROM ($sql) counted")
            .also(bind)
            .mapTo(Int::class.java)
            .one()
        }
    Page(items = rows.map { it.second }, total = total, request = request)
  }

internal fun <T : Any> ResultIterable<T>.firstOrNull(): T? = findOne().orElse(null)

internal fun Query.hasRow(): Boolean = mapTo(Boolean::class.java).findOne().isPresent

internal fun Query.isTrue(): Boolean = mapTo(Boolean::class.java).one()

internal const val LOW = "LEAST(CAST(:a AS uuid), CAST(:b AS uuid))"
internal const val HIGH = "GREATEST(CAST(:a AS uuid), CAST(:b AS uuid))"

private const val FOREIGN_KEY_VIOLATION = "23503"
private const val DEADLOCK = "40P01"

internal fun isForeignKeyViolation(failure: Throwable): Boolean = sqlState(failure) == FOREIGN_KEY_VIOLATION

internal fun isDeadlock(failure: Throwable): Boolean = sqlState(failure) == DEADLOCK

internal fun lockUser(
  handle: Handle,
  id: UUID,
): Boolean =
  handle
    .createQuery("SELECT true FROM users WHERE id = :id FOR NO KEY UPDATE")
    .bind("id", id)
    .hasRow()

internal const val LIVE_RESERVATION = "r.cancelled_at IS NULL AND r.handover_date + $CONFIRMATION_DAYS >= :today"

internal fun lockFriendship(
  handle: Handle,
  a: UUID,
  b: UUID,
): Boolean =
  handle
    .createQuery("SELECT true FROM friendships WHERE user_low = $LOW AND user_high = $HIGH FOR SHARE")
    .bind("a", a)
    .bind("b", b)
    .hasRow()

internal fun hasLiveReservation(
  handle: Handle,
  itemId: UUID,
  today: LocalDate,
): Boolean =
  handle
    .createQuery("SELECT EXISTS (SELECT 1 FROM reservations r WHERE r.item_id = :id AND $LIVE_RESERVATION)")
    .bind("id", itemId)
    .bind("today", today)
    .isTrue()

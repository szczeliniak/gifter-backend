package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Handle
import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.AcceptResult
import pl.szczeliniak.gifter.core.domain.AddRequestResult
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.Limits
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.ReceivedFriendRequest
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import java.sql.ResultSet
import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Locale
import java.util.UUID

private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("pl-PL")).apply { strength = Collator.SECONDARY }

class JdbiFriendRepository(
  database: Database,
  private val limits: Limits = Limits(),
) : FriendRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun areFriends(
    userId: UUID,
    otherId: UUID,
  ): Boolean =
    jdbi.read {
      it
        .createQuery("SELECT EXISTS (SELECT 1 FROM friendships WHERE user_low = $LOW AND user_high = $HIGH)")
        .bind("a", userId)
        .bind("b", otherId)
        .isTrue()
    }

  override fun friendsOf(userId: UUID): List<Person> =
    jdbi.read {
      it
        .createQuery(
          """
          SELECT id AS user_id, name, email, color, bio FROM users
          WHERE id IN (
            SELECT user_high FROM friendships WHERE user_low = :id
            UNION ALL
            SELECT user_low FROM friendships WHERE user_high = :id
          )
          """,
        ).bind("id", userId)
        .map { rows, _ -> person(rows) }
        .list()
        .sortedWith(compareBy<Person, String>(collator) { it.name }.thenBy { it.id })
    }

  override fun removeFriendship(
    userId: UUID,
    friendId: UUID,
    at: Instant,
    today: LocalDate,
  ): Boolean =
    jdbi.write {
      val ended =
        it
          .createUpdate("DELETE FROM friendships WHERE user_low = $LOW AND user_high = $HIGH")
          .bind("a", userId)
          .bind("b", friendId)
          .execute() == 1
      if (ended) {
        it
          .createUpdate(
            """
            UPDATE reservations r SET cancelled_at = :at
            WHERE $LIVE_RESERVATION
              AND ((r.reserver_id = :a AND r.recipient_id = :b) OR (r.reserver_id = :b AND r.recipient_id = :a))
            """,
          ).bind("at", at)
          .bind("today", today)
          .bind("a", userId)
          .bind("b", friendId)
          .execute()
        it
          .createUpdate(
            """
            DELETE FROM wishlist_items
            WHERE kind = 'SUGGESTION' AND ((owner_id = :a AND author_id = :b) OR (owner_id = :b AND author_id = :a))
            """,
          ).bind("a", userId)
          .bind("b", friendId)
          .execute()
      }
      ended
    }

  override fun addRequest(request: FriendRequest): AddRequestResult =
    jdbi.write { handle ->
      lockUser(handle = handle, id = request.senderId)
      val sent =
        handle
          .createQuery("SELECT count(*) FROM friend_requests WHERE sender_id = :senderId")
          .bind("senderId", request.senderId)
          .mapTo(Int::class.java)
          .one()
      val added =
        handle
          .createUpdate(
            """
            INSERT INTO friend_requests (id, sender_id, recipient_email, created_at, last_sent_at)
            SELECT :id, :senderId, :recipientEmail, :createdAt, :createdAt WHERE :sent < :most
            ON CONFLICT (sender_id, recipient_email) DO NOTHING
            """,
          ).bind("id", request.id)
          .bind("senderId", request.senderId)
          .bind("recipientEmail", request.recipientEmail)
          .bind("createdAt", request.createdAt)
          .bind("sent", sent)
          .bind("most", limits.sentRequests)
          .execute()
      when {
        added == 1 -> AddRequestResult.ADDED
        sent >= limits.sentRequests && !exists(handle = handle, request = request) -> AddRequestResult.FULL
        else -> AddRequestResult.DUPLICATE
      }
    }

  private fun exists(
    handle: Handle,
    request: FriendRequest,
  ): Boolean =
    handle
      .createQuery("SELECT EXISTS (SELECT 1 FROM friend_requests WHERE sender_id = :senderId AND recipient_email = :email)")
      .bind("senderId", request.senderId)
      .bind("email", request.recipientEmail)
      .isTrue()

  override fun requestExists(
    senderId: UUID,
    recipientEmail: String,
  ): Boolean =
    jdbi.read {
      it
        .createQuery("SELECT EXISTS (SELECT 1 FROM friend_requests WHERE sender_id = :senderId AND recipient_email = :email)")
        .bind("senderId", senderId)
        .bind("email", recipientEmail)
        .isTrue()
    }

  override fun findRequest(id: UUID): FriendRequest? =
    jdbi.read {
      it
        .createQuery("SELECT * FROM friend_requests WHERE id = :id")
        .bind("id", id)
        .map { rows, _ -> request(rows) }
        .firstOrNull()
    }

  override fun requestsSentBy(userId: UUID): List<FriendRequest> =
    jdbi.read {
      it
        .createQuery("SELECT * FROM friend_requests WHERE sender_id = :userId ORDER BY created_at DESC, id")
        .bind("userId", userId)
        .map { rows, _ -> request(rows) }
        .list()
    }

  override fun requestsReceivedBy(
    email: String,
    request: PageRequest,
  ): Page<ReceivedFriendRequest> =
    jdbi.paged(
      sql =
        """
        SELECT r.id, u.id AS user_id, u.name, u.email, u.color, u.bio, count(*) OVER() AS total_count
        FROM friend_requests r JOIN users u ON u.id = r.sender_id
        WHERE r.recipient_email = :email
        ORDER BY r.created_at DESC, r.id
        """,
      request = request,
      bind = { it.bind("email", email) },
      map = ::received,
    )

  override fun markSent(
    id: UUID,
    sentAt: Instant,
    notAfter: Instant,
  ): Boolean =
    jdbi.write {
      it
        .createUpdate("UPDATE friend_requests SET last_sent_at = :sentAt WHERE id = :id AND last_sent_at <= :notAfter")
        .bind("id", id)
        .bind("sentAt", sentAt)
        .bind("notAfter", notAfter)
        .execute() == 1
    }

  override fun deleteRequest(id: UUID): Boolean =
    jdbi.write {
      it.createUpdate("DELETE FROM friend_requests WHERE id = :id").bind("id", id).execute()
    } == 1

  override fun acceptRequest(
    id: UUID,
    recipientId: UUID,
    recipientEmail: String,
    acceptedAt: Instant,
  ): AcceptResult =
    jdbi.write { handle ->
      val senderId =
        handle
          .createQuery("SELECT sender_id FROM friend_requests WHERE id = :id AND recipient_email = :email")
          .bind("id", id)
          .bind("email", recipientEmail)
          .mapTo(UUID::class.java)
          .firstOrNull()
      if (senderId == null) return@write AcceptResult.UNKNOWN
      listOf(senderId, recipientId).sorted().forEach { lockUser(handle = handle, id = it) }
      val full =
        !areFriends(handle = handle, a = senderId, b = recipientId) &&
          listOf(senderId, recipientId).any { friendCount(handle = handle, userId = it) >= limits.friends }
      if (full) return@write AcceptResult.FULL
      val deleted =
        handle
          .createUpdate("DELETE FROM friend_requests WHERE id = :id AND recipient_email = :email")
          .bind("id", id)
          .bind("email", recipientEmail)
          .execute()
      when {
        deleted == 0 -> AcceptResult.UNKNOWN
        else -> {
          handle
            .createUpdate(
              "INSERT INTO friendships (user_low, user_high, created_at) VALUES ($LOW, $HIGH, :acceptedAt) ON CONFLICT DO NOTHING",
            ).bind("a", senderId)
            .bind("b", recipientId)
            .bind("acceptedAt", acceptedAt)
            .execute()
          handle
            .createUpdate(
              "DELETE FROM friend_requests WHERE sender_id = :recipientId AND recipient_email = " +
                "(SELECT email FROM users WHERE id = :senderId)",
            ).bind("recipientId", recipientId)
            .bind("senderId", senderId)
            .execute()
          AcceptResult.ACCEPTED
        }
      }
    }

  private fun areFriends(
    handle: Handle,
    a: UUID,
    b: UUID,
  ): Boolean =
    handle
      .createQuery("SELECT EXISTS (SELECT 1 FROM friendships WHERE user_low = $LOW AND user_high = $HIGH)")
      .bind("a", a)
      .bind("b", b)
      .isTrue()

  private fun friendCount(
    handle: Handle,
    userId: UUID,
  ): Int =
    handle
      .createQuery("SELECT count(*) FROM friendships WHERE user_low = :id OR user_high = :id")
      .bind("id", userId)
      .mapTo(Int::class.java)
      .one()

  private fun request(rows: ResultSet) =
    FriendRequest(
      id = rows.getObject("id", UUID::class.java),
      senderId = rows.getObject("sender_id", UUID::class.java),
      recipientEmail = rows.getString("recipient_email"),
      createdAt = rows.getObject("created_at", OffsetDateTime::class.java).toInstant(),
      lastSentAt = rows.getObject("last_sent_at", OffsetDateTime::class.java).toInstant(),
    )

  private fun received(rows: ResultSet) = ReceivedFriendRequest(id = rows.getObject("id", UUID::class.java), sender = person(rows))

  private fun person(rows: ResultSet) =
    Person(
      id = rows.getObject("user_id", UUID::class.java),
      name = rows.getString("name"),
      email = rows.getString("email"),
      color = Color.valueOf(rows.getString("color")),
      bio = rows.getString("bio"),
    )
}

package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Handle
import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.AddItemResult
import pl.szczeliniak.gifter.core.domain.ItemChange
import pl.szczeliniak.gifter.core.domain.Limits
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.sql.ResultSet
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

class JdbiWishlistRepository(
  database: Database,
  private val limits: Limits = Limits(),
) : WishlistRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun add(item: WishlistItem): AddItemResult = jdbi.write { insert(handle = it, item = item) }

  override fun addSuggestion(item: WishlistItem): AddItemResult =
    jdbi.write { handle ->
      lockUser(handle = handle, id = item.ownerId)
      val friends = lockFriendship(handle = handle, a = item.authorId, b = item.ownerId)
      if (friends) {
        insert(handle = handle, item = item)
      } else {
        AddItemResult.NOT_FRIENDS
      }
    }

  override fun find(id: UUID): WishlistItem? =
    jdbi.read {
      it
        .createQuery("SELECT * FROM wishlist_items WHERE id = :id")
        .bind("id", id)
        .map { rows, _ -> item(rows) }
        .firstOrNull()
    }

  override fun wishesOf(
    ownerId: UUID,
    request: PageRequest,
  ): Page<WishlistItem> =
    jdbi.paged(
      sql =
        """
        SELECT *, count(*) OVER() AS total_count FROM wishlist_items
        WHERE owner_id = :ownerId AND kind = 'WISH' ORDER BY created_at, id
        """,
      request = request,
      bind = { it.bind("ownerId", ownerId) },
      map = ::item,
    )

  override fun wishCount(ownerId: UUID): Int =
    jdbi.read {
      it
        .createQuery("SELECT count(*) FROM wishlist_items WHERE owner_id = :ownerId AND kind = 'WISH'")
        .bind("ownerId", ownerId)
        .mapTo(Int::class.java)
        .one()
    }

  override fun wishCountsOfFriends(userId: UUID): Map<UUID, Int> =
    jdbi.read {
      it
        .createQuery(
          """
          SELECT owner_id, count(*) AS wishes FROM wishlist_items
          WHERE kind = 'WISH' AND owner_id IN (
            SELECT user_high FROM friendships WHERE user_low = :userId
            UNION ALL
            SELECT user_low FROM friendships WHERE user_high = :userId
          )
          GROUP BY owner_id
          """,
        ).bind("userId", userId)
        .map { rows, _ -> rows.getObject("owner_id", UUID::class.java) to rows.getInt("wishes") }
        .list()
        .toMap()
    }

  override fun itemsOf(
    ownerId: UUID,
    request: PageRequest,
  ): Page<WishlistItem> =
    jdbi.paged(
      sql = "SELECT *, count(*) OVER() AS total_count FROM wishlist_items WHERE owner_id = :ownerId ORDER BY created_at, id",
      request = request,
      bind = { it.bind("ownerId", ownerId) },
      map = ::item,
    )

  override fun update(
    id: UUID,
    name: String,
    description: String,
    today: LocalDate,
  ): ItemChange =
    change(id = id, today = today) {
      it
        .createUpdate("UPDATE wishlist_items SET name = :name, description = :description WHERE id = :id")
        .bind("name", name)
        .bind("description", description)
        .bind("id", id)
        .execute()
    }

  override fun delete(
    id: UUID,
    today: LocalDate,
  ): ItemChange = change(id = id, today = today) { it.createUpdate("DELETE FROM wishlist_items WHERE id = :id").bind("id", id).execute() }

  private fun change(
    id: UUID,
    today: LocalDate,
    action: (Handle) -> Unit,
  ): ItemChange =
    jdbi.write { handle ->
      val kind =
        handle
          .createQuery("SELECT kind FROM wishlist_items WHERE id = :id FOR UPDATE")
          .bind("id", id)
          .mapTo(String::class.java)
          .firstOrNull()
      when (kind) {
        null -> ItemChange.GONE
        WishlistItemKind.SUGGESTION.name if hasLiveReservation(handle = handle, itemId = id, today = today) -> ItemChange.RESERVED
        else -> {
          action(handle)
          ItemChange.DONE
        }
      }
    }

  private fun insert(
    handle: Handle,
    item: WishlistItem,
  ): AddItemResult {
    lockUser(handle = handle, id = item.ownerId)
    val (kind, most) = if (item.kind == WishlistItemKind.WISH) "WISH" to limits.wishes else "SUGGESTION" to limits.suggestionsPerList
    val held =
      handle
        .createQuery("SELECT count(*) FROM wishlist_items WHERE owner_id = :ownerId AND kind = :kind")
        .bind("ownerId", item.ownerId)
        .bind("kind", kind)
        .mapTo(Int::class.java)
        .one()
    if (held >= most) return AddItemResult.FULL
    handle
      .createUpdate(
        """
        INSERT INTO wishlist_items (id, owner_id, author_id, name, description, kind, created_at)
        VALUES (:id, :ownerId, :authorId, :name, :description, :kind, :createdAt)
        """,
      ).bind("id", item.id)
      .bind("ownerId", item.ownerId)
      .bind("authorId", item.authorId)
      .bind("name", item.name)
      .bind("description", item.description)
      .bind("kind", item.kind.name)
      .bind("createdAt", item.createdAt)
      .execute()
    return AddItemResult.ADDED
  }

  private fun item(rows: ResultSet) =
    WishlistItem(
      id = rows.getObject("id", UUID::class.java),
      ownerId = rows.getObject("owner_id", UUID::class.java),
      authorId = rows.getObject("author_id", UUID::class.java),
      name = rows.getString("name"),
      description = rows.getString("description"),
      kind = WishlistItemKind.valueOf(rows.getString("kind")),
      createdAt = rows.getObject("created_at", OffsetDateTime::class.java).toInstant(),
    )
}

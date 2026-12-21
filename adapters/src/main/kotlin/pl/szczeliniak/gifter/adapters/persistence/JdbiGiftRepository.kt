package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.GiftCounts
import pl.szczeliniak.gifter.core.domain.GiftDirection
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.port.outbound.GiftRepository
import java.time.LocalDate
import java.util.UUID

class JdbiGiftRepository(
  database: Database,
) : GiftRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun giftsOf(
    userId: UUID,
    request: PageRequest,
  ): Page<Gift> =
    jdbi.paged(
      sql =
        """
        SELECT g.id, g.name, g.description, g.gift_date, o.name AS other_name,
               CASE WHEN g.giver_id = :userId THEN 'GIVEN' ELSE 'RECEIVED' END AS direction,
               count(*) OVER() AS total_count
        FROM gifts g
        LEFT JOIN users o ON o.id = CASE WHEN g.giver_id = :userId THEN g.receiver_id ELSE g.giver_id END
        WHERE g.giver_id = :userId OR g.receiver_id = :userId
        ORDER BY g.gift_date DESC, g.created_at DESC, g.id
        """,
      request = request,
      bind = { it.bind("userId", userId) },
      map = { rows ->
        Gift(
          id = rows.getObject("id", UUID::class.java),
          direction = GiftDirection.valueOf(rows.getString("direction")),
          otherPersonName = rows.getString("other_name"),
          name = rows.getString("name"),
          description = rows.getString("description"),
          date = rows.getObject("gift_date", LocalDate::class.java),
        )
      },
    )

  override fun countsOf(userId: UUID): GiftCounts =
    jdbi.read {
      it
        .createQuery(
          """
          SELECT count(*) FILTER (WHERE receiver_id = :userId) AS received,
                 count(*) FILTER (WHERE giver_id = :userId) AS given
          FROM gifts
          WHERE receiver_id = :userId OR giver_id = :userId
          """,
        ).bind("userId", userId)
        .map { rows, _ -> GiftCounts(received = rows.getInt("received"), given = rows.getInt("given")) }
        .one()
    }
}

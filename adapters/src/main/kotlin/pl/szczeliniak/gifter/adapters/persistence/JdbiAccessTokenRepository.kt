package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.AccessToken
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.outbound.AccessTokenRepository
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

class JdbiAccessTokenRepository(
  database: Database,
) : AccessTokenRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun add(
    token: AccessToken,
    passwordHash: Secret,
  ): Boolean =
    jdbi.write {
      it
        .createUpdate(
          """
          INSERT INTO access_tokens (token_hash, user_id, expires_at)
          SELECT :hash, id, :expiresAt FROM users WHERE id = :userId AND password_hash = :passwordHash FOR SHARE
          """,
        ).bind("hash", token.hash)
        .bind("userId", token.userId)
        .bind("expiresAt", token.expiresAt)
        .bind("passwordHash", passwordHash.value)
        .execute()
    } == 1

  override fun deleteExpired(
    userId: UUID,
    now: Instant,
  ) {
    jdbi.write {
      it
        .createUpdate("DELETE FROM access_tokens WHERE user_id = :userId AND expires_at <= :now")
        .bind("userId", userId)
        .bind("now", now)
        .execute()
    }
  }

  override fun delete(hash: String) {
    jdbi.write { it.createUpdate("DELETE FROM access_tokens WHERE token_hash = :hash").bind("hash", hash).execute() }
  }

  override fun deleteAllExpired(now: Instant) {
    jdbi.write { it.createUpdate("DELETE FROM access_tokens WHERE expires_at <= :now").bind("now", now).execute() }
  }

  override fun find(hash: String): AccessToken? =
    jdbi.read {
      it
        .createQuery("SELECT user_id, expires_at FROM access_tokens WHERE token_hash = :hash")
        .bind("hash", hash)
        .map { rows, _ ->
          AccessToken(
            hash = hash,
            userId = rows.getObject("user_id", UUID::class.java),
            expiresAt = rows.getObject("expires_at", OffsetDateTime::class.java).toInstant(),
          )
        }.firstOrNull()
    }
}

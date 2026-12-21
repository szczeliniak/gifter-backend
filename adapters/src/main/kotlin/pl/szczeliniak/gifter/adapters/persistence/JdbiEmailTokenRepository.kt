package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.EmailToken
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

class JdbiEmailTokenRepository(
  database: Database,
) : EmailTokenRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun add(token: EmailToken) {
    jdbi.write {
      it
        .createUpdate(
          "INSERT INTO email_tokens (token_hash, user_id, purpose, expires_at) VALUES (:hash, :userId, :purpose, :expiresAt)",
        ).bind("hash", token.hash)
        .bind("userId", token.userId)
        .bind("purpose", token.purpose.name)
        .bind("expiresAt", token.expiresAt)
        .execute()
    }
  }

  override fun find(
    hash: String,
    purpose: EmailTokenPurpose,
  ): EmailToken? =
    jdbi.read {
      it
        .createQuery("SELECT user_id, expires_at FROM email_tokens WHERE token_hash = :hash AND purpose = :purpose")
        .bind("hash", hash)
        .bind("purpose", purpose.name)
        .map { rows, _ ->
          EmailToken(
            hash = hash,
            userId = rows.getObject("user_id", UUID::class.java),
            purpose = purpose,
            expiresAt = rows.getObject("expires_at", OffsetDateTime::class.java).toInstant(),
          )
        }.firstOrNull()
    }

  override fun deleteAllExpired(now: Instant) {
    jdbi.write { it.createUpdate("DELETE FROM email_tokens WHERE expires_at <= :now").bind("now", now).execute() }
  }

  override fun deleteAll(
    userId: UUID,
    purpose: EmailTokenPurpose,
  ) {
    jdbi.write {
      it
        .createUpdate("DELETE FROM email_tokens WHERE user_id = :userId AND purpose = :purpose")
        .bind("userId", userId)
        .bind("purpose", purpose.name)
        .execute()
    }
  }

  override fun deleteExpired(
    userId: UUID,
    now: Instant,
  ) {
    jdbi.write {
      it
        .createUpdate("DELETE FROM email_tokens WHERE user_id = :userId AND expires_at <= :now")
        .bind("userId", userId)
        .bind("now", now)
        .execute()
    }
  }
}

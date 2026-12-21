package pl.szczeliniak.gifter.adapters.persistence

import org.jdbi.v3.core.Handle
import org.jdbi.v3.core.Jdbi
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

class JdbiUserRepository(
  database: Database,
) : UserRepository {
  private val jdbi: Jdbi = database.jdbi

  override fun add(user: User): Boolean =
    jdbi.write { handle ->
      handle
        .createUpdate("DELETE FROM users WHERE email = :email AND NOT verified")
        .bind("email", user.email)
        .execute()
      handle
        .createUpdate(
          """
          INSERT INTO users (id, email, name, password_hash, color, bio, verified, created_at)
          VALUES (:id, :email, :name, :passwordHash, :color, :bio, :verified, :createdAt)
          ON CONFLICT (email) DO NOTHING
          """,
        ).bind("id", user.id)
        .bind("email", user.email)
        .bind("name", user.name)
        .bind("passwordHash", user.passwordHash.value)
        .bind("color", user.color.name)
        .bind("bio", user.bio)
        .bind("verified", user.verified)
        .bind("createdAt", user.createdAt)
        .execute()
    } == 1

  override fun deleteUnverifiedCreatedBefore(cutoff: Instant) {
    jdbi.write {
      it.createUpdate("DELETE FROM users WHERE NOT verified AND created_at < :cutoff").bind("cutoff", cutoff).execute()
    }
  }

  override fun findByEmail(email: String): User? =
    jdbi.read {
      it
        .createQuery("SELECT * FROM users WHERE email = :email")
        .bind("email", email)
        .map { rows, _ -> user(rows) }
        .firstOrNull()
    }

  override fun findById(userId: UUID): User? =
    jdbi.read {
      it
        .createQuery("SELECT * FROM users WHERE id = :id")
        .bind("id", userId)
        .map { rows, _ -> user(rows) }
        .firstOrNull()
    }

  override fun updateProfile(
    userId: UUID,
    name: String,
    color: Color,
    bio: String,
  ) {
    jdbi.write {
      it
        .createUpdate("UPDATE users SET name = :name, color = :color, bio = :bio WHERE id = :id")
        .bind("name", name)
        .bind("color", color.name)
        .bind("bio", bio)
        .bind("id", userId)
        .execute()
    }
  }

  override fun markVerified(userId: UUID) {
    jdbi.write {
      it.createUpdate("UPDATE users SET verified = true WHERE id = :id").bind("id", userId).execute()
    }
  }

  override fun changePassword(
    userId: UUID,
    currentHash: Secret,
    newHash: Secret,
  ): Boolean =
    jdbi.write {
      val changed =
        it
          .createUpdate("UPDATE users SET password_hash = :newHash WHERE id = :id AND password_hash = :currentHash")
          .bind("newHash", newHash.value)
          .bind("currentHash", currentHash.value)
          .bind("id", userId)
          .execute() == 1
      if (changed) revoke(handle = it, userId = userId)
      changed
    }

  override fun deleteAccount(
    userId: UUID,
    passwordHash: Secret,
  ): Boolean =
    jdbi.write { handle ->
      val email =
        handle
          .createQuery("SELECT email FROM users WHERE id = :id AND password_hash = :hash FOR UPDATE")
          .bind("id", userId)
          .bind("hash", passwordHash.value)
          .mapTo(String::class.java)
          .firstOrNull()
      if (email != null) {
        handle
          .createUpdate(
            """
            DELETE FROM gifts
            WHERE (giver_id = :id AND receiver_id IS NULL) OR (receiver_id = :id AND giver_id IS NULL)
            """,
          ).bind("id", userId)
          .execute()
        handle.createUpdate("DELETE FROM users WHERE id = :id").bind("id", userId).execute()
        handle.createUpdate("DELETE FROM friend_requests WHERE recipient_email = :email").bind("email", email).execute()
      }
      email != null
    }

  override fun resetPassword(
    userId: UUID,
    newHash: Secret,
    tokenHash: String,
  ): Boolean =
    jdbi.write {
      val used =
        it
          .createUpdate("DELETE FROM email_tokens WHERE token_hash = :hash AND user_id = :id AND purpose = :purpose")
          .bind("hash", tokenHash)
          .bind("id", userId)
          .bind("purpose", EmailTokenPurpose.PASSWORD_RESET.name)
          .execute() == 1
      if (used) {
        it
          .createUpdate("UPDATE users SET password_hash = :newHash, verified = true WHERE id = :id")
          .bind("newHash", newHash.value)
          .bind("id", userId)
          .execute()
        revoke(handle = it, userId = userId)
      }
      used
    }

  private fun revoke(
    handle: Handle,
    userId: UUID,
  ) {
    handle.createUpdate("DELETE FROM access_tokens WHERE user_id = :id").bind("id", userId).execute()
    handle
      .createUpdate("DELETE FROM email_tokens WHERE user_id = :id AND purpose = :purpose")
      .bind("id", userId)
      .bind("purpose", EmailTokenPurpose.PASSWORD_RESET.name)
      .execute()
  }

  private fun user(rows: ResultSet): User =
    User(
      id = rows.getObject("id", UUID::class.java),
      email = rows.getString("email"),
      name = rows.getString("name"),
      passwordHash = Secret(rows.getString("password_hash")),
      color = Color.valueOf(rows.getString("color")),
      bio = rows.getString("bio"),
      verified = rows.getBoolean("verified"),
      createdAt = rows.getObject("created_at", OffsetDateTime::class.java).toInstant(),
    )
}

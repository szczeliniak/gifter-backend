package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.AccessToken
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.EmailToken
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AccountRepositoriesIntegrationTest {
  private lateinit var database: Database
  private val users by lazy { JdbiUserRepository(database) }
  private val tokens by lazy { JdbiEmailTokenRepository(database) }
  private val logins by lazy { JdbiAccessTokenRepository(database) }

  @BeforeAll
  fun open() {
    database = Database(TestDatabase.emptyConfig())
    database.migrate()
  }

  @AfterAll
  fun close() {
    database.close()
  }

  @Test
  fun `stores an account and marks it verified`() {
    val user = user("ala@łódź.pl")
    assertTrue(users.add(user))

    assertEquals(user, users.findByEmail("ala@łódź.pl"))
    users.markVerified(user.id)

    assertEquals(user.copy(verified = true), users.findByEmail("ala@łódź.pl"))
    assertNull(users.findByEmail("other@example.com"))
  }

  @Test
  fun `does not add a second account for a verified address`() {
    val first = user("ola@example.com")
    assertTrue(users.add(first))
    users.markVerified(first.id)

    assertFalse(users.add(user("ola@example.com").copy(passwordHash = Secret("other"))))

    assertEquals(first.copy(verified = true), users.findByEmail("ola@example.com"))
  }

  @Test
  fun `replaces an unverified account with its tokens when the address is registered again`() {
    val first = user("ula@example.com").copy(passwordHash = Secret("strangers-hash"))
    assertTrue(users.add(first))
    tokens.add(
      EmailToken(
        hash = "stranger-token",
        userId = first.id,
        purpose = EmailTokenPurpose.VERIFICATION,
        expiresAt = Instant.parse("2026-12-22T10:00:00Z"),
      ),
    )
    val second = user("ula@example.com").copy(name = "Ula", passwordHash = Secret("owners-hash"))

    assertTrue(users.add(second))

    assertEquals(second, users.findByEmail("ula@example.com"))
    assertNull(users.findById(first.id))
    assertNull(tokens.find(hash = "stranger-token", purpose = EmailTokenPurpose.VERIFICATION))
  }

  @Test
  fun `finds a token by hash and purpose until the tokens of the user are deleted`() {
    val user = user("ela@example.com")
    users.add(user)
    val token =
      EmailToken(
        hash = "hash-1",
        userId = user.id,
        purpose = EmailTokenPurpose.VERIFICATION,
        expiresAt = Instant.parse("2026-12-22T10:00:00Z"),
      )
    tokens.add(token)

    assertEquals(token, tokens.find(hash = "hash-1", purpose = EmailTokenPurpose.VERIFICATION))
    assertNull(tokens.find(hash = "hash-2", purpose = EmailTokenPurpose.VERIFICATION))
    tokens.deleteAll(userId = user.id, purpose = EmailTokenPurpose.VERIFICATION)
    assertNull(tokens.find(hash = "hash-1", purpose = EmailTokenPurpose.VERIFICATION))
  }

  @Test
  fun `adds a login token only for the current password`() {
    val user = user("iza@example.com")
    users.add(user)
    val token = login(hash = "login-1", user = user)

    assertFalse(logins.add(token = token, passwordHash = Secret("earlier")))
    assertNull(logins.find("login-1"))
    assertTrue(logins.add(token = token, passwordHash = user.passwordHash))

    assertEquals(token, logins.find("login-1"))
    assertNull(logins.find("login-2"))
  }

  @Test
  fun `a login waits for a password change in progress and then gets no token`() {
    val user = user("race@example.com")
    users.add(user)
    val executor = Executors.newSingleThreadExecutor()
    lateinit var adding: Future<Boolean>

    database.jdbi.useTransaction<RuntimeException> {
      it.createUpdate("UPDATE users SET password_hash = 'changed' WHERE id = :id").bind("id", user.id).execute()
      adding =
        executor.submit<Boolean> { logins.add(token = login(hash = "race", user = user), passwordHash = user.passwordHash) }
      assertThrows(TimeoutException::class.java) { adding.get(500, TimeUnit.MILLISECONDS) }
    }

    assertFalse(adding.get(5, TimeUnit.SECONDS))
    assertNull(logins.find("race"))
    executor.close()
  }

  @Test
  fun `deletes only the expired tokens of one user`() {
    val user = user("old@example.com")
    val other = user("older@example.com")
    users.add(user)
    users.add(other)
    val now = Instant.parse("2026-12-21T10:00:00Z")

    listOf(Triple(first = "gone", second = user, third = now), Triple(first = "kept", second = user, third = now.plusSeconds(1)))
      .plus(Triple(first = "other", second = other, third = now))
      .forEach { (hash, owner, expiresAt) ->
        logins.add(token = login(hash = hash, user = owner).copy(expiresAt = expiresAt), passwordHash = owner.passwordHash)
        tokens.add(
          EmailToken(hash = hash, userId = owner.id, purpose = EmailTokenPurpose.VERIFICATION, expiresAt = expiresAt),
        )
      }

    logins.deleteExpired(userId = user.id, now = now)
    tokens.deleteExpired(userId = user.id, now = now)

    assertEquals(listOf(null, "kept", "other"), listOf("gone", "kept", "other").map { logins.find(it)?.hash })
    assertEquals(
      listOf(null, "kept", "other"),
      listOf("gone", "kept", "other").map { tokens.find(hash = it, purpose = EmailTokenPurpose.VERIFICATION)?.hash },
    )
  }

  @Test
  fun `deletes one login token, leaving the others of the user`() {
    val user = user("out@example.com")
    users.add(user)
    listOf("first", "second").forEach { logins.add(token = login(hash = it, user = user), passwordHash = user.passwordHash) }

    logins.delete("first")
    logins.delete("unknown")

    assertEquals(listOf(null, "second"), listOf("first", "second").map { logins.find(it)?.hash })
  }

  @Test
  fun `deletes the expired login tokens of all users`() {
    val users = listOf(user("sweep-1@example.com"), user("sweep-2@example.com"))
    val now = Instant.parse("2026-12-21T10:00:00Z")
    users.forEachIndexed { index, owner ->
      this.users.add(owner)
      listOf("gone-$index" to now, "kept-$index" to now.plusSeconds(1)).forEach { (hash, expiresAt) ->
        logins.add(token = login(hash = hash, user = owner).copy(expiresAt = expiresAt), passwordHash = owner.passwordHash)
      }
    }

    logins.deleteAllExpired(now)

    val found = listOf("gone-0", "kept-0", "gone-1", "kept-1").map { logins.find(it)?.hash }
    assertEquals(listOf(null, "kept-0", null, "kept-1"), found)
  }

  @Test
  fun `deletes the expired verification and reset links of all users`() {
    val owner = user("links@example.com")
    users.add(owner)
    users.markVerified(owner.id)
    val now = Instant.parse("2026-12-21T10:00:00Z")
    listOf("gone-link" to now, "kept-link" to now.plusSeconds(1)).forEach { (hash, expiresAt) ->
      tokens.add(EmailToken(hash = hash, userId = owner.id, purpose = EmailTokenPurpose.PASSWORD_RESET, expiresAt = expiresAt))
    }

    tokens.deleteAllExpired(now)

    assertNull(tokens.find(hash = "gone-link", purpose = EmailTokenPurpose.PASSWORD_RESET))
    assertEquals("kept-link", tokens.find(hash = "kept-link", purpose = EmailTokenPurpose.PASSWORD_RESET)?.hash)
  }

  @Test
  fun `deletes the accounts nobody verified before the cutoff, with their links, and nothing else`() {
    val cutoff = Instant.parse("2026-12-14T10:00:00Z")
    val abandoned = user("abandoned@example.com").copy(createdAt = cutoff.minusSeconds(1))
    val recent = user("recent@example.com").copy(createdAt = cutoff)
    val verified = user("old-verified@example.com").copy(createdAt = cutoff.minusSeconds(86_400))
    listOf(abandoned, recent, verified).forEach { users.add(it) }
    users.markVerified(verified.id)
    tokens.add(EmailToken(hash = "abandoned-link", userId = abandoned.id, purpose = EmailTokenPurpose.VERIFICATION, expiresAt = cutoff))

    users.deleteUnverifiedCreatedBefore(cutoff)

    assertNull(users.findById(abandoned.id))
    assertNull(tokens.find(hash = "abandoned-link", purpose = EmailTokenPurpose.VERIFICATION))
    assertEquals(recent, users.findById(recent.id))
    assertEquals(verified.copy(verified = true), users.findById(verified.id))
  }

  @Test
  fun `reads a user by id and changes the profile`() {
    val user = user("pro@example.com")
    users.add(user)

    users.updateProfile(userId = user.id, name = "Ola", color = Color.CORAL, bio = "Zażółć 🎁")

    assertEquals(user.copy(name = "Ola", color = Color.CORAL, bio = "Zażółć 🎁"), users.findById(user.id))
    assertNull(users.findById(UUID.randomUUID()))
  }

  @Test
  fun `changes the password of one user only, removing their logins and reset links`() {
    val user = user("una@example.com")
    val other = user("uno@example.com")
    listOf(user, other).forEach {
      users.add(it)
      logins.add(token = login(hash = "login-${it.email}", user = it), passwordHash = it.passwordHash)
      tokens.add(resetToken(hash = "reset-${it.email}", user = it))
    }

    assertFalse(users.changePassword(userId = user.id, currentHash = Secret("earlier"), newHash = Secret("changed")))
    assertEquals(user, users.findById(user.id))
    assertTrue(users.changePassword(userId = user.id, currentHash = user.passwordHash, newHash = Secret("changed")))

    assertEquals(user.copy(passwordHash = Secret("changed")), users.findById(user.id))
    assertEquals(other, users.findById(other.id))
    assertNull(logins.find("login-una@example.com"))
    assertNull(tokens.find(hash = "reset-una@example.com", purpose = EmailTokenPurpose.PASSWORD_RESET))
    assertEquals(login(hash = "login-uno@example.com", user = other), logins.find("login-uno@example.com"))
    assertEquals(
      resetToken(hash = "reset-uno@example.com", user = other),
      tokens.find(hash = "reset-uno@example.com", purpose = EmailTokenPurpose.PASSWORD_RESET),
    )
  }

  @Test
  fun `lets a reset link change the password only once, also when used twice at once`() {
    val user = user("twice@example.com")
    users.add(user)
    logins.add(token = login(hash = "twice", user = user), passwordHash = user.passwordHash)
    tokens.add(resetToken(hash = "link", user = user))
    val executor = Executors.newFixedThreadPool(2)

    val results =
      executor
        .invokeAll(
          listOf("first", "second").map { hash ->
            Callable { hash to users.resetPassword(userId = user.id, newHash = Secret(hash), tokenHash = "link") }
          },
        ).map { it.get() }
    executor.close()

    val winner = results.single { it.second }.first
    assertEquals(user.copy(passwordHash = Secret(winner), verified = true), users.findById(user.id))
    assertNull(logins.find("twice"))
    assertFalse(users.resetPassword(userId = user.id, newHash = Secret("third"), tokenHash = "link"))
  }

  private fun resetToken(
    hash: String,
    user: User,
  ) = EmailToken(
    hash = hash,
    userId = user.id,
    purpose = EmailTokenPurpose.PASSWORD_RESET,
    expiresAt = Instant.parse("2026-12-22T10:00:00Z"),
  )

  private fun login(
    hash: String,
    user: User,
  ) = AccessToken(hash = hash, userId = user.id, expiresAt = Instant.parse("2027-01-20T10:00:00Z"))

  private fun user(email: String) =
    User(
      id = UUID.randomUUID(),
      email = email,
      name = "Zażółć",
      passwordHash = Secret("hash"),
      color = Color.MINT,
      bio = "",
      verified = false,
      createdAt = Instant.parse("2026-12-21T10:00:00Z"),
    )
}

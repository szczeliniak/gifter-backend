package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.AccessToken
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.Login
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.UnauthorizedException
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.tokenHash
import pl.szczeliniak.gifter.core.port.outbound.AccessTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class AuthenticationServiceTest {
  private val now = Instant.parse("2026-12-21T10:00:00Z")
  private val token = Secret("token")
  private val password = Secret("password1")
  private val user =
    User(
      id = UUID.randomUUID(),
      email = "ala@example.com",
      name = "Ala",
      passwordHash = Secret("hashed"),
      color = Color.BLUE,
      bio = "",
      verified = true,
      createdAt = now,
    )
  private val users = mockk<UserRepository>()
  private val tokens = mockk<AccessTokenRepository>(relaxUnitFun = true)
  private val emailTokens = mockk<EmailTokenRepository>(relaxUnitFun = true)
  private val decoy = Secret("decoy")
  private val passwords = mockk<PasswordHasher> { every { hash(any()) } returns decoy }
  private val tokenGenerator = mockk<TokenGenerator> { every { newToken() } returns token }
  private val service =
    AuthenticationService(
      users = users,
      tokens = tokens,
      emailTokens = emailTokens,
      passwords = passwords,
      tokenGenerator = tokenGenerator,
      clock = Clock.fixed(now, ZoneOffset.UTC),
    )
  private val stored = AccessToken(hash = tokenHash(token), userId = user.id, expiresAt = now + Duration.ofDays(30))

  @Test
  fun `signs in with a token valid for 30 days`() {
    every { users.findByEmail("ala@example.com") } returns user
    every { passwords.verify(password = password, hash = user.passwordHash) } returns true
    every { tokens.add(token = stored, passwordHash = user.passwordHash) } returns true

    val login = service.login(email = " Ala@Example.com ", password = password)

    assertEquals(Login(token = token, user = user), login)
    verify(exactly = 1) { users.findByEmail("ala@example.com") }
    verify(exactly = 1) { passwords.verify(password = password, hash = user.passwordHash) }
    verify(exactly = 1) { tokenGenerator.newToken() }
    verify(exactly = 1) { tokens.deleteExpired(userId = user.id, now = now) }
    verify(exactly = 1) { tokens.add(token = stored, passwordHash = user.passwordHash) }
  }

  @Test
  fun `tells that an address is unverified only to someone who knows the password`() {
    every { users.findByEmail("ala@example.com") } returns user.copy(verified = false)
    every { passwords.verify(password = password, hash = user.passwordHash) } returnsMany listOf(true, false)

    assertThrows(ForbiddenException::class.java) { service.login(email = user.email, password = password) }
    assertThrows(UnauthorizedException::class.java) { service.login(email = user.email, password = password) }

    verify(exactly = 2) { passwords.verify(password = password, hash = user.passwordHash) }
    verify(exactly = 0) { tokens.add(token = any(), passwordHash = any()) }
  }

  @Test
  fun `checks a password even without an account, so that the timing does not tell`() {
    every { users.findByEmail("nobody@example.com") } returns null
    every { passwords.verify(password = password, hash = decoy) } returns true

    listOf("nobody@example.com", "not an address").forEach {
      assertThrows(UnauthorizedException::class.java, { service.login(email = it, password = password) }, it)
    }

    verify(exactly = 1) { users.findByEmail(any()) }
    verify(exactly = 1) { passwords.hash(any()) }
    verify(exactly = 2) { passwords.verify(password = password, hash = decoy) }
    verify(exactly = 0) { tokens.add(token = any(), passwordHash = any()) }
  }

  @Test
  fun `gives no token when the password was changed while it was being checked`() {
    every { users.findByEmail(user.email) } returns user
    every { passwords.verify(password = password, hash = user.passwordHash) } returns true
    every { tokens.add(token = stored, passwordHash = user.passwordHash) } returns false

    assertThrows(UnauthorizedException::class.java) { service.login(email = user.email, password = password) }

    verify(exactly = 1) { users.findByEmail(user.email) }
    verify(exactly = 1) { passwords.verify(password = password, hash = user.passwordHash) }
    verify(exactly = 1) { tokenGenerator.newToken() }
    verify(exactly = 1) { tokens.add(token = stored, passwordHash = user.passwordHash) }
  }

  @Test
  fun `accepts a token until it expires`() {
    every { tokens.find(tokenHash(token)) } returnsMany
      listOf(stored.copy(expiresAt = now.plusSeconds(1)), stored.copy(expiresAt = now), null)

    assertEquals(user.id, service.authenticate(token))
    repeat(2) { assertThrows(UnauthorizedException::class.java) { service.authenticate(token) } }

    verify(exactly = 3) { tokens.find(tokenHash(token)) }
  }

  @Test
  fun `signs out by forgetting the token of the request only`() {
    service.logout(token)

    verify(exactly = 1) { tokens.delete(tokenHash(token)) }
    verify(exactly = 0) { tokens.deleteExpired(userId = any(), now = any()) }
  }

  @Test
  fun `removes the expired logins and links of all users and the accounts not verified within a week`() {
    every { users.deleteUnverifiedCreatedBefore(any()) } returns Unit

    service.removeExpired()

    verify(exactly = 1) { tokens.deleteAllExpired(now) }
    verify(exactly = 1) { emailTokens.deleteAllExpired(now) }
    verify(exactly = 1) { users.deleteUnverifiedCreatedBefore(now - Duration.ofDays(7)) }
  }
}

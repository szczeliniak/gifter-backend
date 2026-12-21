package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.EmailToken
import pl.szczeliniak.gifter.core.domain.EmailTokenPurpose
import pl.szczeliniak.gifter.core.domain.GoneException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Mail
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.tokenHash
import pl.szczeliniak.gifter.core.port.outbound.EmailTokenRepository
import pl.szczeliniak.gifter.core.port.outbound.Mailer
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.TokenGenerator
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class PasswordResetServiceTest {
  private val now = Instant.parse("2026-12-21T10:00:00Z")
  private val token = Secret("token")
  private val user =
    User(
      id = UUID.randomUUID(),
      email = "ala@example.com",
      name = "Ala",
      passwordHash = Secret("old"),
      color = Color.CORAL,
      bio = "",
      verified = false,
      createdAt = now,
    )
  private val users = mockk<UserRepository>(relaxUnitFun = true)
  private val tokens = mockk<EmailTokenRepository>(relaxUnitFun = true)
  private val passwords = mockk<PasswordHasher> { every { hash(Secret("password2")) } returns Secret("new") }
  private val tokenGenerator = mockk<TokenGenerator> { every { newToken() } returns token }
  private val mailer = mockk<Mailer>(relaxUnitFun = true)
  private val service =
    PasswordResetService(
      users = users,
      tokens = tokens,
      passwords = passwords,
      tokenGenerator = tokenGenerator,
      mailer = mailer,
      clock = Clock.fixed(now, ZoneOffset.UTC),
    )
  private val stored =
    EmailToken(
      hash = tokenHash(token),
      userId = user.id,
      purpose = EmailTokenPurpose.PASSWORD_RESET,
      expiresAt = now.plusSeconds(3600),
    )

  @Test
  fun `mails a link valid for an hour`() {
    every { users.findByEmail("ala@example.com") } returns user

    service.requestReset(" Ala@Example.com ")

    verify(exactly = 1) { users.findByEmail("ala@example.com") }
    verify(exactly = 1) { tokenGenerator.newToken() }
    verify(exactly = 1) { tokens.deleteExpired(userId = user.id, now = now) }
    verify(exactly = 1) { tokens.add(stored) }
    verify(exactly = 1) { mailer.send(Mail.PasswordReset(recipient = "ala@example.com", token = token)) }
  }

  @Test
  fun `does nothing for an unknown address`() {
    every { users.findByEmail("nobody@example.com") } returns null

    service.requestReset("nobody@example.com")

    verify(exactly = 1) { users.findByEmail("nobody@example.com") }
    verify(exactly = 0) { tokens.add(any()) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `sets the password with a valid link`() {
    every { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.PASSWORD_RESET) } returns stored
    every { users.resetPassword(userId = user.id, newHash = Secret("new"), tokenHash = tokenHash(token)) } returns true

    service.reset(token = token, password = "password2")

    verify(exactly = 1) { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.PASSWORD_RESET) }
    verify(exactly = 1) { passwords.hash(Secret("password2")) }
    verify(exactly = 1) { users.resetPassword(userId = user.id, newHash = Secret("new"), tokenHash = tokenHash(token)) }
  }

  @Test
  fun `refuses a link that another request has used in the meantime`() {
    every { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.PASSWORD_RESET) } returns stored
    every { users.resetPassword(userId = user.id, newHash = Secret("new"), tokenHash = tokenHash(token)) } returns false

    assertThrows(NotFoundException::class.java) { service.reset(token = token, password = "password2") }

    verify(exactly = 1) { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.PASSWORD_RESET) }
    verify(exactly = 1) { passwords.hash(Secret("password2")) }
    verify(exactly = 1) { users.resetPassword(userId = user.id, newHash = Secret("new"), tokenHash = tokenHash(token)) }
  }

  @Test
  fun `changes nothing for an unknown or expired token, or a short password`() {
    every { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.PASSWORD_RESET) } returnsMany
      listOf(null, stored.copy(expiresAt = now))

    assertThrows(NotFoundException::class.java) { service.reset(token = token, password = "password2") }
    assertThrows(GoneException::class.java) { service.reset(token = token, password = "password2") }
    assertThrows(InvalidInputException::class.java) { service.reset(token = token, password = "short") }

    verify(exactly = 2) { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.PASSWORD_RESET) }
    verify(exactly = 0) { users.resetPassword(userId = any(), newHash = any(), tokenHash = any()) }
    verify(exactly = 0) { passwords.hash(any()) }
  }
}

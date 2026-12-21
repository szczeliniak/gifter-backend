package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ConflictException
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
import kotlin.random.Random

class RegistrationServiceTest {
  private val now = Instant.parse("2026-12-21T10:00:00Z")
  private val id = UUID.randomUUID()
  private val token = Secret("token")
  private val users = mockk<UserRepository>(relaxUnitFun = true)
  private val tokens = mockk<EmailTokenRepository>(relaxUnitFun = true)
  private val passwords = mockk<PasswordHasher> { every { hash(Secret("password1")) } returns Secret("hashed") }
  private val tokenGenerator = mockk<TokenGenerator> { every { newToken() } returns token }
  private val mailer = mockk<Mailer>(relaxUnitFun = true)
  private val service =
    RegistrationService(
      users = users,
      tokens = tokens,
      passwords = passwords,
      tokenGenerator = tokenGenerator,
      ids = { id },
      mailer = mailer,
      clock = Clock.fixed(now, ZoneOffset.UTC),
      random = Random(1),
    )
  private val user =
    User(
      id = id,
      email = "ala@example.com",
      name = "Ala",
      passwordHash = Secret("hashed"),
      color = Color.entries.random(Random(1)),
      bio = "",
      verified = false,
      createdAt = now,
    )
  private val storedToken =
    EmailToken(
      hash = tokenHash(token),
      userId = id,
      purpose = EmailTokenPurpose.VERIFICATION,
      expiresAt = now.plusSeconds(24 * 3600),
    )
  private val mail = Mail.Verification(recipient = "ala@example.com", token = token)

  @Test
  fun `registers an unverified account and mails the link`() {
    every { users.add(user) } returns true

    service.register(name = " Ala ", email = " Ala@Example.com", password = "password1")

    verify(exactly = 1) { passwords.hash(Secret("password1")) }
    verify(exactly = 1) { users.add(user) }
    verify(exactly = 1) { tokenGenerator.newToken() }
    verify(exactly = 1) { tokens.deleteExpired(userId = id, now = now) }
    verify(exactly = 1) { tokens.add(storedToken) }
    verify(exactly = 1) { mailer.send(mail) }
  }

  @Test
  fun `refuses a taken address without mailing anything`() {
    every { users.add(user) } returns false

    assertThrows(ConflictException::class.java) {
      service.register(name = "Ala", email = "ala@example.com", password = "password1")
    }

    verify(exactly = 1) { users.add(user) }
    verify(exactly = 0) { tokens.add(any()) }
    verify(exactly = 0) { mailer.send(any()) }
  }

  @Test
  fun `refuses invalid data without storing anything`() {
    listOf(
      Triple(first = " ", second = "ala@example.com", third = "password1"),
      Triple(first = "a".repeat(101), second = "ala@example.com", third = "password1"),
      Triple(first = "Ala", second = "ala", third = "password1"),
      Triple(first = "Ala", second = "ala@example.com", third = "short"),
    ).forEach { (name, email, password) ->
      assertThrows(InvalidInputException::class.java) { service.register(name = name, email = email, password = password) }
    }

    verify(exactly = 0) { users.add(any()) }
  }

  @Test
  fun `verifies the account of a valid token and forgets the tokens`() {
    every { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.VERIFICATION) } returns
      storedToken.copy(expiresAt = now.plusSeconds(1))

    service.verifyEmail(token)

    verify(exactly = 1) { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.VERIFICATION) }
    verify(exactly = 1) { users.markVerified(id) }
    verify(exactly = 1) { tokens.deleteAll(userId = id, purpose = EmailTokenPurpose.VERIFICATION) }
  }

  @Test
  fun `refuses an unknown or expired token`() {
    every { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.VERIFICATION) } returnsMany
      listOf(null, storedToken.copy(expiresAt = now))

    assertThrows(NotFoundException::class.java) { service.verifyEmail(token) }
    assertThrows(GoneException::class.java) { service.verifyEmail(token) }

    verify(exactly = 2) { tokens.find(hash = tokenHash(token), purpose = EmailTokenPurpose.VERIFICATION) }
    verify(exactly = 0) { users.markVerified(any()) }
  }

  @Test
  fun `mails a new link to an unverified account only`() {
    every { users.findByEmail("ala@example.com") } returnsMany listOf(user, user.copy(verified = true), null)

    repeat(3) { service.resendVerification(" ALA@example.com ") }

    verify(exactly = 3) { users.findByEmail("ala@example.com") }
    verify(exactly = 1) { tokenGenerator.newToken() }
    verify(exactly = 1) { tokens.deleteExpired(userId = id, now = now) }
    verify(exactly = 1) { tokens.add(storedToken) }
    verify(exactly = 1) { mailer.send(mail) }
  }
}

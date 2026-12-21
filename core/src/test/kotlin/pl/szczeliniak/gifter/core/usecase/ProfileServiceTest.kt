package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.ErrorCode
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.port.outbound.PasswordHasher
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import java.time.Instant
import java.util.UUID

class ProfileServiceTest {
  private val user =
    User(
      id = UUID.randomUUID(),
      email = "ala@example.com",
      name = "Ala",
      passwordHash = Secret("old"),
      color = Color.SAGE,
      bio = "",
      verified = true,
      createdAt = Instant.EPOCH,
    )
  private val own = user.id.toString()
  private val users = mockk<UserRepository>(relaxUnitFun = true) { every { findById(user.id) } returns user }
  private val passwords = mockk<PasswordHasher>()
  private val service = ProfileService(users = users, passwords = passwords)

  @Test
  fun `deletes the own account after the password is confirmed`() {
    every { passwords.verify(password = Secret("password1"), hash = user.passwordHash) } returns true
    every { users.deleteAccount(userId = user.id, passwordHash = user.passwordHash) } returns true

    service.deleteAccount(userId = user.id, profileId = own, password = Secret("password1"))

    verify(exactly = 1) { users.findById(user.id) }
    verify(exactly = 1) { passwords.verify(password = Secret("password1"), hash = user.passwordHash) }
    verify(exactly = 1) { users.deleteAccount(userId = user.id, passwordHash = user.passwordHash) }
  }

  @Test
  fun `keeps the account for a wrong password, or one changed while it was checked`() {
    every { passwords.verify(password = Secret("wrong"), hash = user.passwordHash) } returns false
    every { passwords.verify(password = Secret("password1"), hash = user.passwordHash) } returns true
    every { users.deleteAccount(userId = user.id, passwordHash = user.passwordHash) } returns false

    val wrong =
      assertThrows(InvalidInputException::class.java) {
        service.deleteAccount(userId = user.id, profileId = own, password = Secret("wrong"))
      }
    val changed =
      assertThrows(InvalidInputException::class.java) {
        service.deleteAccount(userId = user.id, profileId = own, password = Secret("password1"))
      }

    assertEquals(ErrorCode.WRONG_PASSWORD, wrong.code)
    assertEquals(ErrorCode.WRONG_PASSWORD, changed.code)

    verify(exactly = 1) { passwords.verify(password = Secret("wrong"), hash = user.passwordHash) }
    verify(exactly = 1) { passwords.verify(password = Secret("password1"), hash = user.passwordHash) }
    verify(exactly = 1) { users.deleteAccount(userId = user.id, passwordHash = user.passwordHash) }
  }

  @Test
  fun `refuses to delete another account, without checking anything`() {
    assertThrows(ForbiddenException::class.java) {
      service.deleteAccount(userId = user.id, profileId = UUID.randomUUID().toString(), password = Secret("password1"))
    }

    verify(exactly = 0) { users.findById(any()) }
    verify(exactly = 0) { users.deleteAccount(userId = any(), passwordHash = any()) }
  }

  @Test
  fun `shows the own profile`() {
    assertEquals(user, service.profile(userId = user.id, profileId = own.uppercase()))
    verify(exactly = 1) { users.findById(user.id) }
  }

  @Test
  fun `refuses any other profile, existing or not`() {
    listOf(UUID.randomUUID().toString(), "abc", "").forEach { other ->
      assertThrows(ForbiddenException::class.java) { service.profile(userId = user.id, profileId = other) }
      assertThrows(ForbiddenException::class.java) {
        service.update(userId = user.id, profileId = other, name = "X", color = Color.BLUE, bio = "")
      }
      assertThrows(ForbiddenException::class.java) {
        service.changePassword(userId = user.id, profileId = other, currentPassword = Secret("a"), newPassword = "password2")
      }
    }

    verify(exactly = 0) { users.findById(any()) }
    verify(exactly = 0) { users.updateProfile(userId = any(), name = any(), color = any(), bio = any()) }
    verify(exactly = 0) { users.changePassword(userId = any(), currentHash = any(), newHash = any()) }
  }

  @Test
  fun `stores a trimmed name and description`() {
    service.update(userId = user.id, profileId = own, name = " Ola ", color = Color.PINK, bio = " lubię książki ")

    verify(exactly = 1) { users.updateProfile(userId = user.id, name = "Ola", color = Color.PINK, bio = "lubię książki") }
  }

  @Test
  fun `refuses a missing name and a too long description`() {
    listOf(" " to "", "Ola" to "a".repeat(201)).forEach { (name, bio) ->
      assertThrows(InvalidInputException::class.java) {
        service.update(userId = user.id, profileId = own, name = name, color = Color.PINK, bio = bio)
      }
    }

    verify(exactly = 0) { users.updateProfile(userId = any(), name = any(), color = any(), bio = any()) }
  }

  @Test
  fun `changes the password`() {
    every { passwords.verify(password = Secret("password1"), hash = user.passwordHash) } returns true
    every { passwords.hash(Secret("password2")) } returns Secret("new")
    every { users.changePassword(userId = user.id, currentHash = user.passwordHash, newHash = Secret("new")) } returns true

    service.changePassword(userId = user.id, profileId = own, currentPassword = Secret("password1"), newPassword = "password2")

    verify(exactly = 1) { users.findById(user.id) }
    verify(exactly = 1) { passwords.verify(password = Secret("password1"), hash = user.passwordHash) }
    verify(exactly = 1) { passwords.hash(Secret("password2")) }
    verify(exactly = 1) {
      users.changePassword(userId = user.id, currentHash = user.passwordHash, newHash = Secret("new"))
    }
  }

  @Test
  fun `refuses a change when the password was replaced in the meantime`() {
    every { passwords.verify(password = Secret("password1"), hash = user.passwordHash) } returns true
    every { passwords.hash(Secret("password2")) } returns Secret("new")
    every { users.changePassword(userId = user.id, currentHash = user.passwordHash, newHash = Secret("new")) } returns false

    assertThrows(InvalidInputException::class.java) {
      service.changePassword(userId = user.id, profileId = own, currentPassword = Secret("password1"), newPassword = "password2")
    }

    verify(exactly = 1) { users.findById(user.id) }
    verify(exactly = 1) { passwords.verify(password = Secret("password1"), hash = user.passwordHash) }
    verify(exactly = 1) { passwords.hash(Secret("password2")) }
    verify(exactly = 1) {
      users.changePassword(userId = user.id, currentHash = user.passwordHash, newHash = Secret("new"))
    }
  }

  @Test
  fun `keeps the password when the current one is wrong or the new one too short`() {
    every { passwords.verify(password = Secret("wrong"), hash = user.passwordHash) } returns false

    val codes =
      listOf("password2", "short").map {
        assertThrows(InvalidInputException::class.java) {
          service.changePassword(userId = user.id, profileId = own, currentPassword = Secret("wrong"), newPassword = it)
        }.code
      }

    assertEquals(listOf(ErrorCode.WRONG_PASSWORD, null), codes)

    verify(exactly = 1) { users.findById(user.id) }
    verify(exactly = 1) { passwords.verify(password = Secret("wrong"), hash = user.passwordHash) }
    verify(exactly = 0) { users.changePassword(userId = any(), currentHash = any(), newHash = any()) }
    verify(exactly = 0) { passwords.hash(any()) }
  }
}

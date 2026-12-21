package pl.szczeliniak.gifter.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PasswordTest {
  @Test
  fun `takes a password of eight characters as typed`() {
    assertEquals(Secret(" 123456 "), newPassword(" 123456 "))
  }

  @Test
  fun `rejects a shorter password, counting characters`() {
    listOf("1234567", "🎁🎁🎁🎁").forEach { assertThrows(InvalidInputException::class.java, { newPassword(it) }, it) }
  }

  @Test
  fun `takes a password of 256 characters and rejects a longer one, counting characters`() {
    assertEquals(Secret("a".repeat(256)), newPassword("a".repeat(256)))
    assertEquals(Secret("🎁".repeat(256)), newPassword("🎁".repeat(256)))
    listOf("a".repeat(257), "🎁".repeat(257)).forEach {
      assertThrows(InvalidInputException::class.java, { newPassword(it) }, it.take(3))
    }
  }

  @Test
  fun `hashes a token with SHA-256`() {
    assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", tokenHash(Secret("abc")))
  }
}

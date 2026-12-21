package pl.szczeliniak.gifter.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class TextTest {
  @Test
  fun `removes surrounding spaces`() {
    assertEquals("Ala Kot", requiredText(field = "name", value = " \t Ala Kot\n ", maxLength = 100))
  }

  @Test
  fun `keeps a name on one line, but not an optional text`() {
    listOf("a\nb", "a\r\nb", "a\tb", "a\u2028b", "a\u0085b", "a\u202Eb", "a\u2066b", "a\u200Fb").forEach {
      assertThrows(InvalidInputException::class.java, { requiredText(field = "name", value = it, maxLength = 100) }, it)
    }
    assertEquals("a\nb", optionalText(field = "bio", value = "a\nb", maxLength = 100))
  }

  @Test
  fun `counts an emoji as one character, after trimming`() {
    assertEquals("🎁🎁", requiredText(field = "name", value = "  🎁🎁  ", maxLength = 2))
    assertThrows(InvalidInputException::class.java) { requiredText(field = "name", value = "abc", maxLength = 2) }
  }

  @Test
  fun `requires a text only when it is mandatory`() {
    assertEquals("", optionalText(field = "bio", value = "   ", maxLength = 10))
    val error = assertThrows(InvalidInputException::class.java) { requiredText(field = "name", value = "   ", maxLength = 10) }

    assertEquals("name is required", error.message)
  }

  @Test
  fun `rejects a character the database cannot store without repeating the value`() {
    val error =
      assertThrows(InvalidInputException::class.java) { optionalText(field = "bio", value = "secret\u0000", maxLength = 100) }

    assertEquals("bio contains a forbidden character", error.message)
  }
}

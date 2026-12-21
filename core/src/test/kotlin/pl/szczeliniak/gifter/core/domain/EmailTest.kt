package pl.szczeliniak.gifter.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class EmailTest {
  @Test
  fun `trims and lowercases an address`() {
    assertEquals("jan.kowalski+gifter@example.com", normalizeEmail("  Jan.Kowalski+Gifter@Example.COM "))
  }

  @Test
  fun `stores a non-ASCII domain the same way, however it is written`() {
    assertEquals("jan@łódź.pl", normalizeEmail("jan@ŁÓDŹ.pl"))
    assertEquals("jan@łódź.pl", normalizeEmail("jan@xn--d-uga0v4h.pl"))
  }

  @Test
  fun `accepts a domain written with combining accents or partly in ASCII`() {
    assertEquals("jan@łódź.pl", normalizeEmail("jan@\u0142o\u0301dz\u0301.pl"))
    assertEquals("jan@łódź.рф", normalizeEmail("jan@łódź.xn--p1ai"))
  }

  @Test
  fun `refuses a domain that the conversion would turn into another one`() {
    assertThrows(InvalidInputException::class.java) { normalizeEmail("jan@faß.de") }
    assertEquals("jan@xn--fa-hia.de", normalizeEmail("jan@xn--fa-hia.de"))
  }

  @Test
  fun `rejects what is not an address`() {
    listOf(
      "",
      "jan",
      "@example.com",
      "jan@",
      "jan@localhost",
      "jan@@example.com",
      "jan kowalski@example.com",
      "jan@exa mple.com",
      "jan@example..com",
      "jan@example.com.",
      "zażółć@example.com",
      "jan@example.com\r\nbcc: x@example.com",
      "a".repeat(250) + "@example.com",
    ).forEach { assertThrows(InvalidInputException::class.java, { normalizeEmail(it) }, it) }
  }
}

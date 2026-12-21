package pl.szczeliniak.gifter.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class IdTest {
  @Test
  fun `reads an id`() {
    val id = UUID.randomUUID()

    assertEquals(id, parseId(id.toString()))
    assertEquals(id, parseId(id.toString().uppercase()))
  }

  @Test
  fun `treats a malformed id as unknown`() {
    listOf("", "abc", "1-1-1-1-1", "z".repeat(36), "000000001-001-0001-0001-000000000001").forEach {
      assertThrows(NotFoundException::class.java, { parseId(it) }, it)
    }
  }
}

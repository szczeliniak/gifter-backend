package pl.szczeliniak.gifter.adapters.http

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.slf4j.MDC
import java.util.UUID

class RequestLoggingHandlerTest {
  @Test
  fun `keeps an id of the caller that is short and has no unusual characters`() {
    listOf("abc", "A1._-z", "a".repeat(64), "6f9619ff-8b86-4d01-b42d-00c04fc964ff").forEach {
      assertEquals(it, requestIdFor(it))
    }
  }

  @Test
  fun `replaces a missing or unsafe id with a new one`() {
    listOf(null, "", " ", "bad id", "a".repeat(65), "x;y", "<script>", "zażółć", "a\nb").forEach {
      val id = requestIdFor(it)

      assertNotEquals(it, id)
      assertEquals(id, UUID.fromString(id).toString())
    }
  }

  @Test
  fun `makes a different id for each request`() {
    assertNotEquals(requestIdFor(null), requestIdFor(null))
  }

  @Test
  fun `sets the id in the logs for the time of the block, and restores what was there`() {
    MDC.put("requestId", "outer")

    val inside = withRequestId(id = "inner") { MDC.get("requestId") }

    assertEquals("inner", inside)
    assertEquals("outer", MDC.get("requestId"))
    MDC.remove("requestId")
    withRequestId(id = "inner") { }
    assertNull(MDC.get("requestId"))
  }

  @Test
  fun `writes a path of printable characters as it is`() {
    val path = "/api/wishlist-items/6f9619ff-8b86-4d01-b42d-00c04fc964ff?x=1~"

    assertEquals(path, printable(path))
  }

  @Test
  fun `writes any other character of a path as a question mark`() {
    assertEquals("/a?b?c?d??e", printable("/a\nb\u001bc\rd\u0000\u007fe"))
    assertEquals("/za????", printable("/zażółć"))
  }

  @Test
  fun `leaves the logs as they are without an id`() {
    assertTrue(withRequestId(id = null) { MDC.get("requestId") == null })
  }
}

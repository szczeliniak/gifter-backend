package pl.szczeliniak.gifter

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class HttpPortTest {
  @Test
  fun `uses 8888 when the variable is not set`() {
    assertEquals(8888, httpPort(emptyMap()))
  }

  @Test
  fun `reads the port from HTTP_PORT`() {
    listOf(1, 9000, 65535).forEach { port ->
      assertEquals(port, httpPort(mapOf("HTTP_PORT" to port.toString())))
    }
  }

  @Test
  fun `rejects invalid values`() {
    listOf("", "abc", "0", "-1", "65536").forEach { value ->
      val error = assertThrows(IllegalArgumentException::class.java) { httpPort(mapOf("HTTP_PORT" to value)) }

      assertEquals("HTTP_PORT must be a number between 1 and 65535, but was '$value'", error.message)
    }
  }
}

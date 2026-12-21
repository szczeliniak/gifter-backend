package pl.szczeliniak.gifter.core.usecase

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Greeting

class GetHelloWorldServiceTest {
  @Test
  fun `returns hello world greeting`() {
    assertEquals(Greeting("Hello, World!"), GetHelloWorldService().getHelloWorld())
  }
}

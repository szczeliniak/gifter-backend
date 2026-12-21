package pl.szczeliniak.gifter.core.usecase

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.GiftDirection
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.port.outbound.GiftRepository
import java.time.LocalDate
import java.util.UUID

class GiftServiceTest {
  private val userId = UUID.randomUUID()
  private val repository = mockk<GiftRepository>()

  @Test
  fun `lists the gifts of the person`() {
    val gifts =
      listOf(
        Gift(
          id = UUID.randomUUID(),
          direction = GiftDirection.GIVEN,
          otherPersonName = "Ola",
          name = "Książka",
          description = "",
          date = LocalDate.parse("2026-12-24"),
        ),
      )
    val request = PageRequest(limit = 10, offset = 20)
    val page = Page(items = gifts, total = 21, request = request)
    every { repository.giftsOf(userId = userId, request = request) } returns page

    assertEquals(page, GiftService(repository).gifts(userId = userId, request = request))

    verify(exactly = 1) { repository.giftsOf(userId = userId, request = request) }
  }
}

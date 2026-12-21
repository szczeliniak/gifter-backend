package pl.szczeliniak.gifter.adapters.http

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest

class PageParametersTest {
  private fun context(
    limit: List<String>,
    offset: List<String>,
  ) = mockk<RoutingContext> {
    every { queryParam("limit") } returns limit
    every { queryParam("offset") } returns offset
  }

  @Test
  fun `reads the limit and the offset of a request`() {
    val context = context(limit = listOf("20"), offset = listOf("40"))

    assertEquals(PageRequest(limit = 20, offset = 40), context.pageRequest())
    verify(exactly = 1) { context.queryParam("limit") }
    verify(exactly = 1) { context.queryParam("offset") }
  }

  @Test
  fun `asks for the first page when the parameters are left out`() {
    assertEquals(PageRequest(limit = 50, offset = 0), context(limit = emptyList(), offset = emptyList()).pageRequest())
  }

  @Test
  fun `refuses what is not a number or is out of range`() {
    listOf("abc", "1.5", "", "0", "101", "-1").forEach {
      assertThrows(InvalidInputException::class.java, { context(limit = listOf(it), offset = emptyList()).pageRequest() }, "limit $it")
    }
    listOf("abc", "-1", "100001").forEach {
      assertThrows(InvalidInputException::class.java, { context(limit = emptyList(), offset = listOf(it)).pageRequest() }, "offset $it")
    }
  }

  @Test
  fun `describes a page by the size of the list and the request`() {
    val page = Page(items = listOf(1, 2), total = 7, request = PageRequest(limit = 2, offset = 4))

    assertEquals(JsonObject().put("total", 7).put("limit", 2).put("offset", 4), pageInfo(page))
  }
}

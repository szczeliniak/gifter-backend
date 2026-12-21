package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PagedQueryIntegrationTest {
  private lateinit var database: Database

  @BeforeAll
  fun open() {
    database = Database(TestDatabase.emptyConfig())
    database.migrate()
  }

  @AfterAll
  fun close() {
    database.close()
  }

  private val numbers = "SELECT n, count(*) OVER() AS total_count FROM generate_series(1, 25) n WHERE n > :above ORDER BY n"

  private fun page(
    limit: Int,
    offset: Int,
    above: Int = 0,
  ): Page<Int> =
    database.jdbi.paged(
      sql = numbers,
      request = PageRequest(limit = limit, offset = offset),
      bind = { it.bind("above", above) },
      map = { it.getInt("n") },
    )

  @Test
  fun `reads the first page with the size of the whole result`() {
    val page = page(limit = 10, offset = 0)

    assertEquals(Page(items = (1..10).toList(), total = 25, request = PageRequest(limit = 10, offset = 0)), page)
  }

  @Test
  fun `reads a middle page and a last page that is not full`() {
    assertEquals((11..20).toList(), page(limit = 10, offset = 10).items)
    assertEquals(Page(items = (21..25).toList(), total = 25, request = PageRequest(limit = 10, offset = 20)), page(limit = 10, offset = 20))
  }

  @Test
  fun `counts the result when the page is past its end`() {
    assertEquals(Page(items = emptyList<Int>(), total = 25, request = PageRequest(limit = 10, offset = 30)), page(limit = 10, offset = 30))
    assertEquals(Page(items = emptyList<Int>(), total = 25, request = PageRequest(limit = 10, offset = 25)), page(limit = 10, offset = 25))
  }

  @Test
  fun `reads an empty result at the start and past it`() {
    assertEquals(
      Page(items = emptyList<Int>(), total = 0, request = PageRequest(limit = 10, offset = 0)),
      page(limit = 10, offset = 0, above = 25),
    )
    assertEquals(
      Page(items = emptyList<Int>(), total = 0, request = PageRequest(limit = 10, offset = 5)),
      page(limit = 10, offset = 5, above = 25),
    )
  }

  @Test
  fun `passes the parameters of the query to the count as well`() {
    val page = page(limit = 5, offset = 50, above = 20)

    assertEquals(Page(items = emptyList<Int>(), total = 5, request = PageRequest(limit = 5, offset = 50)), page)
  }
}

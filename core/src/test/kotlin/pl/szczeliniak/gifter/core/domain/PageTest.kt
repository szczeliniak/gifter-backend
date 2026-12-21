package pl.szczeliniak.gifter.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PageTest {
  @Test
  fun `asks for the first fifty items when nothing is given`() {
    assertEquals(PageRequest(limit = 50, offset = 0), pageRequest(limit = null, offset = null))
  }

  @Test
  fun `takes a limit and an offset within the bounds`() {
    assertEquals(PageRequest(limit = 1, offset = 0), pageRequest(limit = 1, offset = 0))
    assertEquals(PageRequest(limit = 100, offset = 100_000), pageRequest(limit = 100, offset = 100_000))
    assertEquals(PageRequest(limit = 20, offset = 50), pageRequest(limit = 20, offset = null).copy(offset = 50))
  }

  @Test
  fun `refuses a limit or an offset out of range, as an input error`() {
    listOf(0, -1, 101).forEach {
      assertThrows(InvalidInputException::class.java, { pageRequest(limit = it, offset = null) }, "limit $it")
    }
    listOf(-1, 100_001).forEach {
      assertThrows(InvalidInputException::class.java, { pageRequest(limit = null, offset = it) }, "offset $it")
    }
  }

  @Test
  fun `refuses to build a request out of range`() {
    assertThrows(IllegalArgumentException::class.java) { PageRequest(limit = 0, offset = 0) }
    assertThrows(IllegalArgumentException::class.java) { PageRequest(limit = 1, offset = -1) }
  }

  @Test
  fun `cuts pages out of a list in memory, always with the size of the whole list`() {
    val all = (1..25).toList()

    val first = Page.of(all = all, request = PageRequest(limit = 10, offset = 0))
    val last = Page.of(all = all, request = PageRequest(limit = 10, offset = 20))
    val beyond = Page.of(all = all, request = PageRequest(limit = 10, offset = 30))

    assertEquals((1..10).toList(), first.items)
    assertEquals((21..25).toList(), last.items)
    assertEquals(emptyList<Int>(), beyond.items)
    assertEquals(listOf(25, 25, 25), listOf(first, last, beyond).map { it.total })
  }

  @Test
  fun `cuts a page out of an empty list`() {
    val page = Page.of(all = emptyList<Int>(), request = PageRequest(limit = 10, offset = 0))

    assertEquals(Page(items = emptyList<Int>(), total = 0, request = PageRequest(limit = 10, offset = 0)), page)
  }

  @Test
  fun `maps the items and keeps the total and the request`() {
    val page = Page(items = listOf(1, 2), total = 7, request = PageRequest(limit = 2, offset = 4))

    assertEquals(Page(items = listOf("1", "2"), total = 7, request = PageRequest(limit = 2, offset = 4)), page.map { it.toString() })
  }

  @Test
  fun `refuses a page that holds more than was asked for or has a negative total`() {
    assertThrows(IllegalArgumentException::class.java) {
      Page(items = listOf(1, 2, 3), total = 3, request = PageRequest(limit = 2, offset = 0))
    }
    assertThrows(IllegalArgumentException::class.java) {
      Page(items = emptyList<Int>(), total = -1, request = PageRequest(limit = 2, offset = 0))
    }
  }
}

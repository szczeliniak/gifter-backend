package pl.szczeliniak.gifter.core.domain

const val DEFAULT_PAGE_LIMIT = 50
const val MAX_PAGE_LIMIT = 100
const val MAX_PAGE_OFFSET = 100_000

data class PageRequest(
  val limit: Int,
  val offset: Int,
) {
  init {
    require(limit in 1..MAX_PAGE_LIMIT) { "limit must be between 1 and $MAX_PAGE_LIMIT" }
    require(offset in 0..MAX_PAGE_OFFSET) { "offset must be between 0 and $MAX_PAGE_OFFSET" }
  }
}

fun pageRequest(
  limit: Int?,
  offset: Int?,
): PageRequest {
  if (limit != null && limit !in 1..MAX_PAGE_LIMIT) throw InvalidInputException("limit must be between 1 and $MAX_PAGE_LIMIT")
  if (offset != null && offset !in 0..MAX_PAGE_OFFSET) throw InvalidInputException("offset must be between 0 and $MAX_PAGE_OFFSET")
  return PageRequest(limit = limit ?: DEFAULT_PAGE_LIMIT, offset = offset ?: 0)
}

data class Page<T>(
  val items: List<T>,
  val total: Int,
  val request: PageRequest,
) {
  init {
    require(total >= 0) { "total must not be negative" }
    require(items.size <= request.limit) { "a page holds at most ${request.limit} items" }
  }

  fun <R> map(transform: (T) -> R): Page<R> = Page(items = items.map(transform), total = total, request = request)

  companion object {
    fun <T> of(
      all: List<T>,
      request: PageRequest,
    ): Page<T> = Page(items = all.drop(request.offset).take(request.limit), total = all.size, request = request)
  }
}

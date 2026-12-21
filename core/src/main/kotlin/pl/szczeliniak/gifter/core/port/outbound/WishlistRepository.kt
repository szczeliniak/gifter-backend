package pl.szczeliniak.gifter.core.port.outbound

import pl.szczeliniak.gifter.core.domain.AddItemResult
import pl.szczeliniak.gifter.core.domain.ItemChange
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.WishlistItem
import java.time.LocalDate
import java.util.UUID

interface WishlistRepository {
  fun add(item: WishlistItem): AddItemResult

  fun addSuggestion(item: WishlistItem): AddItemResult

  fun find(id: UUID): WishlistItem?

  fun wishesOf(
    ownerId: UUID,
    request: PageRequest,
  ): Page<WishlistItem>

  fun wishCount(ownerId: UUID): Int

  fun wishCountsOfFriends(userId: UUID): Map<UUID, Int>

  fun itemsOf(
    ownerId: UUID,
    request: PageRequest,
  ): Page<WishlistItem>

  fun update(
    id: UUID,
    name: String,
    description: String,
    today: LocalDate,
  ): ItemChange

  fun delete(
    id: UUID,
    today: LocalDate,
  ): ItemChange
}

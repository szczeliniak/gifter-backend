package pl.szczeliniak.gifter.core.port.inbound

import pl.szczeliniak.gifter.core.domain.FriendWishlist
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import java.util.UUID

interface WishlistUseCase {
  fun myWishes(
    userId: UUID,
    request: PageRequest,
  ): Page<WishlistItem>

  fun friendList(
    userId: UUID,
    ownerId: String,
    request: PageRequest,
  ): FriendWishlist

  fun add(
    userId: UUID,
    ownerId: String,
    name: String,
    description: String,
    kind: WishlistItemKind,
  )

  fun update(
    userId: UUID,
    itemId: String,
    name: String,
    description: String,
  )

  fun delete(
    userId: UUID,
    itemId: String,
  )
}

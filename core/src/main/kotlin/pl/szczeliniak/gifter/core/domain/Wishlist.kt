package pl.szczeliniak.gifter.core.domain

import java.time.Instant
import java.util.UUID

enum class WishlistItemKind { WISH, SUGGESTION }

enum class ItemChange { DONE, GONE, RESERVED }

const val ITEM_NAME_LENGTH = 100
const val ITEM_DESCRIPTION_LENGTH = 500

data class WishlistItem(
  val id: UUID,
  val ownerId: UUID,
  val authorId: UUID,
  val name: String,
  val description: String,
  val kind: WishlistItemKind,
  val createdAt: Instant,
)

data class ListedItem(
  val item: WishlistItem,
  val reserved: Boolean,
)

data class FriendWishlist(
  val owner: Person,
  val receivedCount: Int,
  val givenCount: Int,
  val items: Page<ListedItem>,
)

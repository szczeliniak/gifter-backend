package pl.szczeliniak.gifter.core.usecase

import pl.szczeliniak.gifter.core.domain.AddItemResult
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.FriendWishlist
import pl.szczeliniak.gifter.core.domain.ITEM_DESCRIPTION_LENGTH
import pl.szczeliniak.gifter.core.domain.ITEM_NAME_LENGTH
import pl.szczeliniak.gifter.core.domain.ItemChange
import pl.szczeliniak.gifter.core.domain.ListedItem
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.domain.optionalText
import pl.szczeliniak.gifter.core.domain.parseId
import pl.szczeliniak.gifter.core.domain.requiredText
import pl.szczeliniak.gifter.core.domain.toPerson
import pl.szczeliniak.gifter.core.domain.today
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase
import pl.szczeliniak.gifter.core.port.outbound.FriendRepository
import pl.szczeliniak.gifter.core.port.outbound.GiftRepository
import pl.szczeliniak.gifter.core.port.outbound.IdGenerator
import pl.szczeliniak.gifter.core.port.outbound.ReservationRepository
import pl.szczeliniak.gifter.core.port.outbound.UserRepository
import pl.szczeliniak.gifter.core.port.outbound.WishlistRepository
import java.time.Clock
import java.util.UUID

class WishlistService(
  private val items: WishlistRepository,
  private val users: UserRepository,
  private val friends: FriendRepository,
  private val reservations: ReservationRepository,
  private val gifts: GiftRepository,
  private val ids: IdGenerator,
  private val clock: Clock,
) : WishlistUseCase {
  override fun myWishes(
    userId: UUID,
    request: PageRequest,
  ): Page<WishlistItem> = items.wishesOf(ownerId = userId, request = request)

  override fun friendList(
    userId: UUID,
    ownerId: String,
    request: PageRequest,
  ): FriendWishlist {
    val id = parseId(ownerId)
    if (id == userId) throw ForbiddenException("The own list is read through the own wishlist")
    val owner = users.findById(id)?.takeIf { friends.areFriends(userId = userId, otherId = id) } ?: throw NotFoundException("Unknown user")
    val reserved = reservations.reservedItems(ownerId = id, today = clock.today())
    val counts = gifts.countsOf(id)
    return FriendWishlist(
      owner = owner.toPerson(),
      receivedCount = counts.received,
      givenCount = counts.given,
      items = items.itemsOf(ownerId = id, request = request).map { ListedItem(item = it, reserved = it.id in reserved) },
    )
  }

  override fun add(
    userId: UUID,
    ownerId: String,
    name: String,
    description: String,
    kind: WishlistItemKind,
  ) {
    val owner = parseId(ownerId)
    val (itemName, itemDescription) = texts(name = name, description = description)
    val item =
      WishlistItem(
        id = ids.newId(),
        ownerId = owner,
        authorId = userId,
        name = itemName,
        description = itemDescription,
        kind = kind,
        createdAt = clock.instant(),
      )
    when (kind) {
      WishlistItemKind.WISH -> {
        if (owner != userId) throw ForbiddenException("A wish goes to the own list")
        settle(items.add(item))
      }
      WishlistItemKind.SUGGESTION -> {
        if (owner == userId) throw ForbiddenException("A suggestion goes to the list of a friend")
        settle(items.addSuggestion(item))
      }
    }
  }

  override fun update(
    userId: UUID,
    itemId: String,
    name: String,
    description: String,
  ) {
    val item = authored(userId = userId, itemId = itemId)
    val (itemName, itemDescription) = texts(name = name, description = description)
    settle(items.update(id = item.id, name = itemName, description = itemDescription, today = clock.today()))
  }

  override fun delete(
    userId: UUID,
    itemId: String,
  ) {
    settle(items.delete(id = authored(userId = userId, itemId = itemId).id, today = clock.today()))
  }

  private fun texts(
    name: String,
    description: String,
  ) = requiredText(field = "name", value = name, maxLength = ITEM_NAME_LENGTH) to
    optionalText(field = "description", value = description, maxLength = ITEM_DESCRIPTION_LENGTH)

  private fun settle(result: AddItemResult) {
    when (result) {
      AddItemResult.ADDED -> Unit
      AddItemResult.FULL -> throw ConflictException("The list has the most items it may have")
      AddItemResult.NOT_FRIENDS -> throw NotFoundException("Unknown user")
    }
  }

  private fun settle(change: ItemChange) {
    when (change) {
      ItemChange.DONE -> Unit
      ItemChange.GONE -> throw NotFoundException("Unknown item")
      ItemChange.RESERVED -> throw ConflictException("A reserved suggestion cannot be changed")
    }
  }

  private fun authored(
    userId: UUID,
    itemId: String,
  ): WishlistItem = items.find(parseId(itemId))?.takeIf { it.authorId == userId } ?: throw NotFoundException("Unknown item")
}

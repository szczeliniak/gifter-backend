package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.capabilities
import pl.szczeliniak.gifter.adapters.http.pageInfo
import pl.szczeliniak.gifter.adapters.http.pageRequest
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase

class GetWishlistHandler(
  private val wishlist: WishlistUseCase,
) : OperationHandler {
  override val operationId = "getWishlist"

  override fun handle(context: RoutingContext): OperationResponse {
    val userId = context.userId()
    val list =
      wishlist.friendList(userId = userId, ownerId = context.queryParam("userId").first(), request = context.pageRequest())
    val items =
      list.items.items.map {
        val own = it.item.authorId == userId && !it.reserved
        JsonObject()
          .put("id", it.item.id.toString())
          .put("name", it.item.name)
          .put("description", it.item.description)
          .put("kind", it.item.kind.name)
          .put("reserved", it.reserved)
          .put("capabilities", capabilities("CAN_EDIT" to own, "CAN_DELETE" to own, "CAN_RESERVE" to !it.reserved))
      }
    val owner =
      JsonObject()
        .put("name", list.owner.name)
        .put("email", list.owner.email)
        .put("color", list.owner.color.name)
        .put("bio", list.owner.bio)
        .put("receivedCount", list.receivedCount)
        .put("givenCount", list.givenCount)
    val body =
      JsonObject()
        .put("owner", owner)
        .put("items", JsonArray(items))
        .put("page", pageInfo(list.items))
        .put("capabilities", capabilities("CAN_SUGGEST"))
    return OperationResponse(status = 200, body = body)
  }
}

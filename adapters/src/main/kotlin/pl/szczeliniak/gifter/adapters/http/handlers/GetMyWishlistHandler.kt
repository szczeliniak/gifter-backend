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

class GetMyWishlistHandler(
  private val wishlist: WishlistUseCase,
) : OperationHandler {
  override val operationId = "getMyWishlist"

  override fun handle(context: RoutingContext): OperationResponse {
    val page = wishlist.myWishes(userId = context.userId(), request = context.pageRequest())
    val items =
      page.items.map {
        JsonObject()
          .put("id", it.id.toString())
          .put("name", it.name)
          .put("description", it.description)
          .put("kind", it.kind.name)
          .put("capabilities", capabilities("CAN_EDIT", "CAN_DELETE"))
      }
    val body = JsonObject().put("items", JsonArray(items)).put("page", pageInfo(page)).put("capabilities", capabilities("CAN_ADD_WISH"))
    return OperationResponse(status = 200, body = body)
  }
}

package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase

class UpdateWishlistItemHandler(
  private val wishlist: WishlistUseCase,
) : OperationHandler {
  override val operationId = "updateWishlistItem"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    wishlist.update(
      userId = context.userId(),
      itemId = context.pathId("itemId"),
      name = body.getString("name"),
      description = body.getString("description"),
    )
    return OperationResponse(204)
  }
}

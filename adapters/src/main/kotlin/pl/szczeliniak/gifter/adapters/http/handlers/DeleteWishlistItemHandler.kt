package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase

class DeleteWishlistItemHandler(
  private val wishlist: WishlistUseCase,
) : OperationHandler {
  override val operationId = "deleteWishlistItem"

  override fun handle(context: RoutingContext): OperationResponse {
    wishlist.delete(userId = context.userId(), itemId = context.pathId("itemId"))
    return OperationResponse(204)
  }
}

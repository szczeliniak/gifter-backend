package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase

class CreateWishlistItemHandler(
  private val wishlist: WishlistUseCase,
) : OperationHandler {
  override val operationId = "createWishlistItem"

  override fun handle(context: RoutingContext): OperationResponse {
    val body = context.jsonBody()
    wishlist.add(
      userId = context.userId(),
      ownerId = body.getString("userId"),
      name = body.getString("name"),
      description = body.getString("description"),
      kind = WishlistItemKind.valueOf(body.getString("kind")),
    )
    return OperationResponse(201)
  }
}

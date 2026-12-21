package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.jsonBody
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase

class ReserveWishlistItemHandler(
  private val reservations: ReservationUseCase,
) : OperationHandler {
  override val operationId = "reserveWishlistItem"

  override fun handle(context: RoutingContext): OperationResponse {
    reservations.reserve(userId = context.userId(), itemId = context.pathId("itemId"), date = context.jsonBody().getString("date"))
    return OperationResponse(204)
  }
}

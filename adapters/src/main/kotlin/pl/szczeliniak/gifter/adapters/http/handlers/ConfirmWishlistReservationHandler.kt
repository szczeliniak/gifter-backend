package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.pathId
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase

class ConfirmWishlistReservationHandler(
  private val reservations: ReservationUseCase,
) : OperationHandler {
  override val operationId = "confirmWishlistReservation"

  override fun handle(context: RoutingContext): OperationResponse {
    reservations.confirm(userId = context.userId(), itemId = context.pathId("itemId"), reservationId = context.pathId("reservationId"))
    return OperationResponse(204)
  }
}

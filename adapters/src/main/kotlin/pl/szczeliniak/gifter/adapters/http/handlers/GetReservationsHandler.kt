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
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase

class GetReservationsHandler(
  private val reservations: ReservationUseCase,
) : OperationHandler {
  override val operationId = "getReservations"

  override fun handle(context: RoutingContext): OperationResponse {
    val filter = ReservationFilter.valueOf(context.queryParam("status").first())
    val page = reservations.list(userId = context.userId(), filter = filter, request = context.pageRequest())
    val listed =
      page.items.map {
        JsonObject()
          .put("id", it.reservation.id.toString())
          .put("wishlistItemId", it.reservation.itemId.toString())
          .put("name", it.reservation.name)
          .put("description", it.reservation.description)
          .put("date", it.reservation.date.toString())
          .put("status", it.status.name)
          .put(
            "capabilities",
            capabilities("CAN_CHANGE_DATE" to it.canChangeDate, "CAN_CANCEL" to it.canCancel, "CAN_CONFIRM" to it.canConfirm),
          ).put("recipient", JsonObject().put("name", it.recipientName).put("color", it.recipientColor.name))
      }
    return OperationResponse(status = 200, body = JsonObject().put("reservations", JsonArray(listed)).put("page", pageInfo(page)))
  }
}

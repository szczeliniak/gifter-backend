package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.personWithEmail
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.DashboardUseCase

class GetDashboardHandler(
  private val dashboard: DashboardUseCase,
) : OperationHandler {
  override val operationId = "getDashboard"

  override fun handle(context: RoutingContext): OperationResponse {
    val found = dashboard.dashboard(context.userId())
    val friends = found.friends.map { personWithEmail(it.friend).put("wishCount", it.wishCount) }
    val body =
      JsonObject()
        .put("friends", JsonArray(friends))
        .put("wishlistCount", found.wishlistCount)
        .put("reservationCount", found.reservationCount)
    return OperationResponse(status = 200, body = body)
  }
}

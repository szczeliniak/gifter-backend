package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.capabilities
import pl.szczeliniak.gifter.adapters.http.pageInfo
import pl.szczeliniak.gifter.adapters.http.pageRequest
import pl.szczeliniak.gifter.adapters.http.person
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase

class GetFriendRequestsHandler(
  private val requests: FriendRequestUseCase,
) : OperationHandler {
  override val operationId = "getFriendRequests"

  override fun handle(context: RoutingContext): OperationResponse {
    val found = requests.requests(userId = context.userId(), request = context.pageRequest())
    val sent =
      found.sent.map {
        JsonObject()
          .put("id", it.id.toString())
          .put("email", it.recipientEmail)
          .put("capabilities", capabilities("CAN_CANCEL"))
      }
    val received =
      found.received.items.map {
        JsonObject()
          .put("id", it.id.toString())
          .put("user", person(it.sender))
          .put("capabilities", capabilities("CAN_ACCEPT", "CAN_DECLINE"))
      }
    val body =
      JsonObject()
        .put("sent", JsonArray(sent))
        .put("received", JsonArray(received))
        .put("page", pageInfo(found.received))
        .put("capabilities", capabilities("CAN_INVITE"))
    return OperationResponse(status = 200, body = body)
  }
}

package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.capabilities
import pl.szczeliniak.gifter.adapters.http.pageInfo
import pl.szczeliniak.gifter.adapters.http.pageRequest
import pl.szczeliniak.gifter.adapters.http.personWithEmail
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase

class GetFriendsHandler(
  private val friends: FriendUseCase,
) : OperationHandler {
  override val operationId = "getFriends"

  override fun handle(context: RoutingContext): OperationResponse {
    val page = friends.friends(userId = context.userId(), request = context.pageRequest())
    val listed = page.items.map { personWithEmail(it).put("capabilities", capabilities("CAN_REMOVE")) }
    return OperationResponse(status = 200, body = JsonObject().put("friends", JsonArray(listed)).put("page", pageInfo(page)))
  }
}

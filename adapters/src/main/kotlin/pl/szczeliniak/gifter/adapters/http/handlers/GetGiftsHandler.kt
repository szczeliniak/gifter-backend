package pl.szczeliniak.gifter.adapters.http.handlers

import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.adapters.http.OperationHandler
import pl.szczeliniak.gifter.adapters.http.OperationResponse
import pl.szczeliniak.gifter.adapters.http.pageInfo
import pl.szczeliniak.gifter.adapters.http.pageRequest
import pl.szczeliniak.gifter.adapters.http.userId
import pl.szczeliniak.gifter.core.port.inbound.GiftUseCase

class GetGiftsHandler(
  private val gifts: GiftUseCase,
) : OperationHandler {
  override val operationId = "getGifts"

  override fun handle(context: RoutingContext): OperationResponse {
    val page = gifts.gifts(userId = context.userId(), request = context.pageRequest())
    val listed =
      page.items.map {
        JsonObject()
          .put("id", it.id.toString())
          .put("direction", it.direction.name)
          .put("otherPersonName", it.otherPersonName.orEmpty())
          .put("name", it.name)
          .put("description", it.description)
          .put("date", it.date.toString())
      }
    return OperationResponse(status = 200, body = JsonObject().put("gifts", JsonArray(listed)).put("page", pageInfo(page)))
  }
}

package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext

data class OperationResponse(
  val status: Int,
  val body: JsonObject? = null,
)

interface OperationHandler {
  val operationId: String

  fun handle(context: RoutingContext): OperationResponse
}

internal fun RoutingContext.jsonBody(): JsonObject = requireNotNull(body().asJsonObject()) { "The request has no body" }

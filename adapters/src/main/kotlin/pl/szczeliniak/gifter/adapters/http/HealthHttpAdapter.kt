package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext

// Reports only that the server handles requests; no external dependencies are checked
class HealthHttpAdapter : OperationHandler {
  override val operationId = "getHealth"

  override fun handle(context: RoutingContext) {
    context.json(JsonObject().put("status", "UP"))
  }
}

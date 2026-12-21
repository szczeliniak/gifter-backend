package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.RoutingContext

// Handles one operation of the OpenAPI specification
interface OperationHandler {
  val operationId: String

  fun handle(context: RoutingContext)
}

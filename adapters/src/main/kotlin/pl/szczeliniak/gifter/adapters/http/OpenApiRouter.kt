package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.ext.web.Router
import io.vertx.ext.web.openapi.router.RouterBuilder
import io.vertx.openapi.contract.OpenAPIContract

class OpenApiRouter(
  private val handlers: List<OperationHandler>,
  private val specification: String = "openapi.json",
) {
  fun create(vertx: Vertx): Future<Router> =
    OpenAPIContract
      .from(vertx, specification)
      .map { contract ->
        val specified = contract.operations().map { it.operationId }.sorted()
        val handled = handlers.map { it.operationId }.sorted()
        require(specified == handled) {
          "Operations of the specification $specified do not match the handlers $handled"
        }

        val builder = RouterBuilder.create(vertx, contract)
        handlers.forEach { requireNotNull(builder.getRoute(it.operationId)).addHandler(it::handle) }
        builder.createRouter()
      }
}

package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import pl.szczeliniak.gifter.core.port.outbound.HealthCheck
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

class HealthHandler(
  private val healthCheck: HealthCheck,
  private val executor: Executor,
) {
  fun register(router: Router) {
    router.get("/health").handler(::handle)
  }

  private fun handle(context: RoutingContext) {
    val eventLoop = context.vertx().orCreateContext
    Future
      .fromCompletionStage(CompletableFuture.supplyAsync({ healthCheck.isHealthy() }, executor), eventLoop)
      .onSuccess { healthy ->
        context.response().statusCode = if (healthy) 200 else 503
        context.json(JsonObject().put("status", if (healthy) "UP" else "DOWN"))
      }.onFailure(context::fail)
  }
}

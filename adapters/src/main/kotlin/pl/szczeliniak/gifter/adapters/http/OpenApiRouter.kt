package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.core.buffer.Buffer
import io.vertx.core.http.HttpMethod
import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import io.vertx.ext.web.handler.BodyHandler
import io.vertx.ext.web.openapi.router.RouterBuilder
import io.vertx.openapi.contract.OpenAPIContract
import io.vertx.openapi.contract.Operation
import io.vertx.openapi.validation.RequestUtils
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor

private val READ_METHODS = setOf(HttpMethod.GET, HttpMethod.HEAD)

private const val BODY_LIMIT_BYTES = 64L * 1024

class OpenApiRouter(
  private val handlers: List<OperationHandler>,
  private val executor: Executor,
  private val authentication: AuthenticationUseCase,
  private val rateLimiter: RateLimiter,
  private val specification: String = "openapi.yaml",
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

        val builder =
          RouterBuilder.create(vertx, contract) { context, operation ->
            authenticate(context = context, operation = operation).compose {
              RequestUtils.extract(context.request(), operation) {
                Future.succeededFuture(context.body().buffer() ?: Buffer.buffer())
              }
            }
          }
        builder.rootHandler(BodyHandler.create(false).setBodyLimit(BODY_LIMIT_BYTES))
        handlers.forEach { handler ->
          val route = requireNotNull(builder.getRoute(handler.operationId))
          route.setDoSecurity(false)
          route.addHandler { dispatch(context = it, handler = handler) }
        }
        builder.createRouter()
      }

  private fun authenticate(
    context: RoutingContext,
    operation: Operation,
  ): Future<Unit?> {
    if (operation.securityRequirements.isEmpty()) return Future.succeededFuture()
    return blocking(context) {
      val userId = authentication.authenticate(bearerToken(context))
      context.signIn(userId)
      if (context.request().method() !in READ_METHODS) rateLimiter.write(userId)
    }
  }

  private fun <T> blocking(
    context: RoutingContext,
    action: () -> T,
  ): Future<T> {
    val eventLoop = context.vertx().orCreateContext
    val id = context.requestId()
    return Future
      .fromCompletionStage(CompletableFuture.supplyAsync({ withRequestId(id = id, block = action) }, executor), eventLoop)
      .recover { Future.failedFuture((it as? CompletionException)?.cause ?: it) }
  }

  private fun dispatch(
    context: RoutingContext,
    handler: OperationHandler,
  ) {
    blocking(context) { handler.handle(context) }
      .onSuccess { send(context = context, response = it) }
      .onFailure { context.fail(it) }
  }

  private fun send(
    context: RoutingContext,
    response: OperationResponse,
  ) {
    context.response().statusCode = response.status
    if (response.body == null) context.response().end() else context.json(response.body)
  }
}

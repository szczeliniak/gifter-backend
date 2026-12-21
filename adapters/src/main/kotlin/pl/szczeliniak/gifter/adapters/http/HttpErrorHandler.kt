package pl.szczeliniak.gifter.adapters.http

import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import org.slf4j.LoggerFactory

class HttpErrorHandler {
  private val logger = LoggerFactory.getLogger(HttpErrorHandler::class.java)

  fun register(router: Router) {
    (400..599).forEach { status -> router.errorHandler(status, ::handle) }
  }

  private fun handle(context: RoutingContext) {
    if (context.response().headWritten()) {
      abort(context)
      return
    }

    // An unhandled exception may reach the handler without an error status assigned
    val status = context.statusCode().takeIf { it >= 400 } ?: 500
    if (status >= 500) {
      logger.error("Request {} {} failed", context.request().method(), context.request().path(), context.failure())
    }
    context
      .response()
      .setStatusCode(status)
    context.json(JsonObject().put("error", HttpResponseStatus.valueOf(status).reasonPhrase()))
  }

  // The status and headers are already sent, so an error response is no longer possible
  private fun abort(context: RoutingContext) {
    logger.error(
      "Request {} {} failed after the response was started",
      context.request().method(),
      context.request().path(),
      context.failure(),
    )
    if (!context.response().ended()) {
      // Breaking the stream tells the client that the response is incomplete
      context.response().reset()
    }
  }
}

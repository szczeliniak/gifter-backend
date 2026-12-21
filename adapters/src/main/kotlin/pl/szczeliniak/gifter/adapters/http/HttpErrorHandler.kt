package pl.szczeliniak.gifter.adapters.http

import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.adapters.isDatabaseTimeout
import pl.szczeliniak.gifter.adapters.sqlState
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.DomainException
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.GoneException
import pl.szczeliniak.gifter.core.domain.InvalidInputException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.UnauthorizedException

private const val DATABASE_RETRY_AFTER_SECONDS = "5"

internal class HttpErrorHandler {
  private val logger = LoggerFactory.getLogger(HttpErrorHandler::class.java)

  fun register(router: Router) {
    (400..599).forEach { status -> router.errorHandler(status, ::handle) }
  }

  private fun handle(context: RoutingContext) = withRequestId(id = context.requestId()) { respond(context) }

  private fun respond(context: RoutingContext) {
    if (context.response().headWritten()) {
      abort(context)
      return
    }

    val status = refusalStatus(context) ?: context.statusCode().takeIf { it >= 400 } ?: 500
    if (status == 503) {
      logger.warn(
        "Request {} {} not served: the database timed out ({})",
        context.request().method(),
        context.request().path(),
        context.failure()?.let { sqlState(it) },
      )
    } else if (status >= 500) {
      logger.error("Request {} {} failed", context.request().method(), context.request().path(), context.failure())
    } else {
      val failure: Throwable? = context.failure()
      failure?.let { logRejection(context = context, failure = it) }
    }
    context
      .response()
      .statusCode = status
    val body = JsonObject().put("error", HttpResponseStatus.valueOf(status).reasonPhrase())
    (context.failure() as? InvalidInputException)?.code?.let { body.put("code", it.name) }
    context.json(body)
  }

  private fun refusalStatus(context: RoutingContext): Int? =
    when (val failure = context.failure()) {
      is DomainException -> statusOf(failure)
      is TooManyRequestsException -> {
        context.response().putHeader(
          "Retry-After",
          failure.retryAfter
            .plusMillis(999)
            .toSeconds()
            .toString(),
        )
        429
      }

      else ->
        if (failure != null && isDatabaseTimeout(failure)) {
          context.response().putHeader("Retry-After", DATABASE_RETRY_AFTER_SECONDS)
          503
        } else {
          null
        }
    }

  private fun statusOf(error: DomainException): Int =
    when (error) {
      is InvalidInputException -> 400
      is UnauthorizedException -> 401
      is ForbiddenException -> 403
      is NotFoundException -> 404
      is ConflictException -> 409
      is GoneException -> 410
    }

  private fun logRejection(
    context: RoutingContext,
    failure: Throwable,
  ) {
    logger.warn(
      "Request {} {} rejected: {}",
      context.request().method(),
      context.request().path(),
      (failure.cause ?: failure).message,
    )
  }

  private fun abort(context: RoutingContext) {
    logger.error(
      "Request {} {} failed after the response was started",
      context.request().method(),
      context.request().path(),
      context.failure(),
    )
    if (!context.response().ended()) {
      context.response().reset()
    }
  }
}

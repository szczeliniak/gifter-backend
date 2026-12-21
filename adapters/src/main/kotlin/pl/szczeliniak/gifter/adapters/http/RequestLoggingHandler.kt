package pl.szczeliniak.gifter.adapters.http

import io.vertx.ext.web.Router
import io.vertx.ext.web.RoutingContext
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import java.util.UUID
import java.util.concurrent.TimeUnit

internal const val REQUEST_ID_HEADER = "X-Request-Id"
internal const val REQUEST_ID = "requestId"
private const val HEALTH_PATH = "/health"
private val ACCEPTED_ID = Regex("[A-Za-z0-9._-]{1,64}")

internal fun requestIdFor(header: String?): String = header?.takeIf { ACCEPTED_ID.matches(it) } ?: UUID.randomUUID().toString()

internal fun RoutingContext.requestId(): String? = get(REQUEST_ID)

internal fun printable(value: String): String = value.map { if (it in ' '..'~') it else '?' }.joinToString(separator = "")

internal fun <T> withRequestId(
  id: String?,
  block: () -> T,
): T {
  if (id == null) return block()
  val previous = MDC.get(REQUEST_ID)
  MDC.put(REQUEST_ID, id)
  try {
    return block()
  } finally {
    if (previous == null) MDC.remove(REQUEST_ID) else MDC.put(REQUEST_ID, previous)
  }
}

internal class RequestLoggingHandler(
  private val nanoTime: () -> Long = System::nanoTime,
) {
  private val logger = LoggerFactory.getLogger(RequestLoggingHandler::class.java)

  fun register(router: Router) {
    router.route().handler(::handle)
  }

  private fun handle(context: RoutingContext) {
    val id = requestIdFor(context.request().getHeader(REQUEST_ID_HEADER))
    context.put(REQUEST_ID, id)
    context.response().putHeader(REQUEST_ID_HEADER, id)

    val method = context.request().method()
    val path = printable(context.request().path().orEmpty())
    val started = nanoTime()
    log(id = id, path = path, message = "--> {} {}", method, path)
    context.addEndHandler { result ->
      val millis = TimeUnit.NANOSECONDS.toMillis(nanoTime() - started)
      if (result.succeeded()) {
        log(id = id, path = path, message = "<-- {} {} {} {} ms", context.response().statusCode, method, path, millis)
      } else {
        log(id = id, path = path, message = "<-- {} {} aborted after {} ms, the connection was closed", method, path, millis)
      }
    }
    context.next()
  }

  private fun log(
    id: String,
    path: String,
    message: String,
    vararg arguments: Any,
  ) = withRequestId(id) {
    if (path == HEALTH_PATH) logger.debug(message, *arguments) else logger.info(message, *arguments)
  }
}

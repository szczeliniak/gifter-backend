package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import java.util.concurrent.TimeUnit

data class HttpResult(
  val status: Int,
  val body: String,
)

// Named differently from Future.await(), which would take precedence over an extension and has no timeout
fun <T> Future<T>.awaitResult(): T = toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS)

fun httpCall(
  vertx: Vertx,
  port: Int,
  path: String,
  method: HttpMethod = HttpMethod.GET,
): HttpResult {
  // Vert.x closes a client once it is garbage collected, so keep a reference until the call completes
  val client = vertx.createHttpClient()
  val result =
    client
      .request(method, port, "localhost", path)
      .compose { request ->
        request.send().compose { response ->
          response.body().map { HttpResult(status = response.statusCode(), body = it.toString()) }
        }
      }.awaitResult()
  client.close().awaitResult()
  return result
}

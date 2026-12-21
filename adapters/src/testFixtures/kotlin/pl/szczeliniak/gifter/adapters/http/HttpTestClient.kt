package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import java.util.concurrent.TimeUnit

const val TEST_HOST = "127.0.0.1"

data class HttpResult(
  val status: Int,
  val body: String,
  val contentType: String? = null,
  val retryAfter: String? = null,
  val requestId: String? = null,
  val headers: Map<String, String> = emptyMap(),
)

fun <T> Future<T>.awaitResult(): T = toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS)

fun httpCall(
  vertx: Vertx,
  port: Int,
  path: String,
  method: HttpMethod = HttpMethod.GET,
  json: String? = null,
  headers: Map<String, String> = emptyMap(),
): HttpResult {
  val client = vertx.createHttpClient()
  val result =
    client
      .request(method, port, TEST_HOST, path)
      .compose { request ->
        headers.forEach { (name, value) -> request.putHeader(name, value) }
        val response =
          if (json == null) {
            request.send()
          } else {
            if (!request.headers().contains("content-type")) request.putHeader("content-type", "application/json")
            request.send(json)
          }
        response.compose { received ->
          received.body().map {
            HttpResult(
              status = received.statusCode(),
              body = it.toString(),
              contentType = received.getHeader("content-type"),
              retryAfter = received.getHeader("retry-after"),
              requestId = received.getHeader("x-request-id"),
              headers = received.headers().associate { it.key.lowercase() to it.value },
            )
          }
        }
      }.awaitResult()
  client.close().awaitResult()
  return result
}

package pl.szczeliniak.gifter.adapters.http

import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.Vertx
import io.vertx.core.buffer.Buffer
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.openapi.contract.OpenAPIContract
import io.vertx.openapi.contract.Operation
import io.vertx.openapi.validation.ResponseValidator
import io.vertx.openapi.validation.ValidatableResponse

private val ERROR_FIELDS = setOf("error", "code")

class ContractCheck(
  private val vertx: Vertx,
  specification: String = "openapi.yaml",
) {
  private val contract = OpenAPIContract.from(vertx, specification).awaitResult()
  private val validator = ResponseValidator.create(vertx, contract)

  fun call(
    port: Int,
    operationId: String,
    path: String,
    json: String? = null,
    headers: Map<String, String> = emptyMap(),
  ): HttpResult {
    val operation = operation(operationId)
    val template = operation.openAPIPath.replace(regex = Regex("\\{[^}]+}"), replacement = "[^/?]+")
    require(Regex("$template(\\?.*)?").matches(path)) { "$path is not a path of $operationId" }

    val result =
      httpCall(vertx = vertx, port = port, path = "/api$path", method = operation.httpMethod, json = json, headers = headers)
    verify(operationId = operationId, result = result)
    return result
  }

  fun verify(
    operationId: String,
    result: HttpResult,
  ) {
    val operation = operation(operationId)
    val response = operation.getResponse(result.status) ?: operation.defaultResponse
    val context = "$operationId answered ${result.status}"
    if (response == null) throw AssertionError("$context, which the specification does not declare")
    if (result.status >= 400) {
      val body = runCatching { JsonObject(result.body) }.getOrNull()
      val reason = HttpResponseStatus.valueOf(result.status).reasonPhrase()
      if (body == null || body.getValue("error") != reason || !ERROR_FIELDS.containsAll(body.fieldNames())) {
        throw AssertionError("$context with an unexpected body: ${result.body}")
      }
      if (response.content.isNullOrEmpty()) throw AssertionError("$context, which the specification declares without a body")
      if (result.requestId.isNullOrBlank()) throw AssertionError("$context without the X-Request-Id header")
    } else if (response.content.isNullOrEmpty()) {
      if (result.body.isNotEmpty()) throw AssertionError("$context with a body, but none is declared")
      return
    }
    val validatable = ValidatableResponse.create(result.status, Buffer.buffer(result.body), result.contentType)
    runCatching { validator.validate(validatable, operationId).awaitResult() }
      .onFailure { throw AssertionError("$context with a body that does not match: ${it.message}", it) }
    val undeclared = undeclared(schema = schema(operation = operation, status = result.status), value = parse(result.body))
    if (undeclared.isNotEmpty()) throw AssertionError("$context with undeclared fields: ${undeclared.joinToString()}")
  }

  private fun operation(operationId: String): Operation =
    requireNotNull(contract.operation(operationId)) { "The specification has no operation $operationId" }

  private fun parse(body: String): Any? = JsonArray("[$body]").getValue(0)

  private fun schema(
    operation: Operation,
    status: Int,
  ): JsonObject {
    val responses =
      contract.rawContract
        .getJsonObject("paths")
        .getJsonObject(operation.openAPIPath)
        .getJsonObject(operation.httpMethod.name().lowercase())
        .getJsonObject("responses")
    val response = resolve(responses.getJsonObject(status.toString()) ?: responses.getJsonObject("default"))
    return response.getJsonObject("content").getJsonObject("application/json").getJsonObject("schema")
  }

  private fun resolve(node: JsonObject): JsonObject {
    val reference = node.getString("\$ref") ?: return node
    val target = reference.removePrefix("#/").split('/').fold(initial = contract.rawContract) { parent, name -> parent.getJsonObject(name) }
    return resolve(target)
  }

  private fun parts(schema: JsonObject): List<JsonObject> {
    val resolved = resolve(schema)
    val combined = resolved.getJsonArray("allOf") ?: JsonArray()
    return listOf(resolved) + combined.flatMap { parts(it as JsonObject) }
  }

  private fun undeclared(
    schema: JsonObject,
    value: Any?,
    path: String = "",
  ): List<String> {
    val parts = parts(schema)
    return when (value) {
      is JsonObject -> {
        val properties = parts.mapNotNull { it.getJsonObject("properties") }
        if (properties.isEmpty()) return emptyList()
        value.fieldNames().flatMap { name ->
          val property = properties.firstNotNullOfOrNull { it.getJsonObject(name) }
          if (property == null) {
            listOf("$path/$name")
          } else {
            undeclared(schema = property, value = value.getValue(name), path = "$path/$name")
          }
        }
      }

      is JsonArray -> {
        val items = parts.firstNotNullOfOrNull { it.getJsonObject("items") } ?: return emptyList()
        (0 until value.size()).flatMap { undeclared(schema = items, value = value.getValue(it), path = "$path/$it") }
      }

      else -> emptyList()
    }
  }
}

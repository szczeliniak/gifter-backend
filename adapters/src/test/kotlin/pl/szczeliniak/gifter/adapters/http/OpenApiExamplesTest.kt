package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.openapi.contract.OpenAPIContract
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val METHODS = listOf("get", "post", "put", "delete")
private const val JSON = "application/json"
private const val INTERNAL = "__absolute_uri__"

class OpenApiExamplesTest {
  private fun resolve(
    root: JsonObject,
    node: JsonObject,
  ): JsonObject {
    val reference = node.getString("\$ref") ?: return node
    val target = reference.removePrefix("#/").split('/').fold(initial = root) { parent, name -> parent.getJsonObject(name) }
    return resolve(root = root, node = target)
  }

  private fun plain(value: Any?): Any? =
    when (value) {
      is JsonObject ->
        JsonObject().also { copy ->
          value.fieldNames().filter { it != INTERNAL }.forEach { copy.put(it, plain(value.getValue(it))) }
        }
      is JsonArray -> JsonArray(value.map { plain(it) })
      else -> value
    }

  private fun examples(media: JsonObject?): List<Pair<String, Any?>> {
    val named = media?.getJsonObject("examples") ?: return emptyList()
    return named.fieldNames().filter { named.getValue(it) is JsonObject }.map { it to plain(named.getJsonObject(it).getValue("value")) }
  }

  @Test
  fun `keeps every example valid against the schema it sits next to`() {
    val vertx = Vertx.vertx()
    try {
      val contract = OpenAPIContract.from(vertx, "openapi.yaml").awaitResult()
      val check = ContractCheck(vertx)
      val root = contract.rawContract
      val paths = root.getJsonObject("paths")
      var count = 0
      paths
        .fieldNames()
        .filter { it.startsWith("/") }
        .forEach { name ->
          val item = paths.getJsonObject(name)
          METHODS.filter { item.containsKey(it) }.forEach { method ->
            val operation = item.getJsonObject(method)
            val operationId = operation.getString("operationId")

            val body = operation.getJsonObject("requestBody")?.let { resolve(root = root, node = it) }
            val request = body?.getJsonObject("content")?.getJsonObject(JSON)
            examples(request).forEach { (example, value) ->
              count++
              val schema =
                requireNotNull(contract.operation(operationId))
                  .requestBody.content
                  .getValue(JSON)
                  .schema
              val result = contract.schemaRepository.validator(schema).validate(value)
              assertTrue(result.valid == true, "$operationId request example $example: ${result.errors}")
              val declared =
                resolve(
                  root = root,
                  node = requireNotNull(request).getJsonObject("schema"),
                ).getJsonObject("properties").fieldNames()
              val unknown = (value as JsonObject).fieldNames() - declared
              assertTrue(unknown.isEmpty(), "$operationId request example $example has undeclared fields $unknown")
            }

            val responses = operation.getJsonObject("responses")
            responses.fieldNames().filter { it.all(Char::isDigit) }.forEach { status ->
              val response = resolve(root = root, node = responses.getJsonObject(status))
              examples(response.getJsonObject("content")?.getJsonObject(JSON)).forEach { (example, value) ->
                count++
                val result =
                  HttpResult(
                    status = status.toInt(),
                    body = (value as JsonObject).encode(),
                    contentType = JSON,
                    requestId = "example",
                  )
                try {
                  check.verify(operationId = operationId, result = result)
                } catch (e: AssertionError) {
                  throw AssertionError("$operationId $status example $example: ${e.message}", e)
                }
              }
            }
          }
        }
      assertTrue(count >= 25, "$count examples")
    } finally {
      vertx.close().awaitResult()
    }
  }
}

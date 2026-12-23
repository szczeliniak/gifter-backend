package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(VertxExtension::class)
class ContractCheckIntegrationTest {
  private val thing = """{"name":"a","parts":[{"name":"b"}],"extra":{"anything":1}}"""

  @Test
  fun `accepts responses that follow the specification`(vertx: Vertx) {
    val check = check(vertx)

    listOf(
      "getThing" to ok(thing),
      "getThing" to error(status = 404, reason = "Not Found"),
      "getThing" to error(status = 400, reason = "Bad Request"),
      "getThing" to error(status = 413, reason = "Request Entity Too Large"),
      "getThing" to error(status = 503, reason = "Service Unavailable"),
      "deleteThing" to HttpResult(status = 204, body = ""),
    ).forEach { (operationId, result) ->
      assertDoesNotThrow({ check.verify(operationId = operationId, result = result) }, "$operationId $result")
    }
  }

  @Test
  fun `rejects responses that differ from the specification`(vertx: Vertx) {
    val check = check(vertx)

    listOf(
      "getThing" to ok("""{"parts":[]}"""),
      "getThing" to ok("""{"name":1,"parts":[]}"""),
      "getThing" to ok("""{"name":"a","parts":[{}]}"""),
      "getThing" to ok(""),
      "getThing" to HttpResult(status = 200, body = thing, contentType = "text/plain"),
      "getThing" to HttpResult(status = 201, body = ""),
      "getThing" to error(status = 500, reason = "Internal Server Error"),
      "getThing" to error(status = 409, reason = "Conflict"),
      "deleteThing" to error(status = 400, reason = "Bad Request"),
      "getThing" to error(status = 404, reason = "Not Found", requestId = null),
      "getThing" to HttpResult(status = 404, body = """{"error":"Not Found","code":"X"}""", contentType = "application/json"),
      "getThing" to HttpResult(status = 404, body = """{"error":"no thing 7"}"""),
      "deleteThing" to HttpResult(status = 204, body = "{}"),
    ).forEach { (operationId, result) ->
      assertThrows(AssertionError::class.java, { check.verify(operationId = operationId, result = result) }, "$operationId $result")
    }
  }

  @Test
  fun `rejects fields the specification does not mention, at any depth`(vertx: Vertx) {
    val body = """{"name":"a","passwordHash":"x","parts":[{"name":"b","reserved":true}]}"""

    val error = assertThrows(AssertionError::class.java) { check(vertx).verify(operationId = "getThing", result = ok(body)) }

    assertTrue(error.message!!.endsWith("undeclared fields: /passwordHash, /parts/0/reserved"), error.message)
  }

  @Test
  fun `calls an operation with its method and checks the answer`(vertx: Vertx) {
    val router = Router.router(vertx)
    router.delete("/api/things/:id").handler {
      it.response().setStatusCode(204).end()
    }
    router.get("/api/things/:id").handler { it.json(JsonObject().put("secret", true)) }
    val port =
      vertx
        .createHttpServer()
        .requestHandler(router)
        .listen(0, TEST_HOST)
        .awaitResult()
        .actualPort()
    val check = check(vertx)

    assertEquals(204, check.call(port = port, operationId = "deleteThing", path = "/things/1").status)
    assertThrows(AssertionError::class.java) { check.call(port = port, operationId = "getThing", path = "/things/1?full=true") }
    assertThrows(IllegalArgumentException::class.java) { check.call(port = port, operationId = "getThing", path = "/things") }
    assertThrows(IllegalArgumentException::class.java) { check.call(port = port, operationId = "unknown", path = "/things/1") }
  }

  @Test
  fun `checks responses against the contract of the web application`(vertx: Vertx) {
    val check = ContractCheck(vertx = vertx)
    val friend = """"id":"1","name":"Ala","email":"ala@example.com","color":"SAGE","bio":"""""

    val page = """"page":{"total":1,"limit":50,"offset":0}"""
    check.verify(operationId = "getFriends", result = ok("""{"friends":[{$friend,"capabilities":["CAN_REMOVE"]}],$page}"""))

    listOf(
      """{"friends":[{$friend,"capabilities":["CAN_FLY"]}],$page}""",
      """{"friends":[{$friend,"capabilities":[],"phone":"123"}],$page}""",
      """{"friends":[{"id":"1","name":"Ala","color":"SAGE","bio":"","capabilities":[]}],$page}""",
      """{"friends":[{$friend,"capabilities":[]}]}""",
    ).forEach {
      assertThrows(AssertionError::class.java, { check.verify(operationId = "getFriends", result = ok(it)) }, it)
    }
  }

  private fun check(vertx: Vertx) = ContractCheck(vertx = vertx, specification = "openapi-contract-test.yaml")

  private fun ok(body: String) = HttpResult(status = 200, body = body, contentType = "application/json")

  private fun error(
    status: Int,
    reason: String,
    requestId: String? = "request-1",
  ) =
    HttpResult(status = status, body = JsonObject().put("error", reason).encode(), contentType = "application/json", requestId = requestId)
}

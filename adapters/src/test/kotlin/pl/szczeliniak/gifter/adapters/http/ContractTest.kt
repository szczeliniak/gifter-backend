package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import io.vertx.openapi.contract.OpenAPIContract
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(VertxExtension::class)
class ContractTest {
  @Test
  fun `the contract leaves the format of email addresses to the application`(vertx: Vertx) {
    val contract = read(vertx)

    assertFalse(contract.encode().contains("\"format\":\"email\""))
  }

  private fun read(vertx: Vertx): JsonObject = OpenAPIContract.from(vertx, "openapi.yaml").awaitResult().rawContract
}

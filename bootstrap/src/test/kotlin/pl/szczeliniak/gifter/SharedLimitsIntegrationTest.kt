package pl.szczeliniak.gifter

import io.vertx.core.Vertx
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.awaitResult

@ExtendWith(VertxExtension::class)
class SharedLimitsIntegrationTest {
  @Test
  fun `counts the attempts of two instances together and keeps counting after one of them is replaced`(vertx: Vertx) {
    val config = testConfig(0)
    val first = MainVerticle(config = config, host = "127.0.0.1")
    val second = MainVerticle(config = config, host = "127.0.0.1")
    val firstId = vertx.deployVerticle(first).awaitResult()
    vertx.deployVerticle(second).awaitResult()
    val contract = ContractCheck(vertx)
    val credentials = """{"email":"nobody@example.com","password":"wrong-password"}"""

    fun login(port: Int) = contract.call(port = port, operationId = "login", path = "/auth/login", json = credentials).status

    val within = List(5) { login(first.actualPort) } + List(5) { login(second.actualPort) }
    val refusedOnFirst = login(first.actualPort)
    val refusedOnSecond = login(second.actualPort)
    vertx.undeploy(firstId).awaitResult()
    val replacement = MainVerticle(config = config, host = "127.0.0.1")
    vertx.deployVerticle(replacement).awaitResult()
    val refusedAfterRestart = login(replacement.actualPort)

    assertEquals(List(10) { 401 }, within)
    assertEquals(listOf(429, 429, 429), listOf(refusedOnFirst, refusedOnSecond, refusedAfterRestart))
  }
}

package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.startApplicationApi
import pl.szczeliniak.gifter.core.domain.Gift
import pl.szczeliniak.gifter.core.domain.GiftDirection
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.AuthenticationUseCase
import pl.szczeliniak.gifter.core.port.inbound.GiftUseCase
import java.time.LocalDate
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetGiftsHandlerIntegrationTest {
  private val userId = UUID.fromString("6f9619ff-8b86-4d01-b42d-00c04fc964ff")
  private val giftId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private val gifts = mockk<GiftUseCase>()
  private val authentication = mockk<AuthenticationUseCase> { every { authenticate(Secret("token-1")) } returns userId }

  @Test
  fun `lists the gifts, with an empty name for a deleted account`(vertx: Vertx) {
    every { gifts.gifts(userId = userId, request = PageRequest(limit = 50, offset = 0)) } returns
      Page(
        items =
          listOf(
            Gift(giftId, GiftDirection.GIVEN, "Ola", "Książka", "Zażółć", LocalDate.parse("2026-12-24")),
            Gift(giftId, GiftDirection.RECEIVED, null, "Gra", "", LocalDate.parse("2026-12-01")),
          ),
        total = 2,
        request = PageRequest(limit = 50, offset = 0),
      )
    val port = startApplicationApi(vertx = vertx, handlers = listOf(GetGiftsHandler(gifts)), authentication = authentication)

    val result =
      ContractCheck(
        vertx,
      ).call(port = port, operationId = "getGifts", path = "/gifts", headers = mapOf("Authorization" to "Bearer token-1"))

    val body = JsonObject(result.body).getJsonArray("gifts").map { it as JsonObject }
    assertEquals(200, result.status)
    assertEquals(listOf("GIVEN", "RECEIVED"), body.map { it.getString("direction") })
    assertEquals(listOf("Ola", ""), body.map { it.getString("otherPersonName") })
    assertEquals(listOf("2026-12-24", "2026-12-01"), body.map { it.getString("date") })
    assertEquals("Zażółć", body[0].getString("description"))
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    assertEquals(JsonObject().put("total", 2).put("limit", 50).put("offset", 0), JsonObject(result.body).getJsonObject("page"))
    verify(exactly = 1) { gifts.gifts(userId = userId, request = PageRequest(limit = 50, offset = 0)) }
  }

  @Test
  fun `passes the page that was asked for and answers with its place in the whole list`(vertx: Vertx) {
    val request = PageRequest(limit = 1, offset = 2)
    every { gifts.gifts(userId = userId, request = request) } returns
      Page(items = listOf(Gift(giftId, GiftDirection.GIVEN, "Ola", "Gra", "", LocalDate.parse("2026-12-01"))), total = 3, request = request)

    val result = get(vertx = vertx, path = "/gifts?limit=1&offset=2")

    assertEquals(200, result.status)
    assertEquals(JsonObject().put("total", 3).put("limit", 1).put("offset", 2), JsonObject(result.body).getJsonObject("page"))
    assertEquals(1, JsonObject(result.body).getJsonArray("gifts").size())
    verify(exactly = 1) { gifts.gifts(userId = userId, request = request) }
  }

  @Test
  fun `refuses a limit or an offset out of range without asking for the gifts`(vertx: Vertx) {
    listOf("limit=0", "limit=101", "limit=x", "offset=-1", "offset=100001").forEach {
      assertEquals(400, get(vertx = vertx, path = "/gifts?$it").status, it)
    }

    verify(exactly = 0) { gifts.gifts(userId = any(), request = any()) }
  }

  private fun get(
    vertx: Vertx,
    path: String,
  ) = ContractCheck(vertx).call(
    port = startApplicationApi(vertx = vertx, handlers = listOf(GetGiftsHandler(gifts)), authentication = authentication),
    operationId = "getGifts",
    path = path,
    headers = mapOf("Authorization" to "Bearer token-1"),
  )
}

package pl.szczeliniak.gifter

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.awaitResult
import java.time.LocalDate
import java.time.ZoneId

@ExtendWith(VertxExtension::class)
class ReservationFlowIntegrationTest {
  @Test
  fun `reserves an item without the owner learning of it`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val port = verticle.actualPort
    val ola = signUp(contract = contract, port = port, name = "Ola")
    val ala = signUp(contract = contract, port = port, name = "Ala")
    val ela = signUp(contract = contract, port = port, name = "Ela")

    fun call(
      who: Account,
      operationId: String,
      path: String,
      json: String? = null,
    ) = contract.call(port = port, operationId = operationId, path = path, json = json, headers = who.headers)

    fun befriend(
      one: Account,
      other: Account,
    ) {
      call(who = one, operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"${other.email}"}""")
      val id =
        JsonObject(call(who = other, operationId = "getFriendRequests", path = "/friends/requests").body)
          .getJsonArray("received")
          .getJsonObject(0)
          .getString("id")
      call(who = other, operationId = "acceptFriendRequest", path = "/friends/requests/$id")
    }

    fun add(
      who: Account,
      kind: String,
      name: String,
    ) = call(
      who = who,
      operationId = "createWishlistItem",
      path = "/wishlist-items",
      json = """{"userId":"${ola.id}","name":"$name","description":"","kind":"$kind"}""",
    ).status

    fun items(who: Account) =
      JsonObject(call(who = who, operationId = "getWishlist", path = "/wishlist-items?userId=${ola.id}").body)
        .getJsonArray("items")
        .map { it as JsonObject }

    fun reserve(
      who: Account,
      itemId: String,
      date: String,
    ) = call(
      who = who,
      operationId = "reserveWishlistItem",
      path = "/wishlist-items/$itemId/reservations",
      json = """{"date":"$date"}""",
    ).status

    befriend(one = ala, other = ola)
    befriend(one = ela, other = ola)
    add(who = ola, kind = "WISH", name = "Książka")
    add(who = ela, kind = "SUGGESTION", name = "Niespodzianka")
    val wish = items(ala).single { it.getString("name") == "Książka" }
    val suggestion = items(ala).single { it.getString("name") == "Niespodzianka" }
    val ownBefore = call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine").body
    val tomorrow = LocalDate.now(ZoneId.of("Europe/Warsaw")).plusDays(1)

    assertEquals(400, reserve(who = ala, itemId = wish.getString("id"), date = tomorrow.minusDays(2).toString()))
    assertEquals(404, reserve(who = ola, itemId = wish.getString("id"), date = tomorrow.toString()))
    assertEquals(204, reserve(who = ala, itemId = wish.getString("id"), date = tomorrow.toString()))
    assertEquals(409, reserve(who = ela, itemId = wish.getString("id"), date = tomorrow.toString()))
    assertEquals(204, reserve(who = ala, itemId = suggestion.getString("id"), date = tomorrow.toString()))

    assertEquals(true, items(ela).single { it.getString("name") == "Książka" }.getBoolean("reserved"))
    assertEquals("[]", items(ela).single { it.getString("name") == "Niespodzianka" }.getJsonArray("capabilities").encode())
    assertEquals(ownBefore, call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine").body)
    val edit = """{"name":"X","description":""}"""
    assertEquals(
      409,
      call(who = ela, operationId = "updateWishlistItem", path = "/wishlist-items/${suggestion.getString("id")}", json = edit).status,
    )
    assertEquals(409, call(who = ela, operationId = "deleteWishlistItem", path = "/wishlist-items/${suggestion.getString("id")}").status)
    assertEquals(
      204,
      call(who = ola, operationId = "updateWishlistItem", path = "/wishlist-items/${wish.getString("id")}", json = edit).status,
    )
    assertEquals(ownBefore.replace("Książka", "X"), call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine").body)

    fun reservationsOf(
      who: Account,
      status: String,
    ) = JsonObject(call(who = who, operationId = "getReservations", path = "/reservations?status=$status").body)
      .getJsonArray("reservations")
      .map { it as JsonObject }

    val mine = reservationsOf(who = ala, status = "ACTIVE")
    assertEquals(setOf("Książka", "Niespodzianka"), mine.map { it.getString("name") }.toSet())
    assertEquals(setOf("ACTIVE"), mine.map { it.getString("status") }.toSet())
    assertEquals("Ola", mine[0].getJsonObject("recipient").getString("name"))
    assertEquals("""["CAN_CHANGE_DATE","CAN_CANCEL"]""", mine[0].getJsonArray("capabilities").encode())
    val firstPage = JsonObject(call(who = ala, operationId = "getReservations", path = "/reservations?status=ACTIVE&limit=1&offset=1").body)
    assertEquals(JsonObject().put("total", mine.size).put("limit", 1).put("offset", 1), firstPage.getJsonObject("page"))
    assertEquals(1, firstPage.getJsonArray("reservations").size())
    assertEquals(0, reservationsOf(who = ela, status = "ALL").size)
    assertEquals(0, reservationsOf(who = ola, status = "ALL").size)

    fun dashboard(who: Account) = JsonObject(call(who = who, operationId = "getDashboard", path = "/dashboard").body)

    assertEquals(1, dashboard(ola).getInteger("wishlistCount"))
    assertEquals(listOf(1, 1), listOf(ala, ela).map { dashboard(it).getJsonArray("friends").getJsonObject(0).getInteger("wishCount") })
    assertEquals(listOf(2, 0, 0), listOf(ala, ela, ola).map { dashboard(it).getInteger("reservationCount") })
    assertEquals(0, dashboard(ela).getJsonArray("friends").getJsonObject(0).getInteger("wishCount") - 1)

    val first = mine[0]
    val path = "/wishlist-items/${first.getString("wishlistItemId")}/reservations/${first.getString("id")}"
    val later = tomorrow.plusDays(5).toString()
    assertEquals(204, call(who = ala, operationId = "updateWishlistReservationDate", path = path, json = """{"date":"$later"}""").status)
    assertEquals(404, call(who = ela, operationId = "cancelWishlistReservation", path = path).status)
    assertEquals(204, call(who = ala, operationId = "cancelWishlistReservation", path = path).status)
    assertEquals(409, call(who = ala, operationId = "cancelWishlistReservation", path = path).status)
    assertEquals(1, reservationsOf(who = ala, status = "ACTIVE").size)
    assertEquals(1, dashboard(ala).getInteger("reservationCount"))
    assertEquals(listOf(first.getString("id")), reservationsOf(who = ala, status = "CANCELLED").map { it.getString("id") })
    assertEquals(0, reservationsOf(who = ala, status = "EXPIRED").size)
    assertEquals(2, reservationsOf(who = ala, status = "ALL").size)
  }

  @Test
  fun `turns a confirmed reservation into a gift in the history of both people`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val port = verticle.actualPort
    val ola = signUp(contract = contract, port = port, name = "Ola")
    val ala = signUp(contract = contract, port = port, name = "Ala")

    fun call(
      who: Account,
      operationId: String,
      path: String,
      json: String? = null,
    ) = contract.call(port = port, operationId = operationId, path = path, json = json, headers = who.headers)

    call(who = ala, operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"${ola.email}"}""")
    val request =
      JsonObject(call(who = ola, operationId = "getFriendRequests", path = "/friends/requests").body)
        .getJsonArray("received")
        .getJsonObject(0)
        .getString("id")
    call(who = ola, operationId = "acceptFriendRequest", path = "/friends/requests/$request")
    call(
      who = ola,
      operationId = "createWishlistItem",
      path = "/wishlist-items",
      json = """{"userId":"${ola.id}","name":"Książka","description":"Zażółć","kind":"WISH"}""",
    )

    fun theirList() = JsonObject(call(who = ala, operationId = "getWishlist", path = "/wishlist-items?userId=${ola.id}").body)

    val item = theirList().getJsonArray("items").getJsonObject(0).getString("id")
    val later = LocalDate.now(ZoneId.of("Europe/Warsaw")).plusDays(3).toString()
    val today = LocalDate.now(ZoneId.of("Europe/Warsaw")).toString()
    val path = "/wishlist-items/$item/reservations"
    assertEquals(204, call(who = ala, operationId = "reserveWishlistItem", path = path, json = """{"date":"$later"}""").status)
    val reservation =
      JsonObject(
        call(who = ala, operationId = "getReservations", path = "/reservations?status=ALL").body,
      ).getJsonArray("reservations").getJsonObject(0)
    val confirm = "$path/${reservation.getString("id")}/confirm"

    assertEquals("""["CAN_CHANGE_DATE","CAN_CANCEL"]""", reservation.getJsonArray("capabilities").encode())
    assertEquals(409, call(who = ala, operationId = "confirmWishlistReservation", path = confirm).status)
    assertEquals(404, call(who = ola, operationId = "confirmWishlistReservation", path = confirm).status)
    val onDate = "$path/${reservation.getString("id")}"
    assertEquals(204, call(who = ala, operationId = "updateWishlistReservationDate", path = onDate, json = """{"date":"$today"}""").status)
    assertEquals(0, JsonObject(call(who = ala, operationId = "getGifts", path = "/gifts").body).getJsonArray("gifts").size())
    assertEquals(204, call(who = ala, operationId = "confirmWishlistReservation", path = confirm).status)
    assertEquals(404, call(who = ala, operationId = "confirmWishlistReservation", path = confirm).status)

    fun gifts(who: Account) =
      JsonObject(call(who = who, operationId = "getGifts", path = "/gifts").body).getJsonArray("gifts").map {
        it as JsonObject
      }

    val page = JsonObject(call(who = ala, operationId = "getGifts", path = "/gifts?limit=1").body).getJsonObject("page")
    assertEquals(JsonObject().put("total", 1).put("limit", 1).put("offset", 0), page)
    val given = gifts(ala).single()
    val received = gifts(ola).single()
    assertEquals(
      listOf(
        "GIVEN",
        "Ola",
        "Książka",
        "Zażółć",
        today,
      ),
      listOf("direction", "otherPersonName", "name", "description", "date").map {
        given.getString(it)
      },
    )
    assertEquals(
      listOf(
        "RECEIVED",
        "Ala",
        "Książka",
        "Zażółć",
        today,
      ),
      listOf("direction", "otherPersonName", "name", "description", "date").map {
        received.getString(it)
      },
    )
    assertEquals(0, theirList().getJsonArray("items").size())
    assertEquals(
      0,
      JsonObject(call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine").body).getJsonArray("items").size(),
    )
    assertEquals(
      0,
      JsonObject(
        call(who = ala, operationId = "getReservations", path = "/reservations?status=ALL").body,
      ).getJsonArray("reservations").size(),
    )
    assertEquals(1, theirList().getJsonObject("owner").getInteger("receivedCount"))
    assertEquals(0, theirList().getJsonObject("owner").getInteger("givenCount"))
  }
}

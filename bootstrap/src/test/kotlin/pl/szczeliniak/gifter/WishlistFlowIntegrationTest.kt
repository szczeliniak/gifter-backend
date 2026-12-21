package pl.szczeliniak.gifter

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.awaitResult
import java.util.UUID

@ExtendWith(VertxExtension::class)
class WishlistFlowIntegrationTest {
  @Test
  fun `keeps a wishlist, which only the author may change`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val port = verticle.actualPort
    val ala = signUp(contract = contract, port = port, name = "Ala")
    val ola = signUp(contract = contract, port = port, name = "Ola")

    fun call(
      who: Account,
      operationId: String,
      path: String,
      json: String? = null,
    ) = contract.call(port = port, operationId = operationId, path = path, json = json, headers = who.headers)

    fun mine(who: Account) =
      JsonObject(call(who = who, operationId = "getMyWishlist", path = "/wishlist-items/mine").body).getJsonArray("items")

    assertEquals(0, mine(ala).size())
    val wish = """{"userId":"%s","name":"Książka","description":"Zażółć","kind":"WISH"}"""
    val me = ala.id
    assertEquals(201, call(who = ala, operationId = "createWishlistItem", path = "/wishlist-items", json = wish.format(me)).status)
    assertEquals(403, call(who = ola, operationId = "createWishlistItem", path = "/wishlist-items", json = wish.format(me)).status)
    val id = mine(ala).getJsonObject(0).getString("id")
    assertEquals("Książka", mine(ala).getJsonObject(0).getString("name"))
    assertEquals(0, mine(ola).size())

    assertEquals(
      404,
      call(who = ola, operationId = "updateWishlistItem", path = "/wishlist-items/$id", json = """{"name":"X","description":""}""").status,
    )
    assertEquals(404, call(who = ola, operationId = "deleteWishlistItem", path = "/wishlist-items/$id").status)
    assertEquals(
      204,
      call(
        who = ala,
        operationId = "updateWishlistItem",
        path = "/wishlist-items/$id",
        json = """{"name":"Nowa","description":""}""",
      ).status,
    )
    assertEquals("Nowa", mine(ala).getJsonObject(0).getString("name"))
    assertEquals(204, call(who = ala, operationId = "deleteWishlistItem", path = "/wishlist-items/$id").status)
    assertEquals(404, call(who = ala, operationId = "deleteWishlistItem", path = "/wishlist-items/$id").status)
    assertEquals(0, mine(ala).size())
  }

  @Test
  fun `keeps a suggestion secret from the person it is for`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val port = verticle.actualPort
    val ala = signUp(contract = contract, port = port, name = "Ala")
    val ola = signUp(contract = contract, port = port, name = "Ola")
    val third = signUp(contract = contract, port = port, name = "Ela")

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
      owner: Account,
      kind: String,
      name: String,
    ) = call(
      who = who,
      operationId = "createWishlistItem",
      path = "/wishlist-items",
      json = """{"userId":"${owner.id}","name":"$name","description":"","kind":"$kind"}""",
    ).status

    fun friendList(
      who: Account,
      owner: Account,
    ) = call(who = who, operationId = "getWishlist", path = "/wishlist-items?userId=${owner.id}")

    befriend(one = ala, other = ola)
    befriend(one = third, other = ola)
    assertEquals(201, add(who = ola, owner = ola, kind = "WISH", name = "Książka"))
    assertEquals(201, add(who = ala, owner = ola, kind = "SUGGESTION", name = "Niespodzianka"))
    assertEquals(404, add(who = ala, owner = third, kind = "SUGGESTION", name = "Obcy"))

    val seenByOwner =
      JsonObject(call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine").body).getJsonArray("items")
    assertEquals(listOf("Książka"), seenByOwner.map { (it as JsonObject).getString("name") })
    listOf(0, 1).forEach {
      val own = JsonObject(call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine?limit=1&offset=$it").body)
      assertEquals(JsonObject().put("total", 1).put("limit", 1).put("offset", it), own.getJsonObject("page"))
      assertEquals(
        if (it ==
          0
        ) {
          listOf("Książka")
        } else {
          emptyList()
        },
        own.getJsonArray("items").map { item -> (item as JsonObject).getString("name") },
      )
    }
    assertEquals(403, friendList(who = ola, owner = ola).status)
    val secondOfFriend =
      JsonObject(call(who = third, operationId = "getWishlist", path = "/wishlist-items?userId=${ola.id}&limit=1&offset=1").body)
    assertEquals(listOf("Niespodzianka"), secondOfFriend.getJsonArray("items").map { (it as JsonObject).getString("name") })
    assertEquals(JsonObject().put("total", 2).put("limit", 1).put("offset", 1), secondOfFriend.getJsonObject("page"))

    val seenByFriend = JsonObject(friendList(who = third, owner = ola).body)
    assertEquals(listOf("Książka", "Niespodzianka"), seenByFriend.getJsonArray("items").map { (it as JsonObject).getString("name") })
    assertEquals("Ola", seenByFriend.getJsonObject("owner").getString("name"))
    val mine = JsonObject(friendList(who = ala, owner = ola).body).getJsonArray("items").getJsonObject(1)
    assertEquals("[\"CAN_EDIT\",\"CAN_DELETE\",\"CAN_RESERVE\"]", mine.getJsonArray("capabilities").encode())

    val stranger = signUp(contract = contract, port = port, name = "Ida")
    assertEquals(404, friendList(who = stranger, owner = ola).status)
    assertEquals(
      404,
      call(
        who = ola,
        operationId = "updateWishlistItem",
        path = "/wishlist-items/${mine.getString("id")}",
        json = """{"name":"X","description":""}""",
      ).status,
    )
    assertEquals(404, call(who = ola, operationId = "getWishlist", path = "/wishlist-items?userId=${UUID.randomUUID()}").status)
  }
}

package pl.szczeliniak.gifter

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.awaitResult
import pl.szczeliniak.gifter.adapters.mail.TestMailServer
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@ExtendWith(VertxExtension::class)
class FriendFlowIntegrationTest {
  @Test
  fun `invites a friend who has an account, and a stranger by mail`(vertx: Vertx) {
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

    fun requests(who: Account) = JsonObject(call(who = who, operationId = "getFriendRequests", path = "/friends/requests").body)

    fun invite(
      who: Account,
      email: String,
    ) = call(who = who, operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"$email"}""").status

    assertEquals(409, invite(who = ala, email = ala.email))
    assertEquals(201, invite(who = ala, email = ola.email.uppercase()))
    assertEquals(409, invite(who = ala, email = ola.email))
    assertEquals(ola.email, requests(ala).getJsonArray("sent").getJsonObject(0).getString("email"))
    assertEquals(JsonObject("""{"total":1,"limit":50,"offset":0}"""), requests(ola).getJsonObject("page"))
    val received = requests(ola).getJsonArray("received").getJsonObject(0)
    assertEquals("Ala", received.getJsonObject("user").getString("name"))
    val requestId = received.getString("id")

    assertEquals(404, call(who = ala, operationId = "acceptFriendRequest", path = "/friends/requests/$requestId").status)
    assertEquals(204, call(who = ola, operationId = "acceptFriendRequest", path = "/friends/requests/$requestId").status)
    assertEquals(404, call(who = ola, operationId = "acceptFriendRequest", path = "/friends/requests/$requestId").status)
    assertEquals(409, invite(who = ola, email = ala.email))
    assertEquals(0, requests(ola).getJsonArray("received").size())

    fun friendNames(who: Account) =
      JsonObject(call(who = who, operationId = "getFriends", path = "/friends").body)
        .getJsonArray("friends")
        .map { (it as JsonObject).getString("name") }

    val secondPage = JsonObject(call(who = ala, operationId = "getFriends", path = "/friends?limit=1&offset=1").body)
    assertEquals(0, secondPage.getJsonArray("friends").size())
    assertEquals(JsonObject().put("total", 1).put("limit", 1).put("offset", 1), secondPage.getJsonObject("page"))
    assertEquals(listOf("Ola"), friendNames(ala))
    assertEquals(listOf("Ala"), friendNames(ola))
    val alaId =
      JsonObject(
        call(who = ola, operationId = "getFriends", path = "/friends").body,
      ).getJsonArray("friends").getJsonObject(0).getString("id")
    val olaId =
      JsonObject(
        call(who = ala, operationId = "getFriends", path = "/friends").body,
      ).getJsonArray("friends").getJsonObject(0).getString("id")
    assertEquals(404, call(who = ala, operationId = "removeFriend", path = "/friends/${UUID.randomUUID()}").status)
    assertEquals(204, call(who = ola, operationId = "removeFriend", path = "/friends/$alaId").status)
    assertEquals(404, call(who = ala, operationId = "removeFriend", path = "/friends/$olaId").status)
    assertEquals(emptyList<String>(), friendNames(ala) + friendNames(ola))
    assertEquals(201, invite(who = ola, email = ala.email))
    assertEquals(
      204,
      call(
        who = ala,
        operationId = "acceptFriendRequest",
        path =
          "/friends/requests/" + requests(ala).getJsonArray("received").getJsonObject(0).getString("id"),
      ).status,
    )
    assertEquals(listOf("Ola"), friendNames(ala))

    val stranger = "${UUID.randomUUID()}@example.com"
    assertEquals(201, invite(who = ala, email = stranger))
    assertTrue(awaitMail(address = stranger, count = 1).contains("Ala"))
    val sent = requests(ala).getJsonArray("sent").getJsonObject(0).getString("id")
    assertEquals(404, call(who = ola, operationId = "deleteFriendRequest", path = "/friends/requests/$sent").status)
    assertEquals(204, call(who = ala, operationId = "deleteFriendRequest", path = "/friends/requests/$sent").status)
    assertEquals(0, requests(ala).getJsonArray("sent").size())
  }

  @Test
  fun `refuses to send an invitation again right after it was sent, and only to its sender`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val port = verticle.actualPort
    val ala = signUp(contract = contract, port = port, name = "Ala")
    val ola = signUp(contract = contract, port = port, name = "Ola")
    val stranger = "stranger-${UUID.randomUUID()}@example.com"

    fun call(
      who: Account,
      operationId: String,
      path: String,
      json: String? = null,
    ) = contract.call(port = port, operationId = operationId, path = path, json = json, headers = who.headers)

    assertEquals(
      201,
      call(who = ala, operationId = "createFriendRequest", path = "/friends/requests", json = """{"email":"$stranger"}""").status,
    )
    val id =
      JsonObject(
        call(who = ala, operationId = "getFriendRequests", path = "/friends/requests").body,
      ).getJsonArray("sent").getJsonObject(0).getString("id")
    awaitMail(address = stranger, count = 1)

    assertEquals(409, call(who = ala, operationId = "resendFriendRequest", path = "/friends/requests/$id/resend").status)
    assertEquals(404, call(who = ola, operationId = "resendFriendRequest", path = "/friends/requests/$id/resend").status)
    assertEquals(404, call(who = ala, operationId = "resendFriendRequest", path = "/friends/requests/${UUID.randomUUID()}/resend").status)
    assertEquals(1, TestMailServer.mailsTo(stranger).size)
  }

  @Test
  fun `cancels the reservations and removes the suggestions between two people who end their friendship`(vertx: Vertx) {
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
      owner: Account,
      kind: String,
      name: String,
    ) = call(
      who = who,
      operationId = "createWishlistItem",
      path = "/wishlist-items",
      json = """{"userId":"${owner.id}","name":"$name","description":"","kind":"$kind"}""",
    )

    fun itemsOf(
      who: Account,
      owner: Account,
    ) = JsonObject(call(who = who, operationId = "getWishlist", path = "/wishlist-items?userId=${owner.id}").body)
      .getJsonArray("items")
      .map { it as JsonObject }

    fun reservations(who: Account) =
      JsonObject(call(who = who, operationId = "getReservations", path = "/reservations?status=ALL").body)
        .getJsonArray("reservations")
        .associate { (it as JsonObject).getString("name") to it.getString("status") }

    befriend(one = ala, other = ola)
    befriend(one = ela, other = ola)
    befriend(one = ala, other = ela)
    add(who = ola, owner = ola, kind = "WISH", name = "Od Oli")
    add(who = ala, owner = ala, kind = "WISH", name = "Od Ali")
    add(who = ala, owner = ola, kind = "SUGGESTION", name = "Sugestia Ali")
    add(who = ela, owner = ola, kind = "SUGGESTION", name = "Sugestia Eli")
    val date = LocalDate.now(ZoneId.of("Europe/Warsaw")).plusDays(2).toString()

    fun reserve(
      who: Account,
      owner: Account,
      name: String,
    ) {
      val id = itemsOf(who = who, owner = owner).single { it.getString("name") == name }.getString("id")
      assertEquals(
        204,
        call(
          who = who,
          operationId = "reserveWishlistItem",
          path = "/wishlist-items/$id/reservations",
          json = """{"date":"$date"}""",
        ).status,
      )
    }
    reserve(who = ala, owner = ola, name = "Od Oli")
    reserve(who = ola, owner = ala, name = "Od Ali")
    reserve(who = ela, owner = ola, name = "Sugestia Ali")

    assertEquals(204, call(who = ola, operationId = "removeFriend", path = "/friends/${ala.id}").status)

    assertEquals(mapOf("Od Oli" to "CANCELLED"), reservations(ala))
    assertEquals(mapOf("Od Ali" to "CANCELLED"), reservations(ola))
    assertEquals(mapOf("Sugestia Ali" to "ACTIVE"), reservations(ela))
    assertEquals(listOf("Od Oli", "Sugestia Eli"), itemsOf(who = ela, owner = ola).map { it.getString("name") })
    assertEquals(0, JsonObject(call(who = ala, operationId = "getDashboard", path = "/dashboard").body).getInteger("reservationCount"))
    assertEquals(404, call(who = ala, operationId = "getWishlist", path = "/wishlist-items?userId=${ola.id}").status)
  }
}

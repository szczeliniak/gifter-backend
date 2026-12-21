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
import java.util.UUID

@ExtendWith(VertxExtension::class)
class AccountFlowIntegrationTest {
  private fun signOutOtherLogin(
    contract: ContractCheck,
    port: Int,
    credentials: String,
    own: String,
  ) {
    val other = contract.call(port = port, operationId = "login", path = "/auth/login", json = credentials)
    val headers = mapOf("Authorization" to "Bearer " + JsonObject(other.body).getString("token"))

    assertEquals(204, contract.call(port = port, operationId = "logout", path = "/auth/logout", headers = headers).status)
    assertEquals(401, contract.call(port = port, operationId = "logout", path = "/auth/logout", headers = headers).status)
    assertEquals(401, contract.call(port = port, operationId = "getUser", path = own, headers = headers).status)
  }

  @Test
  fun `registers an account, verifies it with the link from the mail and signs in`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val email = "${UUID.randomUUID()}@example.com"

    fun call(
      operationId: String,
      path: String,
      json: String,
    ) = contract.call(port = verticle.actualPort, operationId = operationId, path = path, json = json).status

    val stranger = """{"name":"Stranger","email":"$email","password":"stranger1"}"""
    assertEquals(201, call(operationId = "register", path = "/auth/register", json = stranger))
    awaitMail(address = email, count = 1)
    val account = """{"name":"Ala","email":"$email","password":"password1"}"""
    assertEquals(201, call(operationId = "register", path = "/auth/register", json = account))
    val link = Regex("http://localhost:5173/verify-email\\?token=([A-Za-z0-9_-]+)")
    val (token, strangerToken) =
      link
        .findAll(awaitMail(address = email, count = 2))
        .map { it.groupValues[1] }
        .distinct()
        .toList()
    assertEquals(404, call(operationId = "verifyEmail", path = "/auth/verify-email", json = """{"token":"$strangerToken"}"""))
    val body = """{"token":"$token"}"""
    val credentials = """{"email":"$email","password":"password1"}"""
    assertEquals(403, call(operationId = "login", path = "/auth/login", json = credentials))
    assertEquals(204, call(operationId = "verifyEmail", path = "/auth/verify-email", json = body))
    assertEquals(409, call(operationId = "register", path = "/auth/register", json = account))
    assertEquals(401, call(operationId = "login", path = "/auth/login", json = """{"email":"$email","password":"stranger1"}"""))
    assertEquals(404, call(operationId = "verifyEmail", path = "/auth/verify-email", json = body))
    assertEquals(200, call(operationId = "login", path = "/auth/login", json = credentials))
    val wrong = """{"email":"$email","password":"password2"}"""
    assertEquals(401, call(operationId = "login", path = "/auth/login", json = wrong))

    val forgotten = """{"email":"$email"}"""
    assertEquals(204, call(operationId = "requestPasswordReset", path = "/auth/forgot-password", json = forgotten))
    val resetLink = Regex("http://localhost:5173/reset-password\\?token=([A-Za-z0-9_-]+)")
    val resetToken = resetLink.find(awaitMail(address = email, count = 3))!!.groupValues[1]
    val reset = """{"token":"$resetToken","password":"password2"}"""
    assertEquals(204, call(operationId = "resetPassword", path = "/auth/reset-password", json = reset))
    assertEquals(404, call(operationId = "resetPassword", path = "/auth/reset-password", json = reset))
    assertEquals(401, call(operationId = "login", path = "/auth/login", json = credentials))
    assertEquals(200, call(operationId = "login", path = "/auth/login", json = wrong))
    useProfile(contract = contract, port = verticle.actualPort, credentials = wrong)
  }

  private fun useProfile(
    contract: ContractCheck,
    port: Int,
    credentials: String,
  ) {
    val login = contract.call(port = port, operationId = "login", path = "/auth/login", json = credentials)
    val signedIn = mapOf("Authorization" to "Bearer " + JsonObject(login.body).getString("token"))
    val own = "/users/" + JsonObject(login.body).getJsonObject("user").getString("id")

    fun call(
      operationId: String,
      path: String,
      json: String? = null,
    ) = contract.call(port = port, operationId = operationId, path = path, json = json, headers = signedIn)

    val profile = """{"name":"Ola","color":"PINK","bio":"Hej"}"""
    assertEquals(204, call(operationId = "updateUser", path = own, json = profile).status)
    assertEquals("Hej", JsonObject(call(operationId = "getUser", path = own).body).getString("bio"))
    assertEquals(403, call(operationId = "getUser", path = "/users/${UUID.randomUUID()}").status)
    signOutOtherLogin(contract = contract, port = port, credentials = credentials, own = own)
    val passwords = """{"currentPassword":"password2","newPassword":"password3"}"""
    assertEquals(204, call(operationId = "changePassword", path = "$own/password", json = passwords).status)
    assertEquals(401, call(operationId = "getUser", path = own).status)
  }

  @Test
  fun `stops repeated attempts to sign in`(vertx: Vertx) {
    val verticle = testVerticle(port = 0)
    vertx.deployVerticle(verticle).awaitResult()
    val contract = ContractCheck(vertx)
    val credentials = """{"email":"${UUID.randomUUID()}@example.com","password":"password1"}"""

    val statuses =
      List(11) {
        contract.call(port = verticle.actualPort, operationId = "login", path = "/auth/login", json = credentials).status
      }

    assertEquals(List(10) { 401 } + 429, statuses)
  }

  @Test
  fun `deletes an account after the password is confirmed, leaving the gifts to the others`(vertx: Vertx) {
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
    listOf(ola, ala).forEach {
      call(
        who = it,
        operationId = "createWishlistItem",
        path = "/wishlist-items",
        json = """{"userId":"${it.id}","name":"Życzenie ${it.id}","description":"","kind":"WISH"}""",
      )
    }

    fun itemOf(
      who: Account,
      owner: Account,
    ) = JsonObject(call(who = who, operationId = "getWishlist", path = "/wishlist-items?userId=${owner.id}").body)
      .getJsonArray("items")
      .getJsonObject(0)
      .getString("id")

    val today = LocalDate.now(ZoneId.of("Europe/Warsaw"))

    fun reserve(
      who: Account,
      owner: Account,
      date: LocalDate,
    ): String {
      val item = itemOf(who = who, owner = owner)
      call(who = who, operationId = "reserveWishlistItem", path = "/wishlist-items/$item/reservations", json = """{"date":"$date"}""")
      val reservation =
        JsonObject(call(who = who, operationId = "getReservations", path = "/reservations?status=ALL").body)
          .getJsonArray("reservations")
          .map { it as JsonObject }
          .single { it.getString("wishlistItemId") == item }
      return "/wishlist-items/$item/reservations/${reservation.getString("id")}"
    }
    val given = reserve(who = ala, owner = ola, date = today)
    assertEquals(204, call(who = ala, operationId = "confirmWishlistReservation", path = "$given/confirm").status)
    reserve(who = ola, owner = ala, date = today.plusDays(3))

    fun delete(
      who: Account,
      id: String,
      password: String,
    ) = call(who = who, operationId = "deleteUser", path = "/users/$id", json = """{"password":"$password"}""").status

    val refused = call(who = ala, operationId = "deleteUser", path = "/users/${ala.id}", json = """{"password":"wrong-password"}""")
    assertEquals(400, refused.status)
    assertEquals("""{"error":"Bad Request","code":"WRONG_PASSWORD"}""", refused.body)
    assertEquals(403, delete(who = ala, id = ola.id, password = "password1"))
    assertEquals(204, delete(who = ala, id = ala.id, password = "password1"))

    assertEquals(401, call(who = ala, operationId = "getMyWishlist", path = "/wishlist-items/mine").status)
    assertEquals(
      401,
      contract
        .call(
          port = port,
          operationId = "login",
          path = "/auth/login",
          json = """{"email":"${ala.email}","password":"password1"}""",
        ).status,
    )
    val dashboard = JsonObject(call(who = ola, operationId = "getDashboard", path = "/dashboard").body)
    assertEquals(0, dashboard.getJsonArray("friends").size())
    assertEquals(0, dashboard.getInteger("reservationCount"))
    assertEquals(
      0,
      JsonObject(
        call(who = ola, operationId = "getReservations", path = "/reservations?status=ALL").body,
      ).getJsonArray("reservations").size(),
    )
    val gift = JsonObject(call(who = ola, operationId = "getGifts", path = "/gifts").body).getJsonArray("gifts").getJsonObject(0)
    assertEquals(listOf("RECEIVED", ""), listOf(gift.getString("direction"), gift.getString("otherPersonName")))
    assertEquals(
      0,
      JsonObject(call(who = ola, operationId = "getMyWishlist", path = "/wishlist-items/mine").body).getJsonArray("items").size(),
    )
    assertEquals(
      0,
      JsonObject(call(who = ola, operationId = "getFriendRequests", path = "/friends/requests").body).getJsonArray("received").size(),
    )
  }
}

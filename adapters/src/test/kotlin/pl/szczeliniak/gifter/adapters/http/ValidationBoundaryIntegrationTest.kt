package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.http.HttpMethod
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.util.UUID

private const val EMOJI = "\uD83C\uDF81"
private const val ACCEPTED = 200
private const val REFUSED = 400

@ExtendWith(VertxExtension::class)
class ValidationBoundaryIntegrationTest {
  private val itemId = UUID.randomUUID()

  private class Case(
    val what: String,
    val method: HttpMethod,
    val path: String,
    val json: String? = null,
    val expected: Int,
    val headers: Map<String, String> = emptyMap(),
  )

  private fun register(
    name: String = "Ala",
    email: String = "ala@example.com",
    password: String = "password1",
  ) = """{"name":"$name","email":"$email","password":"$password"}"""

  private fun item(
    name: String = "Book",
    description: String = "",
    kind: String = "WISH",
  ) = """{"userId":"$itemId","name":"$name","description":"$description","kind":"$kind"}"""

  private fun profile(
    name: String = "Ala",
    color: String = "SAGE",
    bio: String = "",
  ) = """{"name":"$name","color":"$color","bio":"$bio"}"""

  private fun post(
    what: String,
    path: String,
    json: String,
    expected: Int,
    headers: Map<String, String> = emptyMap(),
  ) = Case(what = what, method = HttpMethod.POST, path = path, json = json, expected = expected, headers = headers)

  private fun get(
    what: String,
    path: String,
    expected: Int,
  ) = Case(what = what, method = HttpMethod.GET, path = path, expected = expected, headers = SIGNED_IN)

  private fun cases(): List<Case> {
    val reserve = "/wishlist-items/$itemId/reservations"
    val self = "/users/$SIGNED_IN_USER_ID"
    return listOf(
      post("register: name of 100 characters", "/auth/register", register(name = "a".repeat(100)), ACCEPTED),
      post("register: name of 101 characters", "/auth/register", register(name = "a".repeat(101)), REFUSED),
      post("register: name of 100 emoji", "/auth/register", register(name = EMOJI.repeat(100)), ACCEPTED),
      post("register: name of 101 emoji", "/auth/register", register(name = EMOJI.repeat(101)), REFUSED),
      post("register: name of spaces only is left to the use case", "/auth/register", register(name = "   "), ACCEPTED),
      post("register: name of 100 characters and a space", "/auth/register", register(name = "a".repeat(100) + " "), REFUSED),
      post("register: address of 254 characters", "/auth/register", register(email = "a".repeat(254)), ACCEPTED),
      post("register: address of 255 characters", "/auth/register", register(email = "a".repeat(255)), REFUSED),
      post("register: an address that is not one is left to the use case", "/auth/register", register(email = "nobody"), ACCEPTED),
      post("register: password of 7 characters", "/auth/register", register(password = "a".repeat(7)), REFUSED),
      post("register: password of 8 characters", "/auth/register", register(password = "a".repeat(8)), ACCEPTED),
      post("register: password of 8 emoji", "/auth/register", register(password = EMOJI.repeat(8)), ACCEPTED),
      post("register: password of 7 emoji", "/auth/register", register(password = EMOJI.repeat(7)), REFUSED),
      post("register: password of 256 characters", "/auth/register", register(password = "a".repeat(256)), ACCEPTED),
      post("register: password of 257 characters", "/auth/register", register(password = "a".repeat(257)), REFUSED),
      post("register: password of 256 emoji", "/auth/register", register(password = EMOJI.repeat(256)), ACCEPTED),
      post("register: password of 257 emoji", "/auth/register", register(password = EMOJI.repeat(257)), REFUSED),
      post("register: a field is missing", "/auth/register", """{"name":"Ala","email":"a@b.pl"}""", REFUSED),
      post("register: a field is null", "/auth/register", """{"name":null,"email":"a@b.pl","password":"password1"}""", REFUSED),
      post("register: a field of the wrong type", "/auth/register", """{"name":5,"email":"a@b.pl","password":"password1"}""", REFUSED),
      post("register: an unknown field is ignored", "/auth/register", register().dropLast(1) + ""","admin":true}""", ACCEPTED),
      post("register: a body that is not an object", "/auth/register", "[]", REFUSED),
      post("register: a body that is not JSON", "/auth/register", "{", REFUSED),
      post("login: empty address and password are left to the use case", "/auth/login", """{"email":"","password":""}""", ACCEPTED),
      post("login: password of 257 characters", "/auth/login", """{"email":"a@b.pl","password":"${"a".repeat(257)}"}""", REFUSED),
      post("updateUser: empty name", self, profile(name = ""), REFUSED).asPut(),
      post("updateUser: name of spaces only is left to the use case", self, profile(name = "   "), ACCEPTED).asPut(),
      post("updateUser: bio of 200 characters", self, profile(bio = "a".repeat(200)), ACCEPTED).asPut(),
      post("updateUser: bio of 201 characters", self, profile(bio = "a".repeat(201)), REFUSED).asPut(),
      post("updateUser: a color that is not listed", self, profile(color = "RED"), REFUSED).asPut(),
      post("createWishlistItem: name of 101 characters", "/wishlist-items", item(name = "a".repeat(101)), REFUSED),
      post("createWishlistItem: name of 100 characters", "/wishlist-items", item(name = "a".repeat(100)), ACCEPTED),
      post("createWishlistItem: empty name", "/wishlist-items", item(name = ""), REFUSED),
      post("createWishlistItem: description of 500 characters", "/wishlist-items", item(description = "a".repeat(500)), ACCEPTED),
      post("createWishlistItem: description of 501 characters", "/wishlist-items", item(description = "a".repeat(501)), REFUSED),
      post("createWishlistItem: a kind that is not listed", "/wishlist-items", item(kind = "GIFT"), REFUSED),
      post("reserve: a day that exists", reserve, """{"date":"2026-12-31"}""", ACCEPTED),
      post("reserve: a day that does not exist", reserve, """{"date":"2026-02-30"}""", REFUSED),
      post("reserve: a date without zeros", reserve, """{"date":"2026-2-3"}""", REFUSED),
      post("reserve: a date with a time", reserve, """{"date":"2026-12-31T10:00:00"}""", REFUSED),
      post("reserve: the range of the date is left to the use case", reserve, """{"date":"1999-01-01"}""", ACCEPTED),
      get("paging: the first limit", "/gifts?limit=1", ACCEPTED),
      get("paging: limit 100", "/gifts?limit=100", ACCEPTED),
      get("paging: limit 0", "/gifts?limit=0", REFUSED),
      get("paging: limit 101", "/gifts?limit=101", REFUSED),
      get("paging: limit that is not a number", "/gifts?limit=abc", REFUSED),
      get("paging: limit that is a decimal", "/gifts?limit=1.5", REFUSED),
      get("paging: offset 0", "/gifts?offset=0", ACCEPTED),
      get("paging: offset 100000", "/gifts?offset=100000", ACCEPTED),
      get("paging: offset 100001", "/gifts?offset=100001", REFUSED),
      get("paging: offset -1", "/gifts?offset=-1", REFUSED),
      get("paging: an unknown parameter is ignored", "/gifts?foo=1", ACCEPTED),
      get("reservations: a status that is listed", "/reservations?status=ALL", ACCEPTED),
      get("reservations: a status that is not listed", "/reservations?status=PENDING", REFUSED),
      get("reservations: no status", "/reservations", REFUSED),
      get("wishlist: no user", "/wishlist-items", REFUSED),
      get("wishlist: an id that is not an id is left to the use case", "/wishlist-items?userId=abc", ACCEPTED),
    )
  }

  private fun Case.asPut() = Case(what = what, method = HttpMethod.PUT, path = path, json = json, expected = expected, headers = headers)

  @Test
  fun `accepts and refuses the values at the edges of the contract as the documentation says`(vertx: Vertx) {
    val port = startApplicationApi(vertx = vertx, handlers = emptyList(), authentication = signedInAuthentication())

    val all = cases()
    val answers =
      all.map {
        val headers = if (it.headers.isEmpty() && it.path != "/auth/register" && it.path != "/auth/login") SIGNED_IN else it.headers
        it.what to
          httpCall(vertx = vertx, port = port, path = "/api${it.path}", method = it.method, json = it.json, headers = headers).status
      }

    assertEquals(all.map { it.what to it.expected }, answers)
  }

  @Test
  fun `reads a body only as JSON`(vertx: Vertx) {
    val port = startApplicationApi(vertx = vertx, handlers = emptyList(), authentication = signedInAuthentication())
    val body = register()

    fun status(contentType: String) =
      httpCall(
        vertx = vertx,
        port = port,
        path = "/api/auth/register",
        method = HttpMethod.POST,
        json = body,
        headers = mapOf("content-type" to contentType),
      ).status

    assertEquals(ACCEPTED, status("application/json"))
    assertEquals(ACCEPTED, status("application/json; charset=utf-8"))
    assertEquals(REFUSED, status("text/plain"))
    assertEquals(REFUSED, status("application/x-www-form-urlencoded"))
  }
}

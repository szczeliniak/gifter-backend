package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.Color
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.FriendUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetFriendsHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val friends = mockk<FriendUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val friendId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(GetFriendsHandler(friends)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `lists the friends, each of whom can be removed`() {
    val first = PageRequest(limit = 50, offset = 0)
    every { friends.friends(userId = userId, request = first) } returns
      Page(
        items = listOf(Person(id = friendId, name = "Ola", email = "ola@example.com", color = Color.MINT, bio = "Hej")),
        total = 1,
        request = first,
      )

    val result = api.call(operationId = "getFriends", path = "/friends")

    val friend = """{"id":"$friendId","name":"Ola","email":"ola@example.com","color":"MINT","bio":"Hej","capabilities":["CAN_REMOVE"]}"""
    val expected = """{"friends":[$friend],"page":{"total":1,"limit":50,"offset":0}}"""
    assertEquals(200, result.status)
    assertEquals(JsonObject(expected), JsonObject(result.body))
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { friends.friends(userId = userId, request = first) }
  }

  @Test
  fun `passes the page that was asked for, and refuses one out of range`() {
    val request = PageRequest(limit = 2, offset = 4)
    every { friends.friends(userId = userId, request = request) } returns Page(items = emptyList(), total = 4, request = request)

    val result = api.call(operationId = "getFriends", path = "/friends?limit=2&offset=4")

    assertEquals(200, result.status)
    assertEquals(JsonObject().put("total", 4).put("limit", 2).put("offset", 4), JsonObject(result.body).getJsonObject("page"))
    listOf("limit=0", "limit=101", "offset=-1").forEach {
      assertEquals(400, api.call(operationId = "getFriends", path = "/friends?$it").status, it)
    }
    verify(exactly = 1) { friends.friends(userId = any(), request = any()) }
  }
}

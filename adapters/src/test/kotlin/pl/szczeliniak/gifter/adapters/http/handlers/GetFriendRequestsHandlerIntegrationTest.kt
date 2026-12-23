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
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.FriendRequests
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.ReceivedFriendRequest
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.FriendRequestUseCase
import java.time.Instant
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetFriendRequestsHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val requests = mockk<FriendRequestUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val requestId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(GetFriendRequestsHandler(requests)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `lists the requests with what the user may do`() {
    val sender = Person(id = UUID.randomUUID(), name = "Ola", email = "ola@example.com", color = Color.PINK, bio = "Hej")
    val asked = PageRequest(limit = 50, offset = 0)
    every { requests.requests(userId = userId, request = asked) } returns
      FriendRequests(
        sent = listOf(FriendRequest(id = requestId, senderId = userId, recipientEmail = "new@example.com", createdAt = Instant.EPOCH)),
        received = Page(items = listOf(ReceivedFriendRequest(id = requestId, sender = sender)), total = 1, request = asked),
      )

    val result = api.call(operationId = "getFriendRequests", path = "/friends/requests")

    val expected =
      """{"sent":[{"id":"$requestId","email":"new@example.com","capabilities":["CAN_CANCEL"]}],
        |"received":[{"id":"$requestId","user":{"id":"${sender.id}","name":"Ola","color":"PINK","bio":"Hej"},
        |"capabilities":["CAN_ACCEPT","CAN_DECLINE"]}],"page":{"total":1,"limit":50,"offset":0},"capabilities":["CAN_INVITE"]}
      """.trimMargin()
    assertEquals(200, result.status)
    assertEquals(JsonObject(expected), JsonObject(result.body))
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { requests.requests(userId = userId, request = asked) }
  }

  @Test
  fun `passes the page that was asked for and refuses one out of range`() {
    val asked = PageRequest(limit = 5, offset = 10)
    every { requests.requests(userId = userId, request = asked) } returns
      FriendRequests(sent = emptyList(), received = Page(items = emptyList(), total = 12, request = asked))

    val result = api.call(operationId = "getFriendRequests", path = "/friends/requests?limit=5&offset=10")

    assertEquals(200, result.status)
    assertEquals(JsonObject("""{"total":12,"limit":5,"offset":10}"""), JsonObject(result.body).getJsonObject("page"))
    assertEquals(400, api.call(operationId = "getFriendRequests", path = "/friends/requests?limit=101").status)
    assertEquals(400, api.call(operationId = "getFriendRequests", path = "/friends/requests?offset=-1").status)
    verify(exactly = 1) { requests.requests(userId = userId, request = asked) }
    verify(exactly = 0) { requests.requests(userId = userId, request = PageRequest(limit = 100, offset = 0)) }
  }
}

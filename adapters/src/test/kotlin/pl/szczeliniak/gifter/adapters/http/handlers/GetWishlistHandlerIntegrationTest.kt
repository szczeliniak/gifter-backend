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
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.FriendWishlist
import pl.szczeliniak.gifter.core.domain.ListedItem
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase
import java.time.Instant
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetWishlistHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val wishlist = mockk<WishlistUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(GetWishlistHandler(wishlist)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `shows the list of a friend, letting the author change only an own suggestion`() {
    val friendId = UUID.fromString("0c9e6a40-8b86-4d01-b42d-00c04fc964aa")
    val wish =
      WishlistItem(
        id = itemId,
        ownerId = friendId,
        authorId = friendId,
        name = "Książka",
        description = "",
        kind = WishlistItemKind.WISH,
        createdAt = Instant.EPOCH,
      )
    val mine = wish.copy(id = UUID.randomUUID(), authorId = userId, kind = WishlistItemKind.SUGGESTION, name = "Moja")
    val theirs = wish.copy(id = UUID.randomUUID(), authorId = UUID.randomUUID(), kind = WishlistItemKind.SUGGESTION, name = "Cudza")
    val first = PageRequest(limit = 50, offset = 0)
    every { wishlist.friendList(userId = userId, ownerId = "$friendId", request = first) } returns
      FriendWishlist(
        owner = Person(id = friendId, name = "Ola", email = "ola@example.com", color = Color.MINT, bio = "Hej"),
        receivedCount = 4,
        givenCount = 6,
        items =
          Page(
            items =
              listOf(
                ListedItem(item = wish, reserved = false),
                ListedItem(item = mine, reserved = false),
                ListedItem(item = mine.copy(name = "Zarezerwowana"), reserved = true),
                ListedItem(item = theirs, reserved = false),
              ),
            total = 4,
            request = first,
          ),
      )

    val result = api.call(operationId = "getWishlist", path = "/wishlist-items?userId=$friendId")

    val body = JsonObject(result.body)
    val items = body.getJsonArray("items").map { it as JsonObject }
    assertEquals(200, result.status)
    assertEquals(
      JsonObject("""{"name":"Ola","email":"ola@example.com","color":"MINT","bio":"Hej","receivedCount":4,"givenCount":6}"""),
      body.getJsonObject("owner"),
    )
    assertEquals(listOf("Książka", "Moja", "Zarezerwowana", "Cudza"), items.map { it.getString("name") })
    assertEquals(
      listOf("[\"CAN_RESERVE\"]", "[\"CAN_EDIT\",\"CAN_DELETE\",\"CAN_RESERVE\"]", "[]", "[\"CAN_RESERVE\"]"),
      items.map { it.getJsonArray("capabilities").encode() },
    )
    assertEquals(listOf(false, false, true, false), items.map { it.getBoolean("reserved") })
    assertEquals("[\"CAN_SUGGEST\"]", body.getJsonArray("capabilities").encode())
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    assertEquals(JsonObject().put("total", 4).put("limit", 50).put("offset", 0), body.getJsonObject("page"))
    verify(exactly = 1) { wishlist.friendList(userId = userId, ownerId = "$friendId", request = first) }
  }

  @Test
  fun `passes the page that was asked for, and refuses one out of range`() {
    val friendId = UUID.fromString("0c9e6a40-8b86-4d01-b42d-00c04fc964aa")
    val request = PageRequest(limit = 2, offset = 8)
    every { wishlist.friendList(userId = userId, ownerId = "$friendId", request = request) } returns
      FriendWishlist(
        owner = Person(id = friendId, name = "Ola", email = "ola@example.com", color = Color.MINT, bio = ""),
        receivedCount = 0,
        givenCount = 0,
        items = Page(items = emptyList(), total = 8, request = request),
      )

    val result = api.call(operationId = "getWishlist", path = "/wishlist-items?userId=$friendId&limit=2&offset=8")

    assertEquals(200, result.status)
    assertEquals(JsonObject().put("total", 8).put("limit", 2).put("offset", 8), JsonObject(result.body).getJsonObject("page"))
    listOf("limit=0", "limit=101", "offset=-1").forEach {
      assertEquals(400, api.call(operationId = "getWishlist", path = "/wishlist-items?userId=$friendId&$it").status, it)
    }
    verify(exactly = 1) { wishlist.friendList(userId = any(), ownerId = any(), request = any()) }
  }

  @Test
  fun `refuses a list that is not visible`() {
    every { wishlist.friendList(userId = userId, ownerId = "$itemId", request = PageRequest(limit = 50, offset = 0)) } throws
      ForbiddenException("no")
    every { wishlist.friendList(userId = userId, ownerId = "other", request = PageRequest(limit = 50, offset = 0)) } throws
      NotFoundException("no")

    assertEquals(403, api.call(operationId = "getWishlist", path = "/wishlist-items?userId=$itemId").status)
    assertEquals(404, api.call(operationId = "getWishlist", path = "/wishlist-items?userId=other").status)

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { wishlist.friendList(userId = userId, ownerId = "$itemId", request = PageRequest(limit = 50, offset = 0)) }
    verify(exactly = 1) { wishlist.friendList(userId = userId, ownerId = "other", request = PageRequest(limit = 50, offset = 0)) }
  }
}

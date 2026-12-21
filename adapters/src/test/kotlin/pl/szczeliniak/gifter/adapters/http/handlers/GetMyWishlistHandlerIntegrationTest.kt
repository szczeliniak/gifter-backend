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
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase
import java.time.Instant
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetMyWishlistHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val wishlist = mockk<WishlistUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api = TestApi(vertx = vertx, handlers = listOf(GetMyWishlistHandler(wishlist)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `lists the own wishes, each with the same capabilities`() {
    val wish =
      WishlistItem(
        id = itemId,
        ownerId = userId,
        authorId = userId,
        name = "Książka",
        description = "",
        kind = WishlistItemKind.WISH,
        createdAt = Instant.EPOCH,
      )
    val first = PageRequest(limit = 50, offset = 0)
    every { wishlist.myWishes(userId = userId, request = first) } returns
      Page(items = listOf(wish, wish.copy(id = UUID.randomUUID(), name = "Gra")), total = 2, request = first)

    val result = api.call(operationId = "getMyWishlist", path = "/wishlist-items/mine")

    val items = JsonObject(result.body).getJsonArray("items")
    assertEquals(200, result.status)
    assertEquals(listOf("Książka", "Gra"), items.map { (it as JsonObject).getString("name") })
    assertEquals(setOf("[\"CAN_EDIT\",\"CAN_DELETE\"]"), items.map { (it as JsonObject).getJsonArray("capabilities").encode() }.toSet())
    assertEquals("[\"CAN_ADD_WISH\"]", JsonObject(result.body).getJsonArray("capabilities").encode())
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    assertEquals(JsonObject().put("total", 2).put("limit", 50).put("offset", 0), JsonObject(result.body).getJsonObject("page"))
    verify(exactly = 1) { wishlist.myWishes(userId = userId, request = first) }
  }

  @Test
  fun `passes the page that was asked for, and refuses one out of range`() {
    val request = PageRequest(limit = 3, offset = 6)
    every { wishlist.myWishes(userId = userId, request = request) } returns Page(items = emptyList(), total = 6, request = request)

    val result = api.call(operationId = "getMyWishlist", path = "/wishlist-items/mine?limit=3&offset=6")

    assertEquals(200, result.status)
    assertEquals(JsonObject().put("total", 6).put("limit", 3).put("offset", 6), JsonObject(result.body).getJsonObject("page"))
    listOf("limit=0", "limit=101", "offset=-1").forEach {
      assertEquals(400, api.call(operationId = "getMyWishlist", path = "/wishlist-items/mine?$it").status, it)
    }
    verify(exactly = 1) { wishlist.myWishes(userId = any(), request = any()) }
  }
}

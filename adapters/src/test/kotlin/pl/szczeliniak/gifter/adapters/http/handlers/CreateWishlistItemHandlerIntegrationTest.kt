package pl.szczeliniak.gifter.adapters.http.handlers

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.vertx.core.Vertx
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN
import pl.szczeliniak.gifter.adapters.http.SIGNED_IN_USER_ID
import pl.szczeliniak.gifter.adapters.http.TestApi
import pl.szczeliniak.gifter.adapters.http.signedInAuthentication
import pl.szczeliniak.gifter.core.domain.ForbiddenException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class CreateWishlistItemHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val wishlist = mockk<WishlistUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(CreateWishlistItemHandler(wishlist)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `adds an item, and answers 403 and 404 as the use case does`() {
    every { wishlist.add(userId = userId, ownerId = "$itemId", name = "A", description = "", kind = WishlistItemKind.SUGGESTION) } throws
      ForbiddenException("no")
    every { wishlist.add(userId = userId, ownerId = "other", name = "A", description = "", kind = WishlistItemKind.WISH) } throws
      NotFoundException("no")

    fun create(
      owner: Any,
      kind: String,
    ) = api
      .call(
        operationId = "createWishlistItem",
        path = "/wishlist-items",
        json = """{"userId":"$owner","name":"A","description":"","kind":"$kind"}""",
      ).status

    assertEquals(201, create(owner = userId, kind = "WISH"))
    assertEquals(403, create(owner = itemId, kind = "SUGGESTION"))
    assertEquals(404, create(owner = "other", kind = "WISH"))

    verify(exactly = 3) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { wishlist.add(userId = userId, ownerId = "$userId", name = "A", description = "", kind = WishlistItemKind.WISH) }
    verify(
      exactly = 1,
    ) { wishlist.add(userId = userId, ownerId = "$itemId", name = "A", description = "", kind = WishlistItemKind.SUGGESTION) }
    verify(exactly = 1) { wishlist.add(userId = userId, ownerId = "other", name = "A", description = "", kind = WishlistItemKind.WISH) }
  }
}

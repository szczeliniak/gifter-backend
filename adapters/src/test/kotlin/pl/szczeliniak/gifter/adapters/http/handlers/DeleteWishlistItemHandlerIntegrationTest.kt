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
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.WishlistUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class DeleteWishlistItemHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val wishlist = mockk<WishlistUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(DeleteWishlistItemHandler(wishlist)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `deletes an item, and answers 404 for an unknown one`() {
    every { wishlist.delete(userId = userId, itemId = "other") } throws NotFoundException("no")

    assertEquals(204, api.call(operationId = "deleteWishlistItem", path = "/wishlist-items/$itemId").status)
    assertEquals(404, api.call(operationId = "deleteWishlistItem", path = "/wishlist-items/other").status)

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { wishlist.delete(userId = userId, itemId = "$itemId") }
    verify(exactly = 1) { wishlist.delete(userId = userId, itemId = "other") }
  }
}

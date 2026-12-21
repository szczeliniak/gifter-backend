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
class UpdateWishlistItemHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val wishlist = mockk<WishlistUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(UpdateWishlistItemHandler(wishlist)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `updates an item, and answers 404 for an unknown one`() {
    every { wishlist.update(userId = userId, itemId = "other", name = "N", description = "D") } throws NotFoundException("no")

    fun update(id: Any) =
      api.call(operationId = "updateWishlistItem", path = "/wishlist-items/$id", json = """{"name":"N","description":"D"}""").status

    assertEquals(204, update(itemId))
    assertEquals(404, update("other"))

    verify(exactly = 2) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { wishlist.update(userId = userId, itemId = "$itemId", name = "N", description = "D") }
    verify(exactly = 1) { wishlist.update(userId = userId, itemId = "other", name = "N", description = "D") }
  }
}

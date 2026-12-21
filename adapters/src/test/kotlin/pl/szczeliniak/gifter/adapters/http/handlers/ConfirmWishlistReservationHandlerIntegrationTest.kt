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
import pl.szczeliniak.gifter.core.domain.ConflictException
import pl.szczeliniak.gifter.core.domain.NotFoundException
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import java.util.UUID

@ExtendWith(VertxExtension::class)
class ConfirmWishlistReservationHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val reservations = mockk<ReservationUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private val reservationId = UUID.fromString("0c9e6a40-8b86-4d01-b42d-00c04fc964aa")
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(
        vertx = vertx,
        handlers = listOf(ConfirmWishlistReservationHandler(reservations)),
        authentication = authentication,
        headers = SIGNED_IN,
      )
  }

  @Test
  fun `confirms a reservation, answering 409 when it is too early and 404 for an unknown one`() {
    every { reservations.confirm(userId = userId, itemId = "$itemId", reservationId = "early") } throws ConflictException("early")
    every { reservations.confirm(userId = userId, itemId = "$itemId", reservationId = "other") } throws NotFoundException("other")
    val path = "/wishlist-items/$itemId/reservations"

    assertEquals(204, api.call(operationId = "confirmWishlistReservation", path = "$path/$reservationId/confirm").status)
    assertEquals(409, api.call(operationId = "confirmWishlistReservation", path = "$path/early/confirm").status)
    assertEquals(404, api.call(operationId = "confirmWishlistReservation", path = "$path/other/confirm").status)

    verify(exactly = 3) { authentication.authenticate(Secret("token-1")) }
    verify(exactly = 1) { reservations.confirm(userId = userId, itemId = "$itemId", reservationId = "$reservationId") }
    verify(exactly = 1) { reservations.confirm(userId = userId, itemId = "$itemId", reservationId = "early") }
    verify(exactly = 1) { reservations.confirm(userId = userId, itemId = "$itemId", reservationId = "other") }
  }
}

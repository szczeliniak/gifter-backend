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
import pl.szczeliniak.gifter.core.domain.ListedReservation
import pl.szczeliniak.gifter.core.domain.Page
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.ReservationStatus
import pl.szczeliniak.gifter.core.domain.Secret
import pl.szczeliniak.gifter.core.port.inbound.ReservationUseCase
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@ExtendWith(VertxExtension::class)
class GetReservationsHandlerIntegrationTest {
  private val userId = SIGNED_IN_USER_ID
  private val reservations = mockk<ReservationUseCase>(relaxUnitFun = true)
  private val authentication = signedInAuthentication()
  private val itemId = UUID.fromString("1b4e28ba-2fa1-11d2-883f-0016d3cca427")
  private val reservationId = UUID.fromString("0c9e6a40-8b86-4d01-b42d-00c04fc964aa")
  private val friendId = UUID.fromString("2d9e6a40-8b86-4d01-b42d-00c04fc964bb")
  private val first = PageRequest(limit = 50, offset = 0)
  private lateinit var api: TestApi

  @BeforeEach
  fun start(vertx: Vertx) {
    api =
      TestApi(vertx = vertx, handlers = listOf(GetReservationsHandler(reservations)), authentication = authentication, headers = SIGNED_IN)
  }

  @Test
  fun `lists the reservations with the capabilities the use case allows`() {
    val reservation =
      Reservation(
        id = reservationId,
        itemId = itemId,
        reserverId = userId,
        recipientId = friendId,
        name = "Książka",
        description = "Zażółć",
        date = LocalDate.parse("2026-12-24"),
        createdAt = Instant.EPOCH,
      )
    every { reservations.list(userId = userId, filter = ReservationFilter.ACTIVE, request = first) } returns
      Page(
        total = 2,
        request = first,
        items =
          listOf(
            ListedReservation(
              reservation,
              ReservationStatus.PENDING,
              "Ola",
              Color.MINT,
              canChangeDate = true,
              canCancel = true,
              canConfirm = true,
            ),
            ListedReservation(
              reservation,
              ReservationStatus.EXPIRED,
              "Ela",
              Color.PINK,
              canChangeDate = false,
              canCancel = false,
              canConfirm = false,
            ),
          ),
      )

    val result = api.call(operationId = "getReservations", path = "/reservations?status=ACTIVE")

    val body = JsonObject(result.body).getJsonArray("reservations").map { it as JsonObject }
    assertEquals(200, result.status)
    assertEquals(listOf("PENDING", "EXPIRED"), body.map { it.getString("status") })
    assertEquals(listOf("""["CAN_CHANGE_DATE","CAN_CANCEL","CAN_CONFIRM"]""", "[]"), body.map { it.getJsonArray("capabilities").encode() })
    assertEquals(JsonObject("""{"name":"Ola","color":"MINT"}"""), body[0].getJsonObject("recipient"))
    assertEquals(JsonObject("""{"name":"Ela","color":"PINK"}"""), body[1].getJsonObject("recipient"))
    assertEquals("2026-12-24", body[0].getString("date"))
    assertEquals("$itemId", body[0].getString("wishlistItemId"))
    verify(exactly = 1) { authentication.authenticate(Secret("token-1")) }
    assertEquals(JsonObject().put("total", 2).put("limit", 50).put("offset", 0), JsonObject(result.body).getJsonObject("page"))
    verify(exactly = 1) { reservations.list(userId = userId, filter = ReservationFilter.ACTIVE, request = first) }
  }

  @Test
  fun `passes the page that was asked for`() {
    val request = PageRequest(limit = 5, offset = 10)
    every { reservations.list(userId = userId, filter = ReservationFilter.CANCELLED, request = request) } returns
      Page(items = emptyList(), total = 3, request = request)

    val result = api.call(operationId = "getReservations", path = "/reservations?status=CANCELLED&limit=5&offset=10")

    assertEquals(200, result.status)
    assertEquals(JsonObject().put("total", 3).put("limit", 5).put("offset", 10), JsonObject(result.body).getJsonObject("page"))
    verify(exactly = 1) { reservations.list(userId = userId, filter = ReservationFilter.CANCELLED, request = request) }
  }

  @Test
  fun `refuses a limit, an offset or a status out of range without listing`() {
    listOf("status=ALL&limit=0", "status=ALL&limit=101", "status=ALL&offset=-1", "status=ALL&offset=100001", "status=NOPE").forEach {
      assertEquals(400, api.call(operationId = "getReservations", path = "/reservations?$it").status, it)
    }

    verify(exactly = 0) { reservations.list(userId = any(), filter = any(), request = any()) }
  }
}

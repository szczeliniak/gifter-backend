package pl.szczeliniak.gifter.adapters.http

import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.RoutingContext
import io.vertx.junit5.VertxExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import pl.szczeliniak.gifter.adapters.persistence.Database
import pl.szczeliniak.gifter.adapters.persistence.TestDatabase
import java.time.Duration

@ExtendWith(VertxExtension::class)
class DatabaseTimeoutIntegrationTest {
  @Test
  fun `answers 503 with Retry-After when a request waits for a lock longer than the lock timeout`(vertx: Vertx) {
    Database(config = TestDatabase.emptyConfig().copy(poolSize = 2), lockTimeout = Duration.ofSeconds(1)).use { database ->
      database.jdbi.useHandle<RuntimeException> {
        it.execute("CREATE TABLE locked (id int PRIMARY KEY)")
        it.execute("INSERT INTO locked VALUES (1)")
      }
      val handler =
        object : OperationHandler {
          override val operationId = "getFriends"

          override fun handle(context: RoutingContext): OperationResponse {
            database.jdbi.useHandle<RuntimeException> { it.createQuery("SELECT id FROM locked FOR UPDATE").mapTo(Int::class.java).one() }
            return OperationResponse(status = 200, body = JsonObject())
          }
        }
      val api =
        TestApi(vertx = vertx, handlers = listOf(handler), authentication = signedInAuthentication(), headers = SIGNED_IN)
      val holder = database.jdbi.open()
      holder.begin()
      holder.createQuery("SELECT id FROM locked WHERE id = 1 FOR UPDATE").mapTo(Int::class.java).one()
      try {
        val result = api.call(operationId = "getFriends", path = "/friends")

        assertEquals(503, result.status)
        assertEquals("5", result.retryAfter)
        assertEquals(JsonObject().put("error", "Service Unavailable"), JsonObject(result.body))
      } finally {
        holder.rollback()
        holder.close()
      }
    }
  }
}

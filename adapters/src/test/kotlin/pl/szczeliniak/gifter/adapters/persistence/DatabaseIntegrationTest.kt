package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.adapters.sqlState
import pl.szczeliniak.gifter.core.domain.Secret
import java.time.Duration

class DatabaseIntegrationTest {
  @Test
  fun `applies the migrations once`() {
    Database(TestDatabase.config()).use { database ->
      database.migrate()
      database.migrate()

      val versions =
        database.jdbi.withHandle<List<String>, RuntimeException> {
          it.createQuery("SELECT version FROM flyway_schema_history WHERE success").mapTo(String::class.java).list()
        }
      assertEquals(listOf("1"), versions)
    }
  }

  @Test
  fun `indexes the links by their expiry and the unverified accounts by their age`() {
    Database(TestDatabase.emptyConfig()).use { database ->
      database.migrate()

      val indexes =
        database.jdbi.withHandle<List<String>, RuntimeException> {
          it.createQuery("SELECT indexdef FROM pg_indexes WHERE tablename IN ('email_tokens', 'users')").mapTo(String::class.java).list()
        }
      assertTrue(indexes.any { it.contains("ON public.email_tokens") && it.contains("(expires_at)") }, "$indexes")
      assertTrue(
        indexes.any { it.contains("ON public.users") && it.contains("(created_at)") && it.contains("WHERE (NOT verified)") },
        "$indexes",
      )
    }
  }

  @Test
  fun `indexes the logins by their expiry, which the hourly sweep deletes by`() {
    Database(TestDatabase.emptyConfig()).use { database ->
      database.migrate()

      val indexes =
        database.jdbi.withHandle<List<String>, RuntimeException> {
          it.createQuery("SELECT indexdef FROM pg_indexes WHERE tablename = 'access_tokens'").mapTo(String::class.java).list()
        }
      assertTrue(indexes.any { it.contains("(expires_at)") }, "$indexes")
    }
  }

  @Test
  fun `limits the time of queries but not of migrations`() {
    val database =
      Database(config = TestDatabase.emptyConfig(), queryTimeout = Duration.ofSeconds(1), migrations = "classpath:db/slow-migration")
    database.use {
      database.migrate()

      assertThrows(RuntimeException::class.java) {
        database.jdbi.useHandle<RuntimeException> { it.execute("SELECT pg_sleep(2)") }
      }
    }
  }

  @Test
  fun `ends a statement in the database before the driver gives up on it, and keeps the connection usable`() {
    Database(TestDatabase.emptyConfig().copy(poolSize = 1), statementTimeout = Duration.ofSeconds(1)).use { database ->
      val started = System.nanoTime()

      val error =
        assertThrows(RuntimeException::class.java) {
          database.jdbi.useHandle<RuntimeException> { it.execute("SELECT pg_sleep(10)") }
        }

      assertEquals("57014", sqlState(error))
      assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(5))
      assertEquals(1, database.selectOne("SELECT 1"))
    }
  }

  @Test
  fun `stops waiting for a lock after the lock timeout, and keeps the connection usable`() {
    Database(TestDatabase.emptyConfig().copy(poolSize = 2), lockTimeout = Duration.ofSeconds(1)).use { database ->
      database.jdbi.useHandle<RuntimeException> {
        it.execute("CREATE TABLE locked (id int PRIMARY KEY)")
        it.execute("INSERT INTO locked VALUES (1)")
      }
      val holder = database.jdbi.open()
      holder.begin()
      holder.createQuery("SELECT id FROM locked WHERE id = 1 FOR UPDATE").mapTo(Int::class.java).one()
      try {
        val started = System.nanoTime()

        val error =
          assertThrows(RuntimeException::class.java) {
            database.selectOne("SELECT id FROM locked FOR UPDATE")
          }

        assertEquals("55P03", sqlState(error))
        assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(5))
      } finally {
        holder.rollback()
        holder.close()
      }
      assertEquals(1, database.selectOne("SELECT id FROM locked"))
    }
  }

  @Test
  fun `opens at most as many connections as the pool size says`() {
    Database(TestDatabase.emptyConfig().copy(poolSize = 3)).use { database ->
      database.migrate()
      val held = List(3) { database.jdbi.open() }
      try {
        fun connections() =
          held
            .first()
            .createQuery("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()")
            .mapTo(Int::class.java)
            .one()

        val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
        while (connections() < 3 && System.nanoTime() < deadline) Thread.sleep(50)

        assertEquals(3, connections())
        assertThrows(RuntimeException::class.java) { database.jdbi.open() }
      } finally {
        held.forEach { it.close() }
      }
    }
  }

  @Test
  fun `keeps stored values out of errors`() {
    Database(TestDatabase.config()).use { database ->
      database.jdbi.useHandle<RuntimeException> { handle ->
        handle.execute("CREATE TABLE secrets (value text UNIQUE)")
        handle.execute("INSERT INTO secrets VALUES (?)", "hunter2secret")

        val error =
          assertThrows(RuntimeException::class.java) {
            handle.createUpdate("INSERT INTO secrets VALUES (:value)").bind("value", "hunter2secret").execute()
          }

        val messages = generateSequence<Throwable>(seed = error) { it.cause }.joinToString { it.message.orEmpty() }
        assertTrue(messages.contains("secrets_value_key"), messages)
        assertFalse(messages.contains("hunter2secret"), messages)
        handle.execute("DROP TABLE secrets")
      }
    }
  }

  @Test
  fun `is healthy only while the database can be queried`() {
    val database = Database(TestDatabase.config())
    assertTrue(database.isHealthy())

    database.close()

    assertFalse(database.isHealthy())
  }

  @Test
  fun `fails to connect with a wrong password`() {
    assertThrows(RuntimeException::class.java) { Database(TestDatabase.config().copy(password = Secret("wrong"))) }
  }
}

private fun Database.selectOne(sql: String): Int =
  jdbi.withHandle<Int, RuntimeException> {
    it.createQuery(sql).mapTo(Int::class.java).one()
  }

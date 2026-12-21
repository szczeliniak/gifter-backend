package pl.szczeliniak.gifter

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import pl.szczeliniak.gifter.adapters.http.RedisConfig
import pl.szczeliniak.gifter.adapters.mail.SmtpConfig
import pl.szczeliniak.gifter.adapters.mail.SmtpCredentials
import pl.szczeliniak.gifter.adapters.mail.SmtpSecurity
import pl.szczeliniak.gifter.adapters.persistence.DatabaseConfig
import pl.szczeliniak.gifter.core.domain.Secret

class AppConfigTest {
  private val required =
    mapOf(
      "HTTP_PORT" to "8888",
      "APP_URL" to "http://localhost:5173",
      "DATABASE_URL" to "jdbc:postgresql://localhost:5432/gifter",
      "DATABASE_USER" to "gifter",
      "DATABASE_PASSWORD" to "db-secret",
      "REDIS_URL" to "redis://localhost:6379",
      "SMTP_HOST" to "localhost",
      "SMTP_PORT" to "1025",
      "SMTP_SECURITY" to "NONE",
      "SMTP_USERNAME" to "",
      "SMTP_PASSWORD" to "",
      "SMTP_FROM" to "gifter@localhost",
    )

  @Test
  fun `reads the required variables, with no sign-in to the mail server`() {
    val expected =
      AppConfig(
        httpPort = 8888,
        appUrl = "http://localhost:5173",
        trustedProxyHops = 0,
        corsOrigins = emptyList(),
        swaggerEnabled = false,
        database = DatabaseConfig(url = "jdbc:postgresql://localhost:5432/gifter", user = "gifter", password = Secret("db-secret")),
        redis = RedisConfig(url = Secret("redis://localhost:6379"), keyPrefix = "gifter"),
        smtp =
          SmtpConfig(
            host = "localhost",
            port = 1025,
            security = SmtpSecurity.NONE,
            credentials = null,
            from = "gifter@localhost",
          ),
      )

    assertEquals(expected, loadConfig(required))
  }

  @Test
  fun `refuses to start without any of the required variables`() {
    required.keys.forEach { name ->
      val message = errorFor(required - name)

      assertTrue(message.contains("$name is required"), "$name: $message")
    }
  }

  @Test
  fun `reads every variable`() {
    val environment =
      mapOf(
        "HTTP_PORT" to "9000",
        "APP_URL" to "https://gifter.example.com/",
        "TRUSTED_PROXY_HOPS" to "1",
        "CORS_ORIGINS" to " https://Gifter.example.com/ , http://localhost:5173,,https://gifter.example.com",
        "SWAGGER_ENABLED" to "true",
        "DATABASE_URL" to "jdbc:postgresql://db:5432/prod",
        "DATABASE_USER" to "app",
        "DATABASE_PASSWORD" to "db-secret",
        "DATABASE_POOL_SIZE" to "25",
        "REDIS_URL" to "rediss://:redis-secret@cache.example.com:6380",
        "REDIS_KEY_PREFIX" to " gifter-prod ",
        "SMTP_HOST" to "smtp.example.com",
        "SMTP_PORT" to "587",
        "SMTP_SECURITY" to "STARTTLS",
        "SMTP_USERNAME" to "mailer",
        "SMTP_PASSWORD" to "mail-secret",
        "SMTP_FROM" to "hello@example.com",
      )
    val expected =
      AppConfig(
        httpPort = 9000,
        appUrl = "https://gifter.example.com",
        trustedProxyHops = 1,
        corsOrigins = listOf("https://gifter.example.com", "http://localhost:5173"),
        swaggerEnabled = true,
        database =
          DatabaseConfig(url = "jdbc:postgresql://db:5432/prod", user = "app", password = Secret("db-secret"), poolSize = 25),
        redis = RedisConfig(url = Secret("rediss://:redis-secret@cache.example.com:6380"), keyPrefix = "gifter-prod"),
        smtp =
          SmtpConfig(
            host = "smtp.example.com",
            port = 587,
            security = SmtpSecurity.STARTTLS,
            credentials = SmtpCredentials(username = "mailer", password = Secret("mail-secret")),
            from = "hello@example.com",
          ),
      )

    assertEquals(expected, loadConfig(environment))
  }

  @Test
  fun `trusts no proxy unless told how many there are`() {
    listOf(null, "", " ").forEach { value ->
      val environment = if (value == null) required else required + ("TRUSTED_PROXY_HOPS" to value)

      assertEquals(0, loadConfig(environment).trustedProxyHops, "$value")
    }
    assertEquals(2, loadConfig(required + ("TRUSTED_PROXY_HOPS" to " 2 ")).trustedProxyHops)
  }

  @Test
  fun `keeps ten connections to the database unless told otherwise`() {
    listOf(null, "", " ").forEach { value ->
      val environment = if (value == null) required else required + ("DATABASE_POOL_SIZE" to value)

      assertEquals(10, loadConfig(environment).database.poolSize, "$value")
    }
    assertEquals(1, loadConfig(required + ("DATABASE_POOL_SIZE" to "1")).database.poolSize)
    assertEquals(100, loadConfig(required + ("DATABASE_POOL_SIZE" to " 100 ")).database.poolSize)
  }

  @Test
  fun `rejects a pool that is not between 1 and 100 connections`() {
    listOf("0", "101", "-3", "ten", "2.5").forEach {
      assertTrue(errorFor(required + ("DATABASE_POOL_SIZE" to it)).startsWith("Invalid configuration: DATABASE_POOL_SIZE "), it)
    }
  }

  @Test
  fun `rejects a number of proxies that is not between 0 and 10`() {
    listOf("-1", "11", "one", "1.5").forEach {
      assertTrue(errorFor(required + ("TRUSTED_PROXY_HOPS" to it)).startsWith("Invalid configuration: TRUSTED_PROXY_HOPS "), it)
    }
  }

  @Test
  fun `allows no origin and does not serve the Swagger UI unless told so`() {
    listOf(null, "", " ").forEach { value ->
      val environment = if (value == null) required else required + ("CORS_ORIGINS" to value) + ("SWAGGER_ENABLED" to value)
      val config = loadConfig(environment)

      assertEquals(emptyList<String>(), config.corsOrigins, "$value")
      assertFalse(config.swaggerEnabled, "$value")
    }
  }

  @Test
  fun `rejects an origin that is not scheme, host and port only`() {
    listOf("*", "gifter.example.com", "ftp://example.com", "https://example.com/app", "https://example.com?a=1", "https://u@example.com")
      .forEach {
        val message = errorFor(required + ("CORS_ORIGINS" to "https://ok.example.com,$it"))

        assertTrue(message.startsWith("Invalid configuration: CORS_ORIGINS "), "$it: $message")
        assertTrue(message.contains("'$it'"), "$it: $message")
      }
  }

  @Test
  fun `rejects a switch that is not true or false`() {
    listOf("yes", "1", "TRUE").forEach {
      assertTrue(errorFor(required + ("SWAGGER_ENABLED" to it)).startsWith("Invalid configuration: SWAGGER_ENABLED "), it)
    }
  }

  @Test
  fun `does not print passwords`() {
    val config = loadConfig(required + mapOf("SMTP_USERNAME" to "u", "SMTP_PASSWORD" to "mail-secret", "SMTP_SECURITY" to "TLS"))

    assertFalse(config.toString().contains("secret"), config.toString())
  }

  @Test
  fun `rejects invalid values`() {
    val invalid =
      mapOf(
        "HTTP_PORT" to "abc",
        "APP_URL" to "ftp://example.com",
        "DATABASE_URL" to "jdbc:mysql://localhost/x",
        "DATABASE_USER" to " ",
        "DATABASE_PASSWORD" to "",
        "SMTP_HOST" to "",
        "SMTP_PORT" to "70000",
        "SMTP_SECURITY" to "SSL",
        "SMTP_FROM" to "nobody",
      )

    invalid.forEach { (name, value) ->
      val message = errorFor(required + (name to value))

      assertTrue(message.startsWith("Invalid configuration: $name "), "$name=$value: $message")
    }
  }

  @Test
  fun `rejects an address of the web application that links cannot start with`() {
    listOf("example.com", "https://", "https://example.com?a=1", "https://example.com#a", "http://exa mple.com").forEach {
      assertTrue(errorFor(required + ("APP_URL" to it)).contains("APP_URL"), it)
    }
  }

  @Test
  fun `requires both mail credentials and an encrypted connection for them`() {
    assertTrue(errorFor(required + ("SMTP_USERNAME" to "u")).contains("must be set together"))
    assertTrue(errorFor(required + ("SMTP_PASSWORD" to "p")).contains("must be set together"))
    assertTrue(errorFor(required + mapOf("SMTP_USERNAME" to "u", "SMTP_PASSWORD" to "p")).contains("plain text"))
  }

  @Test
  fun `reports all problems at once`() {
    val message = errorFor(required - "DATABASE_PASSWORD" + ("HTTP_PORT" to "0"))

    assertTrue(message.contains("HTTP_PORT must be a number"), message)
    assertTrue(message.contains("DATABASE_PASSWORD is required"), message)
  }

  @Test
  fun `refuses a Redis address that is not one, without repeating it, and a key prefix that is not usable`() {
    listOf("localhost:6379", "http://localhost:6379", "redis://", "not an address").forEach {
      val message = errorFor(required + ("REDIS_URL" to it))

      assertTrue(message.contains("REDIS_URL must be an address such as redis://host:6379"), message)
    }
    assertFalse(errorFor(required + ("REDIS_URL" to "http://:redis-password@cache:6379")).contains("redis-password"))
    listOf("with space", "colon:inside", "x".repeat(65), "zażółć").forEach {
      assertTrue(errorFor(required + ("REDIS_KEY_PREFIX" to it)).contains("REDIS_KEY_PREFIX must be 1 to 64"), it)
    }
    assertEquals("gifter", loadConfig(required + ("REDIS_KEY_PREFIX" to "  ")).redis.keyPrefix)
  }

  @Test
  fun `refuses an empty database password and a blank sender`() {
    assertTrue(errorFor(required + ("DATABASE_PASSWORD" to "")).contains("DATABASE_PASSWORD must not be empty"))
    assertTrue(errorFor(required + ("SMTP_FROM" to " ")).contains("SMTP_FROM must not be blank"))
  }

  private fun errorFor(environment: Map<String, String>): String =
    assertThrows(IllegalArgumentException::class.java) { loadConfig(environment) }.message.orEmpty()
}

package pl.szczeliniak.gifter

import io.vertx.core.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import pl.szczeliniak.gifter.adapters.http.ContractCheck
import pl.szczeliniak.gifter.adapters.http.RedisConfig
import pl.szczeliniak.gifter.adapters.http.TEST_HOST
import pl.szczeliniak.gifter.adapters.http.TestRedis
import pl.szczeliniak.gifter.adapters.mail.TestMailServer
import pl.szczeliniak.gifter.adapters.persistence.TestDatabase
import pl.szczeliniak.gifter.core.domain.Secret
import java.util.UUID
import java.util.concurrent.TimeUnit

data class Account(
  val id: String,
  val email: String,
  val headers: Map<String, String>,
)

fun signUp(
  contract: ContractCheck,
  port: Int,
  name: String,
): Account {
  val email = "${UUID.randomUUID()}@example.com"
  val account = """{"name":"$name","email":"$email","password":"password1"}"""
  contract.call(port = port, operationId = "register", path = "/auth/register", json = account)
  val token = Regex("verify-email\\?token=([A-Za-z0-9_-]+)").find(awaitMail(address = email, count = 1))!!.groupValues[1]
  contract.call(port = port, operationId = "verifyEmail", path = "/auth/verify-email", json = """{"token":"$token"}""")
  val login =
    contract.call(
      port = port,
      operationId = "login",
      path = "/auth/login",
      json = """{"email":"$email","password":"password1"}""",
    )
  val body = JsonObject(login.body)
  return Account(
    id = body.getJsonObject("user").getString("id"),
    email = email,
    headers =
      mapOf(
        "Authorization" to "Bearer " + body.getString("token"),
      ),
  )
}

fun awaitMail(
  address: String,
  count: Int,
): String {
  val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
  while (TestMailServer.mailsTo(address).size < count && System.nanoTime() < deadline) {
    Thread.sleep(50)
  }
  val mails = TestMailServer.mailsTo(address)
  assertEquals(count, mails.size)
  return mails.joinToString("\n") { it.getString("Text") }
}

fun testConfig(port: Int): AppConfig =
  loadConfig(
    mapOf(
      "HTTP_PORT" to "8888",
      "APP_URL" to "http://localhost:5173",
      "DATABASE_URL" to "jdbc:postgresql://replaced:5432/gifter",
      "DATABASE_USER" to "replaced",
      "DATABASE_PASSWORD" to "replaced",
      "REDIS_URL" to "redis://replaced:6379",
      "SMTP_HOST" to "replaced",
      "SMTP_PORT" to "1025",
      "SMTP_SECURITY" to "NONE",
      "SMTP_USERNAME" to "",
      "SMTP_PASSWORD" to "",
      "SMTP_FROM" to "gifter@localhost",
    ),
  ).copy(
    httpPort = port,
    swaggerEnabled = true,
    database = TestDatabase.config(),
    redis = RedisConfig(url = Secret(TestRedis.uri()), keyPrefix = "test-${UUID.randomUUID()}"),
    smtp = TestMailServer.config(),
  )

fun testVerticle(port: Int) = MainVerticle(config = testConfig(port), host = TEST_HOST)

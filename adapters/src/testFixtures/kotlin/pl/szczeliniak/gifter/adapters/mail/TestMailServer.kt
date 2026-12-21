package pl.szczeliniak.gifter.adapters.mail

import io.vertx.core.json.JsonObject
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

private const val SMTP_PORT = 1025
private const val API_PORT = 8025

object TestMailServer {
  private val container by lazy {
    GenericContainer("axllent/mailpit:v1.35.1")
      .withExposedPorts(SMTP_PORT, API_PORT)
      .withEnv("MP_SMTP_AUTH_ACCEPT_ANY", "1")
      .withEnv("MP_SMTP_AUTH_ALLOW_INSECURE", "1")
      .waitingFor(Wait.forHttp("/readyz").forPort(API_PORT))
      .apply { start() }
  }

  fun config(): SmtpConfig =
    SmtpConfig(
      host = container.host,
      port = container.getMappedPort(SMTP_PORT),
      security = SmtpSecurity.NONE,
      credentials = null,
      from = "gifter@localhost",
    )

  fun mailsTo(address: String): List<JsonObject> =
    get("/api/v1/messages?limit=1000")
      .getJsonArray("messages")
      .map { it as JsonObject }
      .filter { mail -> mail.getJsonArray("To").any { (it as JsonObject).getString("Address") == address } }
      .map { get("/api/v1/message/${it.getString("ID")}").put("Username", it.getString("Username")) }

  private fun get(path: String): JsonObject {
    val uri = URI("http://${container.host}:${container.getMappedPort(API_PORT)}$path")
    return HttpClient.newHttpClient().use { client ->
      val response = client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString())
      JsonObject(response.body())
    }
  }
}

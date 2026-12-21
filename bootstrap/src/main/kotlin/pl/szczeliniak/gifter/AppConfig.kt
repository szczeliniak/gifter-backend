package pl.szczeliniak.gifter

import pl.szczeliniak.gifter.adapters.http.DEFAULT_KEY_PREFIX
import pl.szczeliniak.gifter.adapters.http.RedisConfig
import pl.szczeliniak.gifter.adapters.mail.SmtpConfig
import pl.szczeliniak.gifter.adapters.mail.SmtpCredentials
import pl.szczeliniak.gifter.adapters.mail.SmtpSecurity
import pl.szczeliniak.gifter.adapters.persistence.DEFAULT_POOL_SIZE
import pl.szczeliniak.gifter.adapters.persistence.DatabaseConfig
import pl.szczeliniak.gifter.core.domain.Secret
import java.net.URI

data class AppConfig(
  val httpPort: Int,
  val appUrl: String,
  val trustedProxyHops: Int,
  val corsOrigins: List<String>,
  val swaggerEnabled: Boolean,
  val database: DatabaseConfig,
  val redis: RedisConfig,
  val smtp: SmtpConfig,
)

private val VALID_PORTS = 1..65535
private val VALID_PROXY_HOPS = 0..10
private val VALID_POOL_SIZES = 1..100
private val KEY_PREFIX = Regex("[A-Za-z0-9_.-]{1,64}")

fun loadConfig(environment: Map<String, String>): AppConfig {
  val reader = EnvironmentReader(environment)
  val config =
    AppConfig(
      httpPort = reader.port(name = "HTTP_PORT"),
      appUrl = reader.webAddress(name = "APP_URL"),
      trustedProxyHops = reader.proxyHops(name = "TRUSTED_PROXY_HOPS"),
      corsOrigins = reader.origins(name = "CORS_ORIGINS"),
      swaggerEnabled = reader.flag(name = "SWAGGER_ENABLED", default = false),
      database = reader.database(),
      redis = reader.redis(),
      smtp = reader.smtp(),
    )
  require(reader.problems.isEmpty()) { "Invalid configuration: ${reader.problems.joinToString("; ")}" }
  return config
}

private class EnvironmentReader(
  private val environment: Map<String, String>,
) {
  val problems = mutableListOf<String>()

  fun text(name: String): String {
    val value = required(name) ?: return ""
    if (value.isBlank()) problems += "$name must not be blank"
    return value
  }

  fun port(name: String): Int {
    val value = required(name) ?: return 0
    val port = value.toIntOrNull()?.takeIf { it in VALID_PORTS }
    if (port == null) problems += "$name must be a number between ${VALID_PORTS.first} and ${VALID_PORTS.last}, but was '$value'"
    return port ?: 0
  }

  fun poolSize(name: String): Int {
    val value = environment[name]?.trim().orEmpty()
    if (value.isEmpty()) return DEFAULT_POOL_SIZE
    val size = value.toIntOrNull()?.takeIf { it in VALID_POOL_SIZES }
    if (size == null) problems += "$name must be a number between ${VALID_POOL_SIZES.first} and ${VALID_POOL_SIZES.last}, but was '$value'"
    return size ?: DEFAULT_POOL_SIZE
  }

  fun proxyHops(name: String): Int {
    val value = environment[name]?.trim().orEmpty()
    if (value.isEmpty()) return 0
    val hops = value.toIntOrNull()?.takeIf { it in VALID_PROXY_HOPS }
    if (hops == null) problems += "$name must be a number between ${VALID_PROXY_HOPS.first} and ${VALID_PROXY_HOPS.last}, but was '$value'"
    return hops ?: 0
  }

  fun origins(name: String): List<String> =
    environment[name]
      .orEmpty()
      .split(',')
      .map { it.trim().trimEnd('/') }
      .filter { it.isNotEmpty() }
      .mapNotNull { value ->
        val uri = runCatching { URI(value) }.getOrNull()
        val valid =
          uri?.scheme in setOf("http", "https") &&
            uri?.host != null &&
            uri.rawPath.isNullOrEmpty() &&
            uri.rawQuery == null &&
            uri.rawFragment == null &&
            uri.rawUserInfo == null
        if (!valid) problems += "$name must list origins such as https://example.com, but has '$value'"
        value.lowercase().takeIf { valid }
      }.distinct()

  fun flag(
    name: String,
    default: Boolean,
  ): Boolean {
    val value = environment[name]?.trim().orEmpty()
    if (value.isEmpty()) return default
    if (value != "true" && value != "false") problems += "$name must be true or false, but was '$value'"
    return value.toBooleanStrictOrNull() ?: default
  }

  fun webAddress(name: String): String {
    val value = text(name).trimEnd('/')
    if (value.isEmpty()) return value
    val uri = runCatching { URI(value) }.getOrNull()
    val valid = uri?.scheme in setOf("http", "https") && uri?.authority != null && uri.query == null && uri.fragment == null
    if (!valid) problems += "$name must be an http or https address without a query"
    return value
  }

  fun database(): DatabaseConfig {
    val url = text("DATABASE_URL")
    if (url.isNotEmpty() && !url.startsWith("jdbc:postgresql:")) problems += "DATABASE_URL must start with jdbc:postgresql:"
    val password = required("DATABASE_PASSWORD")
    if (password != null && password.isEmpty()) problems += "DATABASE_PASSWORD must not be empty"
    return DatabaseConfig(
      url = url,
      user = text("DATABASE_USER"),
      password = Secret(password.orEmpty()),
      poolSize = poolSize("DATABASE_POOL_SIZE"),
    )
  }

  fun redis(): RedisConfig {
    val url = required("REDIS_URL").orEmpty()
    if (url.isNotEmpty()) {
      val uri = runCatching { URI(url) }.getOrNull()
      val valid = uri?.scheme in setOf("redis", "rediss") && !uri?.host.isNullOrEmpty()
      if (!valid) problems += "REDIS_URL must be an address such as redis://host:6379 or rediss://host:6379"
    }
    return RedisConfig(url = Secret(url), keyPrefix = keyPrefix("REDIS_KEY_PREFIX"))
  }

  fun keyPrefix(name: String): String {
    val value = environment[name]?.trim().orEmpty()
    if (value.isEmpty()) return DEFAULT_KEY_PREFIX
    if (!KEY_PREFIX.matches(value)) problems += "$name must be 1 to 64 letters, digits, dots, dashes or underscores"
    return value
  }

  fun smtp(): SmtpConfig {
    val username = required("SMTP_USERNAME").orEmpty()
    val password = required("SMTP_PASSWORD").orEmpty()
    if (username.isEmpty() != password.isEmpty()) problems += "SMTP_USERNAME and SMTP_PASSWORD must be set together"
    val security = security()
    if (username.isNotEmpty() && security == SmtpSecurity.NONE) {
      problems += "SMTP_SECURITY must be STARTTLS or TLS to sign in, otherwise the password is sent as plain text"
    }
    val from = text("SMTP_FROM")
    if (from.isNotEmpty() && '@' !in from) problems += "SMTP_FROM must be an email address, but was '$from'"

    return SmtpConfig(
      host = text("SMTP_HOST"),
      port = port("SMTP_PORT"),
      security = security,
      credentials = if (username.isEmpty()) null else SmtpCredentials(username = username, password = Secret(password)),
      from = from,
    )
  }

  private fun security(): SmtpSecurity {
    val value = required("SMTP_SECURITY") ?: return SmtpSecurity.NONE
    val security = SmtpSecurity.entries.find { it.name == value }
    if (security == null) problems += "SMTP_SECURITY must be one of ${SmtpSecurity.entries.joinToString()}, but was '$value'"
    return security ?: SmtpSecurity.NONE
  }

  private fun required(name: String): String? {
    val value = environment[name]
    if (value == null) problems += "$name is required"
    return value
  }
}

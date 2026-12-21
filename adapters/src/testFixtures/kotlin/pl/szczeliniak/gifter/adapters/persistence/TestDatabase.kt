package pl.szczeliniak.gifter.adapters.persistence

import org.testcontainers.postgresql.PostgreSQLContainer
import pl.szczeliniak.gifter.core.domain.Secret
import java.util.UUID

object TestDatabase {
  private val container by lazy { PostgreSQLContainer("postgres:18-alpine").apply { start() } }

  fun config(): DatabaseConfig = DatabaseConfig(url = container.jdbcUrl, user = container.username, password = Secret(container.password))

  fun emptyConfig(): DatabaseConfig {
    val name = "test_" + UUID.randomUUID().toString().replace(oldValue = "-", newValue = "")
    container.createConnection("").use { connection ->
      connection.createStatement().use { it.execute("CREATE DATABASE $name") }
    }
    return config().copy(url = container.jdbcUrl.replace(oldValue = "/${container.databaseName}", newValue = "/$name"))
  }
}

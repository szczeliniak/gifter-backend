package pl.szczeliniak.gifter.adapters.persistence

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.jdbi.v3.core.Jdbi
import org.jdbi.v3.core.statement.StatementExceptions
import org.slf4j.LoggerFactory
import pl.szczeliniak.gifter.core.port.outbound.HealthCheck
import java.time.Duration

private val CONNECTION_WAIT = Duration.ofSeconds(5)
private val QUERY_TIMEOUT = Duration.ofSeconds(30)
private val LOCK_TIMEOUT = Duration.ofSeconds(10)
private const val MIGRATIONS = "classpath:db/migration"

class Database(
  private val config: DatabaseConfig,
  queryTimeout: Duration = QUERY_TIMEOUT,
  statementTimeout: Duration = queryTimeout.multipliedBy(5).dividedBy(6),
  lockTimeout: Duration = LOCK_TIMEOUT,
  private val migrations: String = MIGRATIONS,
) : HealthCheck,
  AutoCloseable {
  private val logger = LoggerFactory.getLogger(Database::class.java)
  private val dataSource =
    HikariDataSource(
      HikariConfig().apply {
        jdbcUrl = config.url
        username = config.user
        password = config.password.value
        maximumPoolSize = config.poolSize
        connectionTimeout = CONNECTION_WAIT.toMillis()
        addDataSourceProperty("socketTimeout", queryTimeout.toSeconds().toString())
        addDataSourceProperty("options", "-c lock_timeout=${lockTimeout.toMillis()} -c statement_timeout=${statementTimeout.toMillis()}")
        addDataSourceProperty("logServerErrorDetail", "false")
      },
    )

  val jdbi: Jdbi =
    Jdbi.create(dataSource).configure(StatementExceptions::class.java) {
      it.setMessageRendering(StatementExceptions.MessageRendering.NONE)
    }

  fun migrate() {
    Flyway
      .configure()
      .dataSource(config.url, config.user, config.password.value)
      .jdbcProperties(mapOf("logServerErrorDetail" to "false"))
      .locations(migrations)
      .load()
      .migrate()
  }

  override fun isHealthy(): Boolean =
    runCatching { jdbi.read { it.createQuery("SELECT 1").mapTo(Int::class.java).one() } }
      .onFailure { logger.warn("The database is unreachable: {}", it.message) }
      .isSuccess

  override fun close() {
    dataSource.close()
  }
}

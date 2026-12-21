package pl.szczeliniak.gifter.adapters.persistence

import pl.szczeliniak.gifter.core.domain.Secret

const val DEFAULT_POOL_SIZE = 10

data class DatabaseConfig(
  val url: String,
  val user: String,
  val password: Secret,
  val poolSize: Int = DEFAULT_POOL_SIZE,
)

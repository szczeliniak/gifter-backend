package pl.szczeliniak.gifter.adapters.http

import pl.szczeliniak.gifter.core.domain.Secret

const val DEFAULT_KEY_PREFIX = "gifter"

data class RedisConfig(
  val url: Secret,
  val keyPrefix: String = DEFAULT_KEY_PREFIX,
)

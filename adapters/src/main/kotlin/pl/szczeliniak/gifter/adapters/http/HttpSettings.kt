package pl.szczeliniak.gifter.adapters.http

data class HttpSettings(
  val trustedProxyHops: Int = 0,
  val corsOrigins: List<String> = emptyList(),
  val hsts: Boolean = false,
  val swaggerEnabled: Boolean = true,
)

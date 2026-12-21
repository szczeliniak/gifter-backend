package pl.szczeliniak.gifter.core.domain

data class Secret(
  val value: String,
) {
  override fun toString(): String = "***"
}

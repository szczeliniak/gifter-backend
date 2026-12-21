package pl.szczeliniak.gifter

private const val DEFAULT_HTTP_PORT = 8888
private val VALID_PORTS = 1..65535

fun httpPort(environment: Map<String, String>): Int {
  val value = environment["HTTP_PORT"] ?: return DEFAULT_HTTP_PORT
  return requireNotNull(value.toIntOrNull()?.takeIf { it in VALID_PORTS }) {
    "HTTP_PORT must be a number between ${VALID_PORTS.first} and ${VALID_PORTS.last}, but was '$value'"
  }
}

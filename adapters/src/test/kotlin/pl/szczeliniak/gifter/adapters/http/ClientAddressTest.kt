package pl.szczeliniak.gifter.adapters.http

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ClientAddressTest {
  private val peer = "10.0.0.2"

  private fun address(
    vararg forwardedFor: String,
    hops: Int,
  ) = clientAddress(peer = peer, forwardedFor = forwardedFor.toList(), trustedProxyHops = hops)

  @Test
  fun `ignores the header when no proxy is trusted`() {
    assertEquals(peer, address("203.0.113.9", hops = 0))
  }

  @Test
  fun `takes the address one proxy has seen`() {
    assertEquals("203.0.113.9", address("203.0.113.9", hops = 1))
  }

  @Test
  fun `does not trust what the client put in front of the address of the proxy`() {
    assertEquals("203.0.113.9", address("1.2.3.4, 5.6.7.8, 203.0.113.9", hops = 1))
    assertEquals("203.0.113.9", address("1.2.3.4", "203.0.113.9", hops = 1))
  }

  @Test
  fun `counts the proxies from the end of the chain`() {
    assertEquals("203.0.113.9", address("1.2.3.4, 203.0.113.9, 10.0.0.1", hops = 2))
    assertEquals("203.0.113.9", address("203.0.113.9, 10.0.0.1", hops = 2))
  }

  @Test
  fun `falls back to the connection when the chain is shorter than the proxies`() {
    assertEquals(peer, address(hops = 1))
    assertEquals(peer, address("203.0.113.9", hops = 2))
  }

  @Test
  fun `falls back to the connection when the entry is not an address`() {
    listOf("", "unknown", "<script>", "203.0.113.9:443 x", "a".repeat(60)).forEach {
      assertEquals(peer, address(it, hops = 1), it)
    }
  }

  @Test
  fun `accepts IPv6 addresses in one spelling of case`() {
    assertEquals("2001:db8::1", address("2001:DB8::1", hops = 1))
  }
}

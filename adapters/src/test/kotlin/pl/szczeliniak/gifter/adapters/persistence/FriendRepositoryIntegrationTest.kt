package pl.szczeliniak.gifter.adapters.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import pl.szczeliniak.gifter.core.domain.AcceptResult
import pl.szczeliniak.gifter.core.domain.AddRequestResult
import pl.szczeliniak.gifter.core.domain.FriendRequest
import pl.szczeliniak.gifter.core.domain.Limits
import pl.szczeliniak.gifter.core.domain.PageRequest
import pl.szczeliniak.gifter.core.domain.Person
import pl.szczeliniak.gifter.core.domain.ReceivedFriendRequest
import pl.szczeliniak.gifter.core.domain.Reservation
import pl.szczeliniak.gifter.core.domain.ReservationFilter
import pl.szczeliniak.gifter.core.domain.User
import pl.szczeliniak.gifter.core.domain.WishlistItem
import pl.szczeliniak.gifter.core.domain.WishlistItemKind
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FriendRepositoryIntegrationTest {
  private lateinit var database: Database
  private val friends by lazy { JdbiFriendRepository(database) }
  private val wishlist by lazy { JdbiWishlistRepository(database) }
  private val at = Instant.parse("2026-12-21T10:00:00Z")
  private val day = LocalDate.parse("2026-12-21")
  private val reservations by lazy { JdbiReservationRepository(database) }

  @BeforeAll
  fun open() {
    database = Database(TestDatabase.emptyConfig())
    database.migrate()
  }

  @AfterAll
  fun close() {
    database.close()
  }

  @Test
  fun `stores a request once per sender and address, and finds it`() {
    val (ala, _) = pair()
    val request = request(sender = ala, email = "new@example.com")

    assertEquals(AddRequestResult.ADDED, friends.addRequest(request))
    assertEquals(AddRequestResult.DUPLICATE, friends.addRequest(request.copy(id = UUID.randomUUID())))

    assertEquals(request, friends.findRequest(request.id))
    assertTrue(friends.requestExists(senderId = ala.id, recipientEmail = "new@example.com"))
    assertFalse(friends.requestExists(senderId = ala.id, recipientEmail = "other@example.com"))
    assertNull(friends.findRequest(UUID.randomUUID()))
  }

  @Test
  fun `marks an invitation as sent again only when it was sent before the given time`() {
    val (ala, _) = pair()
    val request = request(sender = ala, email = "resend@example.com")
    friends.addRequest(request)
    assertEquals(at, friends.findRequest(request.id)?.lastSentAt)

    assertFalse(friends.markSent(id = request.id, sentAt = at.plusSeconds(7_200), notAfter = at.minusSeconds(1)))
    assertTrue(friends.markSent(id = request.id, sentAt = at.plusSeconds(3_600), notAfter = at))
    assertEquals(at.plusSeconds(3_600), friends.findRequest(request.id)?.lastSentAt)
    assertFalse(friends.markSent(id = request.id, sentAt = at.plusSeconds(7_200), notAfter = at.plusSeconds(3_599)))
    assertEquals(at, friends.findRequest(request.id)?.createdAt)
    assertFalse(friends.markSent(id = UUID.randomUUID(), sentAt = at, notAfter = at.plusSeconds(10_000)))
  }

  @Test
  fun `lets only one of two resends at the same time through`() {
    val (ala, _) = pair()
    val request = request(sender = ala, email = "race@example.com")
    friends.addRequest(request)
    val executor =
      Executors
        .newFixedThreadPool(2)
    val start = java.util.concurrent.CountDownLatch(1)

    val results =
      List(2) {
        executor.submit(
          Callable {
            start.await()
            friends.markSent(id = request.id, sentAt = at.plusSeconds(3_600), notAfter = at)
          },
        )
      }
    start.countDown()
    val outcomes = results.map { it.get() }
    executor.shutdown()

    assertEquals(1, outcomes.count { it })
  }

  @Test
  fun `lists requests, the newest first, for the sender and by address for the recipient`() {
    val (ala, ola) = pair()
    val first = request(sender = ala, email = ola.email)
    val second = request(sender = ala, email = "other@example.com").copy(createdAt = at.plusSeconds(60), lastSentAt = at.plusSeconds(60))
    friends.addRequest(first)
    friends.addRequest(second)

    assertEquals(listOf(second, first), friends.requestsSentBy(ala.id))
    val received = friends.requestsReceivedBy(email = ola.email, request = EVERYTHING)
    assertEquals(
      listOf(
        ReceivedFriendRequest(
          id = first.id,
          sender = Person(id = ala.id, name = ala.name, email = ala.email, color = ala.color, bio = ala.bio),
        ),
      ),
      received.items,
    )
    assertEquals(1, received.total)
    assertEquals(emptyList<FriendRequest>(), friends.requestsSentBy(ola.id))
  }

  @Test
  fun `pages the received requests, the newest first, and counts them all`() {
    val ola = user("ola")
    val senders = List(5) { user("nadawca$it") }
    val sent =
      senders.mapIndexed { index, sender ->
        request(sender = sender, email = ola.email).copy(createdAt = at.plusSeconds(index * 60L)).also { friends.addRequest(it) }
      }
    val newestFirst = sent.reversed().map { it.id }

    val first = friends.requestsReceivedBy(email = ola.email, request = PageRequest(limit = 2, offset = 0))
    val second = friends.requestsReceivedBy(email = ola.email, request = PageRequest(limit = 2, offset = 2))
    val last = friends.requestsReceivedBy(email = ola.email, request = PageRequest(limit = 2, offset = 4))
    val past = friends.requestsReceivedBy(email = ola.email, request = PageRequest(limit = 2, offset = 10))

    assertEquals(newestFirst.take(2), first.items.map { it.id })
    assertEquals(newestFirst.slice(2..3), second.items.map { it.id })
    assertEquals(newestFirst.drop(4), last.items.map { it.id })
    assertEquals(listOf(5, 5, 5, 5), listOf(first, second, last, past).map { it.total })
    assertEquals(emptyList<ReceivedFriendRequest>(), past.items)
    assertEquals(0, friends.requestsReceivedBy(email = "nobody@example.com", request = PageRequest(limit = 2, offset = 0)).total)
  }

  @Test
  fun `accepting makes friends in both directions and removes the requests between them`() {
    val (ala, ola) = pair()
    val sent = request(sender = ala, email = ola.email)
    val reverse = request(sender = ola, email = ala.email)
    friends.addRequest(sent)
    friends.addRequest(reverse)
    assertFalse(friends.areFriends(userId = ala.id, otherId = ola.id))

    assertEquals(
      AcceptResult.ACCEPTED,
      friends.acceptRequest(id = sent.id, recipientId = ola.id, recipientEmail = ola.email, acceptedAt = at),
    )

    assertTrue(friends.areFriends(userId = ala.id, otherId = ola.id))
    assertTrue(friends.areFriends(userId = ola.id, otherId = ala.id))
    assertNull(friends.findRequest(sent.id))
    assertNull(friends.findRequest(reverse.id))
  }

  @Test
  fun `accepts only a request addressed to the recipient, and only once`() {
    val (ala, ola) = pair()
    val third = user("third")
    val request = request(sender = ala, email = ola.email)
    friends.addRequest(request)

    assertEquals(
      AcceptResult.UNKNOWN,
      friends.acceptRequest(id = request.id, recipientId = third.id, recipientEmail = third.email, acceptedAt = at),
    )
    assertEquals(
      AcceptResult.UNKNOWN,
      friends.acceptRequest(id = request.id, recipientId = ala.id, recipientEmail = ala.email, acceptedAt = at),
    )
    assertFalse(friends.areFriends(userId = ala.id, otherId = ola.id))
    assertEquals(request, friends.findRequest(request.id))
    assertEquals(
      AcceptResult.ACCEPTED,
      friends.acceptRequest(id = request.id, recipientId = ola.id, recipientEmail = ola.email, acceptedAt = at),
    )
    assertEquals(
      AcceptResult.UNKNOWN,
      friends.acceptRequest(id = request.id, recipientId = ola.id, recipientEmail = ola.email, acceptedAt = at),
    )
  }

  @Test
  fun `lets only one of two equal accepts through`() {
    val (ala, ola) = pair()
    val request = request(sender = ala, email = ola.email)
    friends.addRequest(request)
    val executor = Executors.newFixedThreadPool(2)

    val results =
      executor
        .invokeAll(
          List(2) {
            Callable { friends.acceptRequest(id = request.id, recipientId = ola.id, recipientEmail = ola.email, acceptedAt = at) }
          },
        ).map { it.get() }
    executor.close()

    assertEquals(listOf(AcceptResult.ACCEPTED, AcceptResult.UNKNOWN), results.sortedBy { it.ordinal })
    assertTrue(friends.areFriends(userId = ala.id, otherId = ola.id))
  }

  @Test
  fun `keeps to the most requests a person may have sent, also when many are sent at once`() {
    val limited = JdbiFriendRepository(database = database, limits = Limits(sentRequests = 3))
    val sender = user("sender")

    fun send(email: String) = limited.addRequest(request(sender = sender, email = email))

    assertEquals(List(3) { AddRequestResult.ADDED }, listOf("a", "b", "c").map { send("$it@example.com") })
    assertEquals(AddRequestResult.FULL, send("d@example.com"))
    assertEquals(AddRequestResult.DUPLICATE, send("a@example.com"))
    assertNull(limited.findRequest(request(sender = sender, email = "d@example.com").id))

    val racing = user("racing")
    val executor = Executors.newFixedThreadPool(8)
    val results =
      executor
        .invokeAll(
          List(8) {
            Callable { limited.addRequest(request(sender = racing, email = "r$it@example.com")) }
          },
        ).map { it.get() }
    executor.close()

    assertEquals(3, results.count { it == AddRequestResult.ADDED })
    assertEquals(5, results.count { it == AddRequestResult.FULL })
    assertEquals(3, limited.requestsSentBy(racing.id).size)
    assertEquals(AddRequestResult.ADDED, limited.addRequest(request(sender = user("other"), email = "a@example.com")))
  }

  @Test
  fun `refuses an accept that would give either side more friends than allowed, and keeps the request`() {
    val limited = JdbiFriendRepository(database = database, limits = Limits(friends = 2))
    val popular = user("popular")
    val one = user("one")
    befriend(popular, one)
    befriend(popular, user("two"))
    val newcomer = user("newcomer")
    val request = request(sender = newcomer, email = popular.email)
    limited.addRequest(request)

    assertEquals(
      AcceptResult.FULL,
      limited.acceptRequest(id = request.id, recipientId = popular.id, recipientEmail = popular.email, acceptedAt = at),
    )

    assertEquals(request, limited.findRequest(request.id))
    assertFalse(limited.areFriends(userId = newcomer.id, otherId = popular.id))
    val fullSender = request(sender = popular, email = newcomer.email)
    limited.addRequest(fullSender)
    assertEquals(
      AcceptResult.FULL,
      limited.acceptRequest(id = fullSender.id, recipientId = newcomer.id, recipientEmail = newcomer.email, acceptedAt = at),
    )
    val repeat = request(sender = popular, email = one.email)
    limited.addRequest(repeat)
    assertEquals(
      AcceptResult.ACCEPTED,
      limited.acceptRequest(id = repeat.id, recipientId = one.id, recipientEmail = one.email, acceptedAt = at),
    )
    assertEquals(2, limited.friendsOf(popular.id).size)
  }

  @Test
  fun `lets only as many accepts through as there is room for`() {
    val limited = JdbiFriendRepository(database = database, limits = Limits(friends = 2))
    val popular = user("popular")
    val requests = List(6) { request(sender = user("s$it"), email = popular.email) }
    requests.forEach { limited.addRequest(it) }
    val executor = Executors.newFixedThreadPool(6)

    val results =
      executor
        .invokeAll(
          requests.map { r ->
            Callable { limited.acceptRequest(id = r.id, recipientId = popular.id, recipientEmail = popular.email, acceptedAt = at) }
          },
        ).map { it.get() }
    executor.close()

    assertEquals(2, results.count { it == AcceptResult.ACCEPTED })
    assertEquals(4, results.count { it == AcceptResult.FULL })
    assertEquals(2, limited.friendsOf(popular.id).size)
  }

  @Test
  fun `lists the friends of either side by name, and nobody else`() {
    val (ala, _) = pair()
    val zofia = user("Zofia")
    val ola = user("ola")
    val adam = user("Adam")
    val lukasz = user("Łukasz")
    val stranger = user("stranger")
    listOf(zofia, ola, adam, lukasz).forEach { befriend(ala, it) }
    befriend(stranger, user("other"))

    val names = friends.friendsOf(ala.id).map { it.name }

    assertEquals(listOf("Adam", "Łukasz", "ola", "Zofia"), names)
    assertEquals(
      listOf(Person(id = ala.id, name = ala.name, email = ala.email, color = ala.color, bio = ala.bio)),
      friends.friendsOf(adam.id),
    )
    assertEquals(emptyList<Person>(), friends.friendsOf(stranger.id).filter { it.name == "Adam" })
  }

  @Test
  fun `ends a friendship from either side, once`() {
    val (ala, ola) = pair()
    val adam = user("adam")
    befriend(ala, ola)
    befriend(adam, ola)

    assertTrue(friends.removeFriendship(userId = ola.id, friendId = ala.id, at = at, today = day))
    assertFalse(friends.removeFriendship(userId = ala.id, friendId = ola.id, at = at, today = day))
    assertFalse(friends.areFriends(userId = ala.id, otherId = ola.id))
    assertTrue(friends.areFriends(userId = adam.id, otherId = ola.id))
    assertTrue(friends.removeFriendship(userId = adam.id, friendId = ola.id, at = at, today = day))
    assertFalse(friends.removeFriendship(userId = adam.id, friendId = UUID.randomUUID(), at = at, today = day))
  }

  @Test
  fun `ending a friendship deletes the suggestions they made on each other's lists only`() {
    val (ala, ola) = pair()
    val third = user("third")
    befriend(ala, ola)
    befriend(ala, third)

    fun item(
      owner: User,
      author: User,
    ) = WishlistItem(
      id = UUID.randomUUID(),
      ownerId = owner.id,
      authorId = author.id,
      name = "x",
      description = "",
      kind = if (owner == author) WishlistItemKind.WISH else WishlistItemKind.SUGGESTION,
      createdAt = at,
    )
    val goes = listOf(item(owner = ala, author = ola), item(owner = ola, author = ala))
    val stays = listOf(item(owner = ala, author = ala), item(owner = ola, author = ola), item(owner = ala, author = third))
    (goes + stays).forEach(wishlist::add)

    assertTrue(friends.removeFriendship(userId = ala.id, friendId = ola.id, at = at, today = day))

    assertEquals(emptyList<WishlistItem?>(), goes.map { wishlist.find(it.id) }.filterNotNull())
    assertEquals(stays, stays.map { wishlist.find(it.id) })
    assertFalse(friends.removeFriendship(userId = ala.id, friendId = ola.id, at = at, today = day))
  }

  @Test
  fun `ending a friendship cancels the live reservations between the two, and no others`() {
    val (ala, ola) = pair()
    val third = user("third")
    listOf(ola, third).forEach { befriend(ala, it) }
    befriend(ola, third)

    fun reserve(
      reserver: User,
      owner: User,
      date: LocalDate,
    ): UUID {
      val item =
        WishlistItem(
          id = UUID.randomUUID(),
          ownerId = owner.id,
          authorId = owner.id,
          name = "x",
          description = "",
          kind = WishlistItemKind.WISH,
          createdAt = at,
        )
      wishlist.add(item)
      val reservation =
        Reservation(
          id = UUID.randomUUID(),
          itemId = item.id,
          reserverId = reserver.id,
          recipientId = owner.id,
          name = "x",
          description = "",
          date = date,
          createdAt = at,
        )
      reservations.reserve(reservation = reservation, today = day.minusDays(30))
      return reservation.id
    }
    val ofAla = reserve(reserver = ala, owner = ola, date = day.plusDays(5))
    val ofOla = reserve(reserver = ola, owner = ala, date = day.minusDays(2))
    val expired = reserve(reserver = ala, owner = ola, date = day.minusDays(10))
    val withThird = reserve(reserver = ala, owner = third, date = day)
    val between = reserve(reserver = ola, owner = third, date = day)

    assertTrue(friends.removeFriendship(userId = ala.id, friendId = ola.id, at = at, today = day))

    fun cancelled(of: User) =
      reservations.reservationsOf(userId = of.id, filter = ReservationFilter.ALL, today = day, request = EVERYTHING).items.associate {
        it.reservation.id to
          it.cancelled
      }
    assertEquals(mapOf(ofAla to true, expired to false, withThird to false), cancelled(ala))
    assertEquals(mapOf(ofOla to true, between to false), cancelled(ola))
    assertEquals(listOf(1, 1), listOf(ala, ola).map { reservations.liveCount(userId = it.id, today = day) })
  }

  private fun befriend(
    one: User,
    other: User,
  ) = database.befriend(one = one, other = other)

  @Test
  fun `deletes a request once`() {
    val (ala, ola) = pair()
    val request = request(sender = ala, email = ola.email)
    friends.addRequest(request)

    assertTrue(friends.deleteRequest(request.id))
    assertFalse(friends.deleteRequest(request.id))
    assertNull(friends.findRequest(request.id))
  }

  private fun request(
    sender: User,
    email: String,
  ) = FriendRequest(id = UUID.randomUUID(), senderId = sender.id, recipientEmail = email, createdAt = at)

  private fun pair() = user("ala") to user("ola")

  private fun user(name: String) = database.addUser(name = name, bio = "Zażółć")
}

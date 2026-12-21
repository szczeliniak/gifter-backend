# Behaviour that must not change by accident

This is the list of requirements and assumptions the implementation meets. Use it before a refactoring: whatever is
here is either a rule of the product, a rule of security, or a guarantee about concurrency, and a change to it is a
change of behaviour, not a clean-up. The contract in `adapters/src/main/resources/openapi.yaml` is the source of truth for the shape of the
API, `docs/API.md` describes what each operation does, and `README.md` describes how to run the application. This file keeps the reasons and the edge cases.

Each item names a test that holds it, where there is one. Items marked **(gap)** have no test of their own.

## 1. Architecture

- A1. Three modules with one direction of dependencies: `bootstrap` → `adapters` → `core`. `core` has no framework
  and no I/O: only domain types, ports (`port.inbound` for what the application does, `port.outbound` for what it
  needs) and services (`usecase`). Koin is used in `bootstrap` only (`ApplicationModule`).
- A2. The contract comes first; `docs/API.md` lists the rules that it cannot say, and
  `ValidationBoundaryIntegrationTest` fixes the values at the edges of its schemas. The router is built from `adapters/src/main/resources/openapi.yaml`, which is also
  the file the application serves: every operation in it has a handler, and every handler has an operation, or the
  application does not start (`OpenApiRouterIntegrationTest`).
- A3. An operation handler is picked up by its Koin binding to `OperationHandler`, and its `operationId` is the
  operation of the contract. Two handlers for one operation are an error.
- A4. Handlers run on virtual threads and may block. A handler never touches the event loop with blocking work.
- A5. Time comes from an injected `Clock`, identifiers from `IdGenerator`, randomness from injected sources, so tests
  control all of them. No `now()`, `UUID.randomUUID()` or `Random` in services or in SQL.
- A6. Named arguments on every call with more than one parameter (project rule).

## 2. HTTP and errors

- H1. Every API path is under `/api`. `/health` is outside it. `/openapi.yaml` and the Swagger UI are served only
  with `SWAGGER_ENABLED=true` (off by default; the Compose file turns it on).
- H2. Errors are JSON `{"error": "<reason phrase>"}`, with the optional `code` of H3 and nothing else: no messages, no values the user sent, no
  stack traces, no database text (`HttpErrorHandler`, `ContractCheck` compares the body exactly). The contract
  describes the body once, as the `Error` schema, and every operation declares each error it can answer with,
  including `400` for a request that does not match it, `413` for a body over 64 KiB and `500`; `ContractCheck` fails
  on an undeclared status and on an error without the `X-Request-Id` header, which the contract declares for every error
  and describes in its introduction.
- H3. `docs/API.md` catalogues every error and `ApiDocumentTest` keeps its list of statuses of each operation equal to
  the contract. Domain refusals map to statuses by type: invalid input 400, unauthorized 401, forbidden 403, not found 404,
  conflict 409, gone 410. An invalid input may carry a code (`ErrorCode`), which `HttpErrorHandler` adds to the body
  as `code`; the only one is `WRONG_PASSWORD`, for a wrong current password in `changePassword` and `deleteUser`, so
  that the client can tell it from a body that breaks the contract (`ChangePasswordHandlerIntegrationTest`,
  `DeleteUserHandlerIntegrationTest`). Too many requests is 429 with `Retry-After` in whole seconds, rounded up.
- H4. A request that does not match the contract is 400 and is logged as a warning with the reason. Anything else
  unexpected is 500 and logged as an error with the stack. 400 and 413 need not be declared in the contract.
- H5. The body of a request is read once and limited to 64 KiB (413 above it).
- H6. A response already started cannot be turned into an error: the connection is reset so the client sees the
  response as incomplete.
- H7. Messages of exceptions go to logs. They never contain values from the request (names, addresses, tokens). The warning about a request that breaks
  the contract carries the message of the validator, which names the rule and the field ("String is too short (6 < 8)
  at #/password") and never quotes the value; a test sends every kind of violation with a marked value and searches the
  logs for it. (`ValidationLoggingIntegrationTest`)
- H8. Unknown paths are 404 as JSON.
- H9. Every request of every endpoint is logged twice at the info level by one handler of the root router
  (`RequestLoggingHandler`): `--> METHOD path` when it arrives and `<-- status METHOD path N ms` when its response ends,
  or an "aborted" line when the connection closes first. Nothing else of the request is logged: no query, headers or
  body. Requests to `/health` are logged at the debug level only. (`RequestLoggingHandlerIntegrationTest`)
- H10. Every response has an `X-Request-Id`. The id of the caller is kept when it matches `[A-Za-z0-9._-]{1,64}`,
  otherwise a new UUID is used, so no caller can put anything else into the logs. The id is in the MDC (`requestId`)
  of every log of the request: on the event loop, on the thread of the handler, and in the background delivery of
  the mails the request asked for. The pattern of the log prints it. (`RequestLoggingHandlerTest`, `BackgroundMailerTest`)

- H11. Every response has `X-Content-Type-Options: nosniff` and `Referrer-Policy: no-referrer`; answers under `/api`
  also `Cache-Control: no-store`; `Strict-Transport-Security: max-age=31536000` when `APP_URL` is https.
  (`BrowserPolicyIntegrationTest`)
- H12. CORS allows exactly the origins of `CORS_ORIGINS` (scheme, host and port; no `*`, no path; checked at start).
  They may send `Authorization`, `Content-Type`, `X-Request-Id` and read `X-Request-Id`, `Retry-After`; credentials
  are never allowed since a login is a bearer token. A preflight request is answered before the contract sees it.
  Without the variable no origin is allowed.

- H13. A list that is paged takes `limit` (1 to 100, 50 when left out) and `offset` (0 to 100000, 0 when left out), both
  checked by the contract and again by `pageRequest`; a value out of range is 400. The response keeps the fields it had
  and adds `page` with `total` (the size of the whole list), `limit` and `offset`. One implementation serves every list:
  `Page`/`PageRequest` in the domain, `Page.of` for a list in memory, `Jdbi.paged` for a query (it reads the total from
  `count(*) OVER()` and counts separately only for a page past the end). A paged query always has an ORDER BY that
  tells the items apart. (`PageTest`, `PagedQueryIntegrationTest`)

## 3. Authentication and sessions

- S1. A login is an opaque random token, stored as its SHA-256 hash only. The token is valid for 30 days and there
  are no refresh tokens. A token expires exactly at its expiry instant (not valid at that instant).
  `logout` deletes the token of the request (it needs a valid login, so an unknown token is 401) and no other login of
  the user. Expired tokens of all users are deleted every hour by a timer of the server, and those of a user also
  when they sign in; a failed sweep is logged and tried again at the next tick.
- S2. The token is read from `Authorization: Bearer …` (scheme case-insensitive), checked in the request extractor
  before the body is validated (the body itself is read first, within the limit of H5), and an operation that requires a login answers 401 for a missing, unknown or
  expired token. Operations without a login (`login`, `register`, `verifyEmail`, `resendVerification`,
  `requestPasswordReset`, `resetPassword`) ignore the header.
- S3. A login token is created only if the password it was checked against is still the current one (the insert
  checks the hash with `FOR SHARE`). A change or reset of the password deletes all logins in the same transaction,
  including the one that made the request, so no token survives a password that was replaced.
- S4. Login does not reveal whether an address has an account: a wrong address, a malformed one and a wrong password
  all give 401, and a password hash is checked against a decoy when there is no account (same work, similar time).
  403 "not verified" is told only to someone who knows the password.
- S5. Argon2id with m=19456 KiB, t=2, p=1. At most as many hashes run at once as there are processors, the rest wait.
  Passwords are taken as typed (spaces included), from 8 to 256 code points (400 outside). The same
  upper limit is in the contract of every operation that takes a password, so a huge one is refused before it is hashed.

## 4. Rate limits (in Redis, shared by all instances)

- L0. The limits are counted by a `RateLimiter` (`acquire(limit, key)` and `acquireAll(attempts)`, which
  throw `TooManyRequestsException` with the time to wait). The implementation is chosen where the application is put
  together: the application uses `RedisRateLimiter`. `InMemoryRateLimiter`, which counts in the memory of the instance,
  lives in the test fixtures and is not part of the application (`OpenApiRouter` takes the limiter as a required
  parameter, so a missing one cannot silently leave the limits to a single instance). `RedisRateLimiter` counts in Redis (`REDIS_URL`, a secret; the keys start with `REDIS_KEY_PREFIX`), so that all
  instances count together and a restart forgets nothing: one Lua script, called by its digest (`EVALSHA`) and loaded again when Redis has forgotten it, counts the attempts of a
  request (the three of a sign-in, the two of a mail and the four of an invitation go in one round trip, in order, up to the first one over its limit) and reads the time left
  atomically (the keys of one call are not in one slot, so Redis must not be a cluster), the window starts with the first attempt and the key expires with it, and the key is
  `prefix + name of the limit + SHA-256 of the key`, so no address is stored. When Redis does not answer (connection or
  command timeout of 500 ms), the attempt is let through and the failure is logged, its kind only and at most every 10
  seconds. After a failure the store is left alone for 5 seconds, so that an outage costs the requests the wait of one
  attempt in 5 seconds and not of every attempt; one attempt tries it again after that, and the first answer is logged
  once. (`InMemoryRateLimiterTest`, `RedisRateLimiterIntegrationTest`, `RedisRateLimiterOutageIntegrationTest`)
- L1. Login: 100 per 15 minutes per client address, 10 per 15 minutes per client and address together, 100 per hour per
  address. The narrow one exists so that a stranger cannot lock someone out.
- L2. Mail-sending operations (`register`, `resendVerification`, `requestPasswordReset`, `createFriendRequest`, `resendFriendRequest`): 20
  per hour per client, 3 per hour per recipient address (the key is the normalized address, or the lower-cased
  text cut to 254 characters when it is not an address). The limit of an address is shared by all senders.
- L3. Change of password and deletion of the account: 5 per 15 minutes per user, counted together.
- L4. Invitations: 20 per day per user and 5 per day per recipient address (all senders together, keyed as in L2),
  counted after the limits of mails; refused invitations count too.
- L5. The client is the address of the connection, unless `TRUSTED_PROXY_HOPS` (0 to 10, default 0) says how many
  proxies stand in front of the application. Then it is the entry of `X-Forwarded-For` that many places from the end;
  entries before it come from the client and are ignored. A header that is too short or holds no address falls back
  to the address of the connection, so a client cannot pick its own address.
- L6. A refused attempt still counts, up to the limit (a counter does not run past it, so a flood cannot extend the
  wait). An expired window starts again from the next attempt.
- L7. Amounts: 200 wishes per user, 100 suggestions per list (all authors together), 500 friends, 100 sent
  invitations waiting for an answer and 100 live reservations per user (`Limits`). Over a limit the write is 409. The
  count and the write are one transaction that first locks the row of the user whose number grows (`FOR NO KEY
  UPDATE`, which does not stop the rows that point at the user from being inserted), so parallel writes cannot pass the
  limit; an accept locks both users, in the order of their ids. An accept that does not fit leaves the request. A
  repeated invitation is a duplicate even when the sender is at the limit. (`WishlistRepositoryIntegrationTest`,
  `FriendRepositoryIntegrationTest`, `ReservationRepositoryIntegrationTest`)
- L8. A signed-in user may send 120 requests a minute with a method other than GET and HEAD, counted after the token is
  checked and before the input is read (so an invalid request counts). The next gets 429 with `Retry-After` and does
  not reach the handler. Reading and the operations without login are not counted. The counter is the one of the
  other limits (in Redis). (`WriteLimitIntegrationTest`)

## 5. Text and identifiers

- T1. Names (account, wish) are single lines: no control characters, no U+2028/2029, no characters that set the
  direction of text (U+200E/F, U+061C, U+202A–E, U+2066–9; other format characters such as the joiner of an emoji
  stay), trimmed, not empty, length
  counted in code points (an emoji is one character). Descriptions and bios may have several lines, are trimmed and
  may be empty. NUL is refused everywhere.
- T2. Limits: account name 100, bio 200, wish name 100, wish description 500, address 254.
- T3. An address is trimmed, lower-cased, ASCII before the `@` from the usual set of characters, with at least one dot
  in the domain. A domain may be written in its own letters or as punycode, composed or not, and is stored in its own
  letters. A domain that the conversion would turn into a different one (`faß.de` → `fass.de`) is refused, since mail
  must not go to another address. `xn--fa-hia.de` is kept as the domain it stands for.
- T4. An identifier that is not a UUID in its canonical spelling is treated as unknown (404), not as bad input.
  Identifiers are matched case-insensitively where the user's own id is compared with the path.
- T5. Dates are `YYYY-MM-DD`; a date that does not exist (`2026-02-30`) is 400.

## 6. Time

- D1. A "day" is a day in Europe/Warsaw (`APP_ZONE`). Between 23:00 and 24:00 UTC (winter) the day is already the
  next one. Anything that compares a date with "today" uses `Clock.today()`.
- D2. With the handover date D: ACTIVE through D, PENDING D+1…D+3, EXPIRED from D+4. CANCELLED beats the date.
- D3. A handover date is from today up to six calendar months ahead, both ends included.

## 7. Accounts

- AC0. Once an hour the application deletes the expired logins and the expired verification and reset links of all
  users, and the accounts that were not verified within 7 days of their creation (with their links; an invitation sent
  to their address stays). A verified account is never deleted this way. (`AuthenticationServiceTest`,
  `AccountRepositoriesIntegrationTest`, `MainVerticleIntegrationTest`)
- AC1. Registration: name, address, password. The colour is chosen at random. The account is unverified and a
  verification mail is sent (in the background). An address of a verified account is 409. An address that was never
  verified is not owned by anybody yet: registering it again replaces that account, with its links, so a password
  set by a stranger does not survive the real owner confirming the address.
- AC2. Verification link: valid 24 hours, many may be valid at once (a delayed mail still works). Unknown 404,
  expired 410. Using one verifies the account and removes all verification links of it. Resending is silent about
  whether the address exists or is already verified, and mails only unverified accounts.
- AC3. Password reset: a link valid 1 hour, mailed only if the account exists, silent otherwise. It is used up in the
  same transaction that sets the password (two requests with one link: one wins, the other gets 404), it verifies
  the address, removes the logins and every other reset link of the account. Changing the password removes the
  pending reset links as well.
- AC4. Changing the password: the current password is required and checked against the stored hash; a wrong one is
  400 (never 401, which would end the session in the web application). The change applies only if the hash has not
  changed meanwhile.
- AC5. A user reads and changes only their own profile: any other id is 403, existing or not, so ids are not
  revealed. The address cannot be changed.
- AC6. Deleting the account needs the password (400 when wrong, same limit as a change of password) and removes, in one
  transaction: logins, reset and verification links, friendships, invitations sent and those addressed to the
  address, the wishlist, the suggestions made on other lists, the user's reservations, and the reservations on the
  user's list. Gifts stay for the other person with an empty `otherPersonName` and still count in their totals; a
  gift between two deleted accounts is removed. A third person's reservation of a suggestion that the user made
  stays with them (the item is gone).
- AC7. Mails are bilingual (Polish, then English). They contain no name typed by the user, except the invitation,
  which names the inviter. Links start with `APP_URL`. The verification mail says not to open the link if the
  reader did not register. Each mail has an HTML version in the colors of the application, with a button and the
  link repeated under it, and a text version for clients that show no HTML. The name of the inviter is escaped in
  the HTML.
- AC8. A failed mail never fails the request that caused it, which has already succeeded. Mails are sent in the
  background and awaited for a limited time at shutdown. A failure that may pass (no connection, a timeout, a 4xx
  code of the server, also of one address) is retried twice, after 2 s and 10 s; a 5xx code, an address or a login the
  server does not accept, and errors in the mail itself are not. A retry waits no longer than the application stays
  open. Each failed attempt is logged with the kind of the mail, the number of the attempt, and the kinds and SMTP
  code of the failure; the texts of the failure are left out because they can hold the address.
  (`BackgroundMailerTest`, `MailFailureTest`)

## 8. Friends

- F1. An invitation names an address, not an account. The invited person may have no account yet or one that cannot
  be signed in to yet (not verified), and then gets a mail with a link to the registration page; the request shows
  up for them once they can sign in with that address. Somebody who can sign in sees it in the application only.
- F1a. `GET /friends/requests` lists all the invitations the user sent (there are at most 100) and one page of the
  invitations received, newest first. The received ones have no limit of their own, so only they are paged; `page`
  describes them. (`FriendRepositoryIntegrationTest`, `GetFriendRequestsHandlerIntegrationTest`)
- F1b. The sender of a pending invitation may mail it again with `POST /friends/requests/{id}/resend`, at most once
  an hour (`last_sent_at`, set when the invitation is made). Somebody else's or an unknown request is 404, a request
  sent less than an hour ago 409; both are answered before any limit is spent, so a repeated request cannot use up
  the daily limit of invitations to an address. The limits are those of an invitation (L2, and the daily limits per
  sender and per address), applied once the request is the sender's and due. The mail goes as with the invitation:
  only to an address without an account or with one that cannot be signed in to yet; to a person who can sign in the
  answer is 204 and nothing is mailed. Two resends at once send one mail (the update is conditional on
  `last_sent_at`). (`FriendRequestServiceTest`, `FriendRepositoryIntegrationTest`,
  `ResendFriendRequestHandlerIntegrationTest`, `FriendFlowIntegrationTest`)
- F2. Refused with 409: inviting oneself, a friend, an address already invited by the user, or a person who has
  invited the user (at most one pending request between two people, either direction). The responses do not tell
  whether an address has an account.
- F3. Accepting makes the two friends and removes every request between them in one transaction. Of equal accepts
  one succeeds. Only the addressee may accept (404 otherwise). The sender may cancel, the addressee may decline;
  anybody else gets 404.
- F4. Ending a friendship works from either side and, in the same transaction: cancels the live reservations the two
  have on each other's lists (expired ones stay expired), deletes the suggestions they made on each other's lists.
  Gifts stay. Somebody who is not a friend is 404. Former friends may invite each other again.
- F5. The list of friends is by name in Polish order (`Collator`, case-insensitive, `Ł` after `L`), done in the
  code because the order of the database depends on its collation; ties by id.
  The list is paged (H13) after it is ordered, in memory, with `Page.of`: a user has at most a few hundred friends
  (L7), so the cost is small and the order stays the same on every page.

## 9. Wishlists and secret suggestions

- W1. A wish is added by the owner to their own list. A suggestion is added by a friend to the list of a friend, never
  to the own list. Wish for another person's list or suggestion for oneself: 403. An owner who does not exist and one who is not a
  friend are both 404 with the same message, so the answer does not show which ids are accounts.
- W2. **The owner never learns of a suggestion or a reservation.** `GET /wishlist-items/mine` has wishes only and
  every item has the same capabilities, whether reserved or not. Counts on the dashboard and on friends' lists count
  wishes only. The owner gets 404 for a suggestion's id, even on update, delete and reserve. Reserving, changing or
  cancelling a reservation changes nothing visible to the owner. Their own wish can be edited or deleted when it is
  reserved, with no sign of it.
  Both wishlist lists are paged (H13), oldest first, and the page `total` of the own list counts wishes only, so no page
  or total shows a suggestion.
- W3. `GET /wishlist-items?userId=…` is for friends only: 403 for the own id (it would bypass W2), 404 for a non-friend
  and for an unknown user alike (same message). It has wishes and suggestions, `reserved`, and the owner's profile with the
  counts of gifts.
- W4. Capabilities on a friend's list: `CAN_RESERVE` when not reserved; `CAN_EDIT` and `CAN_DELETE` only on the user's
  own suggestion that is not reserved.
- W5. Only the author changes or deletes an item (others, including the owner of a suggestion, get 404). A suggestion
  with a live reservation is 409 and stays as it is; a wish can always be changed. Both checks lock the item row, so
  they do not race with a reservation.
- W6. A suggestion can be added only while the two are friends; the friendship row is locked while it is inserted,
  so ending the friendship at the same time cannot leave a suggestion behind.
- W7. Deleting an item does not delete its reservations (see R5).

## 10. Reservations and handover

- R1. A friend reserves a wish or a suggestion on the list of a friend with a date (D3). The own items and those of
  non-friends are 404; the service rejects the own items, and the repository decides on the friendship, since it
  is the one that holds it. The repository locks the friendship (`FOR SHARE`) before the item (`FOR UPDATE`), the same
  order as ending a friendship, so a reservation cannot be made on the list of somebody who has just stopped being
  a friend, and the two cannot deadlock. One live reservation per item at any time: attempts wait for each other on a lock of the
  item row, exactly one wins, the rest 409 (`lets only one of many attempts at one item succeed`).
- R1a. A reservation locks the rows it depends on in one order: the reserver, the recipient (`FOR KEY SHARE`), the
  friendship, the item, as the deletion of an account locks the account first. A recipient deleted at the same moment
  is waited for and then found gone (404), never a database error; a reference that vanishes before the insert (SQL
  state 23503) is 404 as well, on any try, and a transaction the database ends for a deadlock (40P01) is tried again,
  twice at most. (`ReservationRepositoryIntegrationTest`)
- R2. A reservation is live until cancelled or until D+3. When it is not live, the item can be reserved again.
- R3. Changing the date and cancelling: only by who reserved (others 404), only while live (409), and the date only
  while the item still exists, and counted from the day of the change (D3).
- R4. A reservation keeps the name and description of the item as they were, plus the recipient, so it is shown
  after the item changed or was deleted. The list shows the recipient's current name and colour.
- R5. A reservation of a deleted item stays with its maker, who can cancel or confirm it but not change its date.
- R6. Confirming is possible from D through D+3 (409 before, which would spoil the surprise, and after). In one
  transaction: the reservation is deleted (so it vanishes under every filter), a gift is recorded dated the day of
  confirmation, and the item leaves the owner's list. Of equal confirmations one wins.
- R7. `GET /reservations?status=` lists the user's own reservations by date: ALL, ACTIVE (includes PENDING),
  EXPIRED, CANCELLED. Capabilities: `CAN_CANCEL` while live, `CAN_CHANGE_DATE` while live and the item exists,
  `CAN_CONFIRM` while live and not before D. The list is paged (H13). The status is filtered in the query, by the same
  rules as `reservationStatus` (a test compares the two on every day around the dates), so a page holds only
  reservations of the requested state and `total` counts only those.

## 11. Gifts and the dashboard

- G1. `GET /gifts` is the user's own history only, newest first, with the other person's current name or empty when
  the account is gone. A gift keeps the name and description of its reservation. The list is paged (H13), ordered by
  date, then by the time the gift was recorded, then by id, so that no gift is skipped or repeated between pages.
- G2. `receivedCount` and `givenCount` on a friend's list count all their gifts, including those with deleted
  accounts, and are shown to anyone who sees the list; nothing else of the history is.
- G3. The dashboard has the user's friends with their wish counts, the count of the user's own wishes, and the count of
  the user's live reservations (also for deleted items). No count includes suggestions.

## 12. Data

- DB1. PostgreSQL, Flyway migration `V1` with the whole schema, made by merging the first thirteen before the first
  deployment. A migration is never edited after it is released: a change is a new migration, `V2` and on. The
  migration check in `DatabaseIntegrationTest` lists the versions and must be extended with each one.
- DB2. Foreign keys carry the rules of deletion: `ON DELETE CASCADE` for everything that belongs to a user, `SET
  NULL` for the two people of a gift, `CASCADE` for the recipient of a reservation, and no key from a reservation to
  its item (see R5).
- DB2a. Deleting an account removes the gifts whose other person is gone before the account itself (afterwards the
  keys are empty and the gifts could be found only by scanning), after locking the row that the password was checked
  against. Counts of gifts and the confirmation window (`CONFIRMATION_DAYS`) have one source each.
- DB3. A friendship is one row per pair with the smaller id first (`CHECK (user_low < user_high)`). The order is the
  database's own ordering of UUIDs, so ids are always sorted in SQL (`LEAST`/`GREATEST`), never in the code.
- DB4. A wish is added by its owner and a suggestion by somebody else (`CHECK` on kind and author).
- DB5. Errors of the database never reach the client or the log with values (`logServerErrorDetail=false`, no
  message rendering). The driver gives up on a query after 30 seconds, and the database itself ends a statement after
  25 seconds and stops waiting for a lock after 10 (`statement_timeout`, `lock_timeout`, set on every connection of the
  pool, not on the migrations), so a stuck statement does not keep its locks. The request that hit a timeout gets 503 with `Retry-After: 5` and is logged as a warning with
  the SQL state only; every other error of the database stays 500, and the contract lists 503 for every operation.
  (`DatabaseIntegrationTest`, `DatabaseTimeoutIntegrationTest`, `HttpErrorHandlerIntegrationTest`)
- DB6. Tokens are stored as hashes, passwords as Argon2id hashes; neither is logged or returned.

## 13. Operation

- O1. Configuration from the environment only, with no defaults except for the optional `TRUSTED_PROXY_HOPS`,
  `CORS_ORIGINS`, `SWAGGER_ENABLED`, `DATABASE_POOL_SIZE` and `REDIS_KEY_PREFIX`. A variable that is missing is a problem like an invalid one. All problems are reported together at start-up and the application does not
  start with any. `DATABASE_PASSWORD` is not empty; `SMTP_USERNAME` and `SMTP_PASSWORD` must be set, and empty
  means no sign-in; the sign-in to SMTP needs an encrypted connection; `APP_URL` is an http(s) address without a
  query.
- O2. Shutdown is graceful: new requests are refused, those in progress finish (up to 8 seconds), then the mails in
  the queue are sent for the time that is left, then the pool, the database and the connection to Redis close. A failed start releases what
  it had opened.
- O3. The migrations run on start-up and a database that cannot be reached stops the start.
- O4. CI scans the repository (secrets, misconfiguration) and the image (known vulnerabilities with a fix, of high or
  critical severity) and fails on a finding. Accepted findings are in `.trivyignore.yaml`, each with a reason and an
  end date. Actions are pinned to commits and base images to digests.
- O5. The container runs `java -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError`: the heap is three quarters of the
  memory the container may use, and an application out of memory exits instead of running on in a broken state (the
  restart policy of the orchestrator starts it again). The image has a `HEALTHCHECK` on `/health` (curl, port from
  `HTTP_PORT`, 8888 by default). Compose limits the application to `APP_MEMORY_LIMIT` (512m by default, a heap of 384
  MiB; idle it uses about 180 MiB).
- O6. The HTTP server closes a connection that sends and receives nothing for 60 seconds (the longest query takes 30).
  The pool of connections to the database has `DATABASE_POOL_SIZE` connections (optional, 1 to 100, 10 by default);
  a request that cannot get one in 5 seconds fails. (`MainVerticleIntegrationTest`, `DatabaseIntegrationTest`,
  `AppConfigTest`)

## 14. Test rules

- X1. Unit tests mock only collaborators of the class under test, and every stub is verified with the exact method,
  arguments and call count (`verify-mock-interactions`). Negative interactions use `exactly = 0`.
- X2. Handlers are tested through the router with `ContractCheck`, which also refuses a response that has fields the
  contract does not declare, a body where none is declared, or a status that is not declared.
- X3. Test servers are called over `127.0.0.1`, not `localhost` (a program listening on the same port over IPv6 once
  answered in place of the test server and made tests flaky).
- X4. `./gradlew check` runs formatting (ktlint), tests and the coverage gate (80% of lines, per module).

## 15. Known gaps and decisions that wait

- Z1. Registration answers 409 for the address of a verified account, and an invitation tells "already friends" or
  "already invited", so both show whether an address has an account. Accepted for the sake of a clear message to the
  user; login, resending verification and password reset do not show it (S4).
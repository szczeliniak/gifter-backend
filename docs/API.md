# API

What every operation of the API does, what it accepts and what it refuses. The shape of requests and responses is in
`adapters/src/main/resources/openapi.yaml`; this document adds the meaning: the business rules, the validation, the
errors and the limits, in the order in which a request meets them.

Sections 2 to 7 hold what the operations share. Section 8 describes each operation on its own.

## 1. Operations

| Operation | Request | Statuses |
|-----------|---------|----------|
| [`login`](#login) | POST /api/auth/login | 200, 400, 401, 403, 413, 429, 500, 503 |
| [`logout`](#logout) | POST /api/auth/logout | 204, 401, 429, 500, 503 |
| [`register`](#register) | POST /api/auth/register | 201, 400, 409, 413, 429, 500, 503 |
| [`verifyEmail`](#verifyemail) | POST /api/auth/verify-email | 204, 400, 404, 410, 413, 500, 503 |
| [`resendVerification`](#resendverification) | POST /api/auth/resend-verification | 204, 400, 413, 429, 500, 503 |
| [`requestPasswordReset`](#requestpasswordreset) | POST /api/auth/forgot-password | 204, 400, 413, 429, 500, 503 |
| [`resetPassword`](#resetpassword) | POST /api/auth/reset-password | 204, 400, 404, 410, 413, 500, 503 |
| [`getUser`](#getuser) | GET /api/users/{id} | 200, 401, 403, 500, 503 |
| [`updateUser`](#updateuser) | PUT /api/users/{id} | 204, 400, 401, 403, 413, 429, 500, 503 |
| [`deleteUser`](#deleteuser) | DELETE /api/users/{id} | 204, 400, 401, 403, 413, 429, 500, 503 |
| [`changePassword`](#changepassword) | PUT /api/users/{id}/password | 204, 400, 401, 403, 413, 429, 500, 503 |
| [`getFriends`](#getfriends) | GET /api/friends | 200, 400, 401, 500, 503 |
| [`removeFriend`](#removefriend) | DELETE /api/friends/{userId} | 204, 401, 404, 429, 500, 503 |
| [`getFriendRequests`](#getfriendrequests) | GET /api/friends/requests | 200, 400, 401, 500, 503 |
| [`createFriendRequest`](#createfriendrequest) | POST /api/friends/requests | 201, 400, 401, 409, 413, 429, 500, 503 |
| [`acceptFriendRequest`](#acceptfriendrequest) | PUT /api/friends/requests/{id} | 204, 401, 404, 409, 429, 500, 503 |
| [`deleteFriendRequest`](#deletefriendrequest) | DELETE /api/friends/requests/{id} | 204, 401, 404, 429, 500, 503 |
| [`resendFriendRequest`](#resendfriendrequest) | POST /api/friends/requests/{id}/resend | 204, 401, 404, 409, 429, 500, 503 |
| [`getMyWishlist`](#getmywishlist) | GET /api/wishlist-items/mine | 200, 400, 401, 500, 503 |
| [`getWishlist`](#getwishlist) | GET /api/wishlist-items | 200, 400, 401, 403, 404, 500, 503 |
| [`createWishlistItem`](#createwishlistitem) | POST /api/wishlist-items | 201, 400, 401, 403, 404, 409, 413, 429, 500, 503 |
| [`updateWishlistItem`](#updatewishlistitem) | PUT /api/wishlist-items/{itemId} | 204, 400, 401, 404, 409, 413, 429, 500, 503 |
| [`deleteWishlistItem`](#deletewishlistitem) | DELETE /api/wishlist-items/{itemId} | 204, 401, 404, 409, 429, 500, 503 |
| [`reserveWishlistItem`](#reservewishlistitem) | POST /api/wishlist-items/{itemId}/reservations | 204, 400, 401, 404, 409, 413, 429, 500, 503 |
| [`updateWishlistReservationDate`](#updatewishlistreservationdate) | PUT /api/wishlist-items/{itemId}/reservations/{reservationId} | 204, 400, 401, 404, 409, 413, 429, 500, 503 |
| [`cancelWishlistReservation`](#cancelwishlistreservation) | DELETE /api/wishlist-items/{itemId}/reservations/{reservationId} | 204, 401, 404, 409, 429, 500, 503 |
| [`getReservations`](#getreservations) | GET /api/reservations | 200, 400, 401, 500, 503 |
| [`confirmWishlistReservation`](#confirmwishlistreservation) | PUT /api/wishlist-items/{itemId}/reservations/{reservationId}/confirm | 204, 401, 404, 409, 429, 500, 503 |
| [`getGifts`](#getgifts) | GET /api/gifts | 200, 400, 401, 500, 503 |
| [`getDashboard`](#getdashboard) | GET /api/dashboard | 200, 401, 500, 503 |

The statuses are those of the contract. `400` and `413` come from the
contract and from the rules of the values (section 4), `429` from the limits (section 6), `500` and `503` from the
server and the database (section 5).

## 2. Conventions

- Every operation of the contract is under `/api`. Every operation needs a login unless the contract gives it
  `security: []` (`login`, `register`, `verifyEmail`, `resendVerification`, `requestPasswordReset`, `resetPassword`);
  a signed-in operation takes `Authorization: Bearer <token>`. A token lives 30 days and is not refreshed.
- Every response carries `X-Request-Id`: the value the client sent, when it is up to 64 letters, digits, `-`, `_` or
  `.`, and a new one otherwise. A client that reports a failure should quote it.
- Outside `/api` the server has `/health` (`200` `{"status":"UP"}`, or `503` `{"status":"DOWN"}` while the database is
  unreachable). A web application on another origin than the API can read its answers only when that origin is allowed
  in the configuration of the server; ask whoever runs the environment to add it.
- `openapi.yaml` carries examples of the main requests and responses; they match the schemas, so they can
  be used as test data and for mocks.
- Requests and responses are JSON. Dates are `YYYY-MM-DD`, and every rule of a calendar day uses the Europe/Warsaw
  time zone.
- Identifiers are UUIDs. Nothing in a response is localised: names of statuses and enumerations are fixed, and the web
  application chooses its own wording.

### Pages the web application must have

Three mails carry a link to the web application, at the address that the server is configured with (`<app>` below). The mails are written in Polish and English in one
message, and they are sent in the background (a mail is tried up to three times, and a failed delivery is never an
error of the request that asked for it).

| Link | Mail | Valid | What the page does |
|------|------|-------|--------------------|
| `<app>/verify-email?token=…` | after `register`, and `resendVerification` | 24 hours | sends the token to `verifyEmail` |
| `<app>/reset-password?token=…` | after `requestPasswordReset` | 1 hour, once | asks for a new password and sends it with the token to `resetPassword` |
| `<app>/register` | an invitation to an address without an account | | the page where an account is created |

A link made again for the same purpose does not end the earlier ones; each lives until it expires or is used.

## 3. How a request is checked

A request passes these stages in order. The first stage that refuses it answers, and the later ones do not run.

| # | Stage | Refusal |
|---|-------|---------|
| 1 | The route: a path under `/api` that the contract has, with a method it allows | `404`, `405` |
| 2 | The body is read; at most 64 KiB (before the token is checked) | `413` |
| 3 | The token of an operation that needs one; a change (`POST`, `PUT`, `DELETE`) of a signed-in user is counted against the limit of 120 per minute | `401`, `429` |
| 4 | The contract: types, required fields, lengths, enumerations, formats of the body, the path and the query | `400` |
| 5 | The limits of the operation (sign-in, mails, invitations, password changes), counted before the values are looked at | `429` |
| 6 | The use case: normalisation and rules of the values, then who owns what, then the state of the data | `400`, `403`, `404`, `409`, `410` |

The body is read before the token is checked, within its limit of 64 KiB, so a request without a login can make the
server read that much.

Two consequences for a client:

- A value that the use case would refuse is counted against a limit of stage 5 first. A mail limit counts an attempt
  with an invalid address, and a change of the password counts an attempt with a wrong one.
- A refusal of stage 4 and a refusal of the rules of stage 6 are both `400` with the same body. Only a wrong
  password in `changePassword` and `deleteUser` has a `code` (`WRONG_PASSWORD`).

## 4. Values

The rules that the operations share. An operation names the field and the kind; the rule is here.

### JSON

- The body is a JSON object, sent with `Content-Type: application/json` (a charset is accepted). Any other type,
  an empty body, a body that is not JSON and a body that is not an object give `400`.
- A required field that is missing or `null`, and a field of the wrong type, give `400`.
- A field that the contract does not list is ignored. So is a query parameter that it does not list, and a repeated
  parameter takes its first value.
- `Accept` is not looked at.

### Lengths

A length is counted in characters (Unicode code points), so an emoji counts as one. The contract counts the text as it
was sent; the use case counts it after the spaces at both ends are removed. A text that is within the limit only after
trimming is therefore refused by the contract (see the end of this section).

### Names and texts

| Kind | Fields | Rules |
|------|--------|-------|
| Required text | `name` of an account, of a profile and of a wish | spaces at both ends removed; not empty after that; one line (no line breaks or control characters); none of the characters that change the direction of the text (U+200E, U+200F, U+061C, U+202A to U+202E, U+2066 to U+2069); no `NUL`; at most the limit |
| Optional text | `bio`, `description` | spaces at both ends removed; may be empty; line breaks allowed; no `NUL`; at most the limit |

Limits: name 100, bio 200, description 500. A text that breaks a rule is `400`.

### E-mail addresses

At most 254 characters. The use case trims the address, writes it in lower case and accepts it only when the part
before the last `@` is a list of words of letters, digits and ``!#$%&'*+/=?^_`{|}~-`` joined by single dots, and the part
after it is a domain with at least one dot and no empty label. Non-ASCII characters before the `@` are not accepted. A
domain written with national letters is accepted and stored in that form; a domain that the conversion to ASCII would
turn into another one (such as `faß.de`) is refused unless it is written in its ASCII form. An address that breaks a
rule is `400`, except in `login`, where it is the same as an unknown account (`401`).

Two addresses that differ only in case, in spaces at the ends or in the spelling of the domain are the same address.

### Passwords

8 to 256 characters, counted as above, and **not** trimmed: spaces belong to the password. The contract has the
same limits for a new password. A password that is checked against an existing one (`login`, `changePassword`
`currentPassword`, `deleteUser`) has no lower limit, only the upper one of 256.

### Identifiers

Identifiers are UUIDs written in the usual form, in either case. An identifier in the path, the query or the body that is
not one is treated as one that does not exist: `404`. The only exception is the `{id}` of `/users/{id}`, which must be
the signed-in user's own identifier, and anything else (also a malformed one) is `403`.

### Dates

`date` is `YYYY-MM-DD`, a day that exists (`2026-02-30`, `2026-2-3` and a date with a time are `400` at the contract).
The use case then requires the day to be from today up to six calendar months ahead, today being the day in
Europe/Warsaw; any other day is `400`. The range moves with the clock of the server, so only the server can decide it.

### Paging

`limit` is an integer from 1 to 100 (50 when left out), `offset` an integer from 0 to 100000 (0 when left out).
Anything else, including a decimal or text, is `400`. A page beyond the end of a list is empty, not an error. A list
that can grow answers with its entries (`friends`, `items`, `reservations` or `gifts`) and `page` (`total`, `limit`, `offset`); `total` is the length of the whole list.

### Enumerations

Values are exact and in capitals: `color` (`SAGE`, `PEACH`, `LAVENDER`, `BLUE`, `PINK`, `MINT`, `YELLOW`, `CORAL`),
`kind` (`WISH`, `SUGGESTION`), `status` of a list of reservations (`ALL`, `ACTIVE`, `EXPIRED`, `CANCELLED`). Any other
value is `400`.

### What a client can check itself

All the rules of the contract (stage 4), the lengths and characters of the texts, the form of an address, the length
of a password, the form of a date and paging. A form that checks them cannot meet a `400` of these kinds. It cannot
decide the range of a date (the clock of the server decides), whether an address is taken, and the amounts of
section 6. A `400` that a client with such a form still receives from `changePassword` or `deleteUser` without a `code`
is a rule that the form missed; with `code` `WRONG_PASSWORD` it is a wrong password.

### Where the contract and the use case differ

These differences are known and harmless; each is `400` on both sides.

- A text that is only spaces (a `name`) passes the contract and is refused by the use case as empty.
- A text of exactly the limit with a space at an end is refused by the contract, where the use case would trim it and
  accept it. A form should trim before it counts.
- An address that is not an address passes the contract (it has only a length) and is refused by the use case.
- A date outside the six months passes the contract (it has only a form) and is refused by the use case.

## 5. Errors

An error has the status below and a JSON body:

```json
{"error": "Conflict"}
```

`error` is the name of the HTTP status. It is **not** a message for the user: the client chooses its own words from the
status and the operation. The body never has a value that the user sent, a text of the database, a stack trace or a
detail of the server. The only other field is `code`, which exists for one case: a wrong password in `changePassword`
and `deleteUser` answers `400` with `{"error": "Bad Request", "code": "WRONG_PASSWORD"}`.

Headers of every response, errors included: `X-Request-Id` (section 2) and, on `429` and `503`, `Retry-After`, the
seconds to wait before the next try, in whole seconds, rounded up.

| Status | Meaning | What a client does |
|--------|---------|--------------------|
| `400` | The request breaks the contract or a rule of a value (section 4) | Fix the value. A form that checks the rules of section 4 meets it only for a wrong password |
| `401` | No valid login, or wrong credentials at sign-in | Discard the token and ask for the credentials again |
| `403` | The user is known and not allowed | Do not repeat; an action that the page offered by `capabilities` and that is refused with `403` is a bug of the client, apart from an account that is not verified |
| `404` | Not found, or not visible to the user, the two not told apart | Treat the resource as gone; reload the list that offered it |
| `405` | The method is not one of the path | A bug of the client |
| `409` | The request conflicts with the state of the data | Reload the data and show the case of the operation |
| `410` | A link has expired (`verifyEmail`, `resetPassword`) | Ask for a new link |
| `413` | The body is larger than 64 KiB | A bug of the client |
| `429` | Too many attempts | Wait `Retry-After` seconds; do not retry sooner |
| `500` | The server failed | Report with `X-Request-Id`; the details are only in the log |
| `503` | The server could not answer in time, because its database is busy | Wait `Retry-After` (5) seconds and try again; a second `503` in a row is worth a report |

Any other path under `/api` answers `404`, and a method that a path does not have `405`, with the same body.

Some causes share a status and the client cannot tell them apart; each operation lists them in its own table. A `404`
does not tell "does not exist" from "is not yours" on purpose, so that a client cannot ask whether an identifier
exists. A request of a signed-in user whose account was deleted while the request was served is `404` as well; the
contract does not declare it per operation.

What a client never sees: a failure to deliver a mail (the answer of the request is the same as when it succeeds),
and whether an address has an account (`resendVerification`, `requestPasswordReset` and `createFriendRequest` answer
the same for an address with and without one; `createFriendRequest` answers `409` for a person who is a friend already
or who invited the user, which the user knows anyway).

## 6. Limits

### Attempts: `429`

A limit counts attempts in a window that starts with the first of them; `Retry-After` is the time to its end. The keys
are the address of the client, the address of an email (written as in section 4) and the identifier of a user. The
counts are shared by all instances of the server.

| Limit | Operations | Attempts | Window | Key |
|-------|------------|----------|--------|-----|
| login by client | `login` | 100 | 15 minutes | client |
| login by client and email | `login` | 10 | 15 minutes | client and email |
| login by email | `login` | 100 | 1 hour | email |
| `<operation>` by client | `register`, `resendVerification`, `requestPasswordReset`, `createFriendRequest`, `resendFriendRequest` | 20 | 1 hour | client |
| `<operation>` by email | the same five | 3 | 1 hour | email |
| invitation by user | `createFriendRequest`, `resendFriendRequest` | 20 | 1 day | user |
| invitation by recipient | `createFriendRequest`, `resendFriendRequest` | 5 | 1 day | email |
| password change | `changePassword`, `deleteUser` | 5 | 15 minutes | user |
| writes | every `POST`, `PUT` and `DELETE` of a signed-in user | 120 | 1 minute | user |

The two mail limits count each of the five operations on its own (a mail asked for with `register` does not use up
the allowance of `requestPasswordReset`); the invitation limits are shared by `createFriendRequest` and
`resendFriendRequest`. The limit of writes is checked before the request reaches its operation; reading is not counted, and neither are the
operations that need no login, which have the limits above. A request that carries several limits counts them in the
order of the table and stops at the first that is exceeded; the ones after it are not counted. An attempt is counted
before the values of the request are looked at, so a refused value costs an attempt. When the store of the counts does not
answer, an attempt is let through: the limits are an aid against abuse, not a condition of the service.

### Amounts: `409`

Nobody can collect without end. A write that would pass one of these is `409`, and nothing is changed:

| What | Most |
|------|------|
| wishes on a list | 200 |
| suggestions on the list of one person (all authors together) | 100 |
| friends | 500 |
| invitations sent and not yet answered | 100 |
| live reservations of one person | 100 |

An accept that would give either side too many friends leaves the request in place, so it can be accepted when there is
room. A cancelled or expired reservation, a deleted wish, an answered invitation or an ended friendship makes room
again. Requests that arrive together cannot pass a limit.

## 7. Concepts

### Accounts

`register` creates an unverified account and mails the verification link; the account cannot sign in until the link is
used. An address that was never verified can be registered again: the new registration replaces the old account and its
links, so nobody keeps a password that was set before the owner confirmed the address. An address with a verified
account gets `409`; this shows that the address has an account, and it is accepted so that the web application can tell
the user what to do. An account that is still unverified after 7 days is deleted by a cleanup that runs every hour; the
same cleanup removes expired logins and links for all users. The verification and password reset mails carry no name,
since anybody can ask for them to be sent to any address.

`login` returns a token valid for 30 days and the user (`id`, `name`, `color`). There is no refresh: the web
application asks for the credentials again when a token has expired (`401`). `logout` ends the login of the token it is
called with and leaves the other logins of the user. A password that is right on an account that is not verified gets
`403`; a wrong password is `401` whether or not the address has an account.

A forgotten password is replaced through the link of `requestPasswordReset`. Using the link sets the new password, signs
the user out everywhere, confirms the address and voids the other reset links. `changePassword` asks for the current password, sets the new one,
signs the user out everywhere and voids pending reset links.

A signed-in user reads and changes only their own profile: any other id is `403`. The profile has a `name`, a `color`
and a `bio`, which friends see. The email address is not part of it and cannot be changed; friends see it in their own lists (friends, dashboard, owner of a wishlist).

`deleteUser` deletes the account in one step: the logins, the friendships, the invitations sent and those
addressed to the account's address, the wishlist, the suggestions the user made on other lists, the user's reservations
and the reservations on their list. Those on their list disappear from the lists of the people who made them, under
every filter. The gifts stay in the history of the other person, with an empty `otherPersonName`, and still count in
their `receivedCount` and `givenCount`. A gift between two deleted accounts is removed. A reservation that a third person
made of a suggestion of the deleted user stays with them, as the item is gone, and they may still cancel or confirm it.

### Friends and invitations

An invitation names the invited person by email address only.

- An address with an account sees the invitation among the received requests. An address without an account gets a mail
  with a link to the registration page, and the same request appears among the received ones once they sign up. Whoever
  invites cannot tell which of the two it was. An address that has an account but has not verified it is mailed too.
- Accepting makes the two friends and removes every request between them.
- A request that is not the user's to answer is reported as `404`, as if it did not exist.
- If the mail did not arrive, the sender asks for it again; it goes only to an address without an account, or with one
  that cannot be signed in to yet, at most once an hour, and it counts against the same limits as an invitation.

Ending a friendship works from either side, and the former friends can invite each other again. In the same step
it cancels the live reservations the two have on each other's lists (they show as `CANCELLED`, expired ones stay
`EXPIRED`) and deletes the suggestions they made on each other's lists. The gifts stay in both histories. A reservation
that a third person made of such a suggestion stays with them, as the item is gone, and they may still cancel or confirm
it.

### Wishlists

An item is a wish (`WISH`, on the author's own list) or a suggestion (`SUGGESTION`, on the list of a friend). A friend's
list shows wishes and suggestions, each with `reserved`, the owner's profile and the counts of confirmed gifts. A
suggestion is visible to every friend of the owner except the owner, and the owner's own list leaves suggestions out, so
nothing there can reveal what is planned for the owner. Only the author may edit or delete an item; anybody else,
including the owner of a suggestion, gets `404`. A suggestion with a live reservation cannot be edited or deleted
(`409`); a wish can, and its reservation stays with the person who made it.

### Reservations

A friend reserves a wish or a suggestion on the list of somebody they are friends with, with a handover date from today
up to six months ahead. An item has one live reservation at a time; attempts at one item are served one after another,
so only one succeeds and the rest get `409`. A reservation keeps the name and the description of its item, so
it survives the item being deleted. The owner never sees a reservation: it does not change their list in any way, and
friends see only `reserved`.

The status is derived from the handover date D and today, and it is not stored:

| Status | When | Live |
|--------|------|------|
| `ACTIVE` | until D, inclusive | yes |
| `PENDING` | from D+1 to D+3, the time to confirm | yes |
| `EXPIRED` | from D+4 | no |
| `CANCELLED` | cancelled, whatever the date | no |

The filter `ACTIVE` of `getReservations` includes `PENDING`. Only the person who reserved may change the date, cancel or
confirm; anybody else, including the owner of the item, gets `404`.

| Action | Allowed |
|--------|---------|
| change the date | while the reservation is live and its item exists |
| cancel | while the reservation is live |
| confirm | from D through D+3 |

A refused action is `409`. Confirming deletes the reservation in one step, so it leaves the list under every
filter, the item leaves the owner's wishlist, and a gift is recorded, dated the day of the confirmation. Of several equal
confirmations only one succeeds.

### Gifts and the dashboard

The gift history shows the gifts the signed-in user gave and received with the name of the other person as it is now;
the name is empty once that account is deleted, and the gift stays. A gift keeps the name and the description from the
reservation. The list of a friend carries the owner's `receivedCount` and `givenCount`, which also count gifts
exchanged with deleted accounts. The dashboard counts only wishes, never suggestions, so no count can give away what a
friend suggested to the person; `reservationCount` is the number of the user's live reservations (`ACTIVE` and
`PENDING`).

### Capabilities

A `capabilities` list says what the signed-in user may do with the thing it sits on. The web application shows an action
exactly when it is in the list, and does not guess from other fields. A capability is a statement about now: the server
checks the rule again when the action arrives, and the state may have changed in between (`409` or `404`).

| Capability | Sits on | Present |
|------------|---------|---------|
| `CAN_REMOVE` | a friend of `getFriends` | always |
| `CAN_INVITE` | the answer of `getFriendRequests` | always |
| `CAN_ACCEPT`, `CAN_DECLINE` | a received request | always (an accept may still be `409` when a list of friends is full) |
| `CAN_CANCEL` | a sent request | always |
| `CAN_ADD_WISH` | the answer of `getMyWishlist` | always |
| `CAN_EDIT`, `CAN_DELETE` | an item of `getMyWishlist` | always |
| `CAN_SUGGEST` | the answer of `getWishlist` | always |
| `CAN_EDIT`, `CAN_DELETE` | an item of `getWishlist` | the user is its author and it is not reserved |
| `CAN_RESERVE` | an item of `getWishlist` | it is not reserved |
| `CAN_CANCEL` | a reservation | it is live |
| `CAN_CHANGE_DATE` | a reservation | it is live and its item exists |
| `CAN_CONFIRM` | a reservation | it is live and today is D or later |

### Order of the lists

| List | Order |
|------|-------|
| `getFriends` | by name in the order of Polish, then by id |
| `getFriendRequests`, `sent` | newest first; all of them (there are at most 100) |
| `getFriendRequests`, `received` | newest first, one page at a time |
| `getMyWishlist` | oldest first |
| `getWishlist` | oldest first |
| `getReservations` | by handover date, then by the time it was made |
| `getGifts` | newest first, by the date of the gift |

Every list takes `limit` and `offset` except `sent` of `getFriendRequests` and the friends of `getDashboard`.

## 8. Operations

Each section lists the request, what the operation does, the checks in the order they are made and the errors with
their causes. A `400` of the contract (section 4) is not repeated in every table.

### Authentication

#### `login`

`POST /api/auth/login`, no login needed.

**Request:** `email` (string, at most 254 characters), `password` (string, at most 256 characters); both required.
**Answer:** `200` with `token` and `user` (`id`, `name`, `color`).

**What it does:** checks the credentials and makes a login token valid for 30 days. Other tokens of the user stay valid.
The time of the answer does not depend on whether the address has an account.

**Checks, in order:**

1. The limits of sign-in, counted in one step: 100 per 15 minutes per client, 10 per 15 minutes per client and
   address, 100 per hour per address (`429`).
2. The address is normalised; one that is not valid is treated as an address without an account.
3. The password is compared with the one of the account. An address without an account, a wrong password and an
   invalid address are all `401`.
4. An account that is not verified is `403`, only after the right password.
5. The token is stored; when the password was changed in the meantime, the sign-in is refused with `401`.

| Status | Cause |
|--------|-------|
| `400` | a field is missing or too long (section 4) |
| `401` | the address is invalid or has no account, or the password is wrong; the three are not told apart; or the password was changed while the user signed in |
| `403` | the password is right and the address is not verified; the web application should offer to send the link again (`resendVerification`) |
| `429` | one of the limits above |

**Statuses:** 200, 400, 401, 403, 413, 429, 500, 503

#### `logout`

`POST /api/auth/logout`, signed in. No body. **Answer:** `204`.

**What it does:** ends the login of the token the request carries. Other logins of the user stay valid. The same token
used again is `401`.

| Status | Cause |
|--------|-------|
| `401` | no token, or the token is unknown or expired |
| `429` | more than 120 changes a minute by this user |

**Statuses:** 204, 401, 429, 500, 503

#### `register`

`POST /api/auth/register`, no login needed.

**Request:** `name` (required text, at most 100), `email` (at most 254, a valid address), `password` (8 to 256
characters); all required. **Answer:** `201`, no body.

**What it does:** creates an unverified account with a colour chosen at random, and mails the verification link
(`<app>/verify-email?token=…`, valid 24 hours). The account cannot sign in until the link is used. An address that
was never verified is registered again: the old account and its links are replaced. An unverified account is deleted
after 7 days.

**Checks, in order:**

1. The mail limits of `register`: 20 an hour per client, 3 an hour per address (`429`).
2. `name`, then `email`, then `password` (`400`).
3. An address of a verified account is `409`.

| Status | Cause |
|--------|-------|
| `400` | a field is missing or breaks the rules of section 4 |
| `409` | the address belongs to a verified account; the web application can tell the user to sign in or to reset the password |
| `429` | the mail limits |

**Statuses:** 201, 400, 409, 413, 429, 500, 503

#### `verifyEmail`

`POST /api/auth/verify-email`, no login needed.

**Request:** `token` (string). **Answer:** `204`.

**What it does:** marks the address verified and removes all the verification links of the account, so a link works
once. The user can sign in afterwards. There is no limit of attempts: a token is long and random.

**Checks, in order:** the token is looked up (`404` when unknown or used already), then its time (`410` when expired).

| Status | Cause |
|--------|-------|
| `400` | the body is not an object with a string `token` |
| `404` | the token is unknown, or was used already |
| `410` | the token has expired; the web application should offer `resendVerification` |

**Statuses:** 204, 400, 404, 410, 413, 500, 503

#### `resendVerification`

`POST /api/auth/resend-verification`, no login needed.

**Request:** `email` (string, at most 254). **Answer:** `204`, whether or not the address has an account.

**What it does:** mails a new verification link when the address has an account that is not verified; for an unknown
address and for a verified one it sends nothing. Links made earlier stay valid until they expire.

**Checks, in order:**

1. The mail limits of `resendVerification`: 20 an hour per client, 3 an hour per address (`429`).
2. The address is normalised (`400` when it is not a valid address).

| Status | Cause |
|--------|-------|
| `400` | `email` is missing, too long, or not a valid address |
| `429` | the mail limits; the attempt is counted before the address is checked |

**Statuses:** 204, 400, 413, 429, 500, 503

#### `requestPasswordReset`

`POST /api/auth/forgot-password`, no login needed.

**Request:** `email` (string, at most 254). **Answer:** `204`, whether or not the address has an account.

**What it does:** mails a link to `<app>/reset-password?token=…` when the address has an account (verified or not),
valid 1 hour and usable once. Links made earlier stay valid until they expire or are used.

**Checks, in order:** as `resendVerification`, with the mail limits of `requestPasswordReset`.

| Status | Cause |
|--------|-------|
| `400` | `email` is missing, too long, or not a valid address |
| `429` | the mail limits; the attempt is counted before the address is checked |

**Statuses:** 204, 400, 413, 429, 500, 503

#### `resetPassword`

`POST /api/auth/reset-password`, no login needed.

**Request:** `token` (string), `password` (8 to 256 characters). **Answer:** `204`.

**What it does:** sets the new password, ends all the logins of the user, confirms the address (an account that was not
verified becomes verified), uses up the link and voids the other reset links of the user. The web application sends the user to sign in.

**Checks, in order:**

1. `password` (`400`), before the token is looked at.
2. The token is looked up (`404` when unknown), then its time (`410` when expired).
3. The password is set only if the token is still valid at that moment; when somebody used it in the meantime the
   answer is `404`.

| Status | Cause |
|--------|-------|
| `400` | the body breaks the contract, or the new password has fewer than 8 or more than 256 characters |
| `404` | the token is unknown, or was used already |
| `410` | the token has expired; the web application should offer `requestPasswordReset` |

**Statuses:** 204, 400, 404, 410, 413, 500, 503

### Profile

`{id}` in the path of these operations must be the identifier of the signed-in user (the `id` of `login`), in either
case; any other value, also one that is not an identifier, is `403`.

#### `getUser`

`GET /api/users/{id}`, signed in. **Answer:** `200` with `id`, `name`, `color`, `bio`.

**What it does:** returns the profile of the signed-in user.

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `403` | `{id}` is not the user's own |

**Statuses:** 200, 401, 403, 500, 503

#### `updateUser`

`PUT /api/users/{id}`, signed in.

**Request:** `name` (required text, 1 to 100), `color` (enumeration), `bio` (optional text, at most 200, may be empty);
all three required. **Answer:** `204`.

**What it does:** replaces the profile. The email address cannot be changed.

**Checks, in order:** the limit of writes (`429`), the contract (`400`), `{id}` (`403`), `name`, then `bio` (`400`).

| Status | Cause |
|--------|-------|
| `400` | a field is missing, a colour is not listed, or a text breaks the rules of section 4 |
| `401` | no valid token |
| `403` | `{id}` is not the user's own |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 400, 401, 403, 413, 429, 500, 503

#### `deleteUser`

`DELETE /api/users/{id}`, signed in.

**Request:** `password` (string, at most 256), the password of the account. **Answer:** `204`.

**What it does:** deletes the account of the signed-in user in one step, with everything that belongs to it:
logins, friendships, invitations sent and those addressed to its address, the wishlist, the suggestions made on other
lists, its reservations and the reservations on its list. The gifts stay in the history of the other person with an
empty `otherPersonName` (section 7, Accounts). The web application signs the user out.

**Checks, in order:**

1. The limit of writes (`429`), then the limit of password changes: 5 per 15 minutes per user, shared with
   `changePassword`, counted before anything else is checked.
2. `{id}` is the user's own (`403`).
3. The password is checked and the account deleted; a wrong password, or an account that changed while it was checked,
   is `400` with `code` `WRONG_PASSWORD`.

| Status | Cause |
|--------|-------|
| `400` | `password` is missing or too long; or the password is wrong (then the body has `"code":"WRONG_PASSWORD"`) |
| `401` | no valid token |
| `403` | `{id}` is not the user's own |
| `429` | the limit of writes or of password changes |

**Statuses:** 204, 400, 401, 403, 413, 429, 500, 503

#### `changePassword`

`PUT /api/users/{id}/password`, signed in.

**Request:** `currentPassword` (string, at most 256), `newPassword` (8 to 256 characters); both required.
**Answer:** `204`.

**What it does:** sets the new password after checking the current one, ends **all** the logins of the user, the one
of this request included, and voids pending reset links. The web application signs the user in again with the new
password.

**Checks, in order:**

1. The limit of writes (`429`), then the limit of password changes, counted before anything else is checked (as in
   `deleteUser`).
2. `{id}` is the user's own (`403`).
3. `newPassword` has 8 to 256 characters (`400`, no `code`).
4. The current password is checked and the new one stored; a wrong current password, or a password changed while it
   was checked, is `400` with `code` `WRONG_PASSWORD`.

| Status | Cause |
|--------|-------|
| `400` | a field is missing or too long, or `newPassword` is too short (no `code`); or the current password is wrong (`"code":"WRONG_PASSWORD"`) |
| `401` | no valid token |
| `403` | `{id}` is not the user's own |
| `429` | the limit of writes or of password changes |

**Statuses:** 204, 400, 401, 403, 413, 429, 500, 503

### Friends

#### `getFriends`

`GET /api/friends`, signed in. **Query:** `limit`, `offset` (section 4, Paging). **Answer:** `200` with `friends` (each
a friend: `id`, `name`, `email`, `color`, `bio`, `capabilities`) and `page`.

**What it does:** lists the friends of the user by name in the order of Polish, then by identifier. Every friend has
`CAN_REMOVE`.

| Status | Cause |
|--------|-------|
| `400` | `limit` or `offset` is not an integer in its range |
| `401` | no valid token |

**Statuses:** 200, 400, 401, 500, 503

#### `removeFriend`

`DELETE /api/friends/{userId}`, signed in. **Answer:** `204`.

**What it does:** ends the friendship, from either side. In one step it cancels the live reservations the two
have on each other's lists (they show as `CANCELLED`; expired ones stay `EXPIRED`) and deletes the suggestions they
made on each other's lists. Gifts stay in both histories. The former friends can invite each other again.

**Checks, in order:** the limit of writes (`429`), then `{userId}` and the friendship (`404`).

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | `{userId}` is not an identifier, or is not a friend of the user |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 401, 404, 429, 500, 503

#### `getFriendRequests`

`GET /api/friends/requests`, signed in. **Query:** `limit`, `offset`, which page the **received** requests only.
**Answer:** `200` with `sent`, `received` (a page, with `page`) and `capabilities`.

**What it does:** `sent` lists all the requests the user sent and that wait for an answer (at most 100), newest first.
`received` lists the requests addressed to the user's email address, newest first, one page at a time. A request sent to
an address before its owner registered appears here once the account exists. The answer has `CAN_INVITE`; a received
request has `CAN_ACCEPT` and `CAN_DECLINE`; a sent one has `CAN_CANCEL`.

| Status | Cause |
|--------|-------|
| `400` | `limit` or `offset` is not an integer in its range |
| `401` | no valid token |

**Statuses:** 200, 400, 401, 500, 503

#### `createFriendRequest`

`POST /api/friends/requests`, signed in. **Request:** `email` (string, at most 254). **Answer:** `201`, no body.

**What it does:** invites the person who owns the address. A person with a verified account sees the request among the
received ones and is not mailed. An address without an account, and an account that is not verified, get a mail with the
name of the inviter and a link to `<app>/register`. The answer is the same in both cases.

**Checks, in order:**

1. The limit of writes (`429`), then the mail limits of `createFriendRequest` (20 an hour per client, 3 an hour per
   address) and the invitation limits (20 a day per user, 5 a day per address, shared with `resendFriendRequest`), counted in one step, before the address
   is looked at; a refused invitation costs an attempt (`429`).
2. `email` is a valid address (`400`).
3. The address is the user's own (`409`).
4. If the address has an account: the person is a friend already (`409`), or has invited the user (`409`).
5. The request is stored: the same address invited already (`409`), or 100 requests wait for an answer (`409`).

| Status | Cause |
|--------|-------|
| `400` | `email` is missing, too long, or not a valid address |
| `401` | no valid token |
| `409` | the address is the user's own; the person is a friend already; the person has invited the user (the user should accept that request); the address is invited already; 100 invitations are waiting |
| `429` | the limit of writes, the mail limits or the invitation limits |

**Statuses:** 201, 400, 401, 409, 413, 429, 500, 503

#### `acceptFriendRequest`

`PUT /api/friends/requests/{id}`, signed in. **Answer:** `204`.

**What it does:** makes the sender and the user friends and removes every request between the two. Only a request
addressed to the user's email address can be accepted.

**Checks, in order:** the limit of writes (`429`), then `{id}` and the recipient (`404`), then the number of friends of
both (`409`).

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | `{id}` is not an identifier, or is not a request addressed to the user (also one that was answered or deleted meanwhile) |
| `409` | one of the two has 500 friends; the request stays and can be accepted when there is room |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 401, 404, 409, 429, 500, 503

#### `deleteFriendRequest`

`DELETE /api/friends/requests/{id}`, signed in. **Answer:** `204`.

**What it does:** the sender cancels a request, or the recipient declines it. Nothing is mailed.

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | `{id}` is not an identifier, or is not a request the user sent or received, or it was deleted meanwhile |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 401, 404, 429, 500, 503

#### `resendFriendRequest`

`POST /api/friends/requests/{id}/resend`, signed in. No body. **Answer:** `204`.

**What it does:** mails the invitation again, to an address without an account or with one that is not verified; for a
verified account nothing is mailed and the answer is the same. The time of the last mailing is renewed.

**Checks, in order:**

1. The limit of writes (`429`).
2. `{id}` is a request the user sent (`404`).
3. The last mailing was less than an hour ago (`409`).
4. The mail limits of `resendFriendRequest` (its own counters) and the invitation limits, which `createFriendRequest`
   shares (`429`).
5. The time is renewed; if somebody did it first, `409`, and if the request is gone, `404`.

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | `{id}` is not an identifier, or not a request sent by the user, or it was deleted meanwhile |
| `409` | the invitation was mailed less than an hour ago |
| `429` | the limit of writes, the mail limits or the invitation limits |

**Statuses:** 204, 401, 404, 409, 429, 500, 503

### Wishlists

An item has `id`, `name`, `description`, `kind` and `capabilities`. Texts are as in section 4 (name 1 to 100, description
0 to 500).

#### `getMyWishlist`

`GET /api/wishlist-items/mine`, signed in. **Query:** `limit`, `offset`. **Answer:** `200` with `items`, `page` and
`capabilities`.

**What it does:** lists the user's own wishes, oldest first. Suggestions from friends are left out, and an item carries
no sign of a reservation, so nothing reveals what is planned for the user. Every item has `CAN_EDIT` and `CAN_DELETE`;
the answer has `CAN_ADD_WISH`.

| Status | Cause |
|--------|-------|
| `400` | `limit` or `offset` is not an integer in its range |
| `401` | no valid token |

**Statuses:** 200, 400, 401, 500, 503

#### `getWishlist`

`GET /api/wishlist-items`, signed in. **Query:** `userId` (required), `limit`, `offset`. **Answer:** `200` with
`owner` (`name`, `email`, `color`, `bio`, `receivedCount`, `givenCount`), `items` (each with `reserved`), `page` and
`capabilities`.

**What it does:** shows the list of a friend: wishes and suggestions, oldest first. `reserved` says whether the item has
a live reservation, and not by whom. A suggestion is visible to every friend of the owner except the owner. The counts
are the owner's confirmed gifts. An item has `CAN_RESERVE` while it is not reserved, and `CAN_EDIT` and `CAN_DELETE`
when the user is its author and it is not reserved; the answer has `CAN_SUGGEST`.

**Checks, in order:** `userId` is an identifier (`404`), is not the user's own (`403`), is a friend (`404`).

| Status | Cause |
|--------|-------|
| `400` | `userId` is missing, or `limit` or `offset` is out of range |
| `401` | no valid token |
| `403` | `userId` is the user's own identifier; the own list is read with `getMyWishlist` |
| `404` | `userId` is not an identifier, or the person does not exist, or is not a friend; the cases are not told apart |

**Statuses:** 200, 400, 401, 403, 404, 500, 503

#### `createWishlistItem`

`POST /api/wishlist-items`, signed in.

**Request:** `userId` (the owner of the list), `name`, `description` (may be empty), `kind` (`WISH` or `SUGGESTION`); all
required. **Answer:** `201`, no body.

**What it does:** a `WISH` is added to the user's own list. A `SUGGESTION` is added to the list of a friend, and the
owner never sees it. The user is the author, and so the only one who may edit or delete it.

**Checks, in order:**

1. The limit of writes (`429`).
2. `userId` is an identifier (`404`).
3. `name`, then `description` (`400`).
4. A wish for another person, or a suggestion for oneself (`403`).
5. The owner is a friend (`404`), and the list has room: 200 wishes, or 100 suggestions from all authors (`409`).

| Status | Cause |
|--------|-------|
| `400` | a field is missing, `kind` is not listed, or a text breaks the rules of section 4 |
| `401` | no valid token |
| `403` | a `WISH` for somebody else, or a `SUGGESTION` for oneself |
| `404` | `userId` is not an identifier, or the person does not exist, or is not a friend |
| `409` | the list is full |
| `429` | more than 120 changes a minute |

**Statuses:** 201, 400, 401, 403, 404, 409, 413, 429, 500, 503

#### `updateWishlistItem`

`PUT /api/wishlist-items/{itemId}`, signed in. **Request:** `name`, `description`; both required. **Answer:** `204`.

**What it does:** replaces the name and the description. Only the author may do it, for a wish and for a suggestion.
A wish with a live reservation can be changed; the reservation keeps the name it had.

**Checks, in order:** the limit of writes (`429`), `{itemId}` is an item the user added (`404`), `name` and
`description` (`400`), the suggestion is not reserved (`409`).

| Status | Cause |
|--------|-------|
| `400` | a field is missing or a text breaks the rules of section 4 |
| `401` | no valid token |
| `404` | `{itemId}` is not an identifier, or the item does not exist or was added by somebody else (also when the user is the owner of a suggestion), or it was deleted meanwhile |
| `409` | the item is a suggestion with a live reservation |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 400, 401, 404, 409, 413, 429, 500, 503

#### `deleteWishlistItem`

`DELETE /api/wishlist-items/{itemId}`, signed in. **Answer:** `204`.

**What it does:** deletes the item; only its author may. Reservations of a wish stay with the people who made them, with
the name and the description of the item.

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | `{itemId}` is not an identifier, or the item does not exist or was added by somebody else, or it was deleted meanwhile |
| `409` | the item is a suggestion with a live reservation |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 401, 404, 409, 429, 500, 503

### Reservations

A reservation has `id`, `wishlistItemId`, `name`, `description` (copied from the item when it was made), `date`,
`status`, `capabilities` and `recipient` (`name`, `color`). The statuses are in section 7, Reservations. In the paths below `{itemId}` is the item and
`{reservationId}` the reservation; a reservation that does not belong to the item in the path is not found. A
reservation outlives its item, so these operations work after the item was deleted (apart from the change of the date).

#### `reserveWishlistItem`

`POST /api/wishlist-items/{itemId}/reservations`, signed in. **Request:** `date` (`YYYY-MM-DD`, required).
**Answer:** `204`.

**What it does:** the user reserves an item on the list of a friend for a handover day from today up to six months
ahead (Europe/Warsaw). An item has one live reservation at a time, and attempts at the same item are served one after
another, so only one wins. The owner is not told, and their list does not change.

**Checks, in order:**

1. The limit of writes (`429`).
2. The item exists and is not on the user's own list (`404`).
3. `date` is a day in the range (`400`).
4. The owner is a friend (`404`), the item has no live reservation (`409`), the user has fewer than 100 live
   reservations (`409`).

| Status | Cause |
|--------|-------|
| `400` | `date` is missing or not `YYYY-MM-DD`, or is a day in the past or more than six months ahead |
| `401` | no valid token |
| `404` | `{itemId}` is not an identifier, or the item does not exist, is on the user's own list, or belongs to somebody who is not a friend; or it was deleted meanwhile |
| `409` | the item has a live reservation (of the user or of somebody else, not told apart); the user has 100 live reservations |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 400, 401, 404, 409, 413, 429, 500, 503

#### `updateWishlistReservationDate`

`PUT /api/wishlist-items/{itemId}/reservations/{reservationId}`, signed in. **Request:** `date` (required).
**Answer:** `204`.

**What it does:** moves the handover day of the user's own live reservation, within the same range as when making it.

**Checks, in order:** the limit of writes (`429`), the reservation is the user's and belongs to the item (`404`), `date`
(`400`), the reservation is live and its item exists (`409`).

| Status | Cause |
|--------|-------|
| `400` | `date` is missing, not `YYYY-MM-DD`, or outside the range |
| `401` | no valid token |
| `404` | an identifier is malformed, or the reservation does not exist, is not the user's (also for the owner of the item), or does not belong to the item |
| `409` | the reservation is cancelled or expired, or its item was deleted; the answer does not tell which; `CAN_CHANGE_DATE` is absent in these cases |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 400, 401, 404, 409, 413, 429, 500, 503

#### `cancelWishlistReservation`

`DELETE /api/wishlist-items/{itemId}/reservations/{reservationId}`, signed in. **Answer:** `204`.

**What it does:** cancels the user's own live reservation. It shows as `CANCELLED` in `getReservations`, and the item
can be reserved again.

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | as in `updateWishlistReservationDate` |
| `409` | the reservation is cancelled or expired already |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 401, 404, 409, 429, 500, 503

#### `confirmWishlistReservation`

`PUT /api/wishlist-items/{itemId}/reservations/{reservationId}/confirm`, signed in. No body. **Answer:** `204`.

**What it does:** the user says that the gift was handed over. In one step the reservation is deleted (it leaves
`getReservations` under every filter), the item leaves the owner's wishlist, and a gift is recorded, dated the day of
the confirmation, in the history of both people. Of several equal confirmations only one succeeds.

**Checks, in order:** the limit of writes (`429`), the reservation is the user's and belongs to the item (`404`), today
is from the handover day D through D+3 and the reservation is live (`409`).

| Status | Cause |
|--------|-------|
| `401` | no valid token |
| `404` | as in `updateWishlistReservationDate`; also a reservation confirmed or deleted meanwhile |
| `409` | before the handover day, after D+3, or cancelled |
| `429` | more than 120 changes a minute |

**Statuses:** 204, 401, 404, 409, 429, 500, 503

#### `getReservations`

`GET /api/reservations`, signed in. **Query:** `status` (`ALL`, `ACTIVE`, `EXPIRED` or `CANCELLED`, required),
`limit`, `offset`. **Answer:** `200` with `reservations` and `page`.

**What it does:** lists the reservations the user made, by handover day, then by the time they were made. `ACTIVE`
includes `PENDING`. Each reservation shows the name and the colour of the person it is for (`recipient`), as they are now, the status, and
the capabilities `CAN_CANCEL`, `CAN_CHANGE_DATE` and `CAN_CONFIRM` as in section 7, Capabilities.

| Status | Cause |
|--------|-------|
| `400` | `status` is missing or not listed, or `limit` or `offset` is out of range |
| `401` | no valid token |

**Statuses:** 200, 400, 401, 500, 503

### Gifts and the dashboard

#### `getGifts`

`GET /api/gifts`, signed in. **Query:** `limit`, `offset`. **Answer:** `200` with `gifts` and `page`.

**What it does:** lists the gifts the user gave and received, newest first. Each has the name and the description from
the reservation, the date, the direction, and `otherPersonName` as it is now: empty once that account is deleted.

| Status | Cause |
|--------|-------|
| `400` | `limit` or `offset` is out of range |
| `401` | no valid token |

**Statuses:** 200, 400, 401, 500, 503

#### `getDashboard`

`GET /api/dashboard`, signed in. **Answer:** `200` with `friends` (each with `email` and `wishCount`), `wishlistCount` and
`reservationCount`.

**What it does:** summarises the user's account in one call. Only wishes are counted, never suggestions, so no count
reveals what a friend suggested to the person. `reservationCount` is the number of the user's live reservations. The
friends are listed by name, as in `getFriends`, and are not paged.

| Status | Cause |
|--------|-------|
| `401` | no valid token |

**Statuses:** 200, 401, 500, 503

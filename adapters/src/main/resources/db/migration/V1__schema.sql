COMMENT ON SCHEMA public IS 'Gifter';

CREATE TABLE users (
  id            uuid PRIMARY KEY,
  email         text        NOT NULL UNIQUE,
  name          text        NOT NULL,
  password_hash text        NOT NULL,
  color         text        NOT NULL,
  verified      boolean     NOT NULL,
  created_at    timestamptz NOT NULL,
  bio           text        NOT NULL DEFAULT ''
);

CREATE INDEX users_unverified_created_at ON users (created_at) WHERE NOT verified;

CREATE TABLE email_tokens (
  token_hash text PRIMARY KEY,
  user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  purpose    text        NOT NULL,
  expires_at timestamptz NOT NULL
);

CREATE INDEX email_tokens_user_id ON email_tokens (user_id);
CREATE INDEX email_tokens_expires_at ON email_tokens (expires_at);

CREATE TABLE access_tokens (
  token_hash text PRIMARY KEY,
  user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  expires_at timestamptz NOT NULL
);

CREATE INDEX access_tokens_user_id ON access_tokens (user_id);
CREATE INDEX access_tokens_expires_at ON access_tokens (expires_at);

CREATE TABLE friend_requests (
  id              uuid PRIMARY KEY,
  sender_id       uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  recipient_email text        NOT NULL,
  created_at      timestamptz NOT NULL,
  last_sent_at    timestamptz NOT NULL,
  UNIQUE (sender_id, recipient_email)
);

CREATE INDEX friend_requests_recipient_email ON friend_requests (recipient_email);

CREATE TABLE friendships (
  user_low   uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  user_high  uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL,
  PRIMARY KEY (user_low, user_high),
  CHECK (user_low < user_high)
);

CREATE INDEX friendships_user_high ON friendships (user_high);

CREATE TABLE wishlist_items (
  id          uuid         PRIMARY KEY,
  owner_id    uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  author_id   uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  name        text         NOT NULL,
  description text         NOT NULL,
  kind        text         NOT NULL CHECK (kind IN ('WISH', 'SUGGESTION')),
  created_at  timestamptz  NOT NULL,
  CHECK ((kind = 'WISH') = (owner_id = author_id))
);

CREATE INDEX wishlist_items_owner ON wishlist_items (owner_id, created_at);
CREATE INDEX wishlist_items_author ON wishlist_items (author_id);

CREATE TABLE reservations (
  id            uuid        PRIMARY KEY,
  item_id       uuid        NOT NULL,
  reserver_id   uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  recipient_id  uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
  name          text        NOT NULL,
  description   text        NOT NULL,
  handover_date date        NOT NULL,
  created_at    timestamptz NOT NULL,
  cancelled_at  timestamptz
);

CREATE INDEX reservations_item ON reservations (item_id);
CREATE INDEX reservations_reserver ON reservations (reserver_id);
CREATE INDEX reservations_recipient ON reservations (recipient_id);

CREATE TABLE gifts (
  id          uuid        PRIMARY KEY,
  giver_id    uuid        REFERENCES users (id) ON DELETE SET NULL,
  receiver_id uuid        REFERENCES users (id) ON DELETE SET NULL,
  name        text        NOT NULL,
  description text        NOT NULL,
  gift_date   date        NOT NULL,
  created_at  timestamptz NOT NULL
);

CREATE INDEX gifts_giver ON gifts (giver_id);
CREATE INDEX gifts_receiver ON gifts (receiver_id);

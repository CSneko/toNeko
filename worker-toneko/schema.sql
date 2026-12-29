CREATE TABLE IF NOT EXISTS mail_letters (
  id              TEXT PRIMARY KEY,
  sender_hash     TEXT NOT NULL,
  sender_display  TEXT NOT NULL,
  title           TEXT NOT NULL,
  body            TEXT NOT NULL,
  lang            TEXT NOT NULL,
  postmark        TEXT NOT NULL,
  max_recipients  INTEGER NOT NULL CHECK(max_recipients BETWEEN 1 AND 5),
  remaining_count INTEGER NOT NULL CHECK(remaining_count >= 0),
  status          TEXT NOT NULL DEFAULT 'active', -- 'active' | 'completed' | 'hidden'
  content_hash    TEXT NOT NULL,
  created_at      INTEGER NOT NULL,
  completed_at    INTEGER
);

CREATE TABLE IF NOT EXISTS mail_deliveries (
  letter_id       TEXT NOT NULL,
  recipient_hash  TEXT NOT NULL,
  delivered_at    INTEGER NOT NULL,
  PRIMARY KEY (letter_id, recipient_hash)
);

CREATE TABLE IF NOT EXISTS mail_rate_limits (
  bucket_key      TEXT NOT NULL,
  window_key      TEXT NOT NULL,
  count           INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (bucket_key, window_key)
);

-- Partial index: completed archive letters never slow down active pool pulls
CREATE INDEX IF NOT EXISTS idx_mail_active_pool
  ON mail_letters (lang, created_at)
  WHERE status = 'active' AND remaining_count > 0;

CREATE INDEX IF NOT EXISTS idx_mail_sender_time
  ON mail_letters (sender_hash, created_at);

CREATE INDEX IF NOT EXISTS idx_mail_content_hash
  ON mail_letters (content_hash, created_at);

CREATE TABLE notifications (
  id             UUID PRIMARY KEY,
  recipient_user VARCHAR(120),
  recipient_role VARCHAR(60),
  type           VARCHAR(60)  NOT NULL,
  severity       VARCHAR(12)  NOT NULL,
  title          VARCHAR(200) NOT NULL,
  body           VARCHAR(1000),
  link           VARCHAR(300),
  source         VARCHAR(60)  NOT NULL,
  dedup_key      VARCHAR(200),
  created_at     BIGINT       NOT NULL
);
CREATE INDEX idx_notif_dedup ON notifications(dedup_key);
CREATE INDEX idx_notif_user ON notifications(recipient_user, created_at);
CREATE INDEX idx_notif_role ON notifications(recipient_role, created_at);
CREATE TABLE notification_reads (
  notification_id UUID NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
  username        VARCHAR(120) NOT NULL,
  read_at         BIGINT NOT NULL,
  PRIMARY KEY (notification_id, username)
);
CREATE TABLE notification_prefs (
  username VARCHAR(120) NOT NULL,
  type     VARCHAR(60)  NOT NULL,
  muted    BOOLEAN NOT NULL,
  PRIMARY KEY (username, type)
);

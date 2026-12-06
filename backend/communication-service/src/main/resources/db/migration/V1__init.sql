CREATE TABLE directory_users (
  username     VARCHAR(120) PRIMARY KEY,
  display_name VARCHAR(160),
  roles        VARCHAR(400),
  last_seen    BIGINT NOT NULL
);
CREATE TABLE channels (
  id         UUID PRIMARY KEY,
  kind       VARCHAR(10) NOT NULL,
  name       VARCHAR(100) NOT NULL,
  topic      VARCHAR(300),
  direct_key VARCHAR(260) UNIQUE,
  created_by VARCHAR(120) NOT NULL,
  created_at BIGINT NOT NULL,
  archived   BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE TABLE channel_members (
  channel_id UUID NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
  username   VARCHAR(120) NOT NULL,
  member_role VARCHAR(10) NOT NULL DEFAULT 'MEMBER',
  last_read_at BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (channel_id, username)
);
CREATE TABLE messages (
  id         UUID PRIMARY KEY,
  channel_id UUID NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
  author     VARCHAR(120) NOT NULL,
  body       VARCHAR(4000) NOT NULL,
  created_at BIGINT NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_messages_channel ON messages(channel_id, created_at);
CREATE TABLE boards (
  id          UUID PRIMARY KEY,
  name        VARCHAR(100) NOT NULL UNIQUE,
  description VARCHAR(500),
  created_by  VARCHAR(120) NOT NULL,
  created_at  BIGINT NOT NULL
);
CREATE TABLE sprints (
  id         UUID PRIMARY KEY,
  board_id   UUID NOT NULL REFERENCES boards(id) ON DELETE CASCADE,
  name       VARCHAR(100) NOT NULL,
  goal       VARCHAR(300),
  start_date VARCHAR(10) NOT NULL,
  end_date   VARCHAR(10) NOT NULL,
  status     VARCHAR(10) NOT NULL,
  created_at BIGINT NOT NULL
);
CREATE TABLE tasks (
  id          UUID PRIMARY KEY,
  board_id    UUID NOT NULL REFERENCES boards(id) ON DELETE CASCADE,
  sprint_id   UUID REFERENCES sprints(id) ON DELETE SET NULL,
  title       VARCHAR(200) NOT NULL,
  description VARCHAR(2000),
  status      VARCHAR(10) NOT NULL,
  priority    VARCHAR(10) NOT NULL,
  points      INTEGER NOT NULL DEFAULT 0,
  assignee    VARCHAR(120),
  reporter    VARCHAR(120) NOT NULL,
  due_date    VARCHAR(10),
  ref_type    VARCHAR(30),
  ref_id      VARCHAR(60),
  ref_label   VARCHAR(120),
  created_at  BIGINT NOT NULL,
  updated_at  BIGINT NOT NULL,
  completed_at BIGINT
);
CREATE INDEX idx_tasks_board ON tasks(board_id, status);
CREATE INDEX idx_tasks_assignee ON tasks(assignee);
CREATE TABLE task_comments (
  id         UUID PRIMARY KEY,
  task_id    UUID NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
  author     VARCHAR(120) NOT NULL,
  body       VARCHAR(2000) NOT NULL,
  created_at BIGINT NOT NULL
);
CREATE TABLE plan_events (
  id          UUID PRIMARY KEY,
  kind        VARCHAR(20) NOT NULL,
  title       VARCHAR(200) NOT NULL,
  description VARCHAR(1000),
  start_at    BIGINT NOT NULL,
  end_at      BIGINT NOT NULL,
  location    VARCHAR(120),
  created_by  VARCHAR(120) NOT NULL,
  ref_type    VARCHAR(30),
  ref_id      VARCHAR(60),
  created_at  BIGINT NOT NULL
);
CREATE INDEX idx_plan_ref ON plan_events(ref_type, ref_id);
CREATE INDEX idx_plan_start ON plan_events(start_at);
CREATE TABLE plan_attendees (
  event_id UUID NOT NULL REFERENCES plan_events(id) ON DELETE CASCADE,
  username VARCHAR(120) NOT NULL,
  PRIMARY KEY (event_id, username)
);

CREATE TABLE users (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  is_demo       BOOLEAN NOT NULL DEFAULT FALSE,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE folders (
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  owner_id   BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  parent_id  BIGINT REFERENCES folders(id) ON DELETE CASCADE,
  name       TEXT NOT NULL,
  UNIQUE NULLS NOT DISTINCT (owner_id, parent_id, name)
);

CREATE TABLE files (
  id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  owner_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  folder_id      BIGINT REFERENCES folders(id) ON DELETE CASCADE,
  name           TEXT NOT NULL,
  latest_version INT NOT NULL DEFAULT 0,
  trashed_at     TIMESTAMPTZ,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX files_one_name_per_folder
  ON files (owner_id, folder_id, name) NULLS NOT DISTINCT
  WHERE trashed_at IS NULL;

CREATE TABLE file_versions (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  file_id       BIGINT NOT NULL REFERENCES files(id) ON DELETE CASCADE,
  version_no    INT NOT NULL,
  size_bytes    BIGINT NOT NULL,
  manifest_hash CHAR(64) NOT NULL,
  created_by    BIGINT REFERENCES users(id) ON DELETE SET NULL,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (file_id, version_no)
);

CREATE TABLE chunks (
  hash         CHAR(64) PRIMARY KEY,
  size_bytes   INT NOT NULL,
  storage_key  TEXT NOT NULL UNIQUE,
  last_used_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE version_chunks (
  version_id BIGINT NOT NULL REFERENCES file_versions(id) ON DELETE CASCADE,
  position   INT NOT NULL,
  chunk_hash CHAR(64) NOT NULL REFERENCES chunks(hash),
  PRIMARY KEY (version_id, position)
);

CREATE INDEX version_chunks_by_hash ON version_chunks (chunk_hash);

CREATE TABLE user_chunks (
  user_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  chunk_hash CHAR(64) NOT NULL REFERENCES chunks(hash) ON DELETE CASCADE,
  PRIMARY KEY (user_id, chunk_hash)
);

CREATE INDEX user_chunks_by_hash ON user_chunks (chunk_hash);

CREATE TABLE file_shares (
  file_id  BIGINT NOT NULL REFERENCES files(id) ON DELETE CASCADE,
  user_id  BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  can_edit BOOLEAN NOT NULL DEFAULT FALSE,
  PRIMARY KEY (file_id, user_id)
);

CREATE TABLE object_deletions (
  storage_key TEXT PRIMARY KEY,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
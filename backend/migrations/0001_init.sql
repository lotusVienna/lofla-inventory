-- Eintraege (Pruefprotokolle). srv_ts = Serverzeit in Mikrosekunden-Schritten (ms*1000 + Zaehler) fuer Sync.
CREATE TABLE entries (
  id         TEXT PRIMARY KEY,
  form       TEXT NOT NULL,
  t          INTEGER NOT NULL,
  name       TEXT NOT NULL DEFAULT '',
  v          TEXT NOT NULL,
  updated_at INTEGER NOT NULL,
  deleted    INTEGER NOT NULL DEFAULT 0,
  has_sig    INTEGER NOT NULL DEFAULT 0,
  srv_ts     INTEGER NOT NULL,
  device     TEXT
);
CREATE INDEX idx_entries_form_t ON entries (form, t);
CREATE INDEX idx_entries_srv ON entries (srv_ts);

-- Listen: Reinigungsplan, Getraenke, Geraete, Ausgangsleuchten
CREATE TABLE items (
  list_key   TEXT NOT NULL,
  id         TEXT NOT NULL,
  name       TEXT NOT NULL,
  attrs      TEXT NOT NULL DEFAULT '{}',
  active     INTEGER NOT NULL DEFAULT 1,
  deleted    INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL,
  srv_ts     INTEGER NOT NULL,
  device     TEXT,
  PRIMARY KEY (list_key, id)
);
CREATE INDEX idx_items_srv ON items (srv_ts);

-- Gekoppelte Geraete (Token wird nur als SHA-256 gespeichert)
CREATE TABLE devices (
  id         TEXT PRIMARY KEY,
  name       TEXT NOT NULL,
  token_hash TEXT NOT NULL UNIQUE,
  created_at INTEGER NOT NULL,
  last_seen  INTEGER,
  revoked    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE pair_codes (
  code       TEXT PRIMARY KEY,
  expires_at INTEGER NOT NULL
);

-- Monatsarchiv-PDFs (Datei liegt in R2: archive/<name>)
CREATE TABLE archive (
  name        TEXT PRIMARY KEY,
  size        INTEGER NOT NULL DEFAULT 0,
  uploaded_at INTEGER NOT NULL,
  deleted     INTEGER NOT NULL DEFAULT 0,
  deleted_at  INTEGER
);

-- Schutz vor Passwort-/Code-Raten
CREATE TABLE throttle (
  k  TEXT PRIMARY KEY,
  n  INTEGER NOT NULL,
  ts INTEGER NOT NULL
);

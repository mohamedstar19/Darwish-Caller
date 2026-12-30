CREATE TABLE users (
  id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  phone             text NOT NULL UNIQUE,
  phone_hash        bytea NOT NULL UNIQUE,
  country           text NOT NULL,
  display_name      text,
  plan              text NOT NULL DEFAULT 'free' CHECK (plan IN ('free', 'paid', 'business')),
  status            text NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'suspended')),
  show_name_on_call boolean NOT NULL DEFAULT true,
  searchable        boolean NOT NULL DEFAULT true,
  share_names       boolean NOT NULL DEFAULT false,
  share_consent_at  timestamptz,
  share_consent_version text,
  created_at        timestamptz NOT NULL DEFAULT now(),
  last_seen_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX users_created_idx ON users (created_at DESC);
CREATE INDEX users_seen_idx ON users (last_seen_at);

CREATE TABLE user_sessions (
  token_hash bytea PRIMARY KEY,
  user_id    uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL
);
CREATE INDEX user_sessions_user_idx ON user_sessions (user_id);

CREATE TABLE otp_codes (
  phone_hash   bytea NOT NULL,
  purpose      text NOT NULL CHECK (purpose IN ('login', 'optout')),
  code_hash    bytea NOT NULL,
  expires_at   timestamptz NOT NULL,
  attempts     int NOT NULL DEFAULT 0,
  last_sent_at timestamptz NOT NULL DEFAULT now(),
  window_start timestamptz NOT NULL DEFAULT now(),
  sent_count   int NOT NULL DEFAULT 1,
  PRIMARY KEY (phone_hash, purpose)
);

-- Names one user has saved for other people's numbers. The number is a keyed
-- hash and the name is encrypted, so a database leak alone reveals neither.
CREATE TABLE shared_names (
  owner_id     uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  subject_hash bytea NOT NULL,
  name_enc     bytea NOT NULL,
  updated_at   timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (owner_id, subject_hash)
);
CREATE INDEX shared_names_subject_idx ON shared_names (subject_hash);

-- People who asked never to appear, whether or not they ever had an account.
CREATE TABLE optouts (
  phone_hash bytea PRIMARY KEY,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE report_cases (
  phone      text PRIMARY KEY,
  status     text NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'scam', 'rejected')),
  decided_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX report_cases_status_idx ON report_cases (status, created_at);

CREATE TABLE reports (
  id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  phone       text NOT NULL REFERENCES report_cases ON DELETE CASCADE,
  reporter_id uuid REFERENCES users ON DELETE SET NULL,
  reason      text NOT NULL CHECK (reason IN ('scam', 'spam', 'ads', 'threat', 'impersonation')),
  -- true when the reporter's account was under 3 days old: a hint of a malicious campaign
  new_account boolean NOT NULL,
  created_at  timestamptz NOT NULL DEFAULT now(),
  UNIQUE (phone, reporter_id)
);

CREATE TABLE call_reasons (
  caller_id   uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  callee_hash bytea NOT NULL,
  reason      text NOT NULL,
  expires_at  timestamptz NOT NULL,
  PRIMARY KEY (caller_id, callee_hash)
);

CREATE TABLE admins (
  id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  email         text NOT NULL UNIQUE,
  password_hash text NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE admin_sessions (
  token_hash bytea PRIMARY KEY,
  admin_id   uuid NOT NULL REFERENCES admins ON DELETE CASCADE,
  expires_at timestamptz NOT NULL
);

CREATE TABLE audit_log (
  id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  admin_id   uuid REFERENCES admins ON DELETE SET NULL,
  action     text NOT NULL,
  target     text NOT NULL,
  detail     jsonb NOT NULL DEFAULT '{}',
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Who looked at whose number. Both sides must have turned this on, and it is off until they do.
ALTER TABLE users ADD COLUMN show_views boolean NOT NULL DEFAULT false;
ALTER TABLE users ADD COLUMN views_consent_at timestamptz;
ALTER TABLE users ADD COLUMN views_consent_version text;

-- One row per pair, with the latest time. Kept for 30 days.
CREATE TABLE profile_views (
  viewer_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  viewed_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  viewed_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (viewer_id, viewed_id)
);
CREATE INDEX profile_views_viewed_idx ON profile_views (viewed_id, viewed_at DESC);
CREATE INDEX profile_views_time_idx ON profile_views (viewed_at);

-- "Tell me who you are". An accepted one shows the name to the person who asked. A refusal stays, so nobody can keep asking.
CREATE TABLE name_requests (
  id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  from_id    uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  to_id      uuid NOT NULL REFERENCES users ON DELETE CASCADE,
  status     text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'refused')),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (from_id, to_id)
);
CREATE INDEX name_requests_to_idx ON name_requests (to_id, status);

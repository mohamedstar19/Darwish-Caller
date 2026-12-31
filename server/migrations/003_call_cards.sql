-- What a user chose to show next to their name when they call a stranger. No row means the choice is off.
CREATE TABLE call_cards (
  user_id    uuid PRIMARY KEY REFERENCES users ON DELETE CASCADE,
  job        text,
  company    text,
  photo      bytea, -- a small JPEG
  updated_at timestamptz NOT NULL DEFAULT now()
);

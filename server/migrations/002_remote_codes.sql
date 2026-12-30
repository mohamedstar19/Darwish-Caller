-- The id of a code that the WhatsApp service made and checks. Null in test mode, where code_hash is used.
ALTER TABLE otp_codes ADD COLUMN remote_id text;

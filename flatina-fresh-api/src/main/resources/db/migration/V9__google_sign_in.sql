-- Google sign-in. An account can now have no password (it was made with Google), and once someone signs in with
-- Google their Google account id ("sub") is kept, so the link holds even if the account's email changes later.
ALTER TABLE app_user ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE app_user ADD COLUMN google_subject VARCHAR(255);
ALTER TABLE app_user ADD CONSTRAINT uq_app_user_google_subject UNIQUE (google_subject);

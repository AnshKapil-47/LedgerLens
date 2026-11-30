-- Phase 8: simple token revocation. Each JWT carries the user's token_version at issue time; logout (and any
-- future forced sign-out) increments it, which invalidates every token issued before. Existing rows start at 0.
ALTER TABLE app_users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;

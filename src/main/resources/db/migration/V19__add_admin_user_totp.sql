ALTER TABLE admin_users ADD COLUMN totp_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE admin_users ADD COLUMN totp_secret VARCHAR(255);
ALTER TABLE admin_users ADD COLUMN totp_last_step BIGINT;

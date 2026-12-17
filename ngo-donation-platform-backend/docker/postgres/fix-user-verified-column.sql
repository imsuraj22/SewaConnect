-- Run once if user-service fails with: column "verified" contains null values
-- psql -U postgres -h localhost -d user_service_db -f fix-user-verified-column.sql

ALTER TABLE users ADD COLUMN IF NOT EXISTS verified BOOLEAN;

UPDATE users SET verified = false WHERE verified IS NULL;

ALTER TABLE users ALTER COLUMN verified SET DEFAULT false;
ALTER TABLE users ALTER COLUMN verified SET NOT NULL;

CREATE TABLE IF NOT EXISTS email_otp_verification (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    otp_code VARCHAR(6) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT false
);

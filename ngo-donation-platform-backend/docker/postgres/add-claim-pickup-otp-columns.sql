-- Task 2: pickup OTP + collection grace (idempotent for existing DBs).
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS collection_deadline timestamp;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS pickup_otp_code varchar(12);
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS pickup_otp_expires_at timestamp;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS pickup_otp_issued_at timestamp;

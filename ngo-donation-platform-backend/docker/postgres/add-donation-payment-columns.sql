-- Optional if Hibernate ddl-auto did not migrate cleanly on an existing DB.
ALTER TABLE donation
    ADD COLUMN IF NOT EXISTS payment_status varchar(32) NOT NULL DEFAULT 'UNPAID';

ALTER TABLE donation
    ADD COLUMN IF NOT EXISTS stripe_payment_intent_id varchar(128);

ALTER TABLE donation
    ADD COLUMN IF NOT EXISTS paid_at timestamp;

ALTER TABLE donation
    ADD COLUMN IF NOT EXISTS last_payment_error varchar(1000);

UPDATE donation
SET payment_status = 'NOT_REQUIRED'
WHERE donation_type = 'ITEM'
  AND (payment_status IS NULL OR payment_status = 'UNPAID');

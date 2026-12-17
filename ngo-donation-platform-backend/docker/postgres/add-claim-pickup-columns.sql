-- Optional if Hibernate ddl-auto did not add pickup columns on an existing DB.
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS pickup_status varchar(32) NOT NULL DEFAULT 'NONE';
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS offered_date1 date;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS offered_date2 date;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS offered_date3 date;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS scheduled_pickup_date date;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS donor_dates_deadline timestamp;
ALTER TABLE claim_request ADD COLUMN IF NOT EXISTS ngo_select_deadline timestamp;

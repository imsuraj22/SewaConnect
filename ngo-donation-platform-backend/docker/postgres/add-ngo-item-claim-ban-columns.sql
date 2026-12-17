-- Task 3: consecutive ITEM no-shows + item-claim ban (idempotent).
ALTER TABLE ngo ADD COLUMN IF NOT EXISTS consecutive_item_no_show_count integer NOT NULL DEFAULT 0;
ALTER TABLE ngo ADD COLUMN IF NOT EXISTS item_claim_banned boolean NOT NULL DEFAULT false;
ALTER TABLE ngo ADD COLUMN IF NOT EXISTS item_claim_banned_at timestamp;
ALTER TABLE ngo ADD COLUMN IF NOT EXISTS last_item_no_show_claim_id bigint;

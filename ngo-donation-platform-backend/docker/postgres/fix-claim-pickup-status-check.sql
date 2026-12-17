-- Allow Task 2 COLLECTED (and keep earlier pickup statuses).
ALTER TABLE claim_request DROP CONSTRAINT IF EXISTS claim_request_pickup_status_check;

ALTER TABLE claim_request
    ADD CONSTRAINT claim_request_pickup_status_check
    CHECK (pickup_status::text = ANY (ARRAY[
        'NONE'::text,
        'AWAITING_DATES'::text,
        'DATES_OFFERED'::text,
        'SCHEDULED'::text,
        'COLLECTED'::text,
        'RELEASED'::text
    ]));

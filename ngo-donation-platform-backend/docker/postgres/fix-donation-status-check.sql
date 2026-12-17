-- Hibernate enum uses WITHDRAWN / NOT_AVAILABLE / ACCEPTED; old DB check only allowed
-- PENDING / COMPLETED / FAILED / CANCELLED, which breaks donor withdraw and claim closes.
ALTER TABLE donation DROP CONSTRAINT IF EXISTS donation_donation_status_check;

ALTER TABLE donation
    ADD CONSTRAINT donation_donation_status_check
    CHECK (
        donation_status::text = ANY (
            ARRAY[
                'PENDING',
                'WITHDRAWN',
                'NOT_AVAILABLE',
                'ACCEPTED',
                'COMPLETED',
                'FAILED',
                'CANCELLED'
            ]::text[]
        )
    );

ALTER TABLE claim_request DROP CONSTRAINT IF EXISTS claim_request_status_check;

ALTER TABLE claim_request
    ADD CONSTRAINT claim_request_status_check
    CHECK (
        status::text = ANY (
            ARRAY[
                'PENDING',
                'WITHDRAWN',
                'NOT_AVAILABLE',
                'ACCEPTED',
                'COMPLETED',
                'FAILED',
                'CANCELLED'
            ]::text[]
        )
    );

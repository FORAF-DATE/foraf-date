CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE schedule_blocks
    ADD CONSTRAINT no_overlapping_active_blocks
    EXCLUDE USING gist (
        specialist_id WITH =,
        block_range WITH &&
    )
    WHERE (status = 'ACTIVE');

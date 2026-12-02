-- V3: FIFO metadata for outbox messages published to SNS FIFO topics (HU-08).
-- message_group_id keeps the order of events for the same vehicle; deduplication_id lets SNS drop repeats.

ALTER TABLE outbox_message
    ADD COLUMN IF NOT EXISTS message_group_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS deduplication_id VARCHAR(128);

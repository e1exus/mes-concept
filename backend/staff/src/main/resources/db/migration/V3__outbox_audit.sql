ALTER TABLE staff_outbox ADD COLUMN audit BYTEA NOT NULL DEFAULT ''::bytea;

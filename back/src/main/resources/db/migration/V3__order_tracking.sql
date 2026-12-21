ALTER TABLE orders ADD COLUMN tracking_token_hash BINARY(32) NULL;
ALTER TABLE complete_order ADD COLUMN tracking_token_hash BINARY(32) NULL;

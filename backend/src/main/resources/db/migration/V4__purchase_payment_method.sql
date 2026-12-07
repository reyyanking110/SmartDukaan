-- Historical rows remain NULL: their original payment method was not retained.
-- Do not invent a payment classification for existing financial records.
ALTER TABLE purchases ADD COLUMN method varchar(20) CHECK(method IN ('CASH','CARD','BANK','OTHER'));
CREATE INDEX audit_reference_actor_idx ON audit_logs(business_id,actor_id,(details->>'reference'));

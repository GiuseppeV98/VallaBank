ALTER TABLE customer_credentials
ADD COLUMN credential_version UUID NOT NULL
DEFAULT gen_random_uuid();
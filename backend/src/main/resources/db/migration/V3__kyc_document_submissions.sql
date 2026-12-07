CREATE TABLE kyc_submissions (
    customer_id UUID PRIMARY KEY REFERENCES customers (id) ON DELETE CASCADE,
    submission_id UUID NOT NULL UNIQUE,
    submitted_at TIMESTAMPTZ NOT NULL,
    identity_document BYTEA NOT NULL CHECK (octet_length(identity_document) BETWEEN 1 AND 2097152),
    identity_extension VARCHAR(3) NOT NULL CHECK (identity_extension IN ('pdf', 'jpg', 'png')),
    address_document BYTEA NOT NULL CHECK (octet_length(address_document) BETWEEN 1 AND 2097152),
    address_extension VARCHAR(3) NOT NULL CHECK (address_extension IN ('pdf', 'jpg', 'png'))
);

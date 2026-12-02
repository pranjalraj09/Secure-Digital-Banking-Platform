-- FinCore Nexus - Banking Schema V2 (Milestone 2: Loan Service & Milestone 3: Payment Service)
-- Adds tables without modifying or deleting existing Milestone 1 tables and data.

-- ============================================================================
-- SHARED SAGA EXECUTION LOG
-- ============================================================================
CREATE TABLE IF NOT EXISTS saga_transactions (
    id UUID PRIMARY KEY,
    saga_type VARCHAR(40) NOT NULL,
    reference_id UUID NOT NULL,
    idempotency_key VARCHAR(128),
    current_step VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL,
    step_history TEXT,
    failure_reason TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ============================================================================
-- MILESTONE 2: LOAN SERVICE TABLES
-- ============================================================================
CREATE TABLE IF NOT EXISTS loan_applications (
    id UUID PRIMARY KEY,
    application_number VARCHAR(40) NOT NULL UNIQUE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    disbursement_account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE RESTRICT,
    loan_type VARCHAR(30) NOT NULL,
    principal_amount NUMERIC(19, 4) NOT NULL,
    annual_interest_rate NUMERIC(7, 4) NOT NULL,
    tenure_months INT NOT NULL,
    monthly_income NUMERIC(19, 4) NOT NULL,
    purpose VARCHAR(500),
    status VARCHAR(30) NOT NULL DEFAULT 'APPLIED',
    outstanding_balance NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    decision_reason TEXT,
    decided_by VARCHAR(100),
    decided_at TIMESTAMP WITH TIME ZONE,
    disbursed_at TIMESTAMP WITH TIME ZONE,
    is_npa BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS credit_assessments (
    id UUID PRIMARY KEY,
    loan_application_id UUID NOT NULL UNIQUE REFERENCES loan_applications(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    credit_score INT NOT NULL,
    approval_threshold INT NOT NULL,
    debt_to_income_ratio NUMERIC(7, 4),
    eligible BOOLEAN NOT NULL,
    assessment_result VARCHAR(30) NOT NULL,
    reason TEXT NOT NULL,
    assessed_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS loan_repayment_schedules (
    id UUID PRIMARY KEY,
    loan_application_id UUID NOT NULL UNIQUE REFERENCES loan_applications(id) ON DELETE CASCADE,
    principal_amount NUMERIC(19, 4) NOT NULL,
    annual_interest_rate NUMERIC(7, 4) NOT NULL,
    tenure_months INT NOT NULL,
    monthly_emi NUMERIC(19, 4) NOT NULL,
    total_interest NUMERIC(19, 4) NOT NULL,
    total_repayment NUMERIC(19, 4) NOT NULL,
    start_date DATE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS loan_installments (
    id UUID PRIMARY KEY,
    repayment_schedule_id UUID NOT NULL REFERENCES loan_repayment_schedules(id) ON DELETE CASCADE,
    loan_application_id UUID NOT NULL REFERENCES loan_applications(id) ON DELETE CASCADE,
    installment_number INT NOT NULL,
    due_date DATE NOT NULL,
    emi_amount NUMERIC(19, 4) NOT NULL,
    principal_component NUMERIC(19, 4) NOT NULL,
    interest_component NUMERIC(19, 4) NOT NULL,
    remaining_balance NUMERIC(19, 4) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    paid_date DATE,
    paid_transaction_id UUID,
    debit_reference VARCHAR(100) UNIQUE,
    failure_reason TEXT,
    overdue_days INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_schedule_installment_number UNIQUE (repayment_schedule_id, installment_number)
);

CREATE TABLE IF NOT EXISTS loan_disbursements (
    id UUID PRIMARY KEY,
    loan_application_id UUID NOT NULL UNIQUE REFERENCES loan_applications(id) ON DELETE RESTRICT,
    customer_account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE RESTRICT,
    funding_account_id UUID,
    amount NUMERIC(19, 4) NOT NULL,
    status VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(128) UNIQUE,
    funding_transaction_id UUID,
    customer_transaction_id UUID,
    compensation_transaction_id UUID,
    saga_id UUID,
    failure_reason TEXT,
    disbursed_by VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS loan_collections (
    id UUID PRIMARY KEY,
    loan_application_id UUID NOT NULL REFERENCES loan_applications(id) ON DELETE CASCADE,
    loan_installment_id UUID NOT NULL UNIQUE REFERENCES loan_installments(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    overdue_amount NUMERIC(19, 4) NOT NULL,
    overdue_days INT NOT NULL DEFAULT 0,
    missed_installments INT NOT NULL DEFAULT 1,
    status VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    remarks TEXT,
    last_attempt_at TIMESTAMP WITH TIME ZONE,
    resolved_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS npa_records (
    id UUID PRIMARY KEY,
    loan_application_id UUID NOT NULL UNIQUE REFERENCES loan_applications(id) ON DELETE RESTRICT,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    overdue_days INT NOT NULL,
    overdue_amount NUMERIC(19, 4) NOT NULL,
    classification_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    reason TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ============================================================================
-- MILESTONE 3: PAYMENT SERVICE TABLES
-- ============================================================================
CREATE TABLE IF NOT EXISTS beneficiaries (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    beneficiary_name VARCHAR(150) NOT NULL,
    beneficiary_type VARCHAR(20) NOT NULL,
    account_number VARCHAR(30),
    ifsc_code VARCHAR(11),
    bank_name VARCHAR(100),
    upi_id VARCHAR(100),
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING_VERIFICATION',
    verification_notes VARCHAR(500),
    verified_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS payments (
    id UUID PRIMARY KEY,
    payment_reference VARCHAR(100) NOT NULL UNIQUE,
    idempotency_key VARCHAR(128) UNIQUE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    sender_account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE RESTRICT,
    receiver_account_id UUID REFERENCES accounts(id) ON DELETE RESTRICT,
    receiver_account_number VARCHAR(30),
    receiver_ifsc VARCHAR(11),
    receiver_upi_id VARCHAR(100),
    beneficiary_id UUID REFERENCES beneficiaries(id) ON DELETE SET NULL,
    payment_mode VARCHAR(20) NOT NULL,
    amount NUMERIC(19, 4) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    status VARCHAR(20) NOT NULL DEFAULT 'INITIATED',
    description VARCHAR(255),
    external_reference VARCHAR(100),
    neft_batch_id VARCHAR(64),
    settlement_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    debit_transaction_id UUID,
    credit_transaction_id UUID,
    reversal_transaction_id UUID,
    saga_id UUID,
    failure_reason TEXT,
    initiated_by VARCHAR(100),
    processed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS fraud_assessments (
    id UUID PRIMARY KEY,
    payment_id UUID NOT NULL UNIQUE REFERENCES payments(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    risk_score INT NOT NULL,
    risk_level VARCHAR(20) NOT NULL,
    decision VARCHAR(30) NOT NULL,
    reasons TEXT NOT NULL,
    evaluated_rules TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS settlements (
    id UUID PRIMARY KEY,
    settlement_reference VARCHAR(80) NOT NULL UNIQUE,
    settlement_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    total_debit_amount NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_credit_amount NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    transaction_count INT NOT NULL DEFAULT 0,
    settled_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS settlement_entries (
    id UUID PRIMARY KEY,
    settlement_id UUID NOT NULL REFERENCES settlements(id) ON DELETE CASCADE,
    payment_id UUID NOT NULL REFERENCES payments(id) ON DELETE RESTRICT,
    account_id UUID,
    entry_type VARCHAR(10) NOT NULL,
    amount NUMERIC(19, 4) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    reference VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_settlement_payment_entry_type UNIQUE (payment_id, entry_type)
);

CREATE TABLE IF NOT EXISTS reconciliation_records (
    id UUID PRIMARY KEY,
    reconciliation_date DATE NOT NULL,
    settlement_id UUID REFERENCES settlements(id) ON DELETE SET NULL,
    total_payment_amount NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_settlement_debit NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_settlement_credit NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    expected_payment_count INT NOT NULL DEFAULT 0,
    settled_entry_count INT NOT NULL DEFAULT 0,
    mismatch_count INT NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL,
    mismatch_details TEXT,
    reconciled_by VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS notifications (
    id UUID PRIMARY KEY,
    payment_id UUID REFERENCES payments(id) ON DELETE SET NULL,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    channel VARCHAR(20) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    recipient VARCHAR(255) NOT NULL,
    subject VARCHAR(255),
    message TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    error_message TEXT,
    sent_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ============================================================================
-- INDEXES
-- ============================================================================
CREATE INDEX IF NOT EXISTS idx_saga_reference ON saga_transactions(saga_type, reference_id);
CREATE INDEX IF NOT EXISTS idx_loan_customer_id ON loan_applications(customer_id);
CREATE INDEX IF NOT EXISTS idx_loan_status ON loan_applications(status);
CREATE INDEX IF NOT EXISTS idx_loan_installments_due ON loan_installments(due_date, status);
CREATE INDEX IF NOT EXISTS idx_loan_installments_loan_id ON loan_installments(loan_application_id);
CREATE INDEX IF NOT EXISTS idx_loan_collections_customer ON loan_collections(customer_id, status);
CREATE INDEX IF NOT EXISTS idx_npa_customer ON npa_records(customer_id, status);

CREATE INDEX IF NOT EXISTS idx_beneficiaries_customer ON beneficiaries(customer_id);
CREATE INDEX IF NOT EXISTS idx_payments_customer ON payments(customer_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_sender ON payments(sender_account_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_status_mode ON payments(status, payment_mode);
CREATE INDEX IF NOT EXISTS idx_payments_settlement_status ON payments(settlement_status, status);
CREATE INDEX IF NOT EXISTS idx_settlements_date ON settlements(settlement_date);
CREATE INDEX IF NOT EXISTS idx_reconciliation_date ON reconciliation_records(reconciliation_date);
CREATE INDEX IF NOT EXISTS idx_notifications_payment ON notifications(payment_id);
CREATE INDEX IF NOT EXISTS idx_notifications_customer ON notifications(customer_id, created_at DESC);


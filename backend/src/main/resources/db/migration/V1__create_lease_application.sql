CREATE TABLE lease_application (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    idempotency_key        UUID          NOT NULL UNIQUE,
    business_name          VARCHAR(200)  NOT NULL,
    owner_full_name        VARCHAR(200)  NOT NULL,
    email                  VARCHAR(254)  NOT NULL,
    tax_id                 CHAR(10)      NOT NULL,
    equipment_description  VARCHAR(1000) NOT NULL,
    amount_usd             INTEGER       NOT NULL CHECK (amount_usd BETWEEN 500 AND 50000),
    status                 VARCHAR(20)   NOT NULL
                           CHECK (status IN ('PROCESSING','APPROVED','DECLINED','PENDING')),
    credit_score           SMALLINT      CHECK (credit_score BETWEEN 300 AND 850),
    decision_reason        VARCHAR(500),
    bureau_attempts        INTEGER       NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    decided_at             TIMESTAMPTZ
);
CREATE INDEX idx_app_created ON lease_application (created_at DESC);
CREATE INDEX idx_app_status  ON lease_application (status, created_at DESC);

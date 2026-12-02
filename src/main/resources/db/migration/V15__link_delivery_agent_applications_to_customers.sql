ALTER TABLE users ADD COLUMN has_delivery_agent_role BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE delivery_agent_applications
    DROP CONSTRAINT delivery_agent_applications_check,
    ALTER COLUMN phone_number DROP NOT NULL,
    ADD COLUMN customer_id BIGINT REFERENCES users(id),
    ADD COLUMN title VARCHAR(120),
    ADD COLUMN description VARCHAR(2000),
    ADD COLUMN rejection_reason VARCHAR(1000),
    ADD COLUMN rejected_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN is_notification_read BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT delivery_agent_application_credentials CHECK (
        (password_hash IS NOT NULL) = (customer_id IS NULL AND status = 'PENDING')
    ),
    ADD CONSTRAINT delivery_agent_application_customer_details CHECK (
        customer_id IS NULL OR (title IS NOT NULL AND description IS NOT NULL)
    ),
    ADD CONSTRAINT delivery_agent_application_notification CHECK (
        (rejected_at IS NOT NULL) = (customer_id IS NOT NULL AND status = 'REJECTED')
        AND (rejected_at IS NULL OR rejection_reason IS NOT NULL)
        AND (rejection_reason IS NULL OR status = 'REJECTED')
        AND (NOT is_notification_read OR rejected_at IS NOT NULL)
    );

DROP INDEX delivery_agent_applications_pending_email_idx;

CREATE UNIQUE INDEX delivery_agent_applications_pending_customer_idx
    ON delivery_agent_applications (customer_id) WHERE status = 'PENDING' AND customer_id IS NOT NULL;

CREATE INDEX delivery_agent_applications_customer_history_idx
    ON delivery_agent_applications (customer_id, id DESC) WHERE customer_id IS NOT NULL;

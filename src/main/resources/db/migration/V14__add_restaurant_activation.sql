ALTER TABLE restaurants
    ADD COLUMN activation VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    ADD CONSTRAINT restaurants_activation_check
        CHECK (activation IN ('ACTIVE', 'DEACTIVATED_BY_RESTAURANT', 'DEACTIVATED_BY_ADMIN'));

-- The currency of the booking price, so changing the configured currency never relabels old prices.
ALTER TABLE bookings
    ADD COLUMN currency VARCHAR(3);

UPDATE bookings
SET currency = 'eur';

ALTER TABLE bookings
    ALTER COLUMN currency SET NOT NULL,
    ADD CONSTRAINT ck_bookings_currency CHECK (currency ~ '^[a-z]{3}$');

-- An unpaid booking holds its slot only until this moment; a scheduled job cancels it afterwards.
ALTER TABLE bookings
    ADD COLUMN hold_expires_at TIMESTAMP WITH TIME ZONE;

UPDATE bookings
SET hold_expires_at = created_at + INTERVAL '15 minutes'
WHERE status = 'PENDING_PAYMENT';

ALTER TABLE bookings
    ADD CONSTRAINT ck_bookings_hold CHECK ((status = 'PENDING_PAYMENT') = (hold_expires_at IS NOT NULL));

CREATE INDEX ix_bookings_pending_hold ON bookings (hold_expires_at) WHERE status = 'PENDING_PAYMENT';

-- One row per checkout attempt; a booking can have several (e.g. an expired one and a paid one).
CREATE TABLE payments
(
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id          BIGINT                   NOT NULL,
    provider            VARCHAR(10)              NOT NULL,
    -- Stripe Checkout Session id (cs_...) or a generated id for the fake provider.
    provider_session_id VARCHAR(255)             NOT NULL,
    -- Stripe PaymentIntent id (pi_...), known once the customer has paid.
    provider_payment_id VARCHAR(255),
    checkout_url        TEXT                     NOT NULL,
    amount              NUMERIC(10, 2)           NOT NULL,
    currency            VARCHAR(3)               NOT NULL,
    status              VARCHAR(20)              NOT NULL,
    expires_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    paid_at             TIMESTAMP WITH TIME ZONE,
    refunded_at         TIMESTAMP WITH TIME ZONE,
    version             BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT fk_payments_booking FOREIGN KEY (booking_id) REFERENCES bookings (id),
    CONSTRAINT uq_payments_session UNIQUE (provider, provider_session_id),
    CONSTRAINT ck_payments_provider CHECK (provider IN ('STRIPE', 'FAKE')),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'REFUNDED')),
    CONSTRAINT ck_payments_amount CHECK (amount >= 0),
    CONSTRAINT ck_payments_currency CHECK (currency ~ '^[a-z]{3}$')
);

CREATE INDEX ix_payments_booking ON payments (booking_id);

-- A booking is paid at most once; a second successful checkout is refunded instead.
CREATE UNIQUE INDEX uq_payments_booking_succeeded ON payments (booking_id) WHERE status = 'SUCCEEDED';

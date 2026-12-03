-- btree_gist lets an exclusion constraint combine "same staff member" (=) with "overlapping time"
-- (&&). It is a trusted extension, so the database owner can create it without superuser rights.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE bookings
(
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  BIGINT                   NOT NULL,
    staff_id     BIGINT                   NOT NULL,
    service_id   BIGINT                   NOT NULL,
    start_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    end_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    -- Copied from the service when booking, so later price changes do not touch existing bookings.
    price        NUMERIC(10, 2)           NOT NULL,
    status       VARCHAR(20)              NOT NULL,
    payment_id   VARCHAR(255),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    cancelled_at TIMESTAMP WITH TIME ZONE,
    version      BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT fk_bookings_customer FOREIGN KEY (customer_id) REFERENCES users (id),
    CONSTRAINT fk_bookings_staff FOREIGN KEY (staff_id) REFERENCES staff_members (id),
    CONSTRAINT fk_bookings_service FOREIGN KEY (service_id) REFERENCES service_offerings (id),
    CONSTRAINT ck_bookings_range CHECK (start_at < end_at),
    CONSTRAINT ck_bookings_price CHECK (price >= 0),
    CONSTRAINT ck_bookings_status CHECK (status IN
                                         ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED', 'COMPLETED')),
    -- The last line of defence against double booking: two live bookings of one staff member can
    -- never overlap, even when two requests pass the application check at the same moment.
    -- tstzrange is half-open [start, end), so back-to-back bookings are allowed.
    CONSTRAINT ex_bookings_staff_overlap EXCLUDE USING gist (
        staff_id WITH =,
        tstzrange(start_at, end_at) WITH &&
        ) WHERE (status <> 'CANCELLED')
);

-- Serves the busy-time and schedule queries (staff_id = ? AND start_at < ? AND end_at > ?).
CREATE INDEX ix_bookings_staff_start ON bookings (staff_id, start_at);
CREATE INDEX ix_bookings_customer ON bookings (customer_id, start_at);
CREATE INDEX ix_bookings_service ON bookings (service_id);

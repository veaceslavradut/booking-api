-- Staff and services are soft-deleted (active = false), so foreign keys never cascade.
CREATE TABLE service_offerings
(
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             VARCHAR(100)             NOT NULL,
    description      VARCHAR(1000),
    duration_minutes INTEGER                  NOT NULL,
    price            NUMERIC(10, 2)           NOT NULL,
    active           BOOLEAN                  NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    version          BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT ck_service_offerings_duration CHECK (duration_minutes BETWEEN 5 AND 480),
    CONSTRAINT ck_service_offerings_price CHECK (price >= 0)
);

-- Names are unique regardless of case: "Haircut" and "haircut" are the same service.
CREATE UNIQUE INDEX uq_service_offerings_name ON service_offerings (lower(name));

CREATE TABLE staff_members
(
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT                   NOT NULL,
    active     BOOLEAN                  NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    version    BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT uq_staff_members_user UNIQUE (user_id),
    CONSTRAINT fk_staff_members_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE staff_services
(
    staff_id   BIGINT NOT NULL,
    service_id BIGINT NOT NULL,
    PRIMARY KEY (staff_id, service_id),
    CONSTRAINT fk_staff_services_staff FOREIGN KEY (staff_id) REFERENCES staff_members (id),
    CONSTRAINT fk_staff_services_service FOREIGN KEY (service_id) REFERENCES service_offerings (id)
);

CREATE INDEX ix_staff_services_service ON staff_services (service_id);

-- One working interval per staff member and day of week, in the business's local time.
CREATE TABLE working_hours
(
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    staff_id    BIGINT     NOT NULL,
    day_of_week VARCHAR(9) NOT NULL,
    start_time  TIME       NOT NULL,
    end_time    TIME       NOT NULL,
    CONSTRAINT fk_working_hours_staff FOREIGN KEY (staff_id) REFERENCES staff_members (id),
    CONSTRAINT uq_working_hours_staff_day UNIQUE (staff_id, day_of_week),
    CONSTRAINT ck_working_hours_range CHECK (start_time < end_time),
    CONSTRAINT ck_working_hours_day CHECK (day_of_week IN
                                           ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY',
                                            'SATURDAY', 'SUNDAY'))
);

-- btree_gist lets a GiST exclusion constraint combine plain equality (staff_id) with
-- range overlap (tstzrange): that is what makes double booking impossible in the database.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- Users and authentication -------------------------------------------------

CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(320) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Refresh tokens are stored hashed (SHA-256) so a database leak does not leak sessions.
CREATE TABLE refresh_tokens (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);

-- Businesses (tenants) ----------------------------------------------------------

CREATE TABLE businesses (
    id                         BIGSERIAL PRIMARY KEY,
    owner_id                   BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name                       VARCHAR(120) NOT NULL,
    slug                       VARCHAR(60)  NOT NULL UNIQUE,
    timezone                   VARCHAR(64)  NOT NULL,           -- IANA id, e.g. Europe/Istanbul
    phone                      VARCHAR(40),
    address                    VARCHAR(300),
    slot_step_minutes          INTEGER      NOT NULL DEFAULT 15,
    min_notice_minutes         INTEGER      NOT NULL DEFAULT 120,
    max_days_ahead             INTEGER      NOT NULL DEFAULT 60,
    cancellation_cutoff_hours  INTEGER      NOT NULL DEFAULT 12,
    created_at                 TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (slot_step_minutes > 0),
    CHECK (min_notice_minutes >= 0),
    CHECK (max_days_ahead > 0),
    CHECK (cancellation_cutoff_hours >= 0)
);
CREATE INDEX idx_businesses_owner ON businesses (owner_id);

CREATE TABLE services (
    id                    BIGSERIAL PRIMARY KEY,
    business_id           BIGINT        NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    name                  VARCHAR(120)  NOT NULL,
    description           VARCHAR(1000),
    duration_minutes      INTEGER       NOT NULL CHECK (duration_minutes > 0),
    buffer_after_minutes  INTEGER       NOT NULL DEFAULT 0 CHECK (buffer_after_minutes >= 0),
    price                 NUMERIC(10, 2) NOT NULL DEFAULT 0,
    currency              VARCHAR(3)    NOT NULL DEFAULT 'TRY',
    active                BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_services_business ON services (business_id);

CREATE TABLE staff (
    id          BIGSERIAL PRIMARY KEY,
    business_id BIGINT       NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    name        VARCHAR(120) NOT NULL,
    email       VARCHAR(320),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    -- Secret part of the private iCal feed URL. Kept in clear text (like an unlisted
    -- calendar link) because the owner must be able to show the URL again; it can be rotated.
    ical_token  VARCHAR(64)  NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_staff_business ON staff (business_id);

-- Which staff members can perform which service.
CREATE TABLE service_staff (
    service_id  BIGINT NOT NULL REFERENCES services (id) ON DELETE CASCADE,
    staff_id    BIGINT NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
    PRIMARY KEY (service_id, staff_id)
);
CREATE INDEX idx_service_staff_staff ON service_staff (staff_id);

-- Weekly working hours in local business time; several intervals per day are allowed
-- (09:00-12:00 and 13:00-18:00). end_time 00:00 means "until midnight".
CREATE TABLE staff_working_hours (
    staff_id    BIGINT      NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
    day_of_week VARCHAR(9)  NOT NULL,   -- MONDAY ... SUNDAY
    start_time  TIME        NOT NULL,
    end_time    TIME        NOT NULL
);
CREATE INDEX idx_working_hours_staff ON staff_working_hours (staff_id);

-- Time off: one continuous local period from start_date start_time (00:00 if absent)
-- to end_date end_time (end of day if absent).
CREATE TABLE staff_time_off (
    id          BIGSERIAL PRIMARY KEY,
    staff_id    BIGINT       NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
    start_date  DATE         NOT NULL,
    end_date    DATE         NOT NULL,
    start_time  TIME,
    end_time    TIME,
    reason      VARCHAR(200),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (end_date >= start_date)
);
CREATE INDEX idx_time_off_staff ON staff_time_off (staff_id, end_date);

-- Appointments ------------------------------------------------------------------

CREATE TABLE appointments (
    id                    BIGSERIAL PRIMARY KEY,
    business_id           BIGINT        NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    service_id            BIGINT        NOT NULL REFERENCES services (id),
    staff_id              BIGINT        NOT NULL REFERENCES staff (id),
    starts_at             TIMESTAMPTZ   NOT NULL,
    ends_at               TIMESTAMPTZ   NOT NULL,
    -- ends_at + the service's buffer: the staff member is unavailable until then.
    blocked_until         TIMESTAMPTZ   NOT NULL,
    status                VARCHAR(20)   NOT NULL,   -- CONFIRMED, COMPLETED, NO_SHOW, CANCELLED
    source                VARCHAR(20)   NOT NULL,   -- ONLINE, ADMIN
    customer_name         VARCHAR(120)  NOT NULL,
    customer_phone        VARCHAR(40),
    customer_email        VARCHAR(320),
    note                  VARCHAR(1000),
    internal_note         VARCHAR(2000),
    price                 NUMERIC(10, 2) NOT NULL,  -- snapshot: later price changes do not rewrite history
    currency              VARCHAR(3)    NOT NULL,
    manage_token_hash     VARCHAR(64)   NOT NULL UNIQUE,
    reminder_24h_sent_at  TIMESTAMPTZ,
    reminder_2h_sent_at   TIMESTAMPTZ,
    cancelled_at          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version               BIGINT        NOT NULL DEFAULT 0,
    CHECK (ends_at > starts_at),
    CHECK (blocked_until >= ends_at),
    -- The single source of truth against double booking: two confirmed appointments of
    -- the same staff member can never overlap, whichever instance or code path wrote them.
    -- Ranges are half-open [start, blocked_until), so back-to-back appointments are fine.
    CONSTRAINT appointments_no_overlap EXCLUDE USING gist (
        staff_id WITH =,
        tstzrange(starts_at, blocked_until) WITH &&
    ) WHERE (status = 'CONFIRMED')
);
CREATE INDEX idx_appointments_business_time ON appointments (business_id, starts_at);
CREATE INDEX idx_appointments_staff_time ON appointments (staff_id, starts_at);
-- The reminder job only ever looks at confirmed appointments that still owe a reminder.
CREATE INDEX idx_appointments_reminders ON appointments (starts_at)
    WHERE status = 'CONFIRMED' AND (reminder_24h_sent_at IS NULL OR reminder_2h_sent_at IS NULL);

-- Idempotency keys for public booking: a retried POST returns the original response.
-- Only hashes of the client's key are stored, and the saved response (it contains the
-- customer's manage token) is encrypted with a key derived from the client's key.
CREATE TABLE idempotency_keys (
    scope           VARCHAR(100) NOT NULL,
    key_hash        VARCHAR(64)  NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    response_status INTEGER,
    response_body   TEXT,
    created_at      TIMESTAMPTZ  NOT NULL,
    expires_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (scope, key_hash)
);
CREATE INDEX idx_idempotency_expires ON idempotency_keys (expires_at);

-- Notifications -----------------------------------------------------------------

-- Transactional outbox: messages are written in the same transaction as the booking
-- change that caused them, then delivered (with retries) by a separate dispatcher.
CREATE TABLE notification_outbox (
    id               BIGSERIAL PRIMARY KEY,
    channel          VARCHAR(10)  NOT NULL,   -- EMAIL, SMS
    recipient        VARCHAR(320) NOT NULL,
    appointment_id   BIGINT       REFERENCES appointments (id) ON DELETE CASCADE,
    event_type       VARCHAR(30)  NOT NULL,
    subject          VARCHAR(300),
    body             TEXT         NOT NULL,
    attachment_name  VARCHAR(100),
    attachment       TEXT,                    -- .ics calendar file
    status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING',  -- PENDING, SENT, FAILED
    attempts         INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error       VARCHAR(1000),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at          TIMESTAMPTZ
);
CREATE INDEX idx_outbox_pending ON notification_outbox (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX idx_outbox_appointment ON notification_outbox (appointment_id);

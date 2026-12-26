# Slotly

**Open-source online appointment booking for small businesses.** Hair salons, dietitians, therapists and clinics get a public booking page, a calendar for their team, automatic confirmations and reminders, and a dashboard. Customers pick a service, a time and (optionally) a person, and can cancel or reschedule from a link without calling.

[![CI](https://github.com/ogulcankirtay/slotly/actions/workflows/ci.yml/badge.svg)](https://github.com/ogulcankirtay/slotly/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-4169E1?logo=postgresql&logoColor=white)
![React](https://img.shields.io/badge/React-19-20232A?logo=react&logoColor=61DAFB)
![Docker](https://img.shields.io/badge/Docker-ready-2496ED?logo=docker&logoColor=white)

![Admin calendar](docs/calendar.jpg)

![Insights: upcoming 30 days](docs/insights.jpg)

| Booking page (mobile) | Booking confirmed |
|---|---|
| <img src="docs/booking-page.jpg" width="300" alt="Booking page"> | <img src="docs/booking-confirmed.jpg" width="300" alt="Booking confirmed"> |

## Features

- **Businesses (multi-tenant):** one account can run several businesses, each with its own public URL (`/book/<slug>`), IANA time zone and booking rules: slot step, minimum notice, how far ahead customers may book, and the cancellation cutoff.
- **Services:** duration, clean-up buffer after the appointment, price and currency, which staff members perform it.
- **Staff:** weekly working hours with several intervals per day (09:00-12:00 and 13:00-18:00), time off (whole days or part of a day, across several days), and a **private iCal feed** to subscribe from Google Calendar, Apple Calendar or Outlook.
- **Availability engine:** a pure, heavily unit-tested function that handles buffers, minimum notice, booking horizon, slot alignment and **DST transitions** correctly, and an "any staff" mode that shows who is free for each slot.
- **Public booking API:** business page, availability per day, booking with **`Idempotency-Key`** support. Every booking is re-validated server-side.
- **No double booking, ever:** a PostgreSQL **exclusion constraint** rejects overlapping appointments of the same staff member, whatever instance or code path writes them. Losing a race is a clean `409`.
- **Customer self-service:** the confirmation contains a private manage link to view, cancel or reschedule (before the cutoff).
- **Admin calendar:** list by date range and staff, phone/walk-in bookings (minimum notice does not apply), status changes (completed, no-show, cancelled) and internal notes.
- **Dashboard:** bookings, completions, no-show and cancellation rates, estimated revenue, busiest weekday and hour, per-staff utilisation.
- **Notifications:** confirmation e-mails with an `.ics` attachment, cancellation and reschedule notices, reminders 24h and 2h before, owner alerts. An SMS channel sits behind an `SmsSender` port (logs only by default, ready for a real provider). Everything goes through a transactional outbox with retries.
- **Abuse protection:** token-bucket rate limiting on public POST endpoints (`429` with `Retry-After`).
- **Ops-ready:** Prometheus metrics (bookings, conflicts, availability timing), health probes, Flyway migrations, Docker image, graceful shutdown, OpenAPI docs.

## Architecture

```mermaid
flowchart LR
    subgraph app["Slotly (Spring Boot)"]
        public["Public booking API"]
        admin["Admin API (JWT)"]
        engine["Availability engine (pure)"]
        booking["Booking service"]
        reminders["Reminder job"]
        dispatcher["Outbox dispatcher"]
        ical["iCal feeds"]
    end
    db[("PostgreSQL<br/>exclusion constraint")]
    customer["Customer<br/>booking page"]
    owner["Owner dashboard"]
    cal["Calendar apps"]
    mail["SMTP / SMS provider"]

    customer --> public
    owner --> admin
    public --> booking
    admin --> booking
    booking -- "calendars" --> engine
    booking -- "appointment + outbox rows in one tx" --> db
    reminders -- "claim due reminders (SKIP LOCKED)" --> db
    dispatcher -- "claim pending messages (SKIP LOCKED)" --> db
    dispatcher --> mail
    cal -- "subscribe" --> ical
    ical --> db
```

### How booking works

1. **Show slots.** `GET /api/public/{slug}/availability` loads the staff calendars for that local date (weekly hours, time off, confirmed appointments) and hands them to the `AvailabilityEngine`. The engine returns every start time on the slot grid where the service fits inside working hours, touches no time off, and whose `[start, end + buffer)` overlaps no other appointment.
2. **Book.** `POST /api/public/{slug}/appointments` runs the **same engine** again on the server with the current state. The client's word is never trusted. With no staff chosen, the least busy free person that day is picked.
3. **Write.** The appointment row (with `blocked_until = end + buffer`) and its outbox messages are inserted in **one transaction**. The insert is flushed immediately, so if a concurrent request committed an overlapping appointment first, PostgreSQL raises the exclusion violation (`23P01`) and the customer gets `409 This time slot was just taken`. `DoubleBookingConcurrencyIT` fires 20 simultaneous requests for one slot: exactly one wins, 19 get `409`, and no confirmation goes out for the losers.
4. **Notify.** The dispatcher claims outbox rows with `FOR UPDATE SKIP LOCKED` and a lease, sends the e-mail (with an `.ics` file) and SMS, and retries failures with exponential backoff (15s, 30s, 1m… up to 1h).
5. **Remind.** Every minute the reminder job claims appointments that are owed a 24h or 2h reminder (`SKIP LOCKED`), stamps `reminder_24h_sent_at` / `reminder_2h_sent_at` and enqueues the messages in the same transaction. Several instances can run it at once and nobody gets a reminder twice.
6. **Self-service.** The customer's manage link carries a random token (only its SHA-256 hash is stored). Cancel and reschedule respect the business's cutoff; a reschedule goes through the engine and the constraint like a new booking.

### Design decisions

| Decision | Why |
|---|---|
| **Exclusion constraint** (`EXCLUDE USING gist (staff_id WITH =, tstzrange(starts_at, blocked_until) WITH &&) WHERE (status = 'CONFIRMED')`) instead of app-level locks | Check-then-insert in the application is a race: two requests both see the slot free, both insert. `SELECT ... FOR UPDATE` cannot lock rows that do not exist yet, and advisory locks or a distributed lock only protect the code paths that remember to take them. The constraint is enforced by the database for every writer (public, admin, reschedule, a future import script), across any number of instances, and costs one GiST index. The engine stays the source of *what to offer*; the constraint is the guarantee. |
| `blocked_until = ends_at + buffer` stored on the row | The buffer is part of the protected range, so clean-up time is enforced by the same constraint. Ranges are half-open, so back-to-back appointments are allowed. |
| **Idempotency keys** stored in a table, inside the booking transaction | A client that times out and retries must not book twice. The key row commits if and only if the booking does: a concurrent duplicate waits on the primary key and then replays the stored response; a failed attempt leaves no row, so the key can be retried. Same key with a different body is a `422`. Keys expire after 24h. The stored response (it contains the manage token) is AES-GCM encrypted with a key derived from the client's key and the server secret. |
| **Transactional outbox** for e-mail/SMS | No confirmation for a booking that rolled back, no lost cancellation notice when the SMTP server is down. Delivery is decoupled, leased and retried. |
| **Availability engine as a pure function** | No Spring, no database, no clock of its own: inputs in, start times out. The tricky rules (DST, buffers, notice, multi-interval days) are covered by fast unit tests, and the exact same code both lists slots and validates bookings. |
| **Time zones:** `timestamptz` + `Instant` for moments, local times only for schedules | Appointments are absolute instants. Working hours and time off are wall-clock times in the business's IANA zone, converted per date. On spring-forward days the missing hour simply has no slots; on fall-back days the repeated hour is offered twice (two different instants). Fixed offsets like `+03:00` are rejected because they ignore DST. |
| Tenant isolation by scoping, answering `404` | Every admin route is `/api/businesses/{businessId}/...`; the business is loaded by `(id, owner)` and children by `(id, businessId)`. Foreign ids are indistinguishable from missing ones. |
| In-memory token bucket for rate limiting | Enough to stop a script from filling a calendar with fake bookings. It is **per instance**: with N instances a client gets up to N× the limit. A shared limit would need Redis or the database. |
| Manage tokens hashed, iCal tokens in clear | Manage links only need to be recognised, so only the SHA-256 is kept (and reminders therefore cannot repeat the link). An iCal URL must be shown to the owner again, so it is stored like an unlisted calendar link and can be rotated. |
| Rotating refresh tokens with reuse detection | Access tokens live 15 minutes. Reusing a rotated refresh token revokes all sessions of that user. |

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4.1 (Web MVC, Data JPA, Security, OAuth2 Resource Server, Validation, Mail, Actuator) |
| Database | PostgreSQL 18 (`btree_gist` exclusion constraint), Flyway migrations, Hibernate |
| Auth | JWT (HS256) access tokens, opaque rotating refresh tokens, BCrypt |
| Frontend | React 19, TypeScript, Vite (in `web/`) |
| Observability | Micrometer + Prometheus (`/actuator/prometheus`), health probes |
| API docs | springdoc-openapi (Swagger UI with bearer auth) |
| Testing | JUnit 5, AssertJ, Testcontainers (real PostgreSQL), Awaitility, MockMvcTester |
| Delivery | Docker (layered JRE image, non-root), Docker Compose, GitHub Actions |

## Getting started

### Run everything with Docker

```bash
git clone https://github.com/ogulcankirtay/slotly.git
cd slotly
docker compose --profile app up --build
```

Open http://localhost:3000 and create an account. E-mails are caught by Mailpit at http://localhost:8026.

### Development

Prerequisites: JDK 25 (Gradle downloads it if missing), Docker, Node 22.

```bash
./gradlew bootRun              # starts PostgreSQL (:5434) + Mailpit (:1026/:8026) from compose.yaml, API on :8080
npm --prefix web install
npm --prefix web run dev       # web app on http://localhost:5173
```

API docs: http://localhost:8080/swagger-ui.html

### Tests

```bash
./gradlew test    # unit + integration tests (needs Docker for Testcontainers)
```

- `AvailabilityEngineTest`: working hours, lunch breaks, grid alignment, buffers, time off, minimum notice, horizon, "any staff", and DST days in Europe/Berlin (spring forward and fall back) next to Europe/Istanbul.
- `DoubleBookingConcurrencyIT`: 20 concurrent bookings for one slot, exactly one succeeds; raw SQL inserts are rejected by the constraint too.
- `BookingFlowIT`: owner sets up a salon, a customer books, gets e-mails (with `.ics`) and exactly one 24h and one 2h reminder, reschedules and cancels via the manage link.
- `IdempotencyIT`, `TenantIsolationIT`, `IcalFeedIT`, `AdminAppointmentsIT` (walk-ins, status changes, dashboard figures), rate limiter and auth tests.

### Configuration

| Variable | Default | Description |
|---|---|---|
| `SLOTLY_JWT_SECRET` | dev value | **Set in production.** At least 32 bytes. Also keys the idempotency encryption. |
| `SLOTLY_PUBLIC_URL` | `http://localhost:5173` | Web app URL, used for booking and manage links in e-mails. |
| `SLOTLY_API_URL` | `http://localhost:8080` | API URL, used for staff iCal feed links. |
| `SLOTLY_MAIL_FROM` | `bookings@slotly.local` | Sender address of notification e-mails. |
| `SLOTLY_SMS_PROVIDER` | `log` | `SmsSender` implementation to use; `log` only writes to the log. |
| `SLOTLY_RATE_LIMIT_CAPACITY` / `_PERIOD` | `10` / `1m` | Public POST requests per client IP (per instance). |
| `SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD` | – | PostgreSQL connection. |
| `SPRING_MAIL_HOST` / `SPRING_MAIL_PORT` | `localhost:1026` | SMTP server. |
| `slotly.rate-limit.trust-forwarded-for` | `false` | Use `X-Forwarded-For` as client IP (only behind a trusted proxy). |
| `slotly.notifications.sms.enabled` | `true` | Write SMS messages to the outbox at all. |
| `slotly.notifications.max-attempts` | `6` | Delivery attempts before a message is marked failed. |
| `slotly.reminders.poll-interval` | `1m` | How often the reminder job runs. |
| `slotly.booking.idempotency-ttl` | `24h` | How long idempotency keys are kept. |

## API overview

| Method | Path | Description |
|---|---|---|
| POST | `/api/auth/register`, `/login`, `/refresh`, `/logout` | Authentication |
| GET | `/api/me` | Current user |
| GET/POST | `/api/businesses` | List / create own businesses |
| GET/PUT | `/api/businesses/{id}` | Read / update a business and its booking rules |
| GET/POST/PUT/DELETE | `/api/businesses/{id}/services[/{serviceId}]` | Services |
| GET/POST/PUT/DELETE | `/api/businesses/{id}/staff[/{staffId}]` | Staff |
| PUT | `/api/businesses/{id}/staff/{staffId}/working-hours` | Replace weekly hours |
| GET/POST/DELETE | `/api/businesses/{id}/staff/{staffId}/time-off[/{timeOffId}]` | Time off |
| POST | `/api/businesses/{id}/staff/{staffId}/ical-token` | Rotate the iCal feed URL |
| GET/POST | `/api/businesses/{id}/appointments` | Calendar (`from`, `to`, `staffId`) / manual booking |
| GET | `/api/businesses/{id}/appointments/{appointmentId}` | One appointment |
| PATCH | `/api/businesses/{id}/appointments/{appointmentId}/status` | Completed / no-show / cancelled |
| PUT | `/api/businesses/{id}/appointments/{appointmentId}/internal-note` | Internal note |
| GET | `/api/businesses/{id}/availability` | Slots without minimum notice (for staff) |
| GET | `/api/businesses/{id}/stats` | Dashboard figures (`from`, `to`) |
| GET | `/api/public/{slug}` | Public business page: services, staff, rules |
| GET | `/api/public/{slug}/availability` | Slots for `serviceId`, `date`, optional `staffId` |
| POST | `/api/public/{slug}/appointments` | Book (supports `Idempotency-Key`) |
| GET | `/api/public/manage/{token}` | View a booking |
| GET | `/api/public/manage/{token}/availability?date=` | Free times for rescheduling (the booking itself does not count as busy) |
| POST | `/api/public/manage/{token}/cancel`, `/reschedule` | Self-service |
| GET | `/ical/{token}.ics` | Staff calendar feed |

Example booking:

```bash
curl -X POST http://localhost:8080/api/public/salon-ayse/appointments \
  -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" \
  -d '{"serviceId":1,"startsAt":"2027-03-01T07:00:00Z",
       "customer":{"name":"Mehmet","phone":"+90 532 000 00 00","email":"mehmet@example.com"}}'
```

## Roadmap

- Shared rate limiting (Redis) for multi-instance deployments
- Real SMS / WhatsApp providers behind the `SmsSender` port
- Two-way calendar sync (Google Calendar free/busy)
- Online deposits and no-show fees
- Recurring appointments and waiting lists
- Customer accounts and booking history

---

Developed by [Oğulcan Kırtay](https://github.com/ogulcankirtay)

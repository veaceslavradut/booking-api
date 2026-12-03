# Booking API

[![CI](https://github.com/veaceslavradut/booking-api/actions/workflows/ci.yml/badge.svg)](https://github.com/veaceslavradut/booking-api/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-336791)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

A booking and payments backend for small service businesses such as salons, clinics and tutors.
Customers see free slots, book one, pay for it and get an email. Staff see their schedule.
Admins manage services, staff and working hours. The API runs end to end with one
`docker compose up`: payments use a built-in fake provider and the booking assistant uses a
rule-based parser until you add Stripe or Anthropic keys.

## What it does

- **Accounts and roles.** Register and log in to get a JWT. Roles are `ADMIN`, `STAFF` and `CUSTOMER`, enforced per endpoint. Login and registration are rate limited per client IP.
- **Services, staff and working hours.** Admins manage the catalog, who provides what, and one working interval per staff member and weekday. Deleting is a soft delete, so old bookings stay intact.
- **Availability with time zones.** Free slots follow working hours, service duration and existing bookings. Working hours are read in the business time zone. Clients can ask for slots in their own zone.
- **Bookings without double booking.** A booking holds its slot as `PENDING_PAYMENT`. The database itself rejects overlapping bookings for one staff member, even under concurrent requests.
- **Payment holds that expire.** An unpaid booking frees its slot after a timeout (15 minutes by default). A scheduled job cancels expired holds and marks paid bookings that have ended as `COMPLETED`.
- **Payments.** Stripe Checkout in test mode, with a signed webhook that confirms the booking. Without Stripe keys, a fake provider lets you complete the whole flow in the demo. Cancelling a paid booking refunds it.
- **Email notifications.** Customers get confirmation, cancellation and "payment refunded" emails; staff get "new booking" and cancellation emails. They are sent asynchronously after the database commit. Locally they land in Mailpit.
- **Smart assistant.** `POST /api/assistant/book` turns "Haircut on Friday after 6pm with Anna" into free slots. It uses Claude through Spring AI when `ANTHROPIC_API_KEY` is set. Without a key, or if the AI call fails, a rule-based parser answers instead, so the endpoint does not fail because of the AI. Requests are rate limited per user, and a shared per-minute budget caps the paid AI calls; above it the rules answer.

## Architecture

```mermaid
flowchart LR
    Client([Client / Swagger UI]) --> Controllers

    subgraph App[Spring Boot application]
        Controllers[Controllers<br/>REST, validation, roles] --> Services[Services<br/>business rules, transactions]
        Services --> Repos[Repositories<br/>Spring Data JPA]
        Services --> Pay{{PaymentGateway}}
        Services --> Intent{{IntentParser}}
        Services -. events after commit .-> Listener[Async email listener]
        Job[Maintenance job<br/>scheduled] --> Services
        Pay --> Stripe[Stripe adapter]
        Pay --> Fake[Fake adapter<br/>demo only]
        Intent --> Claude[Claude via Spring AI]
        Intent --> Rules[Rule-based parser]
    end

    Repos --> DB[(PostgreSQL 17<br/>Flyway migrations)]
    Stripe --> StripeAPI([Stripe])
    StripeAPI -- signed webhook --> Controllers
    Claude --> Anthropic([Anthropic API])
    Listener --> SMTP([SMTP server<br/>Mailpit locally])
```

Layers are enforced by an ArchUnit test: controllers call services, services call repositories, and entities never appear in the API.

### Data model

```mermaid
erDiagram
    users ||--o| staff_members : "is"
    users ||--o{ bookings : "books (customer_id)"
    staff_members ||--o{ working_hours : "works"
    staff_members ||--o{ staff_services : "provides"
    service_offerings ||--o{ staff_services : "provided by"
    staff_members ||--o{ bookings : "serves (staff_id)"
    service_offerings ||--o{ bookings : "booked as"
    bookings ||--o{ payments : "paid by"

    users {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar role "ADMIN, STAFF, CUSTOMER"
    }
    service_offerings {
        bigint id PK
        varchar name UK "case-insensitive"
        int duration_minutes
        numeric price
        boolean active
    }
    staff_members {
        bigint id PK
        bigint user_id FK, UK
        boolean active
    }
    staff_services {
        bigint staff_id PK, FK
        bigint service_id PK, FK
    }
    working_hours {
        bigint id PK
        bigint staff_id FK
        varchar day_of_week "one row per staff and day"
        time start_time
        time end_time
    }
    bookings {
        bigint id PK
        bigint customer_id FK
        bigint staff_id FK
        bigint service_id FK
        timestamptz start_at
        timestamptz end_at
        numeric price "copied from the service"
        varchar currency
        varchar status "PENDING_PAYMENT, CONFIRMED, CANCELLED, COMPLETED"
        varchar payment_id "provider payment id once paid"
        timestamptz hold_expires_at "set only while PENDING_PAYMENT"
    }
    payments {
        bigint id PK
        bigint booking_id FK
        varchar provider "STRIPE, FAKE"
        varchar provider_session_id "unique per provider"
        varchar provider_payment_id
        numeric amount
        varchar currency
        varchar status "PENDING, SUCCEEDED, FAILED, EXPIRED, REFUNDED"
        timestamptz expires_at
    }
```

### Booking flow

```mermaid
sequenceDiagram
    actor C as Customer
    participant API
    participant DB as PostgreSQL
    participant P as Payment provider
    participant M as Email (SMTP)

    C->>API: GET /api/availability
    API-->>C: free slots
    C->>API: POST /api/bookings
    API->>DB: insert booking (exclusion constraint checks overlap)
    API-->>C: 201, PENDING_PAYMENT, paymentDeadline
    C->>API: POST /api/bookings/{id}/payment
    API->>P: create checkout
    API-->>C: checkoutUrl
    C->>P: pay (Stripe page, or POST to the fake URL)
    P->>API: webhook (Stripe) or direct call (fake)
    API->>DB: payment SUCCEEDED, booking CONFIRMED
    API-)M: "Booking confirmed" email, after commit
```

## Quick start

You need Docker with Compose.

```bash
cp .env.example .env
docker compose up --build
```

| What | URL |
|------|-----|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| Health check | http://localhost:8080/actuator/health |
| Mailpit inbox (booking emails) | http://localhost:8025 |

The default `.env` uses the `demo` profile. It seeds these accounts, three services
(Haircut, Beard trim, Hair coloring) and working hours for two staff members.

| Role | Email | Password |
|------|-------|----------|
| Admin | `admin@booking.local` | `Admin123!` |
| Staff (Anna Novak, Mon-Fri 09:00-17:00) | `anna@booking.local` | `Staff123!` |
| Staff (Mark Ellis, Tue-Sat 11:00-19:00) | `mark@booking.local` | `Staff123!` |
| Customer | `customer@booking.local` | `Customer123!` |

Anna provides Haircut and Hair coloring. Mark provides Haircut and Beard trim.
In the demo profile the JWT key is random on each start, so tokens stop working after a restart.
The demo profile is for local use only: its passwords are public and its fake provider confirms
bookings without payment. Compose therefore publishes the API on `127.0.0.1`.
Working hours are in `Europe/Chisinau` by default.

## Example requests

The examples use `jq` to pick values out of responses. Replace `jq` with copy and paste if you
do not have it. `date -d` is GNU date; on macOS use `date -v+mon`.

```bash
BASE=http://localhost:8080

# 1. Log in as the demo customer and keep the token
TOKEN=$(curl -s -X POST $BASE/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"customer@booking.local","password":"Customer123!"}' | jq -r .accessToken)

# 2. List services and staff (public); note the ids
curl -s $BASE/api/services | jq '.content[] | {id, name}'
curl -s $BASE/api/staff

# 3. Free slots for service 1 with staff 1 on the next Monday (public)
DAY=$(date -d "next monday" +%F)
curl -s "$BASE/api/availability?serviceId=1&staffId=1&date=$DAY&timeZone=Europe/Chisinau"

# 4. Book the first free slot; the booking starts as PENDING_PAYMENT
START=$(curl -s "$BASE/api/availability?serviceId=1&staffId=1&date=$DAY" | jq -r '.slots[0].start')
BOOKING_ID=$(curl -s -X POST $BASE/api/bookings \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"serviceId\":1,\"staffId\":1,\"startAt\":\"$START\"}" | jq -r .id)

# 5. Start checkout. With the fake provider, checkoutUrl is an API endpoint
CHECKOUT_URL=$(curl -s -X POST $BASE/api/bookings/$BOOKING_ID/payment \
  -H "Authorization: Bearer $TOKEN" | jq -r .checkoutUrl)

# 6. "Pay" with the fake provider (demo only); the booking becomes CONFIRMED
curl -s -X POST "$CHECKOUT_URL" -H "Authorization: Bearer $TOKEN"

# 7. My bookings, then cancel (a paid booking is refunded)
curl -s $BASE/api/bookings/me -H "Authorization: Bearer $TOKEN"
curl -s -X POST $BASE/api/bookings/$BOOKING_ID/cancel -H "Authorization: Bearer $TOKEN"

# 8. Ask the assistant (works without an AI key; interpretedBy shows "rules" or "ai")
curl -s -X POST $BASE/api/assistant/book \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"message":"Haircut on Friday after 3pm with Anna"}'
```

The ids `1` are what a fresh demo database assigns (Haircut is service 1, Anna is staff 1).
Check step 2 if your data differs. Open http://localhost:8025 to see the confirmation and
cancellation emails. Errors use RFC 7807 problem JSON, for example `409` when a slot is taken.

With Stripe keys set, step 5 returns a Stripe Checkout URL instead. Open it in a browser and pay
with a Stripe test card. Stripe then calls `POST /api/payments/webhook`.

## Configuration

Everything is an environment variable with a default in `application.yml`. Copy `.env.example`
to `.env` to change them. Docker Compose passes them to the container, except the database and
SMTP settings: in compose the app always uses its own PostgreSQL and Mailpit.

| Variable | Required | Description | Default |
|----------|----------|-------------|---------|
| `SPRING_PROFILES_ACTIVE` | no | `demo` seeds demo data, allows the fake payment provider and a random JWT key | `demo` in `.env.example` and compose |
| `JWT_SECRET` | outside `demo` | HMAC key for JWTs, at least 32 characters | empty (random key in `demo`) |
| `JWT_TTL` | no | Token lifetime (ISO-8601) | `PT1H` |
| `STRIPE_SECRET_KEY` | no | Stripe test-mode key (`sk_test_...`). Empty selects the fake provider. Live keys are rejected | empty |
| `STRIPE_WEBHOOK_SECRET` | with Stripe | Webhook signing secret, e.g. from `stripe listen` | empty |
| `ANTHROPIC_API_KEY` | no | Enables Claude for the assistant. Empty selects the rule-based parser. Usage is billed by Anthropic | empty |
| `ANTHROPIC_MODEL` | no | Claude model id | `claude-opus-5-5` |
| `ANTHROPIC_TIMEOUT` | no | Timeout for the AI call before falling back to rules | `PT10S` |
| `ANTHROPIC_MAX_RETRIES` | no | Retries of a failed AI call (the rules answer instead) | `0` |
| `ASSISTANT_REQUESTS_PER_MINUTE` | no | Assistant requests per user and minute (`429` above it) | `10` |
| `ASSISTANT_AI_REQUESTS_PER_MINUTE` | no | AI calls per minute for all users together; the rules answer above it | `60` |
| `AUTH_REQUESTS_PER_MINUTE` | no | Login and registration attempts per client IP and minute | `20` |
| `PAYMENT_CURRENCY` | no | Currency of new bookings (ISO 4217, lower case) | `eur` |
| `PAYMENT_HOLD_TIMEOUT` | no | How long an unpaid booking keeps its slot | `PT15M` |
| `PAYMENT_HOLD_CHECK_INTERVAL` | no | How often expired holds are cancelled | `PT1M` |
| `PUBLIC_BASE_URL` | no | Base URL of the API as clients see it (checkout and redirect links) | `http://localhost:8080` |
| `BUSINESS_TIME_ZONE` | no | Zone in which working hours are read | `Europe/Chisinau` |
| `SLOT_STEP` | no | Distance between booking start times (5 minutes to 4 hours) | `PT15M` |
| `BOOKING_HORIZON` | no | How far ahead customers can book | `P90D` |
| `MAIL_HOST`, `MAIL_PORT` | no | SMTP server (Mailpit in compose) | `localhost`, `1025` |
| `MAIL_FROM` | no | Sender of booking emails | `Booking Demo <no-reply@booking.local>` |
| `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS` | for a real SMTP server | SMTP login and TLS | empty, `false` |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | no | PostgreSQL connection (compose sets these for the container) | `jdbc:postgresql://localhost:5432/booking`, `booking`, `booking` |
| `SERVER_PORT` | no | HTTP port | `8080` |

Compose-only variables (`APP_PORT`, `POSTGRES_*`, `MAILPIT_*_PORT`) are listed in `.env.example`.
Behind a reverse proxy, set `SERVER_FORWARD_HEADERS_STRATEGY=native` so rate limits see the
client IP rather than the proxy's.

To run the app from your IDE or terminal instead of Docker:

```bash
docker compose up -d postgres mailpit
./mvnw spring-boot:run
```

## Design decisions

- **Double booking.** The booking service checks the slot first, which gives a clear `409` in the normal case. The real guarantee is a PostgreSQL exclusion constraint (`ex_bookings_staff_overlap`, using `btree_gist`): no two non-cancelled bookings of one staff member may overlap in time. If two requests pass the check at the same moment, the database rejects one and the API returns `409`. Back-to-back bookings are allowed. See `V3__create_bookings.sql`.
- **Time zones.** Timestamps are stored as UTC (`timestamptz`). Working hours are local times in `BUSINESS_TIME_ZONE`, so daylight saving changes are handled when slots are calculated. Availability can return slots in the caller's zone. Booking requests take any UTC offset and compare instants.
- **Payment holds.** A new booking holds its slot until `hold_expires_at`. Opening a checkout extends the hold to cover the checkout page plus a short grace period. A scheduled job cancels expired holds. Each booking is cancelled in its own transaction with an optimistic version check, so a payment arriving at the same moment wins safely.
- **Webhook safety and idempotency.** The webhook verifies the `Stripe-Signature` header. Repeated events and unknown sessions are acknowledged without effect, because Stripe delivers events at least once. A partial unique index allows only one `SUCCEEDED` payment per booking. If a payment arrives for a booking that can no longer be confirmed, it is refunded.
- **Emails after commit.** Services publish events inside the transaction. `@Async @TransactionalEventListener` handlers send the email only after the commit, so a rolled-back change never sends an email and the request does not wait for SMTP. SMTP outages do not affect the health check.
- **AI with a safe fallback.** The assistant is not transactional, so a slow AI call holds no database connection. The AI only picks a service, staff member, date and time window from the real catalog. Slots come from the same code as `GET /api/availability`. Any AI failure (no key, timeout, bad answer) falls back to the rule-based parser.
- **Rate limits.** Fixed one-minute windows in memory: per client IP for login and registration (BCrypt is deliberately slow), per user for the assistant, plus a shared budget for AI calls so many accounts cannot multiply the bill. With several instances, a shared store such as Redis would be the next step.
- **Tests never call the paid API.** Without a key the AI parser is not created. The AI integration test replaces the Spring AI `ChatModel` with a mock and uses a dummy key.
- **Schema only through Flyway.** Hibernate runs with `ddl-auto: validate`. Services return DTOs, never entities.

## Running tests

```bash
./mvnw verify
```

This needs a running Docker engine, because integration tests start PostgreSQL and Mailpit
with Testcontainers. `verify` is also what CI runs on every push and pull request. It checks:

- Spotless (google-java-format). Run `./mvnw spotless:apply` to fix formatting.
- Checkstyle and PMD
- Unit tests and Testcontainers integration tests (JUnit 5, Mockito, MockMvc)
- ArchUnit architecture rules (layering, no entities in controllers or DTOs, no field injection)
- JaCoCo: at least 80% line coverage on the `service` packages

CI also builds the Docker image. The coverage report is uploaded as a build artifact.

```bash
./mvnw test -Dtest=ArchitectureTest   # one test class, no Docker needed
```

## Project structure

```text
src/main/java/dev/radut/booking/
  controller/   REST endpoints, validation, role checks, OpenAPI annotations
  service/      business rules, transactions, slot calculation, hold expiry, emails
  repository/   Spring Data JPA repositories
  domain/       JPA entities and enums
  dto/          request and response records
  mapper/       entity to DTO mapping
  payment/      PaymentGateway with Stripe and fake adapters
  assistant/    IntentParser with Claude (Spring AI) and rule-based implementations
  config/       security, JWT, payments, business settings
  exception/    global handler returning RFC 7807 problem details
src/main/resources/
  db/migration/ Flyway migrations (V1 to V4)
  db/demo/      demo seed data, loaded only with the demo profile
```

## Screenshots

Swagger UI at http://localhost:8080/swagger-ui.html. Use **Authorize** with a token from
`POST /api/auth/login` to try the protected endpoints.

![Swagger UI](docs/images/swagger-ui.png)

## License

[MIT](LICENSE)

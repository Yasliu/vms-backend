# VMS Backend

Spring Boot REST API for the Vehicle Management System. It owns all business rules; the Flutter Web frontend is a separate project and is not connected yet.

**Stack:** Java 21, Spring Boot 4.1.2, Maven (wrapper), Spring Web MVC, Spring Data JPA, Bean Validation, PostgreSQL driver, H2 (tests only), Actuator.

> **Just want to run everything?** See [`docs/RUN_LOCALLY.md`](docs/RUN_LOCALLY.md): one-time setup, the two commands to start, and troubleshooting.

## Database setup (PostgreSQL)

Credentials are never stored in git. Provide them either as **environment variables** or in a local **`.env`** file (git-ignored; real environment variables win over it).

1. Create the database and a dedicated user (as a PostgreSQL admin, e.g. `psql -U postgres`):
   ```sql
   CREATE ROLE vms_app LOGIN PASSWORD 'choose-a-strong-password';
   CREATE DATABASE vms OWNER vms_app;
   ```
2. Copy the template and fill in your values:
   ```bash
   cp .env.example .env
   ```

| Variable | Required | Default | Meaning |
|---|---|---|---|
| `DB_NAME` | yes | | Database name |
| `DB_USERNAME` | yes | | Database user |
| `DB_PASSWORD` | yes | | Database password |
| `JWT_SECRET` | yes | | Token signing key, at least 32 characters (`openssl rand -base64 48`) |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | first start | | Creates the first admin while no users exist (password 12-72 chars) |
| `REGISTRATION_CODE` | no | unset (sign-up off) | Shared code people must enter to sign up (at least 12 characters) |
| `JWT_TTL` | no | `30m` | Access token lifetime |
| `DB_HOST` | no | `localhost` | Host |
| `DB_PORT` | no | `5432` | Port |
| `DB_POOL_SIZE` | no | `10` | Hikari max pool size |
| `JPA_DDL_AUTO` | no | `update` | Hibernate schema mode (see note below) |
| `CORS_ALLOWED_ORIGINS` | no | `http://localhost:*,http://127.0.0.1:*` | Comma-separated browser origins allowed to call `/api/**`. Set to the real web app origin outside local development |

If a required variable is missing the app stops at startup and names the missing variables. `.env`, `.env.*` (except `.env.example`), `config/`, `application-local*.properties`, `*.pem` and `*.key` are git-ignored.
Alternative to `.env`: a git-ignored `config/application.properties` is also read by Spring Boot automatically.

Check connectivity: `GET /actuator/health` returns `"db": {"status": "UP"}` when the database is reachable (no connection details are exposed).

**Schema note:** `JPA_DDL_AUTO=update` lets Hibernate create/alter tables for local development. Move to Flyway migrations and `validate` before production. If you ran an earlier version of this project against your database, drop the old `vehicles` table first; its columns were different.

## Run

```bash
./mvnw spring-boot:run     # needs the DB variables above
./mvnw verify              # compile + all tests (uses in-memory H2 only, never your real database)
```

## Architecture (`com.vms`)

| Package | Responsibility |
|---|---|
| `controller` | HTTP only: map requests/responses, trigger validation |
| `service` | Business rules and transactions |
| `repository` | Spring Data JPA access (+ `Specification`s for search) |
| `entity` | JPA entities and enums |
| `dto` | Request/response records with Bean Validation annotations (entities never leave the API) |
| `exception` | Domain exceptions + `GlobalExceptionHandler` (RFC 7807 `application/problem+json`) |
| `config` | Configuration, including the startup database-settings check |

## Authentication

`POST /api/v1/auth/login` with `{"email","password"}` returns `{"accessToken","tokenType":"Bearer","expiresIn","email"}`. `POST /api/v1/auth/register` with `{email, password, registrationCode}` creates an account (only when `REGISTRATION_CODE` is set) and returns the same token body. Send `Authorization: Bearer <accessToken>` on every other `/api/**` call; missing, invalid or expired tokens get 401 `problem+json`. Full contract, error shapes and secret handling: [`docs/AUTH_CONTRACT.md`](docs/AUTH_CONTRACT.md).

## Vehicles API (`/api/v1/vehicles`, requires a bearer token)

Fields: `id` (generated), `vehicleNumber`, `company`, `type`, `brand`, `model`, `status` (`ACTIVE`, `INACTIVE`, `MAINTENANCE`; defaults to `ACTIVE` on create).

| Method | Path | Notes |
|---|---|---|
| POST | `/` | 201 + `Location` |
| GET | `/?status=&type=&company=&assigned=&q=&page=&size=&sort=` | Paged (default 20, max 100, sorted by `id`); `sort=vehicleNumber,desc`; `q` searches number, company, type, brand, model; `assigned=true` / `false` = has a driver or not |
| GET | `/{id}` | 404 if unknown |
| PUT | `/{id}` | Full update of the editable fields |
| DELETE | `/{id}` | 204 |

**Business rule:** `vehicleNumber` is unique. It is normalised (trimmed, whitespace collapsed, upper-cased) before comparison, so `dhaka 1` and `DHAKA  1` clash. Enforced in `VehicleService` and backed by a database unique constraint. Violations return **409** with `DuplicateVehicleNumberException`'s message.

Every error is `application/problem+json` (`status`, `title`, `detail`, `instance`): 400 validation (with per-field `errors`), malformed JSON, bad id/status/sort; 404 not found; 405 method not allowed; 409 duplicate vehicle number; 415 wrong content type; 500 generic message only (details are logged, never returned).

POST/PUT bodies use request DTOs and responses use `VehicleResponse`; JPA entities are never serialised.

## Fleet management

Drivers, vehicle documents with expiry tracking, maintenance, driver-to-vehicle assignment, an expiry list and a dashboard, all behind the same bearer token:

| Path | What |
|---|---|
| `/api/v1/drivers` | Driver CRUD, search, licence-expiry and assignment filters |
| `/api/v1/documents` | Vehicle documents (type, number, issue/expiry dates), filter by vehicle, type, expiry state |
| `/api/v1/maintenance` | Services and repairs with status workflow, cost, overdue flag; keeps the vehicle's status in step |
| `/api/v1/assignments` | Put a driver in a vehicle, end it, keep the history |
| `GET /api/v1/expiries` | Expired and soon-to-expire documents and licences in one list |
| `GET /api/v1/dashboard` | Fleet counts, what needs attention, upcoming work |

Documents can carry a PDF, PNG or JPEG file (up to 5 MB, checked by content, stored in PostgreSQL). Every list supports `q`, filters, `sort` and paging on the server, and `POST /api/v1/assignments/change` swaps a vehicle's driver in one step. Endpoints, fields, business rules and the exact meaning of "expiring soon" are in [`docs/FLEET_API.md`](docs/FLEET_API.md). Settings: `EXPIRY_WARNING_DAYS` (default 30) and `FLEET_TIME_ZONE` (default `UTC`).

## Deploying on Supabase

Supabase exposes unprotected `public` tables through its REST API. Run the one-off script in [`docs/SUPABASE_SECURITY.md`](docs/SUPABASE_SECURITY.md) (Row Level Security on every table, including ones created later); it does not affect this backend.

## Free hosting: cold starts and pausing

On free plans the first request after a quiet spell is slow, and that is not a bug:

- **Render** stops a free web service after about 15 minutes without traffic. Waking it takes roughly a minute (start the container, about 20 seconds for Spring to boot, then the first database connection). The web app allows 90 seconds for sign-in and sends a wake-up request as soon as the login screen opens, so the server is already starting while the person types.
- **Supabase** pauses a free project after about a week without database traffic; the backend then cannot start (`tenant/user ... not found`) until the project is resumed in the dashboard.

To avoid both, point a free uptime monitor (UptimeRobot, cron-job.org, ...) at `https://<your-service>.onrender.com/actuator/health` every 5 to 10 minutes. That keeps the service awake, and because the health check also queries the database it counts as database traffic, so the Supabase project stays active too. In Render, set the service's *Health Check Path* to `/actuator/health`.

Password hashing is not the slow part: a BCrypt check takes well under 100 ms.

## Not done yet

- **Roles beyond ADMIN, login rate limiting / lockout, token refresh and revocation.** Tokens are valid until they expire.
- **Object storage for document files:** files live in PostgreSQL (fine for thousands of 5 MB files); move them to S3 or Supabase Storage for a much larger archive.
- **DB migrations:** Flyway + `JPA_DDL_AUTO=validate` before production.

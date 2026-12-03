# Fleet API

Everything below sits under `/api/v1` and needs `Authorization: Bearer <accessToken>` (see [`AUTH_CONTRACT.md`](AUTH_CONTRACT.md)). Errors are `application/problem+json`.

| Status | Meaning here |
|---|---|
| 400 | A field is invalid (per-field `errors` list), the JSON is malformed, or a filter value is not recognised. Also used for field rules such as "expiry date before issue date". |
| 401 | Missing, invalid or expired token. |
| 404 | The resource, or the vehicle/driver it refers to, does not exist. |
| 409 | A driver with that licence number already exists (`licenseNumber` is returned in the body). Duplicate vehicle numbers also return 409. |
| 422 | The request is well formed but the fleet's current state forbids it, for example assigning a vehicle that already has a driver. `detail` is a plain sentence meant to be shown to people. |

Lists are paged: `?page=0&size=20&sort=field,asc` (size at most 100) and return `{content, page, size, totalElements, totalPages}`. Search is `q=`. Searching, filtering, sorting and paging all happen in the database, never in the client.

**Sorting.** `sort=property,direction[,ignorecase]`, repeatable (`sort=type,asc&sort=expiryDate,asc`). Any property of the resource works, and related ones too (`vehicle.vehicleNumber`, `driver.fullName`). Unknown properties are a 400. Examples: `/vehicles?sort=vehicleNumber,desc`, `/vehicles?sort=company,asc,ignorecase`, `/documents?sort=expiryDate,asc`, `/maintenance?sort=cost,desc`, `/assignments?sort=driver.fullName,asc`. Each list has a sensible default order (below). Filter values are case sensitive enums; unknown values are a 400.

## Vehicles (`/vehicles`)

Status is `ACTIVE`, `INACTIVE` or `MAINTENANCE`. Existing CRUD, plus the filters `type=` and `company=` (exact, case-insensitive) and `assigned=true|false` (has an active driver or not), alongside `status=` and `q=`.

Default sort: `id`. Rules added by the fleet features:

- A vehicle with an active driver cannot be set to `INACTIVE` or `MAINTENANCE`, nor deleted (422: end the assignment first).
- Deleting a vehicle also deletes its documents, maintenance records and assignment history.

## Drivers (`/drivers`)

| Method | Path | Notes |
|---|---|---|
| POST | `/` | 201 + `Location` |
| GET | `/?q=&status=&licenseStatus=&assigned=` | `q` searches name, licence number, phone and email. Default sort: `fullName`. |
| GET / PUT / DELETE | `/{id}` | |

Body: `fullName`\*, `phone`, `email`, `licenseNumber`\*, `licenseExpiryDate`\* (`yyyy-MM-dd`), `status` (`ACTIVE` (default), `ON_LEAVE`, `INACTIVE`; on update, omitted means unchanged).

Response adds `licenseStatus` (see *Expiry*), `licenseDaysRemaining`, `currentVehicleId` and `currentVehicleNumber` (set while assigned).

Rules: the licence number is stored trimmed, whitespace-collapsed and upper-case and is unique (409). A driver with an active assignment cannot be set to `ON_LEAVE`/`INACTIVE` or deleted (422). Deleting a driver removes their assignment history.

## Documents (`/documents`)

A document has its details (type, number, dates, notes) and, optionally, **one file** (PDF, PNG or JPEG).

| Method | Path | Notes |
|---|---|---|
| POST | `/` | 201 + `Location` |
| GET | `/?vehicleId=&type=&expiryStatus=&q=` | Default sort: `expiryDate`, soonest first. `q` searches number, title and vehicle number. |
| GET / PUT / DELETE | `/{id}` | |

Body: `vehicleId`\*, `type`\* (`REGISTRATION`, `INSURANCE`, `TAX_TOKEN` (the tax token), `FITNESS_CERTIFICATE`, `PERMIT`, `OTHER`), `title` (required for `OTHER`), `documentNumber`, `issueDate`, `expiryDate` (omit for documents that never expire), `notes`.

The response also has `hasFile`, `fileName`, `fileContentType` and `fileSize` (null when there is no file).

Rules: the expiry date cannot be before the issue date (400 on `expiryDate`). A document cannot be moved to another vehicle (422).

### Document files

| Method | Path | Notes |
|---|---|---|
| POST | `/documents/{id}/file` | `multipart/form-data` with one part named `file`. Attaches the file, or replaces the existing one. Returns the document. |
| GET | `/documents/{id}/file` | The bytes, with the real `Content-Type` and `Content-Disposition: inline` (`?download=true` makes it an attachment). 404 if there is no file. |
| DELETE | `/documents/{id}/file` | 204; the document stays. |

- Accepted: **PDF, PNG, JPEG, at most 5 MB** (exactly 5 MB is fine). The type is decided from the file's first bytes, **not** its name or the `Content-Type` the client sends, so a renamed `.html` or `.exe` is refused (400 on `file`: `must be a PDF, PNG or JPEG file`). An empty file is a 400 (`must not be empty`); a bigger one is **413**.
- The stored name is cleaned: no path, no control characters or quotes, and an extension that matches the real type.
- Downloads are sent with `X-Content-Type-Options: nosniff` and `Cache-Control: no-store, private`, and need the bearer token like every other call (so a browser cannot use a plain link; the web app fetches the bytes and opens them).
- Files are stored in PostgreSQL, in `vehicle_document_files`, apart from the document row so listing documents never loads them. They are deleted with their document, and with their vehicle (`ON DELETE CASCADE`). Editing a document keeps its file.
- **Why the database:** it works unchanged on hosts with a temporary disk (Render redeploys wipe the disk) and needs no extra service. At 5 MB per file it suits thousands of documents; for much more, move the bytes to object storage (S3 or Supabase Storage) behind the same endpoints.

## Maintenance (`/maintenance`)

| Method | Path | Notes |
|---|---|---|
| POST | `/` | 201 + `Location` |
| GET | `/?vehicleId=&status=&type=&scheduledFrom=&scheduledTo=&overdue=&q=` | Default sort: `scheduledDate`, newest first. |
| GET / PUT / DELETE | `/{id}` | |

Body: `vehicleId`\*, `type`\* (`ROUTINE_SERVICE`, `REPAIR`, `INSPECTION`, `TIRE_CHANGE`, `OTHER`), `description`\*, `status` (`SCHEDULED` (default), `IN_PROGRESS`, `COMPLETED`, `CANCELLED`; omitted on update means unchanged), `scheduledDate`\*, `completedDate`, `cost` (at most 2 decimals, not negative), `odometerKm`, `serviceProvider`, `notes`.

Response adds `overdue`: still `SCHEDULED` although the scheduled date has passed.

Rules:

- `COMPLETED` and `CANCELLED` are final: the status cannot change again (the other details can still be corrected).
- `completedDate` is only allowed for `COMPLETED` (400 otherwise), defaults to today and cannot be in the future.
- Work can only start (`IN_PROGRESS`) on a vehicle that is not `INACTIVE` and has no driver (422).
- While any record is `IN_PROGRESS` the vehicle is `MAINTENANCE`. When the last one is completed, cancelled or deleted the vehicle becomes `ACTIVE` again. A vehicle someone put under maintenance by hand is left alone.
- A record cannot be moved to another vehicle (422).

## Assignments (`/assignments`)

| Method | Path | Notes |
|---|---|---|
| POST | `/` | Body `{vehicleId, driverId, notes}`; 201 + `Location` |
| POST | `/{id}/end` | Ends the assignment (it stays as history); 422 if already ended |
| GET | `/?active=&vehicleId=&driverId=&q=` | Default sort: newest first |
| GET | `/{id}` | |

(`POST /{id}/end` rather than `DELETE`/`PATCH`: the record is kept, and the CORS policy allows `GET, POST, PUT, DELETE`.)

### Changing the driver

`POST /assignments/change` with `{vehicleId, driverId, notes}` gives a vehicle that already has a driver a **different** one in a single transaction: the current assignment ends (and stays as history) and the new one starts. Returns 201 and the new assignment.

It applies every rule of assigning to the new driver (active, licence not expired, not already driving another vehicle) and checks everything **before** changing anything, so a refusal (422) leaves the current driver exactly as they were. It is also a 422 if the vehicle has no driver (use assign) or the driver is already driving this vehicle.

Assigning requires an `ACTIVE` vehicle, an `ACTIVE` driver whose licence has not expired, and that neither already has an active assignment (422 with a sentence naming who or what is in the way). One driver per vehicle and one vehicle per driver is also enforced by unique database constraints, so two simultaneous requests cannot both succeed.

## Expiry

One definition, used by documents, licences, the filters, the expiry list and the dashboard (`ExpiryPolicy`):

| `*Status` | When |
|---|---|
| `EXPIRED` | the expiry date is before today |
| `EXPIRING_SOON` | today up to today + `EXPIRY_WARNING_DAYS` (a date is valid through the end of that day, so the expiry date itself is still "expiring soon" with 0 days left) |
| `VALID` | later than that |
| `NO_EXPIRY` | documents with no expiry date |

"Today" is read in `FLEET_TIME_ZONE` (default `UTC`; set e.g. `Asia/Dhaka`), so items do not expire hours early or late. Statuses are computed on every read and never stored.

### `GET /expiries?days=&status=`

Documents and driver licences that are expired or expire within `days` (1 to 365, default `EXPIRY_WARNING_DAYS`), most urgent first. `status` may be `EXPIRED` or `EXPIRING_SOON`. Items: `{kind: VEHICLE_DOCUMENT|DRIVER_LICENSE, itemId, title, subject, subjectId, expiryDate, daysRemaining, status}`. Documents of `INACTIVE` vehicles and licences of `INACTIVE` drivers are left out because they are out of service.

## Dashboard (`GET /dashboard`)

```json
{
  "vehicles":  {"total", "active", "inactive", "underMaintenance", "assigned", "available"},
  "drivers":   {"total", "active", "onLeave", "inactive", "assigned", "available"},
  "documents": {"total", "expired", "expiringSoon"},
  "licenses":  {"expired", "expiringSoon"},
  "maintenance": {"scheduled", "inProgress", "overdue", "completedLast30Days", "costLast30Days"},
  "expiryWarningDays": 30,
  "vehiclesByType": {"Truck": 6, "Van": 4},
  "upcomingExpiries": [ /* the 5 most urgent expiry items */ ],
  "upcomingMaintenance": [ /* the next 5 scheduled jobs */ ]
}
```

`available` means active and without a driver. Expired and expiring-soon counts exclude out-of-service (inactive) vehicles and drivers; `documents.total` counts all documents.

## Upgrading an existing database

Two values were renamed: vehicle status `UNDER_MAINTENANCE` is now `MAINTENANCE`, and document type `ROAD_TAX` is now `TAX_TOKEN`. Hibernate never alters an existing table's CHECK constraint, so on PostgreSQL the backend converts old databases itself at startup (`LegacyEnumMigration`): it drops the stale constraint, converts the rows and adds the constraint back with the new values, in one transaction. It does nothing on a fresh or already converted database, so it is safe on every start. It was tested by booting the new version over a database created by the previous one.

## Settings

| Variable | Default | |
|---|---|---|
| `EXPIRY_WARNING_DAYS` | `30` | 1 to 365; the app refuses to start outside that range |
| `FLEET_TIME_ZONE` | `UTC` | any Java time zone id; an invalid one stops startup with a clear message |

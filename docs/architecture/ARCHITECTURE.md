# Architecture — EV Rental Platform

High-level shape of the system. The decisions here are not new: they were locked
in the original Phase 1 plan and are restated so the diagram has a written
counterpart. Where the front end has since moved on from that plan, this file
records what is actually true today.

**Diagram:** [`ev-rental-architecture.excalidraw`](./ev-rental-architecture.excalidraw)
(editable — open at excalidraw.com), rendered to
[`.svg`](./ev-rental-architecture.svg) and [`.png`](./ev-rental-architecture.png).
Regenerate with `python3 docs/architecture/build_diagram.py`.

---

## The one-paragraph version

A multi-tenant web platform for running electric-bike rental fleets. A React
admin app talks to a Spring Boot REST API over HTTPS. The API authenticates with
JWT, resolves which tenant the caller belongs to, and pushes that tenant id down
into the database session — PostgreSQL Row-Level Security does the actual
isolation, so a query cannot return another tenant's rows even if application
code forgets to filter. Anything slow or scheduled (SMS reminders, the weekly
billing run) leaves the request path and runs async. External providers sit
behind that async boundary.

---

## Tiers

### Clients

| | Phase | Notes |
|---|---|---|
| Admin web app | 1 | React 19, Vite, TypeScript, MUI, TanStack Query, React Hook Form + Zod |
| Rider mobile app | 2 | Rent, pay, raise a ticket |
| Field engineer app | 2 | Job cards, repair cost, QC |

The admin app is the only Phase 1 client. It currently runs entirely against
mock JSON in `frontend/app/src/lib/api/*` — every fixture is shaped as the API
response we intend to ask for, so `frontend/app/src/types/` **is** the draft API
contract. When the backend lands, `lib/api/client.ts` is the single swap point;
no screen changes.

### Edge

Nginx: TLS termination, static asset serving, rate limiting. Nothing clever.

### API — Spring Boot 4.1 / Java 21

Cross-cutting band, applied to every request:

- **Spring Security + JWT.** 15 minute access token, 7 day refresh, rotation on
  refresh, revocation recorded in `refresh_tokens.revoked_at`. BCrypt for passwords.
- **TenantFilter.** Reads the `tenant_id` claim and issues
  `SET LOCAL app.tenant_id = '<uuid>'` at the start of the transaction.
- **Role gate.** `SUPER_ADMIN` / `FLEET_ADMIN` / `FLEET_STAFF` / `SERVICE_MANAGER`.

Module boundaries (`com.evrental.*`):

| Module | Owns |
|---|---|
| `auth` | login, refresh, me, password reset |
| `platform` | super-admin: tenants, plans, inquiries, analytics |
| `vehicle` | bike CRUD, state machine (9 states), lifecycle events, bulk CSV import |
| `rider` | rider CRUD, KYC, Aadhaar masking |
| `assignment` | assign bike to rider, exchange, deboard. Deboard/exchange call `ServiceJobFacade` to open a service job |
| `service` | service management — 4 tables, 7 REST endpoints, state machine, QC gate, async charge event. See [`docs/backend/SERVICE_MANAGEMENT.md`](../backend/SERVICE_MANAGEMENT.md) |
| `payment` | rider charges (from service job close), weekly payment run, receipts, overdue, dunning |
| `user` | user CRUD, role management, RBAC |
| `shared` | cross-tenant blacklist (keyed by phone, read across tenants) |
| `notification` | email and SMS dispatch |
| `excel` | `.xlsx` bulk import for the 150-bike migration |
| `scan` | reading Aadhaar cards and chassis numbers into the rider and vehicle forms. See [Document scanning](#document-scanning) |
| `common` | exceptions, DTOs, util |

### How modules talk to each other

| From → To | How | Why |
|-----------|-----|-----|
| Service → Vehicle | Same transaction | Bike state must change instantly |
| Service → Payment | Background thread (`@Async`) | Charge only matters at next payment run |
| Assignment → Service | Java interface (`ServiceJobFacade`) | One owner per module — clean boundary |

### Data

**PostgreSQL 16** is the only Phase 1 datastore. Flyway owns the schema.

Tenant isolation is enforced in the database, not the application:

```sql
ALTER TABLE bikes ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON bikes
  USING (tenant_id::text = current_setting('app.tenant_id', true));
```

Every domain table carries `tenant_id uuid NOT NULL`. Super-admin endpoints
bypass RLS deliberately and explicitly, never by accident.

Redis (cache, sessions, rate limits) and object storage (rider documents,
chassis photos) are Phase 2. Phase 1 does not need them and adding them early
buys nothing but operational surface.

### Document scanning

The `scan` module pre-fills the rider and vehicle forms from a photo or PDF.
Packages: `com.evrental.scan` (parsers, `ScanService`, `ScanController`,
`ScanStatsController`, `ScanCopySweeper`), `scan.ocr` (`OcrEngine`:
`TesseractCliEngine` or `NoOcrEngine`) and `scan.store` (`DocumentStore`:
`S3DocumentStore` or `DisabledDocumentStore`). One row per scan goes to
`document_scans` (V030, RLS): field names only, never values.

Endpoints, all under `/api/v1/scans` and open to `SUPER_ADMIN`, `FLEET_ADMIN`
and `FLEET_STAFF` unless noted:

| Endpoint | Does |
|---|---|
| `POST /aadhaar` | card photo or e-Aadhaar PDF (multipart; optional `password`, `keepCopy`) |
| `POST /aadhaar/parse` | what the phone already decoded; nothing uploaded |
| `POST /chassis`, `POST /chassis/parse` | chassis plate or RC photo; typed or device-read text |
| `POST /{id}/confirm` | called once the form is saved; records which fields staff edited |
| `GET /capabilities` | `{ocr, storage}`, so the screens offer only what works |
| `GET /stats?days=30` | admins only; per kind and source: `scans`, `confirmed`, `firstTimeRight` (confirmed with no edited field), `rate` (`firstTimeRight / confirmed`, `null` when nothing is confirmed). `days` is 1 to 365, else 422 |

`GET /api/v1/riders/{riderId}/aadhaar-copy` (admins only) returns a
five-minute signed link to the stored masked copy; each link issued is logged.

Flow for an Aadhaar file: secure QR (signature checked), then old QR, then the
e-Aadhaar PDF's text layer, then OCR as the fallback. Chassis photos go
straight to OCR; the chassis endpoint takes photos only (a PDF is refused with
`PHOTO_ONLY`). Each field carries a confidence: `HIGH` (signed QR or checked
PDF text), `MEDIUM` (unsigned QR), `LOW` (any OCR, the server's or the
device's).

Uploads: a photo may be 8 MB (`IMAGE_TOO_LARGE` above that), an e-Aadhaar PDF
3 MB (`PDF_TOO_LARGE`), both under the 10 MB multipart limit (413 above it).
At most two file scans run at once; a third waits 5 seconds and then gets 503.
The file is read only once a slot is held, and multipart parts stay in memory
(`file-size-threshold` = the file limit), so a rider's document never touches
disk.

Masking comes before storage: a copy is stored only when the client sets
`keepCopy=true`, and only after the first 8 Aadhaar digits are blacked out
(every printed copy of the number, including words OCR was unsure of) and the
QR is covered. Nothing is stored when no QR was found on the photo (an
old-format QR holds the whole number), when no valid number ending in the last
4 digits the scan read can be located, or for a PDF. `ScanCopySweeper` runs
nightly and deletes copies whose scan was not confirmed within 24 hours; it
clears the key first and deletes only what it claimed, so a scan confirmed
meanwhile keeps its copy.

File uploads are skipped by `TenantFilter` so a slow parse holds no pooled
connection; `ScanLog` opens its own short transaction under the caller's tenant.

Configuration:

| Variable | Meaning |
|---|---|
| `SCAN_OCR_ENGINE` | `tesseract` or `none` (unset = `none`). `tesseract` needs the binary on the host; the Docker image has it |
| `SCAN_STORAGE_ENABLED` | `true` to keep masked copies (default `false`) |
| `SCAN_STORAGE_ENDPOINT` | blank for AWS S3; the store's URL for MinIO or R2 |
| `SCAN_STORAGE_REGION`, `SCAN_STORAGE_BUCKET`, `SCAN_STORAGE_ACCESS_KEY`, `SCAN_STORAGE_SECRET_KEY` | required when storage is enabled; boot fails otherwise |

Objects are put with SSE-AES256. AWS S3 and R2 accept that as is; a
self-hosted MinIO needs `MINIO_KMS_SECRET_KEY` set (a KMS) or it rejects the
put.

### Async and scheduled

Phase 1 uses `@Async` on a `ThreadPoolTaskExecutor` — a queue is not worth
running for one reminder job. RabbitMQ arrives in Phase 2 when retries,
dead-lettering and multiple consumers start to matter. Jobs: the Monday SMS
reminder and the weekly billing run.

### External

SMTP (MailHog locally) then a real SMS gateway in Phase 1. WhatsApp and a
payment gateway in Phase 2. GPS / telematics in Phase 3 — the bikes already
carry trackers and smart locks.

---

## Rules that shape the design

These come from `docs/BUILD.md` and hold everywhere:

- **Tenant data is filtered server-side, by the logged-in user. Never trust the
  frontend.** RLS is the enforcement, not a convention.
- **Foreign keys are enforced in the database.**
- **Money and audit rows are append-only.** A correction is a new row, never an
  edit. This is why the audit log screen is read-only by design.
- **Every list is paginated.** No endpoint returns "all".
- **Money is minor units (paise) on the wire**, integer, never a float.
- **SMS is async, through the queue.**
- **Audit log on money, KYC and blacklist.**
- **Aadhaar is never stored in full** — masked only.

---

## Where the plan and reality differ

The original Phase 1 plan (recoverable at `git show 1032005:docs/PHASE_1_PLAN.md`)
specified shadcn/ui + Tailwind and a thinner domain. The front end that actually
got built diverges in two ways worth recording:

1. **UI library is MUI, not shadcn/Tailwind.** The signed-off wireframe shipped
   its own design system ("Nocturne"), transcribed into
   `frontend/app/src/theme/`. Screens consume the theme and shared components,
   never raw hex.
2. **The domain is richer than the plan's `bikes / riders / rentals / payments`.**
   It now carries a nine-state vehicle lifecycle including `RECOVERY`, rider
   identity verification, two billing cycles, service queues, a recovery board
   and an audit trail. `frontend/app/src/types/` is the current truth; the
   backend should be built against it rather than the older schema sketch.

Neither is a problem — the front end was deliberately built first, against mock
JSON, so that the schema would be argued about on screen before it was written
into migrations. But the backend must be built from `src/types/`, not from the
older table list.

---

## Open question

One contract conflict is still unresolved and needs Ashok:

**Does the per-rider payment day or the fixed Wednesday→Tuesday period govern
billing?** The prototype offers all seven days per rider *and* a fixed weekly
period. Both cannot be true. We capture `paymentDay` and display it, and it
drives no calculation. See the contract table in
`docs/superpowers/plans/2026-09-07-prototype-ui-components.md`.

## React Native client foundation (December 2026)

The rider-only mobile client lives in `mobile/` (Expo / React Native, Android and iOS). It uses the existing HTTP API and database through the server, with no direct database connection or new endpoints. Its five tabs reproduce the rider web phone hierarchy: Home, My Vehicle, Service, Payments and Profile. Staff UI is on hold and its route group is excluded from the active navigator. Rider login uses the existing email/password RIDER account flow. Requests and receipt downloads use only `/rider/me` endpoints.

`packages/shared/src` is the single implementation of transport, auth/vehicle/dashboard/rider calls, formatting, labels, role helpers, rider request schemas and presentation helpers, raw design tokens and validation motion metrics. Web compatibility modules preserve existing import paths and fixture-double tests. API types remain authoritative in `frontend/app/src/types`, re-exported by shared. Browser tokens stay in sessionStorage; mobile tokens use an injected Expo SecureStore adapter with serialized persistence and session-generation guards. Query caches are cleared on account changes. Mobile requests only the permissions its implemented features need. See `mobile/README.md` for scope and checks.

## Downloaded receipt design

Rider web and mobile downloads receive their PDF from `payment.ReceiptPdf` through the existing rider receipt endpoint. The approved printable design (mint confirmation badge, prominent amount and rounded details panel) is defined in `backend/src/main/resources/receipts/design.properties`; the fixture-only web generator consumes the same design and PDF page template. Downloaded PDFs stay light regardless of the app colour mode. Payment method captions use the actual collection method, references are included when present, and long names/references wrap and extend the single receipt page. The server resolves missing Unicode glyphs from installed system fonts, including the Noto fonts already shipped in the runtime image. Payment amounts, Kolkata dates, issuance, access checks and the API contract are unchanged.


## Rider security deposits

The rider register records the agreed deposit plan. `payment.DepositLedger` records the verified opening balance, top-ups, repair deductions and approved refunds in integer paise. V036 applies forced tenant RLS and a composite rider foreign key. The ledger is append-only, and deposit writes for each rider are serialized against the rider row. Repair deductions commit with the workshop close, and refunds commit with settlement approval.

The profile reflects the amounts recorded at onboarding. V037 carries over recorded amounts for older accounts whose legacy deposit figures have no prior deductions or approved refunds. The profile shows **Not recorded** where those records do not establish a balance. The pre-existing `depositHeld` field remains a compatibility projection for ledger-backed balances. The audit log reads top-ups, deductions and approved refunds directly from the deposit ledger. Rider account history shows top-ups, service deductions and approved refunds as separate entries and keeps them out of rent dues.

## Stored payment receipts

`payment.ReceiptDocuments` stores one immutable PDF per payment in the same transaction as collection recording. V034 adds `payment_receipt_documents` with forced tenant RLS, a tenant/payment composite foreign key, PDF validation and an update-rejection trigger. Both staff and rider receipt paths read that snapshot; pre-V034 collections are materialized once on first access under a transaction advisory lock. Access and reversal checks still run before retrieval. Generating the snapshot does not mark issuance: the rider endpoint retains the first successful request timestamp.

On staff and rider web, Preview sits beside Download and renders the receipt PDF in a dialog with PDF.js loaded on demand. The staff preview uses the existing PDF read. Staff download and print record issuance, and the first successful rider preview or download records issuance through the rider receipt endpoint.

Mobile Preview renders the stored PDF inside a native modal using a local, bundled PDF.js renderer in WebView. It has no network sources, external navigation or viewer-app handoff. Preview and Download share a session-scoped private file and deduplicate concurrent reads. Logout clears the private files and query cache; user-exported copies remain in the selected folder.

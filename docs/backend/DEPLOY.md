# Deploying

V036 adds the rider deposit ledger. Drain API instances running the previous release before enabling deposit writes on the new release, so an old instance cannot record a deposit movement outside the ledger. V037 carries forward the already-recorded plan and payment for older rider accounts with no prior deposit deductions or approved refunds.

The stack is in three pieces because it has to be.

| Piece | Host | Why there |
|---|---|---|
| Frontend | Netlify | Static bundle, already built and uploaded by CI |
| API | Render (or Fly.io / Railway) | **Netlify cannot host it** — it runs static assets and Node/Go serverless functions, not a JVM process holding a connection pool |
| Postgres | Neon | Netlify DB *is* Neon, and it hands out an ordinary `postgresql://` URL any external backend can use |

So "the Netlify database" and "the database the API talks to" are the same
instance. Only the compute is split.

---

## 1. Postgres (Neon)

Create the database — either through Netlify DB (which provisions Neon) or
Neon directly. Then take the **pooled** connection string, the host with
`-pooler` in it.

Convert it to JDBC form for `DB_URL`:

```
postgresql://user:pass@ep-x-123-pooler.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
→ DB_URL       jdbc:postgresql://ep-x-123-pooler.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
  DB_USER      user
  DB_PASSWORD  pass
```

Two things are not optional:

- **`sslmode=require`.** Neon refuses connections without it.
- **The pooled endpoint.** Neon caps direct connections well below what a JVM
  pool will open. Keep `DB_POOL_SIZE` small too — 5 is plenty.

**Tenant isolation survives transaction pooling.** `TenantFilter` sets the
tenant with `set_config('app.tenant_id', ?, true)`, and that `true` makes it
`SET LOCAL` — scoped to the transaction, released at commit. A pooler handing
the same connection to another request cannot carry the previous tenant with
it. If that flag ever becomes `false`, tenants leak silently and no test
catches it. It must stay `true`.

Flyway runs the migrations on first boot. Nothing to load by hand.

**Neon scales to zero.** The first request after an idle period waits for the
database to wake — usually a second or two. Not a bug, and not worth a
keepalive ping for a demo.

## 2. API (Render)

`render.yaml` in the repo root is the blueprint; `backend/Dockerfile` already
builds a layered, non-root, JRE-only image. Connect the repo as a Blueprint, or
create a Docker web service by hand with the same variables.

Set, beyond the database ones above:

| Variable | Value |
|---|---|
| `JWT_SECRET` | 32+ random bytes, generated per environment |
| `AADHAAR_ENCRYPTION_KEY` | 32 random bytes, base64, generated per environment — the AES-256 key Aadhaar numbers are encrypted with at rest |
| `CORS_ALLOWED_ORIGINS` | the Netlify origin, exactly — `https://<site>.netlify.app`, no trailing slash, no wildcard |
| `APP_BOOTSTRAP_ADMIN_EMAIL` / `_PASSWORD` | the first admin, created at boot if missing |

`AADHAAR_ENCRYPTION_KEY` has no default, like `JWT_SECRET`: a deployment that
forgets it fails at boot rather than storing Aadhaar numbers under a key
everyone has. The register encrypts each number with AES-256-GCM and a fresh
random IV (`AadhaarCipher`), the database holds only ciphertext, and the API
never returns the number — not even masked. The key lives only in the
environment; no user, role, or API can read it.

Then **unset the bootstrap password** once you have signed in. It is only
needed to create the account, and an environment variable is a poor place to
leave a credential.

And, only if this instance should carry the 137-bike demo fleet, **both** of:

| Variable | Value |
|---|---|
| `APP_BOOTSTRAP_SEED_FLEET` | `true` |
| `APP_BOOTSTRAP_DEMO_PASSWORD` | the shared password for the three demo personas |

Both, because the seeder loads into the tenant `g1-mobility`, and that tenant
is created by `BootstrapData` only when the demo password is set. Set the flag
on its own and the log reads `Fleet seed: no tenant 'g1-mobility' — nothing to
seed into`, the boot stays green, and the fleet is quietly empty.

There is no seed *script* to run. Flyway applies the migrations, `BootstrapData`
creates the accounts and `DevFleetSeeder` loads `db/seed/fleet.csv`, all on
first boot inside the container. A second boot finds the rows already there and
does nothing.

One thing CI cannot check: the tests and `docker-compose.yml` both pin
**Postgres 16**, and a Neon project is 17 or 18. Flyway 12 handles all three
and the migrations are plain DDL — verified by booting against Neon's 18.6 —
but a major-version jump is worth one manual boot before trusting a deploy.

Health check: `/actuator/health`. Health is the only actuator endpoint exposed
— every other one leaks something.

**On the Free compute plan, Render spins the service down after 15 minutes
with no inbound traffic** and pays a ~1 minute cold start on the next request.
`.github/workflows/keep-alive.yml` can ping `/actuator/health` every 10
minutes to keep it warm — **off by default**, gated on the
`KEEP_ALIVE_ENABLED` repository variable, so it does not quietly spend the
750 free-instance-hours/month budget while nobody is looking at a demo. Turn
it on (`KEEP_ALIVE_ENABLED = true`, Settings → Secrets and variables →
Actions → Variables) right before telling a client the environment is up for
testing, and back off (`= false`) once they are done. It is best-effort, not
a guarantee — GitHub can delay a scheduled run during high load on Actions,
occasionally past the 15-minute window, in which case the very next request
still pays the cold start. Delete the workflow entirely if `evrental-api`
ever moves to a paid plan; those do not spin down.

### Who triggers the deploy

**Turn Render's auto-deploy off** (`autoDeploy: false` in the blueprint; the
"Auto-Deploy" toggle on an existing service). A push to main must not ship the
API — a green `backend` job must, and those are different things. The
`deploy-api` job in `.github/workflows/ci.yml` calls the Render API once the
tests pass and then waits for the build, so a failed deploy turns CI red
instead of leaving the old version serving traffic quietly.

Render still builds the image itself: it needs the build context, and pushing
a 200MB image through Actions buys nothing.

Two settings make that job run:

| Where | Name | Value |
|---|---|---|
| Repository **secret** | `RENDER_API_KEY` | an API key from Render → Account Settings → API Keys |
| Repository **variable** | `RENDER_SERVICE_ID` | `srv-…`, the ID in the service's dashboard URL |

The key is a secret because it can create and destroy every service in the
workspace. The service ID is not — it is in a URL. Until the variable exists
the job skips itself, so merging the workflow does not turn main red before
the service does.

Deploy previews live on their own Netlify subdomains and are *not* covered by
`CORS_ALLOWED_ORIGINS`. Add them explicitly if a preview needs the real API.

## 3. Frontend (Netlify)

CI already builds and uploads `frontend/app/dist` (see `.github/workflows/ci.yml`
— Netlify receives finished files so the bundle that was tested is the bundle
that ships).

To point the deployed site at the API, set a repository **variable** (not a
secret) named `VITE_API_BASE`:

```
VITE_API_BASE = https://evrental-api.onrender.com/api/v1
```

It is not a secret. It is a public URL, and Vite bakes it into the bundle at
build time where anyone can read it.

It is required. The build fails without it (`vite.config.ts`): there is no
fixtures-only demo build any more, so an unset variable would otherwise ship a
site whose every request goes nowhere.

## What the deployed site does

Every module talks to the API. The fixtures in `src/lib/api/*.mock.ts` are
test doubles only: `vitest.config.ts` swaps them in for the test run, and the
shipped bundle never imports them.

- **Login is real.** Accounts come from the database; there is no sign-up
  screen, by design. The first admin is the bootstrap account above.
- **There is no persona switch.** The role comes off a signed token and
  cannot be changed client-side.

## Running the whole thing locally

```bash
cd backend && docker compose up -d          # Postgres on 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local

cd frontend/app
cp .env.example .env.local                  # VITE_API_BASE → localhost:8080
npm run dev
```

The local profile creates the four demo accounts (password `demo-build`) and
loads the 137-bike demo fleet from `db/seed/fleet.csv`:

| Email | Role |
|---|---|
| `priya@g1mobility.in` | Super admin |
| `meenakshi@g1mobility.in` | Tenant admin |
| `abhinandan@g1mobility.in` | Service manager |
| `dhananjay@g1mobility.in` | Fleet staff |

That CSV is generated from the frontend fixtures — `npm run seed:export`
regenerates it. The point is that the wired screen and the mock screen show the
*same* fleet, so any difference between them is a defect rather than a
difference in the data. Regenerate it whenever the fixtures change.

Delete `.env.local` to go back to mocks.

## Mobile client

The Expo app in `mobile/` uses `EXPO_PUBLIC_API_BASE`, pointing at the same API base as `VITE_API_BASE`, including `/api/v1`. This is a public address, never a database URL or credential. Android Studio's emulator uses `10.0.2.2` to reach the Windows host; physical phones require a reachable LAN/development API. Release builds require HTTPS.

Run `npm ci` at repository root for the mobile/shared workspaces. Existing web builds keep their independent install in `frontend/app`. EAS profiles are prepared in `mobile/eas.json`; company identifiers, Expo project registration, signing credentials and store accounts must be configured before standalone builds. No cloud builds or releases are automatic. See `mobile/README.md`.


### Receipt snapshot rollout (V034)

Deploy the backend migration/code before the updated rider client. New collections persist a PDF atomically; existing collections acquire one on their first authorized receipt request. No eager backfill or local server disk is required. Include `payment_receipt_documents` in normal database backups and capacity planning. Receipt generation failure rolls the collection transaction back; retry the same client idempotency key after resolving the failure. Older clients keep using the unchanged PDF endpoints. For rollback, deploy the prior client while retaining the backend and additive table; do not drop stored receipts or revert the shipped migration. Rolling the backend back to the pre-snapshot version would resume on-demand rendering and should be avoided.

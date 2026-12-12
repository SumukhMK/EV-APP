# Rider onboarding and assignment end-to-end test

This suite opens Chromium, signs in through the frontend, onboards a synthetic
rider, assigns a ready vehicle, reloads the rider and checks fresh API responses
and the deployed vehicle list. It complements the Vitest suite; it does not
intercept or mock API requests. It does not verify OTP, which is not implemented.

## Initial setup on Windows

From `C:\EV_APP\EV-APP`:

```powershell
npm.cmd --prefix .\frontend\app ci
npm.cmd --prefix .\frontend\app run test:e2e:install
Copy-Item .\frontend\app\.env.e2e.example .\frontend\app\.env.e2e.local
```

Edit `.env.e2e.local` if your API address or test credentials differ. The supplied
credentials are the local profile's G1 Mobility fleet admin. Shell/CI variables
override the file. `.env.e2e.local` and generated reports are ignored by Git.

## Start the dependencies

Use a dedicated development/test database. The test writes real records and
requires a fleet admin or super admin with permission to create and prepare bikes.

From the repository root, start PostgreSQL:

```powershell
docker compose -f .\backend\docker-compose.yml up -d postgres
```

In another terminal, start the API and leave it running:

```powershell
Set-Location C:\EV_APP\EV-APP\backend
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

Check `http://localhost:8080/actuator/health` returns `UP`.
The local profile permits frontend origin `http://localhost:5173`.

## Run from the repository root

Stop an existing frontend on port 5173 first. Playwright starts its own Vite
server with `VITE_API_BASE` set to `E2E_API_BASE_URL`, waits for it and stops it
afterward. It deliberately refuses to reuse an existing server, which might be
in mock mode. You do not need to change the app's `.env.local`.

```powershell
Set-Location C:\EV_APP\EV-APP
npm.cmd --prefix .\frontend\app run test:e2e
```

To watch the browser:

```powershell
npm.cmd --prefix .\frontend\app run test:e2e:headed
```

To list the test, check its types or view its report:

```powershell
npm.cmd --prefix .\frontend\app run test:e2e:list
npm.cmd --prefix .\frontend\app run test:e2e:types
npm.cmd --prefix .\frontend\app run test:e2e:report
```

Listing and type checking do not need a backend, credentials or database.
Executing the test requires `E2E_ADMIN_EMAIL` and `E2E_ADMIN_PASSWORD`.
The HTML report records steps and the created rider/vehicle IDs. Failures retain
a screenshot and browser trace. Those artifacts can contain credentials and
personal data; keep them out of version control.

## Test data and repeat runs

By default each run creates a unique `E2E...` bike through the vehicle API and
moves it from `INDUCTED` to `READY_TO_DEPLOY` through the existing admin transition
endpoint. Rider onboarding and assignment both happen through the browser.
The test searches the vehicle picker before selecting, so its page does not matter.
It checks HTTP 201 for rider creation, HTTP 200 for assignment and reload, and
the persisted relationship in both rider and vehicle API responses.

Every run creates a synthetic rider with a random phone and exactly 12 Aadhaar
digits, and leaves the rider and deployed bike available for inspection. These
are test-shaped values, not verified identity data. No real identity is needed.
There is no hard-delete/cleanup endpoint for this workflow, so the test does not
delete rows, reset a database or change the app to bypass business rules.
Use a disposable test database or periodically recreate your dedicated test
environment using your normal procedure. One worker and zero retries keep
failures visible; subsequent runs create fresh fixtures instead of reusing them.

Alternatively set `E2E_READY_VEHICLE` to a dedicated existing bike in the login
account's tenant. It must be unassigned and `READY_TO_DEPLOY` before the run.
That bike will be deployed by the test and must be prepared again through the
normal return/QC workflow, or replaced with another ready bike, before reuse.

## Testing an already hosted frontend

Set `E2E_EXTERNAL_FRONTEND=1`, `E2E_BASE_URL`, and `E2E_API_BASE_URL`.
Start/build that frontend in live mode yourself with the matching
`VITE_API_BASE`, and allow its origin in the backend CORS configuration.
The test still requires real login, onboarding, assignment and reload responses
from the configured API. It cannot pass using the app's mock fixtures.

## Common failures

- **Missing environment variable:** copy `.env.e2e.example` to `.env.e2e.local`
  or provide the requested variable in the same shell running Playwright.
- **Port 5173 already in use:** stop the existing Vite process or opt into an
  explicitly configured external frontend.
- **Backend unreachable:** start PostgreSQL and the API; confirm the health URL.
- **Login 401:** use credentials seeded in that database, not a demo-only login.
- **Vehicle 403/404 or not ready:** check role, tenant and state. A service manager
  or fleet staff login cannot prepare this test's admin fixture.
- **Login response timeout:** check the frontend is live and points at the exact
  configured API URL, with a matching allowed CORS origin.

For CI, start an isolated Postgres/API stack, supply credentials as CI secrets,
run `npm ci` and `npx playwright install --with-deps chromium` from `frontend/app`,
then run `npm run test:e2e`. Do not run this mutating test against production.

### Rider workspace

Run `npm.cmd --prefix frontend/app run test:e2e -- rider-workspace.spec.ts` from the repository root with the live local backend running. The local fleet seed links `rider@g1mobility.in` (password `demo-build`) to Dulan Hajong. The test signs in as Rider, visits all five pages, reloads Profile and checks that the staff Users page is blocked. Set `E2E_RIDER_EMAIL` and `E2E_RIDER_PASSWORD` for another linked development account. For the staff assignment test, set `E2E_MOBILITY` to the fleet name shown in the Staff mobility picker.

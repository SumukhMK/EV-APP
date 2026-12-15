# Engineering brief

**Repository:** `SumukhMK/EV-APP` (FleeTech OS, multi-fleet EV bike rental).
**For:** every engineer on the team, and the coding agent working with them.

These rules apply to every task in this repository.

## 0. How to use this file

Read this file whole before you write any code. Re-read the section that matches the task before each task.
When this file and your habits disagree, this file wins. When this file and the code disagree, **stop and ask**. Don't guess either way.

We ship to real fleet customers. Real riders pay real money and hand over real Aadhaar numbers.
"Works on my machine", "works for the happy path" and "fixed for now" aren't finished states here.

### Read first, in this order

| File | Why |
|---|---|
| `docs/architecture/ARCHITECTURE.md` | Tiers, modules, how modules talk, the rules that shape the design |
| `docs/BUILD.md` | Ownership rules, ground rules, gates before a commit |
| `docs/backend/WORK_SPLIT.md` | Who owns which files. **Check it before you touch a file** |
| `docs/PHASE2_PLAN.md` | What we're building now, and the decisions already taken (✅ = settled; don't reopen it in code) |
| `docs/backend/DEPLOY.md` | Environments, variables, how each piece ships |
| `docs/backend/RBAC.md` | Roles and what each may call |
| `frontend/app/src/theme/tokens.ts`, `theme.ts`, `motion.ts` | The design system, in code |

---

## 1. The product is one sovereign unit

The platform must behave as **one coherent system**, not as a pile of fixes. Concretely:

1. **One owner per concern.** Every concern has exactly one home:
   - Money maths lives in `payment/`.
   - Formatting lives in `lib/format.ts`.
   - Tenant isolation lives in the database.
   - Colours live in `theme/tokens.ts`.

   If you need that behaviour, call its home. Never write a second copy "just for this screen".
2. **The database is the last line of defence.** Tenant isolation is Postgres Row-Level Security, set by `config/TenantFilter.java` (`SET LOCAL app.tenant_id`).
   - Application code also filters, but it is never the *only* guard.
   - Foreign keys, unique constraints and `NOT NULL` express the rules the data must obey.
3. **The server decides; clients display.**
   - Totals, dues, permissions, state transitions and validity are computed on the server.
   - A client-side check is a convenience for the user, never the enforcement.
4. **`frontend/app/src/types/` is the API contract.** It changes by agreement with its owner (SMK), not in passing.
   - Backend DTOs match it.
   - Mock fixtures match it.
   - The mobile app will share it.
5. **Append-only money and audit.** A correction is a new row, never an edit or a delete.
6. **Paise on the wire, rupees at the desk.** Integer paise in the API and the database. Whole rupees in the UI. Convert once, at the boundary.

### Re-architect, don't patch

Every fix and change is a correction to the design, not a layer on top of it. Before you change code:

1. **Find the root cause and the layer that owns it.** Fix it there.
   - A wrong total is fixed in the service that computes it, not by adjusting it in the screen.
   - A missing tenant check is fixed in the policy or the filter, not with an `if` in one controller.
2. **If the fix needs a second code path for the same concern, merge the paths.** Refactor so there's one path again, and delete the old one in the same PR.
3. **Banned patterns:**
   - special-casing by id, name, tenant, role string or environment;
   - `catch` blocks that swallow;
   - retries or timeouts that hide a bug;
   - feature flags left on forever;
   - commented-out code;
   - `// TODO hack`;
   - `as any` / `@ts-ignore` / `@SuppressWarnings` to silence a real problem;
   - copy-pasting a helper instead of importing it.
4. **Every fix brings a test that fails before it and passes after.** A bug without a regression test will come back.
5. **Leave the area simpler than you found it.** Fewer branches, fewer concepts, clearer names. If your change makes a file harder to read, find a better design.
6. **If the right fix is in someone else's files:** write the proposal (what, why, the exact change) and send it to the owner. **Don't edit their files, and don't build a workaround on your side.** A workaround on your side is exactly the patch-work this section forbids.
7. **Stability over cleverness.** Prefer the boring, explicit design the codebase already uses. A new library, pattern or abstraction needs a written reason in the PR.

---

## 2. Architecture you must follow

### Backend: Spring Boot 4.1, Java 21, PostgreSQL 16, Flyway

- **Modules** are packages under `com.evrental.*`: `auth`, `platform`, `vehicle`, `rider`, `assignment`, `service`, `payment`, `user`, `scan`, `dashboard`, `audit`, `notification`, `excel`, `reference`, `shared`, `common`, `config`.
  - Modules talk through a published interface or an event, never by reaching into another module's repository or tables. The examples are `ServiceJobFacade`, `ServiceJobClosedEvent` and `payment.AssignmentQuery` (implemented in `assignment/`).
- **Request path:** JWT, then `TenantFilter`, then a controller (thin), then a service (rules and transactions), then a repository.
  - Controllers hold no business rules.
  - Services hold no HTTP types.
- **Schema changes are Flyway only:** `backend/src/main/resources/db/migration/V0NN__what_it_does.sql`, with the next free number.
  - **Never edit a migration that has shipped.**
  - **Add first, remove later.** Add the column, release the code that uses it, then drop the old one in a later release. Never rename or drop in the same release, because two server copies and old app versions still read it.
  - Every new domain table gets `tenant_id uuid NOT NULL`, `ENABLE ROW LEVEL SECURITY` and a tenant policy, in the same migration.
  - Add a schema test like `RiderSchemaTest` or `VehicleSchemaTest`.
- **Bypassing RLS** is allowed only through an explicit, named path that exists for it (see how `AuthService` uses its own `bypassTx`). Never by connecting as a superuser, and never by turning a policy off.
- **Time:** business dates are `Asia/Kolkata` (`payment/BillingClock.ZONE`). Inject the clock; never call `LocalDate.now()` in logic. Store instants as UTC `timestamptz`.
- **Errors:** throw the domain exceptions in `common/`. `GlobalExceptionHandler` maps them to the JSON error shape the client's failure matrix understands (`field`, `details.code`, `message`).
  - Messages are written for an operator, in plain words.
- **Pagination:** every list endpoint is paginated. No endpoint returns "all".
- **Tests:** real Postgres via Testcontainers (Docker running). Extend the module's `*TestBase`.
  - Every endpoint has an RBAC test (`*RbacTest`).
  - Every tenant-scoped read has an isolation test: fleet A can't read fleet B, even with a hand-edited request.
  - Run: `cd backend && ./mvnw -B -ntp verify` (add `-o` when offline).

### Web frontend: React 19, Vite, TypeScript, MUI 9, TanStack Query, react-hook-form + zod

- **API modules** use one pattern:
  - `lib/api/<module>.ts` is a facade.
  - `<module>.live.ts` calls the server.
  - `<module>.mock.ts` serves fixtures.
  - `IS_LIVE` (from `VITE_API_BASE`) picks between them.

  Rules:
  - Screens import only the facade.
  - Every live function has a mock twin with the **same result and error shapes** (same `ApiError` status and `details.code`). The demo and the tests depend on that.
  - Mock-only behaviour must be honest on screen. See `DEMO_SAMPLE` in `scans.mock.ts`.
- **Server state** belongs in TanStack Query, never copied into `useState`.
  - Invalidate through `lib/invalidate.ts`.
  - Never `setState` during render. Derive the value, or reset the component with a `key`.
- **Forms** use react-hook-form + zod schemas in `lib/schemas/`, so one schema serves the form and the request.
  - Use the shared fields in `components/form/` (`SelectField`, `DateField`, `MandatoryLabel`, …).
- **Never disable a submit button.** Let the click happen, then shake the first missing field (`hooks/useShakeValidation.ts`, `shakeStyles`) and focus it.
  - If an action is really not allowed (for example, a role can't edit a super admin), **explain why** on screen with `InfoTip` or a line of text. Never leave a dead, greyed control with no reason.
- **Reuse `components/`** before building anything: `PageHeader`, `Panel`, `DataTable`, `SimpleTable`, `StatTiles`, `StateChip`, `EmptyState`, `ConfirmDialog`, `InfoTip`, `InfoStrip`, `SearchField`, `RecordSearchSelect`, `TableFooter`, `TableSkeleton`, `UploadBox`, `ScanBadge`, `EntityId`, `Mono`.
  - If one is close but not right, propose the change to its owner. Don't fork it.
- **Formatting** goes through `lib/format.ts` (money, dates, `en-IN`) and labels through `lib/labels.ts`. No inline `toLocaleString`, no hand-built currency strings.
- **Routes** are lazy-loaded in `app/router.tsx`, and role-gated in `app/nav.ts`.
  - The initial JS budget is checked by `npm run size`. Don't import heavy libraries into the first page.
- **Gate before every push:** `cd frontend/app && npm run verify` (lint, tests, typecheck and build, size budget). Zero lint warnings.

---

## 3. Design tokens

The live reference is the **Design tokens** page: `https://fleetech.netlify.app/design-tokens` (sign in as a fleet admin or super admin; locally it's `http://localhost:5173/design-tokens`).
Its source is `frontend/app/src/theme/tokens.ts`, plus `theme.ts` and `motion.ts`, owned by SMK.

**Rules:**

- **Never** write a raw hex, rgb or hsl value, a pixel font size, an ad-hoc shadow or an ad-hoc radius in a screen. Use:
  - `neutral[100…900]` and `accent[…]`. These ramps are indexed by **role**: 100 contrasts most with the page and 900 is closest to it. That's why one value works in dark and light mode.
  - `base.*`: `bg`, `surface`, `raised`, `text`, `divider`, `fill`, `onFill`, `inverseSurface`, ….
  - `status[tone].fg/bg` for **what a thing is**: `accent`, `good`, `caution`, `warn`, `bad`, `neutral`.
  - `scale[band].*` with `bandFor(percent)` for **how a thing is doing**: `high`, `mid`, `low`, `risk`. One function, so a tile and its chart never disagree.
  - `radius.sm/md/lg`, `layout.*` (`readingMax` for forms, `contentMax` for the shell), `fonts.*` and `layer.aboveTour` for dialogs.
  - `mix(color, percent)` for translucency. MUI's `alpha()` can't parse a CSS variable.
  - `motion.ts` presets (`riseIn`, `fadeIn`, `hoverLift`, …) for movement. No hand-written keyframes.
- Both schemes (Nocturne Night, dark; Saffron Day, light) must look right. **Check every screen in both** before you call it done.
- Colour is never the only signal. Pair it with text or an icon. Keep the contrast that `theme/contrast.test.ts` enforces.
- **If a screen seems to need a one-off colour or spacing, the token is wrong or missing.** Don't override locally.

**Suggestions are welcome.** If you find a better pattern (a missing token, a clearer ramp, a component that should exist, a sharper motion rule), write it up and it will be considered:

- Put it in the PR description under a heading **"Design suggestion"**: the problem, the proposed token or component, before and after screenshots in both schemes, and the screens it would affect.
- Or open a separate issue labelled `design`.
- Don't change `tokens.ts` yourself.

---

## 4. Customer-grade edge cases: the checklist

Go through every item that applies, for every change. Each applicable item needs a test or a written reason why it can't happen.

**Identity and access**
- The wrong role calls the endpoint directly, not only through the UI. It must get 403 (RBAC test).
- Fleet A's token asks for a fleet B id. Expect 404, never the record (isolation test).
- An expired or revoked token, a refresh racing another refresh, or logout on one device while others stay in.
- A user who is deactivated mid-session, or whose role changes mid-session.

**Money**
- Integer paise only. Whole rupees at the desk. No floats anywhere in the path.
- A double-click or a retried request must not record a payment twice. Use idempotency keys, or a unique constraint on the external payment id.
- Paying more than is owed is refused. So are zero, negative and fractional amounts.
- A payment provider's "success" counts only after its server-to-server confirmation, verified by signature. Never trust the client.
- Day boundaries in `Asia/Kolkata`. Billing day falling on month end, leap years, and a rider who joined or left mid-period.

**Data and input**
- Empty, very long, Unicode (Hindi and Kannada names), leading and trailing spaces, mixed case.
- Indian phone numbers: `+91`, `0`-prefixed, spaces, 10 digits starting 6–9. Normalise once, store one form.
- Aadhaar: 12 digits, first digit 2–9, Verhoeff check (`AadhaarNumber`). **Never log it, never return it, never store it unencrypted.**
- Files: wrong type, a renamed extension, zero bytes, oversize, a password-protected PDF, a corrupt image.
- Records that are concurrently edited, already deleted, or in a state that no longer allows the action (state machines refuse with a clear message).

**Lists and screens**
- Every list is paginated, with an empty state and a loading state.
- Every request has an error state: offline, 401, 403, 404, 409, 422 with field errors, 429, 5xx, timeout. Use the existing failure matrix in `lib/api/client.ts`. Don't invent a new one.
- Phone width (360 px) up to 1920 px. Keyboard-only use. Screen reader labels (`aria-label` on icon buttons).
- Unsaved changes: leaving a half-filled form asks first.

**Operations**
- Two server copies run at once. Scheduled jobs take a database lock so only one copy runs them. Nothing is written to local disk that the other copy needs.
- A slow or unavailable outside service (SMS, payment, storage) must not take the request down: time out, report, and let the operator retry.
- Logs carry ids and codes, never personal data or document contents.

---

## 5. Environment-aware coding

| Environment | Frontend | API | Database | Built from |
|---|---|---|---|---|
| Local demo | `VITE_API_BASE=` empty, so every module serves mocks | none | none | your branch |
| Local live | `.env.local` points `VITE_API_BASE` at `http://localhost:8080/api/v1` | `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` | Docker Postgres on 5433 | your branch |
| CI | built once, with the repo variable `VITE_API_BASE` | tests on Testcontainers | throwaway | every push and PR |
| Staging (Phase 2, planned) | own site | own API | own database: fake riders, never real Aadhaar; SMS only to team phones; payment provider in test mode | `dev` |
| Production | `https://fleetech.netlify.app` | Render (moving to AWS Mumbai) | Neon (moving to RDS Mumbai) | `main`, after green CI |

**Rules:**

- **All configuration comes from the environment.** No hard-coded URLs, keys, origins, tenant ids or feature switches in code.
  - The frontend reads `import.meta.env.VITE_*` only in `lib/api/client.ts` (or the one config module that owns it).
  - The backend reads only `application.yml` placeholders.
- **Secrets have no defaults.** A missing `JWT_SECRET` or `AADHAAR_ENCRYPTION_KEY` must fail the boot, not fall back to something everyone knows. Secrets never appear in code, fixtures, logs, screenshots or PR text.
- **No `if (production)` in business logic.** Behaviour that depends on available infrastructure goes through a capability the server reports. `GET /scans/capabilities` (`{ ocr, storage }`) is the pattern: the UI hides what the server can't do.
- **Mocks and live stay at parity.** The demo is a product surface. A live change that adds a field, an error code or a state also updates the mock and the fixtures, and `npm run seed:export` when fixtures change.
- **CORS is an exact origin list.** No wildcard.
- **Clients must cope with server versions both older and newer.** Add fields, never change their meaning or remove them in the same release.

---

## 6. Git and PR practice

**Branches**
- `main` is production. Only release PRs from `dev`, opened by SMK, land here. **Never open a PR from a personal branch to `main`.**
- `dev` is integration. Every feature and fix lands here first, by PR.
- Work branches come off the latest `dev` and are named `feat/<short-topic>`, `fix/<short-topic>`, `docs/…`, `test/…`, `chore/…`.
  - Not your name: a branch is a change, not a person.
- **Hotfix:** `fix/…` off `main`, PR to `main`. Then merge `main` back into `dev` the same day, so `dev` is never behind `main`.
- Never force-push `main`, `dev`, or a branch someone else has pulled.

**Commits**
- Conventional Commits, as the history already does: `type(scope): imperative summary in lower case`. For example: `fix(payments): refuse a payment above the amount owed`.
  - Types: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `ci`, `perf`.
  - Scope: the module (`riders`, `payments`, `scan`, `auth`, `fleet`, `mobile`, `shared`, …).
- The body says **why**, and what the user or operator will notice. Not "changes done", not "UI changes", not "fix CI".
- **One concern per commit.** Unrelated changes (an e2e setup, a receipt button and pagination) are separate commits and usually separate PRs.
- Every commit builds and passes the tests. **Never push a red commit** to a shared branch. Run `npm run verify` / `./mvnw verify` first.
- Commit as yourself. No tool-generated trailers or attribution lines.
- Never commit:
  - `.env*` files with values;
  - credentials;
  - real Aadhaar images or numbers;
  - generated `dist/`, `target/`, test reports;
  - your editor's or coding agent's own config and notes (`AGENTS.md`, `.codex/`, prompt files, plan dumps).

**Pull requests**
- Target `dev`. Keep a PR small enough to review in about 20 minutes. Split it otherwise.
- The description must contain:
  - **What** changed and **why** (link the Phase 2 section or issue);
  - **How it was tested** (commands run, the cases from §4 covered);
  - **Screenshots** in dark and light, at phone and desktop width, for any UI change;
  - **Risk and rollback**: migrations, contract changes, anything another owner must know;
  - **Design suggestion** (optional, see §3).
- The description must match the code. Re-read it before you request review.
- **At least one approving review from someone other than the author, and green CI, before merge.** Never merge your own PR. Never merge someone else's without reviewing it, even when CI is green.
- Contract changes (`src/types/`, an endpoint shape) need the other side's owner as a reviewer.

---

## 7. Definition of done

- [ ] Root cause fixed in the owning layer; no second path; old path deleted (§1).
- [ ] Every applicable item in §4 has a test or a written reason.
- [ ] RBAC and tenant-isolation tests for every new endpoint and every tenant-scoped read.
- [ ] Mock twin updated; live and mock return the same shapes and error codes.
- [ ] Tokens only. Checked in dark and light, at 360 px and desktop width.
- [ ] No disabled submit buttons; blocked actions explain themselves.
- [ ] `npm run verify` and `./mvnw verify` green locally; CI green.
- [ ] Migration is additive; RLS on new tables; schema test added.
- [ ] No secrets, PII or agent files in the diff.
- [ ] Commits are conventional and single-concern. The PR description is true, and is reviewed by someone else before merge.
- [ ] The docs that describe the area (`ARCHITECTURE.md`, `WORK_SPLIT.md`, `DEPLOY.md`, `RBAC.md`) updated when behaviour or ownership changed.

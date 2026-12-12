# FleeTech mobile

Expo / React Native rider app for Android and iPhone, in the existing EV-APP repository. It calls the existing HTTP API; only that backend connects to PostgreSQL. No database credentials belong in this app.

This release is rider-only: email/password rider sign-in, secure session restoration/rotation, Home, My Vehicle, Service, Payments, and Profile. It uses the rider web app's phone layouts and shared Nocturne Night / Saffron Day design values. Staff screens remain in source and Git history, with their route group excluded from the active navigator. Staff logins and restored staff sessions cannot enter this release.

Riders can raise service or roadside-assistance requests, review their own ticket timelines, and save/share authenticated PDF payment receipts using the native share sheet. Dirty requests confirm before leaving, duplicate submit taps are guarded, and mutation retries are disabled. PDF files stay in private cache while receiving apps read them and are cleared on session teardown. Vehicle information is the actual assignment; sample battery percentages/odometer figures from the web preview are not presented as live data.

## Run on Windows

From the repository root:

```powershell
npm ci
Copy-Item mobile/.env.example mobile/.env.local
npm run mobile
```

Start `FleeTech_API_36` in Android Studio's Device Manager first. Press `a` in Expo, or run `npm run android --workspace @fleetech/mobile`. Expo Go is sufficient for this slice. Custom native integrations will use an Expo development build.

Fill in `EXPO_PUBLIC_API_BASE` in the ignored `.env.local` before starting Expo. The checked-in template intentionally contains no environment values.

`EXPO_PUBLIC_API_BASE` is the same API base used by the website, including `/api/v1`. For the local emulator, set it to `http://10.0.2.2:8080/api/v1`, because Android Studio's emulator reaches this Windows machine through `10.0.2.2`. Run the backend with its existing local profile and database as described in `../docs/backend/DEPLOY.md`. The local profile supplies test accounts. Do not use production credentials or real rider documents for development.

For a physical Android phone or iPhone, use an API URL reachable from that phone, such as the laptop's LAN address or an HTTPS development server. `localhost` refers to the phone itself. A physical phone also needs access to Expo's development server (`expo start --lan`). Restart Expo after changing the environment file. Missing configuration displays an actionable setup screen; it never switches silently to fixtures.

## iPhone and release builds

The same source targets iOS. From Windows, scan Expo's QR code with an iPhone running Expo Go on the same network. The iOS Simulator requires a Mac. EAS builds use Expo's macOS build machines.

`eas.json` includes development, iOS simulator, internal preview (Android APK), and production profiles. Before an installable standalone build, create the company Expo account, select the company-owned Android package/iOS bundle identifier, run `npx eas-cli login` and `npx eas-cli build:configure` in this directory, and configure `EXPO_PUBLIC_API_BASE` for that EAS environment. Release API URLs must use HTTPS. These identifiers and an EAS project ID are deliberately left unset until the company accounts are chosen. An iPhone development/store build also needs Apple signing and the appropriate Apple Developer membership. No cloud build or store submission has been made by this change.

```powershell
npx eas-cli build --platform android --profile preview
npx eas-cli build --platform ios --profile development
```

## Checks

```powershell
npm run verify:mobile
npm run export:android --workspace @fleetech/mobile
npm run export:ios --workspace @fleetech/mobile
npm --prefix frontend/app run verify
```

The mobile tests exercise rider-only access, rider request validation, receipt eligibility/PDF validation, the shared transport and native session persistence, including concurrent refresh, logout races, secure-store failure, pagination/filter serialization, timeout and backend errors. They use synthetic test responses, never the production database. Platform exports verify JavaScript bundling; they are not signed native binaries or an iPhone runtime test.

On the Android emulator, sign in with a seeded local rider and check all five tabs in both colour schemes. Check empty request validation, the roadside-assistance location requirement, the unsaved-changes prompt, ticket submission/conflicts, receipt sharing, and logout. A staff login and a staff deep link must not open the paused staff screens. Dismiss Android's first-run keyboard/handwriting tutorial before typing. `scripts/Test-AndroidSearch.ps1` belongs to the paused staff slice and is not a rider acceptance check.

Before release, exercise the native receipt share sheet with a development rider who has an issued receipt: open a receiving app, cancel sharing, sign out, and check that the previous rider's files cannot be shared after a new login. An empty payment history does not validate this flow. Repeat the rider flows on a physical iPhone; a successful iOS export only checks bundling.

## Sharing changes with the web app

`packages/shared/src` owns transport, auth/vehicle/dashboard/rider endpoint functions, formatting, labels, role helpers, rider presentation helpers, request schemas, and raw design tokens. The original web paths re-export or bind those implementations, preserving existing imports and fixture-double tests. `frontend/app/src/types` remains the authoritative API contract, re-exported by the shared package. Web dependencies and its lockfile remain independent so existing web CI can continue using `npm ci` in `frontend/app`.

Make common fixes in the shared implementation, then run both front ends' checks. UI changes still need a native screen change where applicable: there is no reliable script that translates MUI components into native UI. Do not duplicate the API client or copy design values into screens. Shared ownership remains SMK; mobile ownership remains Abhiram, following `docs/backend/WORK_SPLIT.md`.

Mobile action buttons use the unfilled outline in `src/components/ui.tsx`: shared radius, thin border, theme-aware neutral colour, and the existing touch target. Screens use `Button` without choosing a mode or background. Custom action rows and icon controls reuse `useButtonOutline` so they follow the same border style.

The existing rider API returns workspace arrays in one response; the native history views page those arrays in groups of six. Server-side pagination remains a backend contract follow-up. No backend endpoints, database migrations, money calculations, online payment collection, document upload, camera/OCR, GPS, or push-notification workflows are added. Rider requests use the existing issue/damage/location-text fields. The app asks for no unused camera, location, or notification permissions.

# FleeTech mobile

Expo / React Native staff app for Android and iPhone, in the existing EV-APP repository. It calls the existing HTTP API; only that backend connects to PostgreSQL. No database credentials belong in this app.

The first slice includes staff sign-in with server-resolved fleet selection, secure session restoration and rotation, dashboard, paginated vehicle search/state filters, vehicle registry/lifecycle/assignment details, appearance switching, native sharing, and sign-out. The web app's mobile hierarchy and Nocturne Night / Saffron Day tokens are the reference.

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

The mobile tests exercise the shared transport and native session persistence, including concurrent refresh, logout races, secure-store failure, pagination/filter serialization, timeout and backend errors. They use synthetic test responses, never the production database. Platform exports verify JavaScript bundling; they are not signed native binaries or an iPhone runtime test.

For a repeatable Android UI check, `scripts/Test-AndroidSearch.ps1` takes `-AdbPath`, `-AppUrl`, `-Query`, and `-ExpectedId`. Run it with an already signed-in local staff session, the Expo URL for `/--/vehicles`, and a query that identifies exactly one seeded bike. It verifies native typing, the API result and the server's pagination count. Dismiss Android's first-run keyboard/handwriting tutorial before running it.

## Sharing changes with the web app

`packages/shared/src` owns transport, auth/vehicle/dashboard endpoint functions, formatting, labels, role helpers, and raw design tokens. The original web paths re-export or bind those implementations, preserving existing imports and fixture-double tests. `frontend/app/src/types` remains the authoritative API contract, re-exported by the shared package. Web dependencies and its lockfile remain independent so existing web CI can continue using `npm ci` in `frontend/app`.

Make common fixes in the shared implementation, then run both front ends' checks. UI changes still need a native screen change where applicable: there is no reliable script that translates MUI components into native UI. Do not duplicate the API client or copy design values into screens. Shared ownership remains SMK; mobile ownership remains Abhiram, following `docs/backend/WORK_SPLIT.md`.

This is an initial staff slice. Rider sign-in, rider workflows, vehicle editing/intake, service/QC, money collection, camera/OCR, document handling, push notifications, and offline photo queues are not implemented here. No unused camera/location/notification permissions are requested. Money mutations remain on the existing web app until their native workflows are built and tested.

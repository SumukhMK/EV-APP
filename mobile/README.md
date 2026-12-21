# FleeTech mobile

Expo / React Native rider app for Android and iPhone, in the existing EV-APP repository. It calls the existing HTTP API; only that backend connects to PostgreSQL. No database credentials belong in this app.

This release is rider-only: email/password rider sign-in, secure session restoration/rotation, Home, My Vehicle, Service, Payments, and Profile. It uses the rider web app's phone layouts and shared Nocturne Night / Saffron Day design values. Staff screens remain in source and Git history, with their route group excluded from the active navigator. Staff logins and restored staff sessions cannot enter this release.

Riders can raise service or roadside-assistance requests, review their own ticket timelines, and open authenticated PDF payment receipts with separate Preview and Download buttons. Preview opens the phone's PDF viewer (Quick Look on iOS). Download asks for a destination folder on the first save, then saves directly there for the current app session. Use a dedicated receipts folder. Cancelling folder selection saves nothing. A floating confirmation identifies the saved filename, and repeat downloads create numbered copies without overwriting files. Signing out clears the destination selection and private preview cache, while exported PDFs remain in the rider's chosen folder. Both actions use the same authenticated PDF download, with one loading indicator on the selected action. A phone without a PDF viewer explains the preview failure and keeps Download available. Dirty requests confirm before leaving, duplicate submit taps are guarded, and mutation retries are disabled. Vehicle information is the actual assignment; sample battery percentages/odometer figures from the web preview are not presented as live data.

With Payments open and an eligible local receipt visible, run `scripts/Test-AndroidReceipt.ps1 -AdbPath <adb.exe> -Receipt <receipt-number> -Action Preview` to verify the native PDF viewer opens and closes. After one manual download selects a dedicated empty test folder, the default `-Action Download` checks a direct save and its confirmation. Neither check sends the PDF to another person.

Service and RSA actions are unavailable while the server reports an open job for the assigned bike. Tapping either locked action shows the job number and reason in the same dismissible floating notification, which hides after six seconds. The warning is absent until tapped. One foreground query observer refreshes that status every 15 seconds while a job is open; closing the job enables new requests. Direct request links apply the same display guard and the backend continues enforcing duplicate-job prevention. RSA uses `/request/RSA` and service uses `/request/SERVICE`; older typed query links redirect to these routes. Missing or invalid types are explained rather than silently treated as service.

With a local rider's open job and both actions visible on Home or Service, run `scripts/Test-AndroidServiceNotification.ps1 -AdbPath <adb.exe>` to check that each tap displays floating feedback, dismissal removes it, and neither action opens a form. Repeat in both themes and tabs. Reload Expo if the emulator still displays an older bundle after source changes.

RSA location is required. The request form offers **Use current location** for a fresh foreground GPS fix, then fills editable latitude/longitude text within the existing server field limit. Permission is requested only on that tap. Denied/blocked permissions, disabled location services, an unavailable provider and a 30-second acquisition timeout leave manual entry available. An old GPS response cannot overwrite edits or fill a different session. There is no background tracking. The Profile Appearance section is removed; the header still offers theme switching, and Sign out uses the destructive colour token.

A rider session ends after 15 minutes away from the app. The last moment the rider was in the app is stamped in secure storage on sign-in, on every return within the limit, and whenever the app leaves the foreground; returning later, or reopening a closed app later, signs the rider out on the device and revokes the refresh token on the server. A missing or unreadable stamp counts as expired. Time spent in the app has no limit. Background refreshes (open-job polling and returning to the app) update screens silently: only a pull the rider makes shows the refresh spinner, and a failed background refresh keeps the last loaded details on screen with a short notice instead of replacing the page. An admin can reset a rider's email and password from the rider's page on the website, which signs every phone out.

Phones do not tell apps whether Caps Lock is on, so text fields show **Caps Lock may be on** while focused when the text has three or more letters and all of them are capitals. It is a hint, never a validation error.

The native runtime installs `expo-blob` because React Native's legacy Blob lacks the `text()`/`arrayBuffer()` methods used by the shared PDF validation and reader. This retains one authenticated receipt endpoint and one PDF validation path. Receipt errors identify download, folder access, storage or preview failures without exposing native diagnostic details. `expo-location` supplies the platform permission and GPS APIs; neither dependency introduces a new backend endpoint.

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

On the Android emulator, sign in with a seeded local rider and check all five tabs in both colour schemes. Check empty request validation, the roadside-assistance location requirement, the unsaved-changes prompt, ticket submission/conflicts, receipt preview/direct saving, and logout. A staff login and a staff deep link must not open the paused staff screens. Dismiss Android's first-run keyboard/handwriting tutorial before typing. `scripts/Test-AndroidSearch.ps1` belongs to the paused staff slice and is not a rider acceptance check.

Before release, use a development rider with an issued receipt to check preview, first-folder selection, cancellation, direct saves, duplicate filenames, storage failure and logout during a pending operation. Confirm exported copies are accessible in the chosen folder and session teardown clears private previews and the destination selection. An empty payment history does not validate these flows. Repeat on a physical iPhone; a successful iOS export only checks bundling.

Receipt checks cover the legacy-Blob failure that previously prevented every download. GPS tests cover permission denials, disabled services, invalid/unavailable fixes, timeouts and stale results; test a real phone indoors/outdoors and approximate permission before release. Rebuild existing development/standalone binaries to include the new native modules and foreground permission configuration; Expo Go includes these modules.

## Sharing changes with the web app

`packages/shared/src` owns transport, auth/vehicle/dashboard/rider endpoint functions, formatting, labels, role helpers, rider presentation helpers, request schemas, and raw design tokens. The original web paths re-export or bind those implementations, preserving existing imports and fixture-double tests. `frontend/app/src/types` remains the authoritative API contract, re-exported by the shared package. Web dependencies and its lockfile remain independent so existing web CI can continue using `npm ci` in `frontend/app`.

Make common fixes in the shared implementation, then run both front ends' checks. UI changes still need a native screen change where applicable: there is no reliable script that translates MUI components into native UI. Do not duplicate the API client or copy design values into screens. Shared ownership remains SMK; mobile ownership remains Abhiram, following `docs/backend/WORK_SPLIT.md`.

Mobile action buttons use the unfilled outline in `src/components/ui.tsx`: shared radius, thin border, theme-aware neutral colour, and the existing touch target. Screens use `Button` without choosing a mode or background; `destructive` selects the shared red token for Sign out. Custom action rows and icon controls reuse `useButtonOutline` so they follow the same border style. Home and Payments share a weekly-rent summary with current due first and a neutral two-column strip for weekly rent and the next billing date. Payment history uses separate receipt cards with a status badge and equally sized Preview/Download buttons. All actions retain the Home outline and corner shape in both themes.

The existing rider API returns workspace arrays in one response; the native history views page those arrays in groups of six. Server-side pagination remains a backend contract follow-up. The receipt snapshot migration is described below. No new backend endpoint, money calculation, online payment collection, document upload, camera/OCR or push-notification workflow is added. Rider requests use the existing issue/damage/location-text fields. Only foreground location is requested when needed; camera, background location, motion and notification permissions are not requested.


## Receipt snapshots and in-app preview

Deploy backend V034 before this client. Each new payment stores its PDF in the payment transaction; older payments store it once on their first receipt request. The same immutable bytes serve staff, rider Preview and rider Download. Issuance and reversal rules are unchanged.

Preview opens a modal, with Close preview and Download actions, and renders the actual PDF using locally bundled PDF.js inside WebView. No external PDF viewer, CDN or third-party document service is used. Metro builds the renderer HTML into ignored `.generated/` from the locked development dependencies; both platform exports and EAS builds run this step through `metro.config.cjs`. PDF.js and esbuild add build complexity because neither platform provides the same embedded PDF rendering API in Expo Go; bundling the renderer keeps the shared modal compatible with Expo Go on both platforms.

The device downloads one private PDF per payment/session, deduplicating concurrent requests. Preview and Download reuse that file. If the OS removes a cached file, the client retrieves the stored server PDF again. Account changes discard pending responses and clear private files and query data. Download still asks for a folder and preserves existing filenames. Use Node 24+ for the mobile test runner's TypeScript resolution hook.

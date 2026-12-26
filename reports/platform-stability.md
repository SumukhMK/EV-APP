# FleeTech platform stability report

**Date:** 26 December 2026 · **Covers:** API and database, web app, mobile app, security, day-to-day running

> **Status:** the "Now" figures and "What we fixed" describe changes that are finished and tested but **not merged into `dev` yet**. They will come in a separate pull request.

## In short

- We checked **90 points** that a client-ready website and app should meet.
- **37 are covered, 44 are partly covered, 9 are missing.** Before this round of fixes it was 27, 50 and 13.
- **Not ready for client launch yet.** Four things should be settled first; they are listed next.
- All automated tests pass, and every main web page was opened against a live copy of the system with no errors.

## Settle these before launch

| # | What | Why it matters | Who |
|---|---|---|---|
| 1 | **Check the production database login** | Each fleet's data is kept apart by a database rule. Our own notes say the production login skips that rule. If so, one fleet could see another fleet's riders. | Whoever manages Neon |
| 2 | **Decide how settlements are approved** | When a rider returns a bike owing rent, the amount waits for an approval. No screen exists to give it, so the debt drops off Collections. | Product owner |
| 3 | **Turn off demo logins and allow password changes** | Staff cannot change or reset a password today. If demo accounts are on in production, they share one password. | Product owner + developer |
| 4 | **Set up crash alerts and test a database restore** | If something breaks today, we find out when a user calls. No restore steps are written down. | Developer + account owner |

To check item 1, run this using the same login the API uses. Both answers must be `f` (false):

```sql
SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = current_user;
```

From the next release the API also writes `TENANT ISOLATION IS OFF` in its log at startup if this is wrong.

## The picture

```mermaid
pie showData title Where we stand now (90 checks)
    "Covered" : 37
    "Partly covered" : 44
    "Missing" : 9
```

Each block is one check. 🟩 covered · 🟨 partly · 🟥 missing

| Area | Before | Now |
|---|---|---|
| API and data (19) | 🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟥 | 🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟨🟥 |
| Security (17) | 🟩🟩🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟨🟥 | 🟩🟩🟩🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟨 |
| Web app (18) | 🟩🟩🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟨🟥🟥 | 🟩🟩🟩🟩🟩🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨 |
| Mobile app (18) | 🟩🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟥🟥🟥🟥 | 🟩🟩🟩🟩🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟥🟥🟥 |
| Running it (18) | 🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟨🟥🟥🟥🟥🟥 | 🟩🟩🟩🟩🟩🟨🟨🟨🟨🟨🟨🟨🟨🟥🟥🟥🟥🟥 |

| Measured | Before | Now |
|---|---|---|
| Backend tests passing | 855 (1 skipped) | 915 (1 skipped) |
| Web tests passing | 632 | 681 |
| Mobile tests passing | 86, not run on each change | 86, run on each change |
| Web first download (limit 225 KB) | 223.6 KB | 204.5 KB |
| Known package warnings, web | 9 | 0 |
| Known package warnings, mobile (shipped packages) | 4 (1 high) | 3 (none high; from Expo's own tools) |

## What we checked

**★** marks a point that moved up in this round.

### API and data

| Covered | Partly covered | Missing |
|---|---|---|
| Versioned API · no double-booking of a bike or rider · fleet separation rules in every table · ★ whole-rupee money rules · ★ Indian dates everywhere | Naming and status codes · one error format · input checks · long lists split into pages · safe retry of writes · web and API agreement · saving before saying "saved" · two people editing at once · indexes · speed of balance lists · safe database changes · history log · data clean-up rules | API documentation |

### Security

| Covered | Partly covered | Missing |
|---|---|---|
| Password storage · session length and cancelling · role checks on endpoints · allowed websites (CORS) · forged-request protection (CSRF) · file upload checks · injection protection · ★ no personal details in database error logs | Sign-in (no second step, no password change) · token storage on web · fleet separation in production (item 1) · ★ password guessing limits · browser protection headers · demo accounts · package updates · privacy law (DPDP) · security history | None |

### Web app

| Covered | Partly covered | Missing |
|---|---|---|
| Phone and desktop layout · crash screen · no double submit · data handling · refresh after saving · download size · strict typing · ★ loading, empty and error states · ★ page-not-found screen · ★ money and dates | Design consistency · contrast (input borders are faint) · keyboard and screen reader use · form error behaviour · return to the same page after sign-in · page number in the address · page titles and app details · ★ offline message | None |

### Mobile app

| Covered | Partly covered | Missing |
|---|---|---|
| Secure token storage · Android back button · no double submit · data refresh · keyboard and screen edges · matches the API · ★ crash screen · ★ stays signed in on a weak signal · ★ error states | Test and live builds share one API · links that open the app · offline use · large text and screen readers · long history lists · screen tests | App store readiness · crash reporting · app updates and forced upgrade |

### Running it

| Covered | Partly covered | Missing |
|---|---|---|
| Clean shutdown · safe scheduled jobs · secure containers · deploy guide · ★ automatic checks for all three apps | Rollback · hosting plan and slow first load · health checks · logs · backups · database timeouts · outside-call timeouts · full user-journey tests | Test (staging) environment · metrics · error tracking · uptime alerts · automatic package updates |

## What we fixed

**Money**
- A repair charge could be lost if the server restarted at the wrong moment. The system now looks for missed charges every 10 minutes.
- Two people approving a settlement together could charge the rider twice. Fixed.
- Two edits at the same time could bring back an old deposit amount. Fixed.
- The return screen could show "₹0 owed" when the balance had failed to load. It now waits, or offers a retry.
- Cancelling a payment while it was saving hid the result. Fixed.

**Trust in what the screen says**
- Failed loads looked like empty lists. They now say what failed and offer Retry.
- Riders saw a made-up sample bike. Removed.
- Some saves said "done" before the data was stored. Fixed.
- Between midnight and 5:30 am, forms used yesterday's date. Fixed.

**Staying signed in**
- A weak signal or a server restart signed people out, on web and mobile. It no longer does.
- A stranded rider could lose a half-written roadside request. The form now stays.

**Security**
- After 10 wrong passwords for one email, sign-in pauses for up to 5 minutes.
- A burst of visits to the login page could freeze the API. Fixed.
- Personal details no longer reach the logs through database errors.
- Vulnerable web packages updated. A browser security policy is on in watch-only mode.

**Releases**
- Mobile is now checked on every change.
- The API deploys exactly the version that was tested.
- A commit title can no longer run commands in the release job.

## What users and the team will notice

- Sign-in can answer "Too many failed sign-in attempts". Someone who knows an email can cause that pause for its owner.
- Saving a job that someone else just closed now shows a conflict message.
- **On the first release, charges missed in the 48 hours before it will be raised**, including ones taken from deposits. Older ones are left alone for a person to decide.

## What to do next

| When | Work |
|---|---|
| **Before launch** | The four items at the top |
| **Before launch, needs legal advice** | Record rider consent; decide how long to keep identity data and how to delete it |
| **Before the app stores** | App icon, splash screen, privacy policy, Apple account, crash reporting, a way to push updates |
| **First month** | Test environment · uptime alerts · history log for identity checks and sign-ins · switch the browser security policy fully on · full user-journey tests for payment, exchange and return |
| **As fleets grow** | Faster balance lists · pages for the remaining long lists · API documentation · load test |

## How we checked

- We read the code against common public guides: OWASP for security, WCAG 2.2 AA for accessibility, app store rules, and India's DPDP Act for privacy.
- This is our own review. It is not a certificate or an outside security test.
- We did not look at the live production system, its database or the hosting dashboards. Item 1 comes from our own notes and still needs that check.
- Mobile was tested by automated checks and a test Android bundle, not on a phone.
- "Partly covered" is a judgement: something is in place, but a real part is missing.

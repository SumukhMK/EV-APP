# Phase 2 plan

What we build next, the choices we have, and what we suggest.

**How to read this**
- ✔️ **DECIDED** means the choice is already made.
- 🔶 **DECISION** means the team still has to choose. Each one has a ✅ **Suggested** answer.
- "Today" means how the app works right now.
- Prices are rough, as of December 2026. Check the vendor's page before paying.

---

## Phase 2 in one page

| # | What | In one line | Owner |
|---|---|---|---|
| 1 | **Rider view in the web app** | Riders log in with their phone number. They see what they owe, pay, see their bike and report a breakdown | Sanjay |
| 2 | **OCR for Aadhaar and chassis numbers** | Take a photo instead of typing a 12-digit Aadhaar number or a 17-character chassis number | Sumukh |
| 3 | **Mobile app in React Native** | Every screen moves to a real phone app, for staff and for riders | Abhiram |
| 4 | **WhatsApp and SMS messages** | Login codes, receipts, payment reminders, breakdown updates | Not yet assigned |
| 5 | **Many fleets, kept apart** | One person can work in more than one fleet, pick which one, and never see the wrong fleet's data | Sanjay |

After that, section 6 looks at **how we run all of this and how it grows**: hosting, cost, releases.

Also still in Phase 2, mostly unchanged: the super admin dashboard, a simple parts stock, and the other outside services (Aadhaar check, online payments, email). See sections 7–9.

### The picture at the end of Phase 2

![Phase 2 target architecture](architecture/phase2-target-architecture.svg)

*Orange = new in Phase 2. Blue = exists today. Green = where data is kept. Purple = outside services.*
*The editable version is [`phase2-target-architecture.excalidraw`](architecture/phase2-target-architecture.excalidraw) (open at excalidraw.com). To change it, edit and run [`build_phase2_diagram.py`](architecture/build_phase2_diagram.py). The picture of how things work today is in [`architecture/ARCHITECTURE.md`](architecture/ARCHITECTURE.md).*

### Who owns what

| Owner | Work | Sections |
|---|---|---|
| **Sumukh** | OCR: reading the Aadhaar card (QR code first, then the printed text) and the chassis number | 2 |
| **Abhiram** | The React Native app, starting with phone permissions: **camera** (scans, job photos), **notifications** (alerts on the phone), **GPS** (where a breakdown is) | 3, and phone alerts in 4 |
| **Sanjay** | Rider view in the web app; making the app work for many fleets (switching fleets, super admin access); keeping each fleet's and each rider's data apart | 1, 5, 7 |
| *Not yet assigned* | WhatsApp and SMS messages, hosting and releases, parts stock, Aadhaar check and payment gateway | 4, 6, 8, 9 |

**Where people's work meets:**
- **Sumukh and Abhiram:** the checks that read and test an Aadhaar or chassis number live in shared code, so the app can use them. Abhiram builds the camera screen. Sumukh owns what happens to the photo after it's taken.
- **Sanjay and Abhiram:** Sanjay builds the server side of the rider screens and fleet switching. Abhiram's app uses them. Agree on what the server sends back **before** either side builds screens.
- **Sanjay and Sumukh:** stored Aadhaar photos and scan results must be locked to their fleet, like everything else.
- **Rule for phone permissions (Abhiram):** ask for a permission only when it's first needed, with one line saying why ("Camera, to scan the chassis number"). If the person says no, the screen must still work: type the number by hand, or pick the place on a map. We don't need location while the app is closed.

---

## Where we are today

| Area | Today |
|---|---|
| Web app | React + MUI, on Netlify (fleetech.netlify.app) |
| Server | Spring Boot (Java 21) on Render, cheapest paid plan, in Singapore |
| Database | PostgreSQL on Neon. Each fleet's data is locked to that fleet inside the database |
| Fleets | Two companies exist: "Platform" and "G1 Mobility". No way to switch between them |
| Super admin | Belongs to "Platform" and **can't see any fleet's data** |
| Riders | Can log in with an email and password set for them by an admin. Rider pages, receipts and a breakdown request all work |
| Phone app | Rider app built in `mobile/` (sign in, Home, My Vehicle, Service, Payments, Profile, receipts). Not yet released to anyone: no store build, testing is over Wi-Fi with Expo Go |
| Typing | Aadhaar and chassis numbers can be read from a photo. Built and merged, but **switched off on the live server** — `SCAN_OCR_ENGINE` is unset, so it falls back to QR and PDF reading only |
| Parts | A job card stores a part's name and price. No parts list, no stock count |
| Messages | No SMS, email, WhatsApp or phone alerts |
| Aadhaar | Stored scrambled (encrypted). The "verify" button doesn't really check anything yet |
| Photos and files | Nowhere to keep them |
| Timed jobs | One (cleaning up bulk imports), on one server |
| Releases | Every push is tested. Only `main` goes live |

---

## 1. Rider view in the web app

**Owner: Sanjay**

**Goal:** a rider taps a link on their phone, logs in with their phone number, and sees their own account. No app to install.

**Why the web first, when the phone app is coming too:**
- It's quicker. It uses the login, server, design and hosting we already have.
- Every WhatsApp or SMS message can carry a link to it ("Pay ₹1,200 now", "See your receipt"). That works even for riders who never install the app.
- The rider app (section 3) will use the same server parts. Building them for the web first tests them early.

**What riders get:**
- What I owe today, and why (rent, damage, repairs I'm paying for).
- My payments and receipts (download or share).
- Pay by UPI.
- My bike: number, model, since when, next service.
- Report a breakdown. This opens a roadside-help job card, with the location and a photo.
- Notices from the fleet.

**What riders never see:** other riders, staff screens, fleet totals, or anything that isn't theirs.

🔶 **DECISION 1.1: Where does the rider view live?**
✅ **Suggested: in the same web app, in its own section (`/rider/...`) with its own simple look**, on its own short address (for example `rider.fleetech.in`).
- One app to build and release.
- Riders see big buttons and no staff menus.
- A short address fits in an SMS.

🔶 **DECISION 1.2: How do riders log in?**
✅ **Suggested: phone number + a one-time code (OTP) by SMS.** This needs the SMS service (section 4).
- Riders don't remember passwords. Their phone number is already on their record.
- The code works for 5 minutes and allows 5 tries.
- **Limit how often codes are sent:** at most 3 per number every 15 minutes. Every SMS costs money, so without a limit, anyone could run up our bill.
- A rider stays logged in for 30 days, and can log out of all phones.

🔶 **DECISION 1.3: How do we make sure a rider sees only their own data?**
✅ **Suggested: a new "Rider" role, and two locks.**
- When a rider logs in, the server remembers which rider they are. Rider pages **never ask the phone** which rider to show.
- The database adds a second lock, the same way it already locks each fleet: in a rider's session, only that rider's rows come back.
- Tests prove that rider A asking for rider B's data gets nothing.

🔶 **DECISION 1.4: Can riders pay here?**
✅ **Suggested: yes, by UPI through a payment company** (see section 9).
- A payment counts only after the payment company tells our server it's done. Never just because the phone says so.
- Today's rules still apply: no paying more than is owed, whole rupees only.

🔶 **DECISION 1.5: Languages?**
✅ **Suggested: English and Hindi first, Kannada next.** Keep all rider text in language files from day one. Adding languages later to screens with fixed text is slow.

**Work:**
- Rider role, code login and send limits on the server.
- Rider-only server pages and the second database lock, with tests.
- A simple rider layout and five screens: what I owe, payments and receipts, pay, my bike, report a breakdown.
- Receipt as a PDF or picture to share.
- About **3–4 weeks**, plus the payment work.

---

## 2. OCR: reading Aadhaar and chassis numbers from a photo

**Owner: Sumukh**

**Goal:** staff point the camera at an Aadhaar card or the chassis plate, and the form fills itself. Fewer typing mistakes, faster sign-up.

**Where it's used:**
- **Sign up a rider:** name, date of birth, gender, address, Aadhaar number.
- **Add a bike:** chassis number, from the plate on the frame or from the RC (registration certificate).
- Later: the number plate, the same way.

**Important:** reading a card **only saves typing. It doesn't prove who the person is.** Anyone can hold up someone else's card. The real check is DigiLocker (section 9).

### Aadhaar

The best way to read an Aadhaar card isn't reading the text at all. Newer cards and e-Aadhaar PDFs have a **Secure QR code**, signed by UIDAI. It holds the name, date of birth, gender, address, photo and last 4 digits of the number. The signature proves nobody changed the details.

| Option | Good | Bad |
|---|---|---|
| **A. Scan the Secure QR** | Exact, no misreads. Signed by the government, so it's genuine. Free. Works without internet. | Older cards don't have it. Doesn't hold the full 12-digit number. |
| **B. Read the text on the phone** (Google ML Kit) | Free. Fast. Works without internet. The photo stays on the phone. | Gives plain text; we must find the name, date and number in it. Struggles with glare and worn cards. |
| **C. A KYC company's Aadhaar reading service** (Surepass, HyperVerge, Signzy, IDfy) | Gives back the fields ready to use. Many also hide the number on the photo for us. The same company can do DigiLocker. | About ₹1–₹3 per card (ask). The photo goes to another company, so the contract must cover data safety. |
| **D. A general reading service** (Google Cloud Vision, AWS Textract) | Cheap: about $1.50 per 1,000 photos, first 1,000 a month free. | Same extra work as B. Photo leaves India unless we choose an India region. |

🔶 **DECISION 2.1: How do we read Aadhaar cards?**
✅ **Suggested: QR code first, text reading if there's no QR.**
- **Phone app:** scan the QR. If there isn't one, read the text on the phone.
- **Website:** upload a photo or the e-Aadhaar PDF. The server reads the QR from it, or sends it to the KYC company (the same one we use for DigiLocker, so one contract).
- Aadhaar numbers have a built-in check digit. Test it before accepting a number. This catches most misreads.
- Staff **always see and confirm** the filled fields before saving.

🔶 **DECISION 2.2: Do we keep the Aadhaar photo?**
✅ **Suggested: only with the number hidden, and only if someone needs it later.**
- UIDAI expects us not to keep a full, readable copy. Black out the first 8 digits before storing. Show only the last 4.
- Keep it in private, locked file storage (section 6). Not in the database, not on the server's disk.
- If nobody needs to look at the card again, don't keep the photo. The DigiLocker record is better proof.

### Chassis number

A chassis number (VIN) is 17 letters and digits. It never uses the letters I, O or Q. The first 3 characters show the maker. Some slow e-scooters that don't need registration only have the maker's own frame number.

| Option | Good | Bad |
|---|---|---|
| **A. Read it live on the phone** (ML Kit) | Free. Instant. Works with poor network. Staff watch the number appear and tap to confirm. | Numbers stamped into metal are hard to read: dirt, paint and curved frames cause mistakes. |
| **B. Send a photo to a reading service** (Google Cloud Vision) | Better on hard photos. Works from the website too. | Needs internet. Small cost per photo. |
| **C. Read the RC instead** | Printed text is much easier than stamped metal. Gives the number plate too. | The RC isn't always at hand. |

🔶 **DECISION 2.3: How do we read chassis numbers?**
✅ **Suggested: A in the phone app, B on the website, C as an extra choice on both.**
- Check every result: 17 characters, no I/O/Q, the first 3 match the bike's maker. Flag anything else.
- Fix common mix-ups by itself (O→0, I→1, Q→0), since a chassis number can't have those letters.
- For each bike maker we use, note what their chassis plate looks like, and if there's a printed sticker that's easier to read.
- Always show the photo next to the number, so staff can check it by eye.

**Rules:**
- The reading service sits behind our own small layer, so we can switch companies without changing screens.
- Record how each field was filled (QR, phone, reading service, typed), so we can measure how well it works.
- Target: 9 in 10 chassis numbers and 19 in 20 Aadhaar cards read right the first time. Keep a set of real test photos (with numbers hidden).

**Work:**
- Aadhaar QR reader and check-digit test (server and phone).
- Server reading layer, KYC company link, hiding the number on photos.
- File storage for photos.
- Camera scan screens in the app (with Abhiram, section 3).
- About **2–3 weeks** for the website and server parts. The phone camera part comes with the app.

---

## 3. Mobile app in React Native

**Owner: Abhiram**

✔️ **DECIDED: the phone app is built in React Native, and every screen moves to it.**

**What this means:**
- The app feels like a real phone app: smooth lists, a proper camera, alerts that arrive even when the app is closed, reading text on the phone.
- Screens are **rebuilt**, not copied. Our web screens use MUI, which doesn't work in React Native. So every screen is drawn again. To keep the same look, the app shares our colours, spacing and font sizes.
- **The website stays.** Office work (reports, settings, bulk upload, super admin) is easier on a big screen. So we keep **two front ends: website and app**.

### Keeping the website and the app in step

Most of the extra work of two front ends goes away if the logic is written once. Only the screens are built twice.

| Written once, used by both | Built twice (website and app) |
|---|---|
| Data shapes (`types/payment.ts` and others) | Screens and layout |
| Calls to the server | Moving between screens |
| Form rules | Camera, files, phone alerts |
| Money and date display, whole-rupee rules | |
| Colours, spacing, font sizes | |
| Translations | |

🔶 **DECISION 3.1: How do we arrange the code?**
✅ **Suggested: one repository, three parts.**
- `frontend/app` (website, as today), `mobile/` (React Native), `packages/shared` (the left column above).
- First job: move the shared code out of the website into `packages/shared`, without changing how anything works. The website's tests prove nothing broke.
- Rule for every change: logic goes in `shared`; screens only show it.

🔶 **DECISION 3.2: Plain React Native, or Expo?**
✅ **Suggested: Expo.** It's React Native with ready-made tools.
- Builds the Android and iPhone apps online (EAS Build). Nobody has to keep Android Studio and Xcode set up just to release.
- Small fixes can go straight to phones without waiting for store review (EAS Update). Bigger changes still go through the stores.
- Camera, safe login storage, phone alerts and files come ready to use.
- We can still add our own phone code when needed (for text reading, for example). We're not stuck.
- Free to start; paid plans from about $19 a month.

**Suggested tools** (Google's Material look, close to our MUI website):
- React Native Paper for buttons, cards and forms.
- Expo Router to move between screens.
- React Query and zod, shared with the website.
- `react-native-vision-camera` with ML Kit to read chassis numbers; a QR scanner for Aadhaar.
- `expo-secure-store` to keep the login safe on the phone.
- `expo-notifications` with Firebase (Android) and Apple's service (iPhone) for alerts.

🔶 **DECISION 3.3: One app or two?**
✅ **Suggested: one set of code, two apps in the store:** "FleeTech" for staff, "FleeTech Rider" for riders.
- Riders get a small, simple app. Staff get the full one.
- Expo builds both from the same code.
- With one app, riders would download it and see a staff login, and call for help. Two apps avoid that.

🔶 **DECISION 3.4: Android first, or Android and iPhone together?**
✅ **Suggested: Android first, iPhone later in Phase 2.** Most staff and riders use Android. React Native makes the iPhone version much cheaper than before, so add it once Android is steady.
- Google Play: $25, paid once. **Sign up as a company, not a person.** New personal accounts must test with 12+ people for 14 days before going live. Company accounts skip that, but need a D-U-N-S number, which takes a few days.
- Apple: about $99 a year.
- Taking rent by UPI in the app is allowed by both stores. It's payment for a real-world service, not something digital.

🔶 **DECISION 3.5: In what order do screens move?**
✅ **Suggested: work done outside first, office work last.** Everything moves, but in steps.

| Step | Screens | Why now | About |
|---|---|---|---|
| 0 | Setup, shared code, login, colours and fonts, phone permissions (camera, alerts, GPS), release setup | Everything else needs it | 2 weeks |
| 1 | **Rider app:** what I owe, payments and receipts, pay, my bike, report a breakdown | Uses Sanjay's rider server work. Small, so it tests the setup | 2–3 weeks |
| 2 | **Staff out in the field:** today's work, collect a payment, today's collections, roadside help, inspections, job cards with photos | What staff do standing next to a bike | 4–5 weeks |
| 3 | **Riders and bikes:** rider list and details, sign up a rider (with Aadhaar scan), give / swap / take back a bike, bike list and details, add a bike (with chassis scan) | Uses Sumukh's reading work | 3–4 weeks |
| 4 | **Office:** rider account and ledger, collections, dashboard, users, audit log | Mostly looking and checking; used less on the move | 2–3 weeks |
| Website only | Bulk bike upload, flows, design tokens | Spreadsheet and admin tools; not needed on a phone | — |

Total: about **13–17 weeks** for one person. Less if two people take different steps.

🔶 **DECISION 3.6: Must it work without internet?** (For example, at a hub with weak signal.)
✅ **Suggested: not for money. A little for photos.**
- Show a clear "No internet" message. Money actions only work online, so a payment can't be saved twice.
- Job-card photos can be taken offline and sent when the signal comes back. That's safe.
- Making money work offline means merging changes later and handling clashes. That's big and risky.

**What the server needs because of the app:**
- **Old app versions stay on phones for months.** Riders don't update quickly. So the server must keep working with older versions. We add new things next to old ones instead of changing them. Each app says its version, and the server can tell a very old app "please update".
- The server keeps each phone's alert address, so it knows where to send alerts.
- Logins renew quietly, so people aren't logged out every day.

---

## 4. WhatsApp and SMS messages

**Owner: not yet assigned** (Abhiram does phone alerts in the app)

**Goal:** riders and staff hear about what matters to them, on the channel they read, without staff calling anyone.

### What we send

| When | To | How | Kind |
|---|---|---|---|
| Login code | Rider | SMS (WhatsApp later, as a choice) | Code |
| Payment received, with receipt link | Rider | WhatsApp, SMS if that fails | Service |
| Rent due tomorrow | Rider | WhatsApp | Service |
| Overdue: day 1, day 3, day 7 | Rider | WhatsApp, then SMS | Service |
| Breakdown reported / mechanic on the way / fixed | Rider | WhatsApp | Service |
| Signed up, bike given, bike swapped | Rider | WhatsApp | Service |
| New roadside job for me | Staff | Phone alert (app) | Alert |
| Overdue list each morning | Fleet admin | Phone alert or WhatsApp | Summary |
| Staff invite, password reset | Staff | Email | Service |

### Rules in India

- **SMS:** every business SMS must be registered on **DLT** (TRAI's system) first: the sender name (like `FLTECH`) and every message wording. It takes about **1–2 weeks**, so start now.
- **WhatsApp:** must go through the official WhatsApp Business service, via a partner company. Every message we start must use a wording Meta has approved. The rider must **agree to get WhatsApp messages** (a tick box at sign-up and in the rider view).
- **WhatsApp cost:** Meta charges **per message** (since July 2025). In India, service messages like receipts are about ₹0.12 each; promotions about ₹0.80. Replying within 24 hours of a rider messaging us is free. Check Meta's current prices.
- **SMS cost:** about ₹0.15–₹0.25 each, including DLT.

### Companies

| Company | SMS | WhatsApp | Good | Bad |
|---|---|---|---|---|
| **MSG91** | ✅ | ✅ | Indian. Good for login codes. Helps with DLT. One account for both | Plain dashboard |
| **Gupshup** | ✅ | ✅ | Big WhatsApp partner. Both | More sales calls |
| **Interakt / AiSensy** | ❌ | ✅ | Easy WhatsApp setup and a shared inbox | WhatsApp only, so a second company for SMS |
| **Twilio** | ✅ | ✅ | Excellent for developers | Costs more in India. DLT still on us |

🔶 **DECISION 4.1: Which company?**
✅ **Suggested: MSG91 for both SMS and WhatsApp.** One contract, one place to look when a message didn't arrive. Keep Gupshup as the backup.

🔶 **DECISION 4.2: Which comes first for riders?**
✅ **Suggested: WhatsApp first, SMS as backup.** Riders read WhatsApp more.
- If WhatsApp isn't delivered in 10 minutes, or the rider hasn't agreed to WhatsApp, send SMS.
- **Login codes go by SMS.** They must arrive even when mobile data is off.

🔶 **DECISION 4.3: Can a rider turn messages off?**
✅ **Suggested: they can pick WhatsApp or SMS, but can't turn off receipts or overdue notices.** Those are part of the rental deal. Anything promotional is only sent if they say yes.

🔶 **DECISION 4.4: Quiet hours?**
✅ **Suggested: reminders only from 8 am to 8 pm.** Login codes, receipts and breakdown updates go any time, because the rider is waiting for them.

### How it works

1. When something happens (say, a payment is saved), the server also writes a "message to send" row **in the same step**. If the payment fails, the message is dropped too. So we never send a receipt for a payment that didn't save, and never lose one if the server restarts.
2. A background sender picks up these rows and sends them. If the company is slow or down, it tries again later, waiting longer each time. A slow SMS company never holds up a payment.
3. The company tells us later if each message was delivered or read. We save that.
4. Staff can see every message sent to a rider on the rider's page: what, when, how, delivered or not.

**Rules:**
- Each company sits behind our own small layer, so we can switch without changing screens.
- All message wordings live in one place, with their approval numbers, per language.
- Each message has its own ID, so a retry never sends the same receipt twice.
- A monthly spending limit per fleet, with a warning at 80%, so a bug can't send 50,000 messages.

**Work:**
- Message table, sender, retries, delivery updates.
- MSG91 link for SMS and WhatsApp. Phone alerts through Firebase / Expo (with Abhiram).
- Write, translate and submit message wordings to DLT and Meta.
- "Agree to WhatsApp" and channel choice on the rider record.
- Message history on the rider page.
- About **2–3 weeks**, plus 1–2 weeks waiting for approvals (start in week 1).

---

## 5. Many fleets, kept apart

**Owner: Sanjay**

**Goal:** someone allowed in more than one fleet (the owner, or an admin who runs two fleets) picks the fleet they're working in, without logging out. Data from one fleet must never show up in another.

**Today:**
- **Keeping fleets apart already works.** Every table is locked per fleet inside the database. Even buggy code can't show another fleet's rows.
- **Switching is missing.**

| Option | Good | Bad |
|---|---|---|
| **A. One database, plus a fleet picker for people allowed in more than one fleet** | Cheap. Uses what we have. One place to back up. | Every switch must be logged. The chosen fleet must be checked on every request. |
| **B. A separate database for each fleet** | Strongest separation. | Much more cost and work: every change and every backup done once per fleet. Not needed at our size. |

🔶 **DECISION 5.1: How do we keep fleets apart?**
✅ **Suggested: A.** Keep the database locks, and add:
- A list of which fleets each person may enter.
- The chosen fleet is stored in the person's login. The server checks they're allowed in, then the database lock does the rest.
- A log entry for every switch: who, which fleet, when.
- A clear coloured strip at the top showing the current fleet, so nobody collects money in the wrong one.

🔶 **DECISION 5.2: Can a normal fleet admin be in more than one fleet?**
✅ **Suggested:** yes, but only if the super admin allows it. By default, one fleet each.

🔶 **DECISION 5.3: How does switching work in the phone app?**
✅ **Suggested: the same fleet picker, in the app menu. The app reloads everything after a switch.**
- A switch gives a fresh login for the new fleet and clears everything saved from the old one, so no screen shows the old fleet's riders even for a moment.
- Phone alerts say which fleet they're about ("G1 Mobility: new roadside job").
- Riders never see a picker. A rider belongs to one fleet. If the same phone number rides for two fleets, the rider picks one at login.

🔶 **DECISION 5.4: Does the app remember the last fleet?**
✅ **Suggested: yes, but money screens always show the fleet.** The app opens in the last fleet used, and the collect button says the fleet ("Collect ₹1,200 for G1 Mobility").

**Work:**
- List of who may enter which fleet, managed by the super admin.
- A switch step on the server that checks access, gives a new login for the chosen fleet, and logs it.
- Fleet picker and coloured fleet strip on the website and the app.
- Rider lock in the database (with section 1).
- Tests: someone without access to fleet B can't switch to it, and a fleet A login can't read fleet B even if the request is tampered with.
- About **1–2 weeks** (the super admin dashboard in section 7 is extra).

---

## 6. How we run it and how it grows

### The parts at the end of Phase 2

(See the picture at the top.)

| Part | End of Phase 2 | New? |
|---|---|---|
| Website (staff + rider view) | React + MUI, Netlify | Rider view is new |
| Staff app | React Native (Expo), Android then iPhone | New |
| Rider app | React Native (Expo), same code | New |
| Shared code | `packages/shared`: data shapes, server calls, form rules, display | New |
| Server | Spring Boot (Java 21) | Does more: rider login, messages, reading, payments |
| Database | PostgreSQL, locked per fleet and per rider | More tables: messages, login codes, phones, stock |
| File storage | Private, locked storage for photos, hidden-number Aadhaar copies, receipts | New |
| Timed jobs | Message sender, reminders, billing day, import clean-up | More of them |
| Outside services | MSG91, phone alerts (Firebase/Apple), payment company, KYC company, email | New |
| Watching for problems | Sentry (errors) and uptime checks | New |

### How busy will it be?

Say that by the end of Phase 2 we have **5 fleets, 3,000 riders and 150 staff.**

| What | Rough number |
|---|---|
| Riders opening the app or rider view | About 1,500 a day, mostly 8–10 am and evenings |
| Busiest time | Billing-day morning: maybe 300 riders paying in an hour |
| Requests to the server at the busiest time | About 20–50 a second |
| Messages sent | About 15,000–25,000 a month |
| Photos | About 3,000–5,000 a month |

**That's small for what we use.** One server can handle a few hundred requests a second. We don't need Kubernetes, many small services or extra queue software. The real risks at this size are not speed. They are:

| Risk | What goes wrong | Fix |
|---|---|---|
| **Only one server** | If it restarts or crashes, everything stops, payments too | Run **two copies**, with traffic shared between them |
| **Timed jobs run twice** | With two copies, both send reminders or both charge rent | Each job grabs a lock in the database first, so only one copy runs it |
| **Too many database connections** | The database allows only so many; two servers double the use | Keep the connection count small on each copy |
| **Files on the server's own disk** | Lost on every release; the other copy can't see them | Keep all files in file storage (S3) |
| **Someone abuses the login code** | Thousands of SMS sent, and we pay | Send limits per number and per network; spending alerts |
| **Payment company confirms twice** | A payment saved twice | Each payment has the company's own ID; a repeat is ignored |
| **Big photos** | Phone photos are 5–10 MB | Shrink on the phone; the phone sends photos straight to storage, not through our server |
| **Old app versions** | A server change breaks riders who haven't updated | Add, don't change; ask very old apps to update |

### Where to run it

| | **Stage A: now, until the first paying fleets** | **Stage B: before the rider app opens to everyone** |
|---|---|---|
| Website | Netlify | Netlify |
| Server | Render, bigger plan, 2 copies, Singapore | **AWS Mumbai** (ECS Fargate): 2 copies in 2 buildings, with traffic shared |
| Database | Neon paid plan | **AWS RDS PostgreSQL**, Mumbai, with a standby copy, daily backups, and restore to any minute |
| Files | AWS S3 Mumbai (private, locked) | S3 Mumbai |
| Passwords and keys | Render settings | AWS Secrets Manager |
| Email | Resend or Postmark | AWS SES |
| Errors and alerts | Render logs + Sentry + Better Stack | CloudWatch + Sentry + Better Stack |
| App builds | Expo EAS | Expo EAS |
| **Rough cost a month** | **$80–$150** | **$250–$400** |

Stage B, roughly: 2 server copies about $60, traffic sharing about $20, database with standby about $120, file storage about $10, keys and logs about $20, plus Sentry. **One AWS trap:** a network piece called a NAT gateway costs about $35 a month each, plus data, and the default setup adds one per building. Set it up to avoid most of that.

Messages, payments and KYC checks cost extra and grow with riders: roughly ₹3,000–₹6,000 a month at 3,000 riders.

🔶 **DECISION 6.1: When do we move to AWS Mumbai?**
✅ **Suggested: at the end of Phase 2, before the rider app opens to all riders.**
- By then we'll hold Aadhaar photos, phone numbers and payments for thousands of riders. India's data law (DPDP Act 2023) expects careful handling of this kind of data. Keeping it in India is also the easiest answer when a fleet customer asks.
- Mumbai is faster for riders than Singapore.
- Moving before thousands of phones depend on the server is much easier than after.

🔶 **DECISION 6.2: Put the server on our own address now?**
✅ **Suggested: yes, right away.** Use `api.fleetech.in` (or similar), not Render's address.
- **The apps have the server address built in.** If it's Render's address, moving to AWS means every rider must update the app. With our own address, we change one setting and nobody notices.

🔶 **DECISION 6.3: ECS Fargate or Kubernetes?**
✅ **Suggested: ECS Fargate.** It runs our one server with no machines to look after. Kubernetes costs about $73 a month before it runs anything, and needs a lot of setup we don't need for one server. Think again only if we end up with many separate services.

🔶 **DECISION 6.4: Keep Neon, or move the database too?**
✅ **Suggested: move to RDS Mumbai with the server.** Neon has no India region, and the database is where personal data lives. Keep Neon for developers and test copies.

### Copies of the app

| Copy | Who uses it | Data | Updated from |
|---|---|---|---|
| Local | Developers | Sample data or a local database | Their laptop |
| **Staging** (test copy) | Team, before a release | Fake riders, never real Aadhaar | `dev` branch, by itself |
| Live | Fleets and riders | Real | `main` branch, after tests pass |

The test copy has its own database, its own SMS/WhatsApp test setup (messages only go to team phones), and the payment company in test mode.

### How releases work

| Part | How it goes out |
|---|---|
| Website | As today: tested once, built once, the same files go to Netlify |
| Server | Tested, packed once, goes to the test copy, then the same pack goes live. The new version starts and is checked before the old one stops, so there's no downtime |
| Database changes | Run by Flyway when the server starts, as today. **Add first, remove later:** add the new column, release code that uses it, remove the old column in a later release. Never rename or delete in the same release, because old apps and the second server copy still use it |
| Phone app (bigger changes) | Expo builds the apps and sends them to the stores. Play Store internal testing first, then a slow rollout (10% → 50% → 100%) |
| Phone app (small fixes) | Sent straight to phones (EAS Update), test group first. For urgent fixes only; anything touching money goes through a normal store release |
| Shared code | A change runs both the website and the app tests |

### Must-haves before going live, wherever we host

- Daily database backups, with a restore that's been **tried**, and written steps for doing it.
- A test copy, so changes are tried before going live.
- Error alerts (Sentry) on the server, website and both apps.
- Uptime checks on the server, the website and the payment confirmation link.
- Alerts for: server errors, failed payment confirmations, messages stuck for 15 minutes, message spending over 80% of the limit.
- Passwords and keys in the host's safe store, never in code. Keep a safe backup of the Aadhaar key: lose it, and every stored Aadhaar number is lost.
- A practice run of a busy billing-day morning (300 riders paying in an hour) on the test copy before launch.

---

## 7. Super admin dashboard

**Owner: Sanjay** (website only)

**Goal:** the owner sees all fleets in one place.

**Today:** the super admin sees **nothing** inside any fleet. This has to be built.

**It shows:**
- Every fleet with its key numbers: bikes, riders, money collected, money owed, late riders, open jobs.
- Each fleet's users and their roles.
- Fleet settings (plans, hubs).
- Message spending per fleet (from section 4).
- A log of what happened across all fleets.

🔶 **DECISION 7.1: Can the super admin change a fleet's data, or only look?**
✅ **Suggested: only look, by default.**
- To change something, they "enter" the fleet (section 5), and that visit is logged.
- This stops mistakes made in the wrong fleet.

🔶 **DECISION 7.2: Who can create a new fleet?**
✅ **Suggested: only the super admin, with a "New fleet" screen** that also creates the fleet's first admin.

---

## 8. Parts stock

**Owner: not yet assigned**

**Goal:** know which parts we have, where, and what each job used.

| Option | Good | Bad |
|---|---|---|
| **A. Simple** | Fits the job cards we have. 2–3 weeks. | No suppliers or purchase orders yet. |
| **B. Full** | Full control. | 6–10 weeks. More screens and staff training. |

**A. Simple:** a parts list, stock at each hub, using a part on a job card takes it off stock, a low-stock warning, and stock corrections, each with a reason and logged.

**B. Full adds:** suppliers, purchase orders and deliveries, moving stock between hubs, batteries and chargers tracked one by one by serial number, and what the stock is worth.

🔶 **DECISION 8.1: How much in Phase 2?**
✅ **Suggested: A now, built so B can be added later.** Save every stock change as a line (part, hub, + or − amount, why, who, when) instead of overwriting a total. Same idea as the money ledger: the history explains every number.

🔶 **DECISION 8.2: Track batteries and chargers one by one?**
✅ **Suggested: yes, batteries.** They're expensive, move between bikes and get swapped often. Treat them like bikes: an ID, a state and a history. The serial number can be scanned with the same camera code as the chassis number (section 2).

🔶 **DECISION 8.3: Who can change stock?**
✅ **Suggested:**
- The service manager uses parts on jobs.
- The fleet admin corrects stock, and must give a reason.
- Nobody deletes a stock line. A mistake is fixed with a new, correcting line.

---

## 9. Other outside services: Aadhaar check, payments, email

**Owner: not yet assigned**

### Checking a rider's Aadhaar

**Rules:**
- Only companies licensed by UIDAI can do Aadhaar OTP checks directly, and several have recently stopped.
- The safe, allowed ways for us:
  - **DigiLocker:** the rider logs in and shares their Aadhaar.
  - **Offline Aadhaar file** or the **Secure QR:** signed by the government, so the details can be trusted (section 2).
- **Never store the full Aadhaar number in readable form.** Ours is already scrambled (encrypted). Show only the last 4 digits.

| Company | What they do | Rough price |
|---|---|---|
| Cashfree Secure ID | DigiLocker, PAN, bank account check | About ₹5–₹20 per check (ask) |
| Surepass / Digio / HyperVerge / Signzy | DigiLocker, offline file, Aadhaar reading, PAN, face match | About ₹10–₹40 per check (ask) |
| Setu | — | Aadhaar check paused for now |

🔶 **DECISION 9.1: How do we check riders?**
✅ **Suggested: DigiLocker (Aadhaar) + PAN check + bank account check**, all through one company. Pick one that also reads Aadhaar cards (section 2), so it's one contract.
- This replaces today's "verify" button that doesn't really check.
- Add a selfie match only if fraud becomes a problem.

### Online payments

🔶 **DECISION 9.2: Which payment company?**
✅ **Suggested: Razorpay or Cashfree.**
- Pick the one that also does the Aadhaar check (Cashfree), or the one the business already banks with.
- A payment counts **only after the payment company tells our server**. That message must be signed, and getting it twice must do no harm.
- Cards cost about 2%. UPI is often free or very cheap for small amounts; check the current rate.
- Both offer UPI payment links, which fit WhatsApp reminders: "Pay ₹1,200" opens UPI straight away.

### Email (staff invites, reports, password reset)

| Company | Good | Bad |
|---|---|---|
| **AWS SES** | Cheapest for lots of mail (about $0.10 per 1,000) | Harder to set up |
| **Resend / Postmark** | Easy, mail arrives reliably | Small monthly fee |
| **SendGrid** | Well known | Free plan is small |

🔶 **DECISION 9.3: Which email company?**
✅ **Suggested: Resend or Postmark** now, since we send little email. Switch to SES when we move to AWS. Set up SPF, DKIM and DMARC on our domain so our mail doesn't land in spam.

### Hosting questions already settled

- **Netlify or Vercel:** stay on Netlify. Vercel helps most with Next.js, which we don't use.
- **Hostinger:** its cheap plans can't run our Java server. Its VPS can (it has a Mumbai data centre, about ₹599–₹2,199 a month on first-year offers), but we'd do updates, backups, security and restarts ourselves, on one machine. **Not for the live app.** Fine as a cheap test machine in India.

---

## 10. Suggested order

| Step | What | Who | Why now | About |
|---|---|---|---|---|
| 0 | Bigger Render plan; Neon paid plan; test copy; Sentry; **our own server address**; **merge to `main`** (runs database changes V022–V028) | Team | Ends slow wake-ups; makes the rest safer; avoids a forced app update later | 1 week |
| 1 | Start DLT, WhatsApp Business and message approvals; Google Play company account (D-U-N-S); choose payment and KYC companies | Team | These take weeks of waiting | In the background |
| 2 | **Messages**: message table, MSG91 SMS + WhatsApp, delivery updates | Unassigned | Rider login needs SMS; receipts and reminders need it too | 2–3 weeks |
| 3 | **Rider view on the website**: Rider role, code login, rider lock, what I owe, receipts, UPI, report a breakdown | Sanjay | First thing riders see; the rider app uses it | 3–4 weeks |
| 3 | **Reading Aadhaar and chassis** (website and server): QR, text reading, file storage, hiding numbers | Sumukh | Faster sign-up even before the app | 2–3 weeks |
| 3 | **App step 0** (setup, shared code, permissions) and **step 1** (rider app) | Abhiram | Small first app tests the setup | 4–5 weeks |
| 4 | **Fleet switching** (website and app) + super admin dashboard | Sanjay | Needed before a second paying fleet | 3–4 weeks |
| 4 | **App steps 2 and 3** (field work, riders and bikes, with camera scans) | Abhiram, with Sumukh on scans | The bulk of the staff app | 7–9 weeks |
| 5 | Aadhaar check (DigiLocker, PAN, bank) | Sumukh or unassigned | Replaces the "verify" button | 1–2 weeks |
| 6 | **App step 4** (office screens); iPhone builds | Abhiram | Finishes "everything on the phone" | 3–4 weeks |
| 6 | Simple parts stock | Unassigned | Service needs it | 2–3 weeks |
| 7 | **Move to AWS Mumbai**; busy-morning practice run; open the rider app to everyone | Team | Last step before a wide launch | 2–3 weeks |

Rows with the same step number happen at the same time. Rough total: **6–8 months**.

---

## All decisions in one list

| # | Decision | Status / Suggested |
|---|---|---|
| 1.1 | Where the rider view lives | Same website, own `/rider` section and address |
| 1.2 | Rider login | *Planned:* phone + SMS code, with send limits. **Built instead:** an admin sets an email and password for the rider (`POST /riders/{code}/login`). SMS does not exist yet (section 4 is unassigned), so the code took the only route open to it. An admin can now reset it (`PUT /riders/{code}/login`): the email and password are replaced, every live rider session is revoked, and the reset appears on the audit trail. One gap remains for when SMS lands: riders cannot reset their own password |
| 1.3 | Rider sees only their own data | Rider role, rider known from login, extra database lock |
| 1.4 | Rider pays online | Yes; counts only after the payment company confirms |
| 1.5 | Languages | English + Hindi, Kannada next |
| 2.1 | Reading Aadhaar | QR first, text reading if no QR, staff confirm |
| 2.2 | Keep the Aadhaar photo | Only with the number hidden, only if needed |
| 2.3 | Reading chassis numbers | On the phone in the app, reading service on the website, RC as extra; format checks |
| 3.0 | App technology | ✔️ **Decided: React Native, every screen** |
| 3.1 | Code layout | One repository: website, app, shared code |
| 3.2 | Plain React Native or Expo | Expo |
| 3.3 | One app or two | Same code, two store apps (staff, rider) |
| 3.4 | Android / iPhone | Android first, iPhone later in Phase 2 |
| 3.5 | Order of screens | Rider → field → riders and bikes → office |
| 3.6 | Without internet | Not for money; photos can wait and send later |
| 4.1 | Message company | MSG91 for SMS + WhatsApp |
| 4.2 | Rider channel | WhatsApp first, SMS backup; login codes by SMS |
| 4.3 | Rider turns messages off | Can pick channel; receipts and overdue always sent |
| 4.4 | Quiet hours | Reminders 8 am – 8 pm only |
| 5.1 | Keeping fleets apart | One database + fleet picker + log |
| 5.2 | Admin in several fleets | Only if the super admin allows |
| 5.3 | Fleet switching in the app | Same picker; fresh login and clear old data on switch |
| 5.4 | Remember last fleet | Yes; fleet name on money buttons |
| 6.1 | When to move to AWS Mumbai | End of Phase 2, before opening the rider app to all |
| 6.2 | Own server address | Yes, now |
| 6.3 | Fargate or Kubernetes | Fargate |
| 6.4 | Where the database lives | RDS Mumbai with the server; Neon for developers |
| 7.1 | Super admin changes data? | Only looks; "enters" a fleet to change, logged |
| 7.2 | Who creates fleets | Super admin only |
| 8.1 | Parts stock size | Simple now, can grow |
| 8.2 | Track batteries one by one | Yes |
| 8.3 | Who changes stock | Service manager uses; admin corrects with a reason |
| 9.1 | Aadhaar check | DigiLocker + PAN + bank, one company (that also reads cards) |
| 9.2 | Payment company | Razorpay or Cashfree |
| 9.3 | Email | Resend/Postmark now, SES on AWS |

### Still open from Phase 1

- **R05 (Imran Shaikh):** two ₹700 payments were taken while he owed ₹100. Reverse both, reverse one, or leave them?
- **Staff taking payments at the counter:** should fleet staff be allowed to? The reversal rules for staff are ready.
- ~~**Going live:** merge `dev` into `main`.~~ Done on 15 December 2026 (PR #45). Database changes V022–V028 ran on the live database, including rounding old paise amounts to whole rupees.

---

## Sources

- Hostinger: [which languages work (Java needs VPS)](https://www.hostinger.com/support/1583593-is-java-supported-at-hostinger/), [Node.js hosting](https://www.hostinger.com/support/1583661-is-node-js-supported-at-hostinger/), [VPS prices in India (third-party)](https://zoutons.com/news/hostinger-vps-hosting-price-india-2026), [Hostinger India renewal prices](https://hostadvice.com/hosting-company/hostinger-reviews/hostinger-india-pricing/)
- Aadhaar: [Cashfree, Aadhaar check (OTP route stopped, use DigiLocker)](https://www.cashfree.com/docs/help/secure-id/aadhaar-verification), [Setu, Aadhaar check paused](https://setu.co/data/kyc/aadhaar/), [MessageCentral e-KYC prices and guide](https://www.messagecentral.com/en-in/product/ekyc-now/ekyc-india-guide)
- Not yet checked on vendor pages: WhatsApp and SMS prices, Expo plans, Google Cloud Vision prices, AWS Mumbai costs, Google Play company-account rules. Check before spending.

## Mobile implementation started (December 2026)

The first foundation lives in `mobile/`, with shared code in `packages/shared` and compatibility exports for the website. Current priority is the rider app only; staff UI is on hold. The rider release includes secure rider sign-in, Home, My Vehicle, Service, Payments, Profile, service/RSA request forms and native PDF receipt sharing using the existing backend. Both web colour schemes are retained. Android and iOS share source; device testing and store releases are separate gates. See `mobile/README.md` for scope, local setup and the existing workspace API pagination limitation.

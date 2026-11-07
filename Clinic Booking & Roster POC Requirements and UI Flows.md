# Clinic Booking & Roster POC: Requirements and UI Flows

*Version 0.2 (scope decisions incorporated), November 2026*

## 1. Purpose and scope

This document defines the high-level functional requirements and UI flows for a proof of concept (POC) that combines two capabilities in one product:

- **Employee roster management**: who works when, who is on leave, and whether shifts are adequately covered.
- **Appointment booking and cancellation management**: patients book bookable providers, receive reminders, confirm, cancel or reschedule, and released slots return to online availability.

The roster is the **supply** of appointment capacity. Booking is the **demand** on it. The POC must show that a change on either side flows to the other without manual work. It serves three clinics in one application, with tenant isolation and clinic-specific portals and branding as must-have capabilities.

**POC goal:** demonstrate that a roster change or a cancellation automatically updates availability and notifies the right people, while each clinic's data and portal remain isolated from the others.

### 1.1 Technical assumptions (for context only; stack to be discussed later)

- Back end: Java / Spring Boot, REST API.
- Front end: React single-page app.
- Database: H2 in-memory, shared by three seeded clinics. Data is lost on restart, so representative clinic-specific staff, services, rosters, patients and appointments are loaded on startup.
- SMS and email are **simulated** in the POC: messages are written to a "Message Log" screen and a console, with clickable links standing in for real delivery.
- Each clinic has one location for the POC. All clinic-owned records are scoped by `clinic_id`.
- Each clinic gets its own local subdomain and branded home/booking page (for example, `sunrise-dental.localhost:3000`); the application and database are shared internally.

### 1.2 Out of scope for the POC

Waitlist enrollment and automatic slot refill, payments and deposits, payroll and timesheets, multiple locations, calendar sync (Google/Outlook), EHR or practice-management integration, machine-learning prediction, native mobile apps, award/overtime rules, real SMS/email delivery.

## 2. User types

| User type | Description | Login | Main goals |
| --- | --- | --- | --- |
| **Admin / Manager** | Clinic owner or practice manager | Yes | Configure clinic, manage staff and rosters, approve leave, see performance |
| **Reception** | Front-desk staff handling day-to-day bookings | Yes | Book, reschedule and cancel for patients, chase unconfirmed appointments |
| **Provider (staff)** | Doctor, dentist, physio, specialist (bookable roles) | Yes | See own schedule, request leave, set availability |
| **Non-bookable staff** | Admin staff, cleaner, nurse assistant (as configured) | Optional | View own roster, request leave. Never appear in booking |
| **Patient** | Member of the public booking an appointment | No login; secure links | Find a slot, book, confirm, cancel or reschedule |
| **Platform admin** | Product owner managing clinic tenants | Yes | View and manage clinic tenants without access to patient data by default |

**Role-based access summary**

| Capability | Admin | Reception | Provider | Other staff | Patient |
| --- | --- | --- | --- | --- | --- |
| Configure clinic, roles, services | Yes | No | No | No | No |
| Create and edit staff | Yes | No | No | No | No |
| Build and edit roster | Yes | View only | View own | View own | No |
| Approve leave | Yes | No | No | No | No |
| Request leave | Yes | Yes | Yes | Yes | No |
| Book on behalf of patient | Yes | Yes | Optional | No | No |
| View all appointments | Yes | Yes | Own only | No | Own only (via link) |
| Dashboard and reports | Yes | Limited | No | No | No |

## 3. Core concepts and business rules

1. **Role with a bookable flag.** Each staff member has a role (e.g., Dentist, Physiotherapist, Receptionist, Cleaner). Each role carries `is_bookable`. Only bookable staff get a **Provider profile** and appear in availability. Changing the role changes bookability, with no code changes.
2. **Availability is computed, never stored.** Availability = rostered shifts − breaks − approved leave − existing active appointments − buffer time, sliced into slots by service duration.
3. **Services link to providers.** A service has a name, duration, optional buffer and fee. Only providers linked to a service can be booked for it.
4. **Appointment statuses:** `Booked → Confirmed → Completed`, or `Cancelled`, `No-show`. A slot is held only by `Booked` or `Confirmed` appointments.
5. **No double booking.** Slot creation is transactional. Two users selecting the same slot must result in one success and one clear "slot just taken" message.
6. **Time handling.** Store UTC, display in clinic timezone (Australia/Sydney by default), and handle daylight saving correctly.
7. **Cancellation releases availability.** A cancellation frees the appointment slot and immediately updates availability; the slot can then be booked through the clinic portal.
8. **Leave approval triggers impact review.** Approving leave for a provider with existing appointments creates a list of affected appointments to rebook.

## 4. Functional requirements

Priority key: **M** = Must have for POC, **S** = Should have, **C** = Could have if time allows.

### 4.1 Authentication and access (AU)

| ID | Requirement | Priority |
| --- | --- | --- |
| AU-1 | Staff log in with email and password; session expires after inactivity | M |
| AU-2 | Menus and actions are restricted by role (matrix in Section 2) | M |
| AU-3 | Patient actions use secure, unguessable, expiring links (no account) | M |
| AU-4 | Audit log records who changed rosters, leave decisions, appointments and settings | S |

### 4.2 Clinic setup (CS)

| ID | Requirement | Priority |
| --- | --- | --- |
| CS-1 | Maintain clinic profile: name, address, phone, timezone, opening hours | M |
| CS-2 | Maintain roles with `is_bookable` flag | M |
| CS-3 | Maintain services: name, duration, buffer, fee, active flag | M |
| CS-4 | Link services to providers (many-to-many) | M |
| CS-5 | Configure reminder schedule (e.g., 48h and 24h before) and message templates | M |
| CS-6 | Waitlist offer hold-time settings | Out of scope |
| CS-7 | Configure minimum cancellation notice shown to patients (policy text only) | C |
| CS-8 | Maintain rooms or chairs as shared resources | C |

### 4.3 Staff management (SM)

| ID | Requirement | Priority |
| --- | --- | --- |
| SM-1 | Create, edit and deactivate staff with name, contact, role, employment type | M |
| SM-2 | Staff with a bookable role automatically get a Provider profile (display name, specialty, services offered, photo optional) | M |
| SM-3 | Staff with a non-bookable role never appear in booking pages or availability | M |
| SM-4 | Deactivating a provider lists their future appointments for rebooking | S |

### 4.4 Roster management (RM)

| ID | Requirement | Priority |
| --- | --- | --- |
| RM-1 | Define shift templates (e.g., "Weekday 9:00–17:00, lunch 12:30–13:00") | M |
| RM-2 | Assign shifts to staff per day or recurring weekly pattern | M |
| RM-3 | Day and week calendar view answering "Who is working today?" | M |
| RM-4 | Staff can record availability and unavailability (days, times) | S |
| RM-5 | Leave request by staff, approve or reject by Admin with comment | M |
| RM-6 | Coverage rules per shift (e.g., minimum 1 dentist and 1 receptionist); visual warning when unmet | M |
| RM-7 | Edit or cancel a shift; every change is logged | M |
| RM-8 | Shift swap between two staff, with Admin approval | C |
| RM-9 | Warn the manager when a roster change affects existing appointments | M |
| RM-10 | Show who is absent today and who is covering | S |

This directly answers the four roster questions: who is working today (RM-3), when each person is available (RM-2, RM-4), is there enough staff (RM-6), and how are changes and absences handled (RM-5, RM-7, RM-8, RM-9).

### 4.5 Availability engine (AV)

| ID | Requirement | Priority |
| --- | --- | --- |
| AV-1 | Compute open slots per service, provider and date range from roster data | M |
| AV-2 | Include only providers whose role is bookable and who are active | M |
| AV-3 | Subtract breaks, approved leave, existing active appointments and buffers | M |
| AV-4 | Support "any available provider" for a service | M |
| AV-5 | Recompute immediately after any roster, leave or appointment change | M |
| AV-6 | Respect minimum lead time (e.g., no booking within 2 hours) and maximum advance window (e.g., 60 days) | S |
| AV-7 | Support split shifts and multiple shifts on one day | S |
| AV-8 | Require a free room or chair for the service | C |

### 4.6 Booking and cancellation (BK)

| ID | Requirement | Priority |
| --- | --- | --- |
| BK-1 | Public booking page: choose service, provider (or any), date and time, enter patient details, receive confirmation | M |
| BK-2 | Reception can search or create a patient and book, reschedule or cancel on their behalf | M |
| BK-3 | Patient self-cancel and reschedule via secure link | M |
| BK-4 | Capture cancellation reason (patient request, provider unavailable, other) | S |
| BK-5 | Double-booking prevention with clear conflict message | M |
| BK-6 | Appointment status lifecycle and manual "Mark completed / No-show" by Reception or Provider | M |
| BK-7 | Patient record with name, phone, email, SMS consent, no-show count, notes | M |
| BK-8 | Simple patient search by name or phone | M |
| BK-9 | Appointment list with filters (date, provider, status) | M |

### 4.7 Reminders and confirmations (NT)

| ID | Requirement | Priority |
| --- | --- | --- |
| NT-1 | Booking confirmation message sent immediately | M |
| NT-2 | Reminders sent at configured times before the appointment | M |
| NT-3 | Each reminder includes **Confirm** and **Cancel / Reschedule** links | M |
| NT-4 | Confirming sets status to Confirmed; cancelling frees the slot and recomputes availability | M |
| NT-5 | Unconfirmed appointments highlighted on the Reception dashboard | M |
| NT-6 | Respect SMS consent and include opt-out text | M |
| NT-7 | Message log showing every message sent, status and timestamp (stands in for real delivery) | M |
| NT-8 | Notify patient when provider leave forces a reschedule | S |

### 4.8 Waitlist and automatic slot refill (out of scope)

Waitlist enrollment, matching, offers and holds, automatic refill, and recovered-slot/revenue reporting are deferred. When an appointment is cancelled or rescheduled, its released slot is recomputed and exposed as available through that clinic's public booking page.

### 4.9 Basic risk intelligence (RK)

| ID | Requirement | Priority |
| --- | --- | --- |
| RK-1 | Rule-based no-show risk score (Low / Medium / High) using: previous no-shows, lead time, unconfirmed status, new patient, time of day | S |
| RK-2 | High-risk appointments receive an extra reminder and appear in a "Call these patients" list | S |
| RK-3 | Score and contributing reasons are visible on the appointment detail | S |
| RK-4 | Overbooking suggestions or deposit rules | Out of scope |

### 4.10 Dashboard and reporting (DB)

| ID | Requirement | Priority |
| --- | --- | --- |
| DB-1 | Today's schedule and who is working today | M |
| DB-2 | Counts for the period: booked, confirmed, cancelled, no-show, completed | M |
| DB-3 | Count of future cancellation slots made available online | M |
| DB-4 | Estimated revenue lost to unfilled cancellations and no-shows | S |
| DB-5 | Coverage warnings for the coming 7 days | S |
| DB-6 | Utilisation per provider (booked minutes ÷ rostered minutes) | C |

### 4.11 Demo and POC utilities (DM)

| ID | Requirement | Priority |
| --- | --- | --- |
| DM-1 | Seed data on startup for each of three clinics (roles, staff, services, patients, next 2 weeks of roster and appointments) | M |
| DM-2 | "Simulate time" control or a button to trigger reminder jobs now | S |
| DM-3 | Reset demo data action (Admin only) | S |
| DM-4 | Message Log page lets the presenter click simulated SMS links | M |

## 5. Non-functional requirements

| Area | Requirement |
| --- | --- |
| Performance | Availability search returns in under 1 second for 30 days and 10 providers |
| Concurrency | Booking is atomic; concurrent attempts on one slot never double-book |
| Security | Passwords hashed; role checks on every API call; patient links are random tokens with expiry |
| Privacy (production note) | Health-related data falls under the Australian Privacy Act. POC uses fake data only; production needs encryption, access logging and AU data residency |
| Messaging compliance (production note) | Consent and opt-out handling under the Spam Act |
| Usability | Booking in 5 steps or fewer; usable on a phone browser |
| Reliability (POC) | In-memory H2 means restart resets data; acceptable for POC, seeded each start |
| Maintainability | Separate API, services (availability, notification, tenant resolution) and UI layers, ready to swap H2 for a persistent database |

## 6. Screen inventory

| # | Screen | Used by |
| --- | --- | --- |
| 1 | Login | Staff |
| 2 | Dashboard | Admin, Reception |
| 3 | Roster calendar (day, week) | Admin; read-only for others |
| 4 | Shift template and assignment editor | Admin |
| 5 | Leave requests (submit, approve queue) | All staff, Admin |
| 6 | Leave impact review | Admin, Reception |
| 7 | Staff list and staff detail | Admin |
| 8 | Services and role settings | Admin |
| 9 | Appointment calendar (by provider) | Reception, Provider, Admin |
| 10 | Appointment detail and edit | Reception, Admin |
| 11 | New appointment (reception booking) | Reception |
| 12 | Patient list and patient detail | Reception, Admin |
| 13 | Message log | Admin, Reception |
| 14 | My schedule and my roster | Provider, staff |
| 15 | Clinic-branded public home and booking page (5 steps) | Patient |
| 16 | Patient manage-appointment page (confirm, cancel, reschedule) | Patient |
| 17 | Clinic not found page | Patient or staff |
| 18 | Platform clinic management (list, create and deactivate clinics; Should have) | Platform admin |

The Platform admin manages clinic tenants and may view cross-tenant usage, but does not access patient data by default.

## 7. UI flows

Flows are written as step sequences. Each step shows the screen and what the user does. "System" lines describe automatic behaviour.

### 7.1 Admin / Manager flows

**A1. First-time setup**

1. Log in → **Dashboard** (empty-state prompts show setup checklist).
2. **Settings → Clinic**: enter name, timezone, opening hours.
3. **Settings → Roles**: review default roles; toggle *Bookable* (Dentist, Physio: on; Receptionist, Cleaner: off).
4. **Settings → Services**: add services with duration, buffer and fee.
5. **Staff → Add staff**: enter details and role. If the role is bookable, a **Provider profile** step appears: select services offered.
6. **Settings → Notifications**: set reminder times and review message templates.
7. Checklist shows complete → go to roster.

**A2. Build the weekly roster**

1. **Roster → Templates**: create a shift template (start, end, break).
2. **Roster → Week view**: select a staff member and day range, apply template, or choose "repeat weekly".
3. System checks **coverage rules** and shows red/amber markers on days that are short (e.g., "No dentist Thursday afternoon").
4. Admin adjusts shifts until warnings clear, then saves.
5. System recomputes availability; public booking page reflects new slots.

**A3. Handle leave request**

1. Dashboard shows badge "2 leave requests pending" → **Leave queue**.
2. Open a request: see dates, staff member, and a panel showing **coverage impact** and **appointments affected**.
3. Approve or reject (with comment).
4. On approval, if the person is a provider with appointments in the period → **Leave impact review**:
   - list of affected appointments with patient contact;
   - actions per row: *Reschedule* or *Cancel and notify*;
   - bulk action: "Notify all patients to rebook".
5. System frees the unavailable slots from availability and sends notifications.

**A4. Edit a shift on the day (absence)**

1. **Roster → Today** → click the staff member's shift → *Mark absent* or *Change times*.
2. System warns "4 appointments affected" and shows coverage impact.
3. Admin confirms → goes to Leave impact review (as A3 step 4).
4. Change is written to the audit log.

**A5. Review performance**

1. **Dashboard** → select date range.
2. View booked, cancelled and no-show counts, plus cancelled slots returned to online availability.
3. Drill into a metric to see the underlying appointment list.

### 7.2 Reception flows

**R1. Daily start**

1. Log in → **Dashboard**: today's schedule, who is working, unconfirmed appointments, "Call these patients" list (high risk), open slots today.
2. Click an unconfirmed appointment → **Appointment detail** → actions *Mark confirmed (by phone)*, *Resend reminder*, *Cancel*.

**R2. Book an appointment for a caller**

1. **Appointments → New**.
2. Search patient by name or phone; if not found, *Add new patient* (name, phone, email, SMS consent).
3. Choose service → choose provider or *Any available*.
4. View available slots (day or week grid) → select a slot.
5. Review summary → *Book*.
6. System books atomically, sends confirmation message, shows success. If the slot was just taken, the grid refreshes with a message.

**R3. Reschedule or cancel**

1. Find the appointment (calendar or patient detail).
2. *Reschedule*: pick a new slot, confirm; the old slot is freed. *Cancel*: pick a reason, confirm.
3. System sends a patient notification, frees the old slot and recomputes availability for the clinic.

**R4. Close out the day**

1. **Appointments → Today**: mark each as *Completed* or *No-show*.
2. Marking no-show increments the patient's no-show count (used in risk scoring).

### 7.3 Provider (staff) flows

**P1. See my day**

1. Log in → **My schedule**: today's appointments in time order with patient name, service, status and any notes.
2. Click an appointment to view detail; mark *Completed* or *No-show* after the visit.

**P2. View my roster and request leave**

1. **My roster**: upcoming shifts in month view.
2. *Request leave*: pick dates, type (annual, sick, other), add comment, submit.
3. Request appears as *Pending*; the staff member is notified on decision.
4. If sick on the day, the provider contacts Admin, who runs flow A4.

**P3. Set availability**

1. **My availability**: mark days or times as unavailable (e.g., "cannot work Fridays").
2. Admin sees these when building the roster (does not change booked shifts automatically).

**Non-bookable staff (admin staff, cleaner)** see only *My roster* and *Request leave*. They never appear in any booking screen.

### 7.4 Patient flows (no login)

**PT1. Book an appointment (public page)**

1. Open the clinic's booking link.
2. **Step 1, Service:** choose a service (cards with duration).
3. **Step 2, Provider:** choose a provider or *Any available*.
4. **Step 3, Date and time:** pick a date and see available time slots.
5. **Step 4, Details:** name, phone, email, SMS consent tick box, optional notes.
6. **Step 5, Review and confirm:** summary → *Confirm booking*.
7. Confirmation page with appointment details and a manage link. Confirmation SMS/email is sent.
8. If the slot is taken meanwhile: message "That time was just booked" and return to Step 3 with refreshed slots.

**PT2. Confirm via reminder**

1. Reminder message arrives (e.g., 48h before) with *Confirm* and *Manage* links.
2. Tap *Confirm* → page "Thanks, you're confirmed" with details and a *Change or cancel* link.
3. System sets status Confirmed.

**PT3. Cancel or reschedule**

1. Open the manage link → **Manage appointment** page.
2. *Cancel*: choose optional reason → confirm → page shows "Cancelled" and a *Book again* link. The released slot becomes available through the clinic's booking page.
3. *Reschedule*: see available slots (same service and provider by default) → choose a slot → confirm. The old slot is freed and made available again.

**PT4. Rebook after clinic-initiated change (provider leave)**

1. Message arrives: "Your appointment with Dr Lee needs to be rescheduled."
2. Tap link → page lists new available slots → choose slot → confirm; or *Cancel*.

### 7.5 Cross-cutting system flows

**S1. Cancellation releases an online slot**

1. Patient or Reception cancels an appointment.
2. System marks the slot free and recomputes availability for that clinic.
3. If the slot is in the future and within booking rules, it appears on that clinic's public booking page.
4. System sends the patient cancellation notification and updates the clinic dashboard.

**S2. Reminder cycle**

1. Scheduled job scans appointments reaching a reminder threshold.
2. Sends reminder via SMS (if consented) and email, with Confirm and Manage links.
3. High-risk appointments get an extra reminder and appear in "Call these patients".
4. Appointments still unconfirmed shortly before the visit are highlighted for Reception.

**S3. Roster change to availability**

1. Admin edits a shift, approves leave or marks an absence.
2. Availability engine recomputes for affected providers and dates.
3. Conflicting appointments are listed for review (A3 / A4).
4. Public booking page shows updated slots on next load.

## 8. Suggested POC demo script

1. Open two clinic subdomains side by side and show each clinic's distinct name, branding, services and portal home page.
2. Show that each portal has separate staff, roster and appointments; a user from one clinic cannot access another clinic's data.
3. Show the roster week view. Point out Receptionist and Cleaner shifts are present but **not bookable**.
4. Book an appointment through one clinic's public booking page.
5. Change that clinic provider's shift as Admin; show that slots update immediately without affecting the other clinics.
6. Cancel an appointment from the patient's link; show the cancellation message and the released slot returning to that clinic's online availability.
7. Approve leave for a provider with appointments; walk through Leave impact review.
8. Finish on the clinic dashboard showing appointment and open-slot counts.

## 9. Acceptance criteria for the POC

| # | Criterion |
| --- | --- |
| 1 | Changing a provider's shift or approving leave changes patient-facing slots without a restart or manual refresh job |
| 2 | Staff with non-bookable roles never appear in booking or availability |
| 3 | Two simultaneous booking attempts on one slot produce one booking and one conflict message |
| 4 | Cancelling an appointment frees the slot and makes it available on the correct clinic's public booking page |
| 5 | Reminder, confirm, cancel and reschedule work end to end via the simulated message links |
| 6 | Approving leave lists all affected appointments for action |
| 7 | Each clinic dashboard reports its own appointment and open-slot counts |
| 8 | Three clinics share the application but cannot read or modify one another's patients, appointments, roster or settings, verified by automated tests |
| 9 | Each clinic subdomain displays its own branded home page and booking experience |

## 10. Open questions for discussion

1. Should patients be able to choose a provider on the public page, or only a service?
2. Multiple clinic locations are out of scope for the POC; should they be included in a later phase?
3. How should "nurse" or "hygienist" type roles be treated: bookable only for certain services?
4. Is there an existing clinic willing to supply realistic sample data for the demo?
5. Which language and authentication approach do we want for staff login in the POC (simple local accounts vs. an identity provider)?
6. Do we want real email delivery in the POC (easy) while keeping SMS simulated (cost and compliance)?

## 11. Suggested next steps

1. Produce the tenant-aware data model (ERD) and API outline, including clinic-specific portal branding and access boundaries.
2. Define automated tenant-isolation and concurrent-booking tests before building feature flows.
3. Sketch wireframes for the highest-value screens: clinic home/booking page, Roster week view, Leave impact review and Dashboard.
4. Scaffold the Spring Boot and React projects with three distinct clinic seed datasets and subdomain-based local routing.

## 12. Multitenancy and portal URLs

The POC is built as a multitenant SaaS: three clinics share one application and one database, and each clinic sees only its own data through its own portal URL. Each clinic portal has its own branded home page and header to feel like a separate clinic website, even though the application is shared. Volumes per clinic are small, so a single shared database with a `clinic_id` on every clinic-owned table is sufficient for the POC.

### 12.1 Portal URL options

| Option | Example | Notes |
| --- | --- | --- |
| **Subdomain per clinic (recommended)** | `sunrise-dental.localhost:3000`, `cityphysio.localhost:3000` | Chrome, Edge and Firefox resolve `*.localhost` to 127.0.0.1 with no setup. Safari can be unreliable. Fallbacks: hosts-file entries, or wildcard DNS services such as `lvh.me` or `nip.io`. Closest to production (`*.yourapp.com` with wildcard DNS and TLS) |
| **Path per clinic (fallback)** | `localhost:3000/c/sunrise-dental/book` | Works in every browser with no DNS work. Less convincing as a demo of separate portals, but tenant resolution is almost identical |
| **Custom domain (later)** | `book.sunrisedental.com.au` | Same lookup keyed on the full hostname. Out of scope for the POC |

**Decision for POC:** use subdomains on `*.localhost` so each clinic feels like it has its own website (for example, `sunrise-dental.localhost:3000`). Use path-based routing only as a local-browser fallback.

### 12.2 Tenant resolution approach

**React front end**

1. Read `window.location.hostname` and extract the clinic slug; use the path prefix only for the fallback.
2. Call a public endpoint (e.g., `GET /api/public/clinic-info`) to load the clinic's name, logo, colours, home-page content and services.
3. Render a clinic-specific home page and apply its branding across both public and staff portal screens.
4. In development, configure the front-end dev server to accept local clinic subdomains, proxy `/api` to Spring Boot and preserve the original host (forward it as `X-Forwarded-Host`).

**Spring Boot back end**

1. A servlet filter runs first on every request, reads the `Host` header (or fallback path prefix), looks up the clinic by slug and stores the `clinic_id` in a request-scoped `TenantContext` (ThreadLocal, always cleared in a `finally` block).
2. All data access is tenant-scoped, preferably through a Hibernate `@Filter` enabled per request, so developers cannot forget the condition.
3. For logged-in staff, the user's `clinic_id` must match the tenant resolved from the URL; otherwise the request is rejected.
4. An unknown slug returns a clean "Clinic not found" page (HTTP 404).
5. Set `server.forward-headers-strategy=framework` so the application sees the real host behind a proxy.

### 12.3 Multitenancy requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| MT-1 | Each clinic has a unique slug and its own subdomain portal URL; the path form is fallback only | M |
| MT-2 | Every request resolves the clinic from the URL before any business logic runs; unknown clinics get a 404 page | M |
| MT-3 | Every table carries `clinic_id`, and every query is automatically tenant-scoped | M |
| MT-4 | A logged-in user can only access the clinic they belong to, even if they call another clinic's URL or API directly | M |
| MT-5 | Patient links in SMS and email are built from the clinic's own host, never a hard-coded base URL | M |
| MT-6 | Sessions and tokens are scoped to the tenant; cookies are never set on the shared parent domain | M |
| MT-7 | Per-clinic home page and branding: name, logo, accent colour and clinic-specific presentation shown on the public portal and staff portal | M |
| MT-8 | Seed at least three clinics (e.g., dental, physiotherapy, medical centre) with different staff, services and branding | M |
| MT-9 | Reserved slugs (`www`, `admin`, `api`, `app`) cannot be used by clinics | S |
| MT-10 | Platform super-admin portal (e.g., `admin.localhost:3000`) to create and deactivate clinics and view cross-tenant usage | S |
| MT-11 | "Create clinic" wizard provisions a new tenant with default roles, services, reminder settings and an owner account | S |
| MT-12 | Automated test proving that clinic A cannot read or modify clinic B's patients, appointments or roster | M |
| MT-13 | Background jobs (such as reminders) run per tenant, using each clinic's own timezone and settings | M |
| MT-14 | Custom domain mapping per clinic | Out of scope |

### 12.4 Impact on other parts of this document

- **User types (Section 2):** **Platform admin** (the product owner) manages clinic tenants and does not see patient data by default.
- **Demo script (Section 8):** open two clinic portals side by side and show their distinct home pages and isolated data.
- **Acceptance criteria (Section 9):** all three clinics run at the same time without seeing one another's data, verified by automated tests.
- **Privacy note:** tenant isolation is a core privacy control for health-related data, so isolation failures should be treated as the highest-severity defect class.

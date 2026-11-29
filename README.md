# Clinic Booking and Roster POC

A Spring Boot REST API proof of concept for clinic-specific booking. It currently demonstrates tenant routing, clinic-specific services and branding, roster-based appointment availability, concurrent-booking protection, patient appointment management links, and configurable confirmation email delivery through Mailtrap or Gmail API.

An optional OpenAI-powered booking assistant can answer clinic/service questions and look up live availability. It is disabled by default; see [AI-BOOKING-ASSISTANT.md](./AI-BOOKING-ASSISTANT.md) for setup and verification instructions.

For a cloud deployment and clinic-specific URL strategy, see [CLOUD-HOSTING-STRATEGY.md](./CLOUD-HOSTING-STRATEGY.md).

For the repository's Render Docker Blueprint and deployment steps, see [RENDER-DEPLOYMENT.md](./RENDER-DEPLOYMENT.md).

## Requirements

- Java 21
- PowerShell on Windows (or use the equivalent Maven commands for your shell)

The Maven wrapper downloads the required Maven version and dependencies when needed.

## Run the application

From the repository root in PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

The API listens on port `8080`. H2 is in-memory: the three sample clinics, services, providers, and weekday shifts are seeded on startup and are reset when the application restarts.

### Appointment confirmation email

The app sends a confirmation email after a patient changes an appointment from **BOOKED** to **CONFIRMED** (from the UI or the patient manage link). Select one provider with `EMAIL_PROVIDER`: `disabled` (default), `mailtrap`, or `gmail`. With email disabled, notifications remain simulated.

#### Gmail API (POC)

Use a dedicated Gmail account for testing if possible. The Gmail API sends to the email address entered on the booking; `GMAIL_FROM_EMAIL` must be the authenticated Gmail account or a send-as address already authorized in that account.

1. In [Google Cloud Console](https://console.cloud.google.com/), create/select a project and enable **Gmail API**.
2. Configure the OAuth consent screen. For a personal Gmail account, choose **External**, leave the app in **Testing** for a local POC, and add the Gmail account that will send emails as a test user.
3. Create an OAuth client ID. For the OAuth Playground instructions below, choose a **Web application** and add `https://developers.google.com/oauthplayground` as an authorized redirect URI.
4. Open [OAuth 2.0 Playground](https://developers.google.com/oauthplayground), open its settings, enable **Use your own OAuth credentials**, and enter that OAuth client's ID and secret.
5. In Step 1, enter `https://www.googleapis.com/auth/gmail.send` as the scope and authorize using the sending Gmail account. In Step 2, exchange the authorization code and copy the **refresh token**. Treat the client secret and refresh token as passwords; do not commit them.
6. Set the environment values in the same PowerShell window that starts the backend:

```powershell
$env:EMAIL_PROVIDER = 'gmail'
$env:GMAIL_CLIENT_ID = 'your-google-oauth-client-id'
$env:GMAIL_CLIENT_SECRET = 'your-google-oauth-client-secret'
$env:GMAIL_REFRESH_TOKEN = 'your-google-oauth-refresh-token'
$env:GMAIL_FROM_EMAIL = 'your-sending-gmail@gmail.com'
.\mvnw.cmd spring-boot:run
```

With the OAuth consent screen in **Testing**, Google refresh tokens generally expire after seven days for Gmail scopes, so you may need to authorize again. Publishing an app that requests Gmail access to other users can require Google verification; this POC setup is for your own test account. Gmail also enforces account sending limits and policies, so do not treat a personal account as production email infrastructure.

Enter a recipient address in the booking UI, book an appointment, then click **Confirm appointment**. Check the `MESSAGES` table in the H2 console; the email notification status changes from `SIMULATED` to `SENT` or `FAILED`. The appointment confirmation is saved even if Gmail is unavailable; failures are logged and recorded, and the patient can still see the confirmed appointment. Email delivery is synchronous after the database commit in this POC; a durable queue and retry policy would be the next step before production use.

#### Mailtrap

To select Mailtrap instead, set `EMAIL_PROVIDER=mailtrap` and provide an Email Sending API token and verified sender address:

```powershell
$env:EMAIL_PROVIDER = 'mailtrap'
$env:MAILTRAP_API_TOKEN = 'your-mailtrap-sending-api-token'
$env:MAILTRAP_FROM_EMAIL = 'bookings@your-verified-domain.example'
.\mvnw.cmd spring-boot:run
```

An Email Sandbox token is for capturing test emails and is not interchangeable with the Sending API token used by this integration.

### View the H2 database

With the API running, open **http://localhost:8080/h2-console**. Use these connection settings and click **Connect**:

| Setting | Value |
| --- | --- |
| Driver Class | `org.h2.Driver` |
| JDBC URL | `jdbc:h2:mem:clinicbooking` |
| User Name | `sa` |
| Password | leave blank |

After connecting, expand **Tables** in the left pane, then select a table or run SQL in the query editor. For example:

```sql
SELECT * FROM CLINICS;
SELECT * FROM APPOINTMENTS;
SELECT * FROM PATIENTS;
SELECT * FROM MESSAGES;
```

The console connects to the in-memory database of the currently running API process, so keep that process running while viewing data. Restart the API after pulling this console change; restarting also recreates and reseeds the database. The console is intended for local POC development only; do not expose it on a public or production deployment.

### Initial demo data

There is no separate SQL seed command to run. `ClinicDataSeeder` runs automatically when the Spring Boot application starts and seeds three clinics, their services, bookable and non-bookable staff, provider/service links, and weekday shifts for the coming 45 days. `schema.sql` creates the H2 tables before the seed runner executes.

To reset the demo data, stop the API with `Ctrl+C` and start it again with `.\mvnw.cmd spring-boot:run`. Because H2 is in-memory, this recreates the database and seeds it with fresh dates. If port `8080` is already occupied by an older app instance, stop that instance first; otherwise the UI proxy may continue talking to the older API.

## React booking UI

The React app is in `ui/` and runs separately from the API. Start the API as above, then open a second PowerShell window:

```powershell
Set-Location ui
npm install
npm run dev
```

Open the clinic chooser at **http://localhost:5173**. Select a clinic, or open a clinic directly using the path fallback, for example **http://localhost:5173/c/sunrise-dental**. The Vite development proxy forwards API calls to `http://localhost:8080`.

You can also try clinic subdomains, for example **http://sunrise-dental.localhost:5173** or **http://city-physio.localhost:5173**. Browsers that resolve `*.localhost` will route those names to your computer; if that does not work in your browser or network, use the path URLs above. The app lets you choose a service and date range, view available provider slots, enter fictional patient details, book, confirm, or cancel. Switching clinics returns to the clinic chooser.

To make a booking in the UI, select a clinic and service, choose a date range and click **Find available times**. Select a provider's slot, enter fictional patient details, and click **Confirm booking**. Available times are shown 12 per page with Previous/Next controls. The success panel lets you confirm or cancel the appointment, open the secure patient manage link, or choose **Book another appointment** to refresh availability and start another booking without reloading the page. Cancelling releases the time back to availability.

Build the standalone UI bundle with `npm run build` from the `ui/` directory.

Clinic tenant routing is available in two forms:

- **Path fallback (works with `localhost`):** `http://localhost:8080/c/sunrise-dental/...`
- **Subdomain:** `http://sunrise-dental.localhost:8080/...` (requires the browser/client to resolve `*.localhost` to loopback)

Seeded clinic slugs are `sunrise-dental`, `city-physio`, and `harbour-medical`. For a different base domain, set `TENANT_BASE_DOMAIN` before starting the application; the default is `localhost`.

## Try the booking flow

Keep the application running. In a second PowerShell window, the commands below use the path-based tenant fallback and generate a sample appointment.

### 1. Load a clinic and its services

```powershell
$base = 'http://localhost:8080/c/sunrise-dental/api/public'
$clinic = Invoke-RestMethod "$base/clinic-info"
$clinic
$services = Invoke-RestMethod "$base/services"
$services
```

Each clinic has different branding, staff, and services. The services response contains the service `id` required for availability and booking.

### 2. Find an available slot

This example checks the next two weeks in the clinic timezone and selects the first returned slot:

```powershell
$from = (Get-Date).AddDays(1).ToString('yyyy-MM-dd')
$to = (Get-Date).AddDays(14).ToString('yyyy-MM-dd')
$serviceId = $services[0].id
$availabilityUrl = "$base/availability?serviceId=$serviceId&from=$from&to=$to"
$slots = Invoke-RestMethod $availabilityUrl
$slot = $slots | Select-Object -First 1
$slot
```

Availability uses seeded weekday shifts from 9:00 to 17:00, subtracts the lunch break, appointment duration, service buffer, and active appointments, and only returns active bookable providers linked to the selected service. Searches are limited to 30 days. Slots must be at least two hours ahead and no more than 60 days ahead.

### 3. Book the slot

Use sample details only; this POC is not intended for real patient data.

```powershell
$body = @{
    serviceId = $serviceId
    providerId = $slot.providerId
    startsAt = $slot.startsAt
    patient = @{
        name = 'Demo Patient'
        phone = '0400000000'
        email = 'demo@example.test'
        smsConsent = $false
    }
} | ConvertTo-Json -Depth 5

$booking = Invoke-RestMethod "$base/appointments" -Method Post `
    -ContentType 'application/json' -Body $body
$booking
```

The response contains the appointment status and a secure `manageUrl`. Trying to book the same provider and time again should return HTTP `409 Conflict` with a slot-taken message.

### 4. Confirm or cancel using the patient link

Open the management page in a browser:

```powershell
Start-Process $booking.manageUrl
```

The page provides Confirm and Cancel actions. To call the API directly instead:

```powershell
$confirmed = Invoke-RestMethod "$($booking.manageUrl)/confirm" -Method Post
$confirmed

$cancelled = Invoke-RestMethod "$($booking.manageUrl)/cancel?reason=Patient%20request" -Method Post
$cancelled
```

Manage links use random tokens, expire at the appointment start time, and are scoped to the clinic that issued them. Cancelling releases the slot; repeat the availability request to see it again.

### Path-based clinic examples

Change the clinic slug in `$base` to try another tenant:

```powershell
$base = 'http://localhost:8080/c/city-physio/api/public'
# or
$base = 'http://localhost:8080/c/harbour-medical/api/public'
```

An unknown slug returns HTTP `404 Clinic not found`. Clinic A's service IDs and patient appointment links cannot be used to access clinic B's data.

## API summary

All endpoints below are public POC endpoints and require the tenant in the hostname or `/c/{slug}` path.

| Method | Endpoint | Purpose |
| --- | --- | --- |
| `GET` | `/api/public/clinic-info` | Clinic name, address, timezone, description, and accent colour |
| `GET` | `/api/public/services` | Active clinic services |
| `GET` | `/api/public/availability?serviceId=...&from=YYYY-MM-DD&to=YYYY-MM-DD&providerId=...` | Available provider slots; `providerId` is optional |
| `POST` | `/api/public/appointments` | Book a slot and create simulated confirmation messages |
| `GET` | `/api/public/manage/{token}` | Patient appointment management page |
| `POST` | `/api/public/manage/{token}/confirm` | Confirm a booked appointment |
| `POST` | `/api/public/manage/{token}/cancel?reason=...` | Cancel a booked or confirmed appointment |

For example, the path-based clinic-info URL is `http://localhost:8080/c/sunrise-dental/api/public/clinic-info`.

## Import the Insomnia collection

Import [`insomnia/clinic-booking-poc.json`](insomnia/clinic-booking-poc.json) into Insomnia using **Import → File**, then select the **Local demo** environment. Start the application first with `.\mvnw.cmd spring-boot:run`.

Run the requests in this order:

1. **Get clinic info** and **List clinic services** to check tenant routing and seeded data.
2. **Find available slots**. The sample dates are `2026-11-09` through `2026-11-21`; update `from_date` and `to_date` in the environment if those dates have passed. Copy a returned slot's `startsAt` and `providerId` into `starts_at` and `provider_id` in the environment.
3. Run **Book selected slot** once. Copy the final token segment from the response's `manageUrl` into `manage_token`.
4. Run **Open patient manage page** and optionally **Confirm appointment**. To verify slot release, run **Cancel appointment**, then run **Find available slots** again.
5. **Try the same slot again (expect 409)** demonstrates the conflict response when the slot is still held. **Unknown clinic (expect 404)** demonstrates missing-tenant handling.

To test another seeded tenant, change `clinic_slug`, `service_id`, and `provider_id` in the environment. Seeded IDs follow the pattern `<clinic-slug>-service-1` and `<clinic-slug>-provider-1` (for example, `city-physio-service-1`). Use fictional patient data only.

## Run tests

In PowerShell:

```powershell
.\mvnw.cmd test
```

The integration tests cover clinic/subdomain and path tenant resolution, unknown-clinic handling, concurrent attempts to book one slot, booking confirmation and cancellation, re-availability after cancellation, and cross-clinic data/token isolation.

## Current POC boundaries

This phase implements the public booking backend and a separate React public-booking UI. Staff login, role-based access, staff or service management API, roster editor, leave workflow, scheduled reminders, SMS delivery, message-log UI, and reporting dashboard are not implemented yet. Email is sent through the selected provider only when configured; otherwise email and SMS notifications are recorded as simulated. The database is in-memory and the seed data is fictional. Do not deploy this POC or enter real patient information.

# Cloud Hosting Strategy for Clinic Booking

**Status:** Architecture options and recommendation for the current demonstration and a future production service.

## Recommendation in brief

Use **one shared booking platform deployment** and give each clinic its own URL:

- **Demonstration:** start with path-based tenant URLs on one demo domain, such as `https://booking-demo.example.com/c/city-physio`. This is the least complicated DNS and TLS setup and the application already supports this route shape.
- **Demonstration with a stronger “own clinic site” feel:** use clinic subdomains on a domain you control, such as `https://city-physio.booking-demo.example.com`. The application already resolves a clinic slug from a subdomain when `TENANT_BASE_DOMAIN=booking-demo.example.com`; cloud DNS, TLS, and the production frontend/API routing still need to be configured.
- **Production:** keep the shared application and a durable managed database initially, use a verified clinic subdomain by default, and let clinics optionally map their own domains later (for example, `appointments.cityphysio.com`). Add explicit domain-to-clinic registration and verification for custom domains; a clinic-owned domain cannot be resolved by the current slug-only hostname logic.

The URL can feel like the clinic's own site while still being one multi-tenant product. Each tenant can have its own branding and data without deploying a separate copy of the application.

## What the repository supports today

- Tenant selection by `/c/{slug}/...` path or by `{slug}.{TENANT_BASE_DOMAIN}` hostname is implemented in `TenantContextFilter`.
- The React UI already uses the path form and makes relative API requests. The Vite proxy in `ui/vite.config.js` is for local development only; it is not a cloud reverse proxy.
- The backend is configured to use **in-memory H2**. Its data is reset when the process restarts, so this is not durable hosting for actual bookings.
- `ClinicDataSeeder` inserts the three sample clinics when the clinics table is empty. This is useful for the POC, but production must not automatically seed demo clinics into an empty production database.
- Clinic branding is currently limited to the clinic data and accent color in the UI. A distinct hostname gives each clinic a dedicated URL, but it does not yet provide a fully custom website or clinic-specific page configuration.

## Option 1: Path-based clinic URLs

Example:

```text
https://booking-demo.example.com/c/city-physio
https://booking-demo.example.com/c/sunrise-dental
```

### Advantages

- Simple DNS: one hostname and one TLS certificate.
- Already supported by the current UI and tenant filter.
- One frontend and one backend deployment; no per-clinic application instances.
- A good fit when validating booking workflows before investing in domain automation.

### Trade-offs

- Clinics share the visible platform hostname, so the URLs feel less like independent websites.
- The UI still needs clinic-specific presentation/branding if each page should feel more distinct.

## Option 2: Clinic subdomains on a platform domain — recommended next demo step

Example:

```text
https://city-physio.booking-demo.example.com
https://sunrise-dental.booking-demo.example.com
https://harbour-medical.booking-demo.example.com
```

DNS uses a wildcard record for `*.booking-demo.example.com`. Requests go to the same frontend/API deployment, and the application maps the first hostname label to the clinic slug. Set:

```text
TENANT_BASE_DOMAIN=booking-demo.example.com
```

This matches the current hostname resolution convention. Each clinic gets a clean URL and the shared app/database remain centrally managed.

**Cloud routing requirement:** requests for the page and its API must stay on the clinic hostname, or the API gateway must preserve and forward the original `Host` (or correctly configured forwarded-host header). The browser calls relative `/api/...` endpoints. The Vite proxy is not present in the production build, so deploy a same-origin gateway that serves the React build and forwards API routes to Spring Boot, or change the frontend to use an explicit API base URL and configure CORS. Same-origin routing is the simpler and safer starting point.

Keep `/c/{slug}` path routing as a fallback/demo route if useful. If both path and hostname tenant identifiers are present, production should reject mismatches rather than silently choose one.

## Option 3: Clinic-owned custom domains

Examples:

```text
https://appointments.cityphysio.com
https://book.sunrisedental.com.au
```

This offers the strongest independent-site feel, but needs domain onboarding:

1. Clinic enters a domain in an authenticated admin workflow.
2. The platform asks the clinic to create a DNS record proving domain control.
3. The platform verifies and stores the normalized hostname against a clinic ID.
4. TLS is issued and renewed for that hostname.
5. Requests are routed to the shared application and mapped through the verified hostname record.

The current application extracts a slug only when the host ends with one configured `TENANT_BASE_DOMAIN`. A clinic-owned domain such as `appointments.cityphysio.com` does **not** meet that rule. Add a database-backed hostname mapping (for example `clinic_domains(hostname, clinic_id, verified_at, status)`) before offering this feature. Do not select tenants from an arbitrary, unverified `Host` header or trust a clinic ID sent in a request body.

This can be added later without deploying a separate booking platform per clinic.

## Hosting options

| Option | Good for | Notes for this application |
|---|---|---|
| **Render** | Fast POC deployment and a small managed service | Supports custom domains on web services and static sites, including wildcard domains and automatically managed TLS; it also offers managed PostgreSQL. You still need to configure same-origin UI/API routing and preserve tenant host information. [Render custom domains](https://render.com/docs/custom-domains) · [Render PostgreSQL](https://render.com/docs/postgresql) |
| **Railway** | Quick deployment from a repo/container with managed services | A reasonable alternative for a compact demo stack. Confirm wildcard-domain, certificate, database backup, and routing requirements against the selected plan before committing to clinic subdomains. |
| **Fly.io** | Container-oriented deployment and more control over app placement | Useful if you are comfortable with Docker and platform operations. Plan separately for PostgreSQL, backups, domain/certificate setup, and monitoring. |
| **Azure Container Apps / App Service** | Production-oriented hosting in an Azure environment | A good fit if the organization already uses Azure. Use a managed PostgreSQL offering, Key Vault for secrets, and a gateway/custom-domain configuration that forwards the original host. |
| **AWS ECS / App Runner alternatives** | Production-oriented AWS deployments | Use a container service, managed PostgreSQL, managed secrets, and an ingress/load balancer with verified TLS and host forwarding. AWS currently notes that App Runner is no longer open to new customers, so new AWS designs should evaluate ECS Express Mode or another supported service rather than assume App Runner is available. [AWS App Runner availability notice](https://docs.aws.amazon.com/apprunner/latest/dg/apprunner-availability-change.html) |

For this POC, **Render is a pragmatic first evaluation**, not a long-term vendor requirement. Keep the application containerized and use environment-based configuration so the hosting provider can be changed without changing tenant/business logic.

## Render deployment plan for this repository

### Can I use `<clinic>.tptbookingpoc.onrender.com`?

No. Render gives a service a hostname such as `tptbookingpoc.onrender.com`, but `onrender.com` is Render-owned. You cannot create DNS records such as `city-physio.tptbookingpoc.onrender.com` under it.

You can deploy the existing path URLs on the Render hostname first:

```text
https://tptbookingpoc.onrender.com/c/city-physio
https://tptbookingpoc.onrender.com/c/sunrise-dental
```

For Option 2 clinic subdomains, register one domain you control, for example `tptbooking-demo.com`, then use:

```text
https://city-physio.tptbooking-demo.com
https://sunrise-dental.tptbooking-demo.com
```

Render supports wildcard custom domains. Its current DNS instructions require the root domain to point to Render as well as the wildcard; follow the exact records Render shows when adding the custom domain. The DNS provider must support the required root/apex configuration. Render automatically manages TLS for supported custom domains. See [Render wildcard custom domains](https://render.com/docs/custom-domains#wildcard-domains).

### Should the UI be a separate Render service?

**Recommended for this POC: one Render Docker Web Service serves both the React build and Spring Boot API.** Build the Vite app as part of a multi-stage Docker build, copy its `dist` files into Spring Boot's classpath static resources, and add an SPA fallback for `/` and `/c/{slug}`. The app then serves the UI and API on the same clinic hostname:

```text
https://city-physio.tptbooking-demo.com/                    -> React UI
https://city-physio.tptbooking-demo.com/api/public/...      -> Spring API
https://tptbooking-demo.com/c/city-physio/api/public/...    -> path fallback
```

Same-origin UI/API requests avoid browser CORS configuration and preserve the clinic hostname, which also lets the existing booking response build clinic-hosted manage links. The current `ui/vite.config.js` proxy is for local development only and is not included in the production site.

A separate Render Static Site plus backend Web Service is also possible, but it requires a deliberate API base URL, CORS allowlisting, path-based clinic identity on API requests, and a plan for clinic-branded manage links. It is not the simplest first Render deployment for this app.

### Do I need Docker?

Render supports Docker and native runtimes. For this Java 21 Spring Boot application, **a Dockerfile is the clearest option**, especially if the same image build also runs the Node/Vite UI build. Use a multi-stage Dockerfile so Node and Maven are build-only stages and the final image contains only the Java runtime and packaged application. Render's Docker services support building directly from a repository Dockerfile. See [Render Docker deploys](https://render.com/docs/docker).

Before deploying, prepare these repository changes:

1. Add a multi-stage Dockerfile: install UI dependencies with `npm ci`, run `npm run build`, copy the UI output into Spring Boot's static resources, and package the backend using the Maven wrapper.
2. Add Spring MVC SPA fallback routes so direct visits to `/` and `/c/{slug}` serve `index.html`, while `/api/...` endpoints remain API routes.
3. Configure Spring Boot to listen on Render's `PORT` environment variable, with a local fallback such as `8080`.
4. Add the PostgreSQL JDBC driver and configure the datasource for Render PostgreSQL. Convert the schema to a versioned migration and validate it against PostgreSQL; do not assume H2-specific schema behavior works unchanged.
5. Disable H2 console and demo-only startup seeding in hosted/production environments.
6. Configure a health check and test UI loading, API calls, subdomain tenant resolution, unknown clinic behavior, and appointment manage links through HTTPS.

These are not deployment settings already present in the repository; the current UI is a separate Vite dev/build project and the backend still defaults to in-memory H2.

### Render setup sequence

1. Push the application to a Git provider connected to Render.
2. Create a Render PostgreSQL database for the demo. Use the private/internal connection details from Render for the application; do not expose database access publicly unless there is a specific operational reason.
3. Prepare the Dockerfile and backend changes described above, then create a Render **Web Service** using the repository, the desired branch, and the Docker runtime. Configure its health check and select an appropriate region/plan.
4. Add runtime environment variables in the Render Dashboard. At minimum configure the datasource, `TENANT_BASE_DOMAIN=tptbooking-demo.com`, `AI_ENABLED=true` if the assistant is wanted, and `AI_LOG_CONTENT=false`. Never add secrets as Docker build arguments or bake them into the image.
5. Add the Render service's default hostname and verify the path-based clinic routes before configuring custom domains.
6. Buy/register one platform domain (for example `tptbooking-demo.com`). Add both the root domain and `*.tptbooking-demo.com` as custom domains for the Web Service in Render. Apply the exact DNS records and verification steps shown in Render. Wait for TLS provisioning.
7. Test `https://city-physio.tptbooking-demo.com` and `https://sunrise-dental.tptbooking-demo.com`. Verify each displays only the selected tenant's clinic details; test a made-up subdomain and expect it to be rejected.
8. Test booking, confirmation, cancellation, email behavior, and assistant calls on the hosted instance. Use fictional patient data only for a demo.

For a quick first deploy before purchasing/configuring a domain, skip steps 5-7 and use `https://<render-service>.onrender.com/c/<clinic-slug>`. This gives path URLs, not clinic subdomains.

### Securely configure the OpenAI API key

In the Render Dashboard, open the Web Service's **Environment** settings and add:

```text
OPENAI_API_KEY = <your key>
AI_ENABLED = true
AI_LOG_CONTENT = false
OPENAI_MODEL = gpt-4o-mini
```

Enter the key as a Render environment variable (or secret-file mechanism) and restrict dashboard access to trusted operators. Render injects environment values at runtime; they should not be committed to Git, added to `render.yaml` as plaintext, included in Dockerfile `ARG`/`ENV`, printed in deployment logs, or exposed to the React build. Rotate the key if it is ever exposed. See [Render environment variables and secrets](https://render.com/docs/configure-environment-variables).

`AI_LOG_CONTENT=false` is important for this app because its opt-in content logging can record prompts, conversation history, and model replies. Production logs should retain operational metadata without patient/user chat content.

Render PostgreSQL is a separately managed service; it is not the same as the current in-memory H2 database. Configure the app with Render's internal database connection and a JDBC-compatible PostgreSQL URL. Verify the app can restart/redeploy without losing bookings and review database backups and restore options before using any real operational data. See [Render PostgreSQL](https://render.com/docs/postgresql).

## Suggested demo architecture

```text
Browser
  https://city-physio.tptbooking-demo.com
                 |
                 v
       HTTPS / wildcard DNS
                 |
                 v
   Same-origin frontend gateway
      | serves React build
      | forwards /api/... and /c/.../api/... with original host
                 |
                 v
       Spring Boot application
       TenantContextFilter -> clinic slug
                 |
                 v
         Persistent PostgreSQL
```

One application instance and one database are sufficient for the three demo clinics. Suggested implementation/deployment steps:

1. Choose a domain/subdomain for the demo and configure wildcard DNS.
2. Build the React app and serve its `dist` bundle from the same public origin as the API, using Spring static resources or a small reverse-proxy container.
3. Route the UI and all public API paths through the same hostname. Configure the proxy to preserve the original host and HTTPS scheme.
4. Set `TENANT_BASE_DOMAIN` to the suffix after the clinic label (e.g. `booking-demo.example.com`).
5. Replace in-memory H2 with a managed PostgreSQL database before relying on bookings surviving deploys or restarts.
6. Make demo seeding explicit (for example, a demo profile or one-time seed command) instead of automatically inserting sample clinics in production.
7. Verify all clinic subdomains, unknown hosts, the API, the AI assistant if enabled, and booking/manage links over HTTPS.

If subdomain setup slows down the demonstration, deploy path URLs first and add subdomains as a second step. The path URLs still use the same tenant-aware backend.

## Production evolution

### Tenant and data isolation

- Continue with a shared application and database while the scale and isolation requirements permit it.
- Retain `clinic_id` on every tenant-owned row and ensure every read, update, and join is scoped to the current tenant. The current service already uses tenant context for core booking operations; verify this invariant for every new endpoint and background job.
- Consider PostgreSQL row-level security as defense in depth after the application has a robust tenant context and transaction setup. It complements, rather than replaces, application authorization and tests.
- Use a hostname mapping table for clinic-owned domains. Canonicalize hostnames, verify ownership, and reject unknown/unverified hosts.
- Separate platform administration and clinic staff access from the public booking endpoints; do not treat a clinic slug as authentication.

### Persistence, releases, and recovery

- Migrate from H2 to managed PostgreSQL and use versioned schema migrations (for example, Flyway). Review `schema.sql` and SQL dialect compatibility rather than assuming an H2 schema is a production migration.
- Use automated backups and periodically test restore procedures. Define retention and recovery targets before storing real booking data.
- Remove unconditional demo seeding from production startup. Provision demo/production clinic data through controlled migrations or administrative workflows.
- Use separate development, demo, and production databases and credentials.

### Security, privacy, and operations

- Disable the H2 console outside local development.
- Do not log chat content, patient contact details, appointment tokens, API keys, or sensitive tool output in production. This repository's AI content logging is enabled by default when AI is enabled; set `AI_LOG_CONTENT=false` for hosted environments unless content logging has been explicitly reviewed and approved. Restrict log access and retention.
- Store database, model-provider, and email credentials in the host's secret manager; never in the React bundle or committed configuration.
- Review privacy, consent, data-retention, and provider terms before sending any patient information to an LLM or email provider. Keep the assistant away from clinical advice and avoid collecting patient/health details in chat.
- Add rate limits and abuse protection for public booking and AI endpoints; add monitoring, health checks, alerts, and structured operational logs.
- Use HTTPS for every clinic hostname, test forwarded scheme/host behavior, and ensure generated patient manage links use the clinic's public HTTPS origin.
- Before real clinics use the platform, have qualified security/privacy reviewers assess the booking flows, patient-data handling, deployment configuration, and applicable healthcare/privacy obligations for the operating jurisdiction.

### When to use separate deployments or databases

Do not create a separate deployment/database for each clinic just to provide a distinct URL. It adds upgrade, backup, monitoring, and support overhead. Consider dedicated infrastructure or stronger database isolation only when a specific clinic contract, regulation, data-residency requirement, workload, or security boundary requires it. That is a later architecture decision, not a prerequisite for clinic-branded subdomains.

## Decision

For the immediate demo, I recommend **one shared deployment, a wildcard clinic subdomain on a domain you control, in-memory H2 if disposable demo bookings are acceptable, and a same-origin gateway for the React bundle and Spring API**. Keep `/c/{slug}` as a fallback. Move to persistent PostgreSQL when bookings must survive restarts or before production. Add verified custom-domain mapping only after domain onboarding, persistence/migrations, privacy/security controls, and tenant-isolation tests are in place.

This is an architecture analysis, not a deployed configuration. DNS and cloud accounts/domains are not configured by this document.

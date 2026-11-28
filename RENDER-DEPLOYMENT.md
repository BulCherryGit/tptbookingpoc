# Deploy the Clinic Booking Demo to Render

This repository is prepared to deploy the React UI and Spring Boot API together as **one Render Docker Web Service**. Render builds the image from this repository's Dockerfile and stores the service image in its private registry. You do not need a public Docker Hub image, and you do not need to deploy the UI separately.

The demo uses the existing in-memory H2 database. Clinic data is reseeded at startup, but appointments and other changes are lost whenever the process restarts/redeploys. This is acceptable only for disposable demo data.

## What is included

- `Dockerfile`: multi-stage Node/Vite and Maven build, followed by a Java 21 runtime image.
- `.dockerignore`: excludes local build outputs, dependencies, and environment files.
- `render.yaml`: Render Blueprint for a single Docker Web Service, with the AI disabled by default and an unsynchronized API-key secret.
- Spring serves the built React files and API from one origin. No browser CORS setup is needed.
- H2 console and AI content logging are disabled for the hosted deployment.

## Before deploying

1. Commit and push `Dockerfile`, `.dockerignore`, `render.yaml`, and the application changes to the Git branch you want Render to deploy.
2. Ensure your Git provider repository is connected to Render. Render can deploy private repositories through a linked Git provider account.
3. Keep `OPENAI_API_KEY` out of Git, `.env` files, the Dockerfile, and frontend build configuration.

## Deploy using the Blueprint

1. Sign in to the [Render Dashboard](https://dashboard.render.com/).
2. Choose **New → Blueprint** and connect this repository and branch.
3. Render detects the root `render.yaml`. Review the service settings:
   - Service: `tptbookingpoc-demo`
   - Runtime: Docker, built from the repository's `Dockerfile`
   - Region: Singapore
   - Plan: Free (suitable for this disposable demonstration)
   - `OPENAI_API_KEY`: Render prompts for this unsynchronized variable during Blueprint setup or leaves it for you to set in the service Environment page.
4. Apply the Blueprint and wait for the Docker build and deploy to finish.
5. Open the service's **Settings → Environment** in Render. For AI, set `OPENAI_API_KEY` to the key value using Render's secret environment-variable field. Then set:

   ```text
   AI_ENABLED=true
   AI_LOG_CONTENT=false
   OPENAI_MODEL=gpt-4o-mini
   ```

   Save and deploy the environment changes. Keep `AI_LOG_CONTENT=false` on hosted instances so prompts and replies are not written to logs. The key stays on the backend and is never sent to the browser. Restrict Render dashboard access to trusted operators.

6. Open the generated service URL, for example:

   ```text
   https://tptbookingpoc-demo.onrender.com/c/city-physio
   https://tptbookingpoc-demo.onrender.com/c/sunrise-dental
   https://tptbookingpoc-demo.onrender.com/c/harbour-medical
   ```

   The exact service hostname is shown in Render. The root service URL shows the clinic chooser.

If you don't want to enable AI yet, leave `AI_ENABLED=false` and omit the API key. Booking APIs and the regular booking UI still work.

## Render URL vs clinic subdomains

Render's default service domain is under `onrender.com`, which Render controls. You **cannot** create `city-physio.tptbookingpoc-demo.onrender.com`.

The default Render domain works with path-based clinic addresses as shown above. To use Option 2 subdomains:

1. Register one domain you control, for example `tptbooking-demo.com`.
2. In Render **Settings → Custom Domains**, add the root domain and wildcard `*.tptbooking-demo.com` to this same Web Service.
3. Add the DNS records Render provides. Render's wildcard setup requires the root domain to point to Render too; follow its current instructions and verify TLS is active.
4. In the Render service's Environment page, set:

   ```text
   TENANT_BASE_DOMAIN=tptbooking-demo.com
   ```

5. Save and deploy. Test:

   ```text
   https://city-physio.tptbooking-demo.com
   https://sunrise-dental.tptbooking-demo.com
   ```

   The UI detects the clinic from the hostname via the tenant-scoped API and calls the API on that same host. The clinic chooser link goes to the parent domain.

One domain is enough for all clinic subdomains. You do not need one domain per clinic. Render's own instructions for wildcard custom domains are at [render.com/docs/custom-domains#wildcard-domains](https://render.com/docs/custom-domains#wildcard-domains).

## What the Docker deployment does

The first Docker stage runs `npm ci` and `npm run build` in `ui/`. The second stage copies the resulting React bundle into Spring Boot's static resources and packages the Java app. The final image contains the Java runtime and app, not Node or Maven. Render builds and stores this image privately for the service; there is no public image-publishing step.

`server.port=${PORT:8080}` uses the `PORT` provided by Render (configured as `10000` in `render.yaml`) and keeps local development on port 8080.

## H2 and demo data limitations

- No PostgreSQL service is created or billed by this Blueprint.
- H2 is in-memory and loses appointments/messages on restart, deploy, or instance replacement. Render's free service may spin down after inactivity, so do not expect demo bookings to persist.
- At application startup the POC reseeds the sample clinics and future shifts. This is for demonstrations only.
- Keep one service instance; multiple instances each have separate in-memory databases and can show inconsistent data.
- H2 console is disabled in this deployment.
- Before real bookings, move to a durable managed database, use schema migrations/backups, disable demo seeding, and complete security/privacy review.

## Verification checklist

- The Render deploy is healthy (`/api/public/clinics` is the configured health check).
- Root service URL loads the React clinic chooser.
- Each `/c/{slug}` URL loads the correct clinic and its API data.
- Unknown clinic paths return not found.
- Booking, confirmation/cancellation, and manage links use the Render HTTPS origin.
- If AI is enabled, the assistant can answer service questions and search availability; it does not book appointments.
- No OpenAI key is present in browser developer tools, built JS assets, or deployment logs.
- After testing, confirm that you understand that an H2 restart/redeploy resets demo bookings.

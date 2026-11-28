# AI Booking Assistant

The public booking assistant uses Spring AI and the OpenAI Chat Completions API. Its tools can read the current clinic's public details, active services, and live appointment availability through `BookingService`. The AI does not access the database directly and cannot create, change, confirm, or cancel bookings. Patients complete bookings in the existing form and explicitly confirm them there.

The assistant is disabled by default. When enabled, chat messages are sent to OpenAI for processing. Do not enter real patient details, health information, or other sensitive information in this proof of concept.

## Requirements

- Java 21
- PowerShell on Windows (or equivalent environment-variable commands for your shell)
- An OpenAI API key with access to the selected chat model
- Node.js and npm for the React chat UI

## Start the application with AI enabled

From the repository root in PowerShell, set the key and enable the assistant in the same terminal session:

```powershell
$env:OPENAI_API_KEY = 'your-openai-api-key'
$env:AI_ENABLED = 'true'
$env:OPENAI_MODEL = 'gpt-4o-mini'
.\mvnw.cmd spring-boot:run
```

`OPENAI_MODEL` is optional; the default is `gpt-4o-mini`. Keep the API key in an environment variable or a secrets manager. Do not commit it to source control or put it in the React app.

### AI request and response logs

Detailed AI content logging is enabled by default when the assistant is enabled. The API console logs the clinic, conversation ID, model, system prompt, earlier conversation messages, current user message, tool results (including suggested slots), LLM reply, and response time. API credentials are not logged.

These logs can contain any personal or health information a visitor enters in chat. Use fictional data only, restrict access to the console/log files, and do not retain or share logs containing sensitive information. To disable message and response content logging while retaining request metadata and lengths, set this before starting the API:

```powershell
$env:AI_LOG_CONTENT = 'false'
```

Logging the prompt and result at the application boundary shows the conversation context and tool results used by this assistant; it does not dump HTTP headers or credentials.

To run the application without AI, leave `AI_ENABLED` unset or set it to `false`. The regular booking API and UI continue to work; the assistant endpoint responds with `503 Service Unavailable`.

## Start the React UI

Open a second PowerShell terminal:

```powershell
Set-Location ui
npm install
npm run dev
```

Open **http://localhost:5173/c/sunrise-dental** and use the **Booking assistant** card. Other seeded clinics are `city-physio` and `harbour-medical`.

## Verify the assistant

Try prompts such as:

- “What services do you offer?”
- “What appointment times are available for [service] next week?”
- “What timezone are those times in?”

The assistant should use current clinic data for service and availability answers. For “earliest available” or “any date is fine,” it searches the next 30 calendar days using today's date in the clinic timezone; no date range is needed. It can suggest slots, but it must direct the visitor to the booking form to select a time and complete the booking. Verify the form still completes the existing booking workflow.

If a visitor asks about availability without naming a service, the assistant first checks the clinic's service list and asks them to choose when multiple services are available. Visitors can also request a weekday and/or a local time window, for example “any Sunday after 11 AM” or “before 4 PM.” Weekday and time filters are applied by the booking service; “after” and “before” exclude the boundary times. If no date range is supplied, filtered searches cover the next 30 calendar days. Availability responses summarize the number of matching provider-and-time options on each date and include up to five local-time examples per date; those examples are not the complete list. Dates include their clinic-local weekday, and only matching dates are returned.

The chat API is tenant-scoped. Example PowerShell request:

```powershell
$body = @{
    conversationId = [guid]::NewGuid().ToString()
    message = 'What services do you offer?'
} | ConvertTo-Json

Invoke-RestMethod 'http://localhost:8080/c/sunrise-dental/api/public/assistant/chat' `
    -Method Post `
    -ContentType 'application/json' `
    -Body $body
```

The response contains the conversation ID and assistant reply. Reuse the same conversation ID for follow-up messages within the conversation. Memory is held in the running process, scoped by clinic, and is lost when the application restarts.

## Run automated tests and build the UI

From the repository root:

```powershell
.\mvnw.cmd test
```

From the `ui` directory:

```powershell
npm run build
```

The automated API test checks that the assistant route is clinic-scoped, validates malformed messages, and reports a clear unavailable response while AI is disabled.

## Provider note

This implementation currently wires OpenAI. Although Spring AI supports multiple providers, switching to Anthropic requires adding its model starter and selecting/configuring that provider in the backend; the OpenAI key and Anthropic key are not interchangeable. The browser never receives either key.

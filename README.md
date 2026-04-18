# GenAI Pay Stub Extraction  -  Digital Lending POC

> **Full-stack proof-of-concept**: Java 17 / Spring Boot 3 · Angular 15 · NgRx · PostgreSQL · AWS-ready

---

## Quick Start

```bash
# 1. Start Postgres + AI Extraction Service (mock LLM  -  no API key needed)
docker-compose up --build

# 2. Start Angular dashboard
cd frontend
npm install
npm start
# Open http://localhost:4200/applications/APP-001/review
```

To use a real LLM, set `LLM_PROVIDER=openai` and `LLM_API_KEY=<key>` in `docker-compose.yml`.

---

## Project Structure

```
mortgage-genai-poc/
├── backend/
│   └── ai-extraction-service/       ← Spring Boot 3 microservice
│       ├── src/main/java/com/digitalending/extraction/
│       │   ├── controller/          ExtractionController.java
│       │   ├── service/
│       │   │   ├── PiiRedactionService.java      ← PII scrubbing
│       │   │   ├── LlmApiClient.java             ← interface
│       │   │   ├── MockLlmApiClient.java         ← POC stub
│       │   │   ├── OpenAiLlmApiClient.java       ← production path
│       │   │   ├── DiscrepancyDetectionService.java
│       │   │   ├── PayStubExtractionService.java ← orchestrator
│       │   │   ├── DocumentServiceClient.java
│       │   │   └── ApplicationServiceClient.java
│       │   ├── model/               DTOs, request/response records
│       │   ├── entity/              ExtractionJob JPA entity
│       │   ├── repository/          Spring Data JPA
│       │   ├── config/              Security, WebClient, Properties
│       │   └── exception/           GlobalExceptionHandler (RFC 7807)
│       └── src/test/                Unit tests (PII + Discrepancy)
└── frontend/
    └── src/app/
        ├── models/                  extraction.models.ts
        ├── services/                extraction-api.service.ts
        ├── store/document-review/   NgRx (actions/reducer/effects/selectors)
        └── features/document-review/
            ├── pages/review-page/   Container component
            └── components/
                ├── field-comparison-table/
                └── approval-panel/
```

---

## Section A  -  Architecture & Design Rationale

### Where the AI Extraction Service sits

The platform has three existing services: **Application Service** (loan data + status), **Document Service** (S3 upload + Textract OCR), and **Underwriting Service** (downstream decision engine, not modifiable). The AI Extraction Service is a fourth microservice inserted *between* the Document Service and the Underwriting Service:

```
Loan Officer Browser
      │  HTTP
      ▼
Angular Dashboard  ←──────────────────────────────────────────┐
      │                                                        │
      │  POST /api/v1/extractions                              │
      ▼                                                        │
AI Extraction Service  (port 8083, this repo)                  │
  ├─ fetchDocumentText() ──► Document Service (port 8082)       │
  ├─ PiiRedactionService  [redact before any external call]    │
  ├─ LlmApiClient ────────► OpenAI / Mock                      │
  ├─ DiscrepancyDetectionService                               │
  └─ notifyExtractionReady() ──► Application Service (8081) ───┘
                                        │
                                        │  (after officer approval)
                                        ▼
                                Underwriting Service
```

The extraction service is **intentionally stateless in the processing path**  -  the async job result is persisted to PostgreSQL (JSONB columns) so the Angular dashboard can poll or deep-link to any job without in-memory state concerns.

### Key design decisions and trade-offs

| Decision | Choice | Trade-off / Rationale |
|---|---|---|
| Async job model | `@Async` with polling | LLM calls can take 5-30s. Returning a `jobId` immediately and polling avoids HTTP timeout errors and gives the UI a natural loading state. Alternative (WebSockets) adds infrastructure complexity that isn't warranted for the POC. |
| PII redaction strategy | Regex-based token substitution | Fully deterministic, no ML model, zero extra infrastructure. Trade-off: may miss unusual PII formats. Mitigation: unit-tested against a representative pay stub corpus. Production path: augment with AWS Comprehend Medical for named entity detection. |
| Mock LLM profile | Spring `@Profile("mock")` | Full POC execution without an API key. The mock returns realistic data that exercises the discrepancy detection path. Swapping to `@Profile("!mock")` enables the real OpenAI client with no code changes. |
| JSONB storage | `extracted_data_json` + `approved_data_json` columns | Avoids a rigid relational schema for a data shape that will evolve. Gives us full audit trail  -  raw LLM output and officer-approved output stored separately. |
| Human-in-the-loop gate | Approval endpoint required before underwriting | No extracted data reaches the Underwriting Service until a `LOAN_OFFICER` or `ADMIN` explicitly approves. This is the compliance firewall, not just a UX nicety. |
| NgRx for frontend state | Feature store with actions/reducer/effects/selectors | The review workflow has enough state complexity (per-field actions, approval building, async polling) that component-local state becomes unmanageable. NgRx keeps the state machine explicit and testable. |

### Data flow

1. Loan officer clicks "Run AI Extraction" on the application dashboard → `POST /api/v1/extractions`
2. Service persists a `QUEUED` job and returns `jobId` immediately (202 Accepted)
3. `@Async` pipeline: fetch OCR text → redact PII → call LLM → restore names → detect discrepancies → persist `PENDING_REVIEW`
4. Angular dashboard polls `GET /api/v1/extractions/{jobId}` every 2s until status exits `PROCESSING`
5. Dashboard renders the field comparison table with discrepancy badges
6. Loan officer reviews each field: Accept / Edit / Reject
7. Officer clicks "Approve" → `POST /api/v1/extractions/{jobId}/approve`
8. Service stores approved data, fires async `PUT` to Application Service
9. Application Service assembles the underwriting packet and submits to Underwriting Service

### PII handling  -  approach and trade-offs

The `PiiRedactionService` runs **before any network call** and applies deterministic regex patterns for:
- Social Security Numbers (dashed and undashed formats)
- Bank account and routing numbers
- US phone numbers
- Email addresses
- Employee names (labeled "Employee:", "Name:", "EE Name:")

Each detected value is replaced with a typed placeholder token (`[SSN_0]`, `[PERSON_0]`, etc.). A `tokenMap` (in-memory, never persisted) maps each token back to its original value. After LLM extraction, the `[PERSON_0]` token in the `employeeName` field is restored from the map within the service's trust boundary.

**What the LLM receives**: financial figures, employer names, dates, pay frequency  -  but never SSNs, account numbers, phone numbers, emails, or the applicant's full name.

**Trade-offs**:
- Regex can miss non-standard PII formats → supplemented with unit tests against realistic fixtures
- The token map is held in heap memory for the duration of the async pipeline only  -  never persisted or logged
- A `redactionCount` is stored per job in the DB for compliance audit

---

## Section B  -  Production Readiness & Leadership

### B1  -  What changes before this goes to production

**Error handling for LLM failures and hallucinations**

The current `OpenAiLlmApiClient` retries once (`maxRetries=2`) on timeout. Before production:
- Add exponential backoff with jitter using Resilience4j `Retry` + `CircuitBreaker`. If the LLM circuit is open, fail the job with `FAILED` and surface a "manual review required" flag  -  do not silently return bad data.
- Validate the LLM JSON response against a strict schema before deserialising. If required fields are null or values are wildly out of range (e.g., `grossPay: -1`), treat it as a hallucination: fail the field, set `confidence=0`, and raise a `MISSING_REQUIRED_FIELD` discrepancy. Never silently pass malformed LLM output downstream.
- Add a timeout on the full async pipeline (not just the HTTP call) so stale `PROCESSING` jobs are automatically moved to `FAILED` after a configurable ceiling (e.g., 5 minutes).

**Monitoring and observability**

- Structured JSON logging (Logback + Logstash encoder) with `traceId`, `jobId`, `applicationId` on every log line for CloudWatch Insights correlation.
- Micrometer metrics (already on the classpath) publishing to CloudWatch Metrics: `extraction.job.duration`, `extraction.pii.redaction.count`, `extraction.discrepancy.count` (by severity), `extraction.llm.confidence` histogram, `extraction.job.status` counter.
- Alerts: PagerDuty alert if `extraction.job.status{status=FAILED}` exceeds 5% of hourly volume. Separate alert if `extraction.llm.confidence` p50 drops below 0.7 (LLM quality degradation signal).
- Distributed tracing: inject `X-Trace-Id` header forwarded from the API gateway through all downstream service calls.

**Security hardening**

- The LLM API key is currently read from an environment variable. In production: AWS Secrets Manager with IAM role-based access; key rotated quarterly; never in CloudWatch logs.
- Add rate limiting at the ALB level per `X-User-Id` claim to prevent a single loan officer from flooding the LLM API (cost + quota protection).
- The `extractedDataJson` and `approvedDataJson` columns contain applicant financial data  -  encrypt at rest using PostgreSQL column-level encryption or AWS RDS transparent data encryption. Ensure RDS is in a private subnet with no public endpoint.
- Audit log: every extraction trigger, approval, and rejection must write an immutable audit record (separate append-only table or CloudTrail) for regulatory compliance.

**Rollback strategy**

- The feature is behind a Spring profile (`mock` / production) and can be toggled via an ECS environment variable redeploy  -  no code deployment required to disable.
- In production, add a feature flag (e.g., LaunchDarkly or a simple DB-backed config table): `ai.extraction.enabled`. If extraction quality degrades at scale, the flag disables the AI path and loan officers fall back to manual data entry  -  the existing workflow remains fully intact.
- The Underwriting Service contract is unchanged; the Application Service simply stops receiving AI-approved packets and reverts to manual form submissions.
- Blue/green deployment via ECS CodeDeploy: new task definition alongside old one; traffic shifted 10% → 50% → 100% with automatic rollback on health check failure.

### B2  -  Where an AI coding assistant would give a plausible but wrong answer

**The scenario**: I ask an AI assistant to write the income discrepancy calculation  -  specifically, the annualisation logic that converts a biweekly gross pay to an annual figure for comparison against the self-reported income.

**What the AI would likely produce (plausibly wrong)**:

```java
// AI-generated  -  looks correct, is not
BigDecimal annualised = periodAmount.multiply(BigDecimal.valueOf(52));
```

The AI assumes 52 weeks per year and multiplies regardless of pay frequency. This is wrong for a `BIWEEKLY` employee (should multiply by 26) and produces a figure nearly double the actual income  -  which would generate a false `HIGH` severity `INCOME_MISMATCH` flag for almost every biweekly employee in the system.

**Why it's plausible**: The AI sees `WEEKLY` → 52 in its training data frequently. It may not notice the `PayFrequency` enum in context, or it might output the formula correctly for `WEEKLY` and silently ignore the other cases.

**How I would catch it**:
1. The unit test `no_flag_when_income_within_tolerance()` uses a known biweekly employee with `grossPay=3269.23` and `selfReportedIncome=85000`. Annualised correctly: `3269.23 × 26 = $85,000`. If the AI generated `× 52`, the annualised value would be `$169,999`  -  a 100% discrepancy  -  and the test would fail immediately with an unexpected `INCOME_MISMATCH` flag.
2. I would also look at the switch statement: if the AI produces an `if/else` chain or omits the `SEMIMONTHLY` case, IntelliJ warns on incomplete switch expressions with sealed types.
3. The specific thing I'd check: run the test with a `MONTHLY` salary where `grossPay = 7083.33` and `selfReportedIncome = 85000`. If annualisation gives exactly 85000, all four frequency branches are correct.

This is exactly the category of error  -  a mathematically reasonable-looking calculation that is wrong for a specific domain enum value  -  where AI assistants are most dangerous, because the output compiles, passes a surface read, and only fails on correctly specified tests.

---

## Section C  -  AI Usage Log

**Interaction 1: Initial project scaffold**

- *Asked*: "Generate a Spring Boot 3 project structure for a microservice that integrates an LLM API, with PII redaction before any external call. Include interface + mock profile pattern."
- *Received*: A reasonable scaffold, but the AI generated the `LlmApiClient` with `@Component` on the interface itself (invalid in Spring  -  you can't have a bean of an interface directly annotated) and placed the `@Profile` on the interface rather than on the concrete implementation beans.
- *What I changed*: Removed `@Component` from the interface, kept it as a plain Java interface. Added `@Profile("mock")` to `MockLlmApiClient` and `@Profile("!mock")` to `OpenAiLlmApiClient`. This is the correct Spring pattern  -  the interface defines the contract, the profile drives which bean gets wired.

**Interaction 2: PII regex patterns**

- *Asked*: "Write Java regex patterns for SSN, US phone, account number, email, and employee name extraction from pay stub text."
- *Received*: The phone regex was `\\d{3}-\\d{3}-\\d{4}`  -  only matching dashes, missing parenthesis format `(404) 555-0147` and dot-separated `404.555.0147` formats. The SSN pattern didn't handle the unlabelled case and would miss `542883901` without a hyphen.
- *What I changed*: Extended the phone pattern to handle `(NNN) NNN-NNNN` and dot formats. Added the `Social Security` prefix variant to the SSN pattern. Added the unit test `redacts_ssn_without_hyphens()` specifically to prevent regression on the formats the AI missed.

**Interaction 3: NgRx effects for polling**

- *Asked*: "Write an NgRx effect that polls a job endpoint until the job status is no longer QUEUED or PROCESSING, then dispatches a complete action."
- *Received*: The AI used `interval()` instead of `timer(0, intervalMs)`  -  meaning the first poll fired after `intervalMs` delay, not immediately. For a job that completes in under 2 seconds, this would show the spinner for a full 2s before checking. It also used `takeUntil` with a `BehaviorSubject` for cancellation, adding unnecessary complexity.
- *What I kept*: The overall `switchMap` + `takeWhile` pattern was correct.
- *What I changed*: Replaced `interval()` with `timer(0, intervalMs)` so the first request fires immediately. Removed the `BehaviorSubject` cancellation pattern  -  `takeWhile(..., true)` with the terminal status check is sufficient and simpler, since the observable completes naturally when the job exits the processing states.

---

## API Reference

### POST /api/v1/extractions
Trigger extraction. Returns 202 with `jobId`.

```json
{
  "applicationId": "APP-001",
  "documentId": "DOC-abc123",
  "selfReportedAnnualIncome": 90000,
  "selfReportedEmployerName": "Meridian Financial Group"
}
```

### GET /api/v1/extractions/{jobId}
Poll for status. Status transitions: `QUEUED` → `PROCESSING` → `PENDING_REVIEW` → `APPROVED` / `REJECTED` / `FAILED`.

### POST /api/v1/extractions/{jobId}/approve
Submit loan officer decision.

```json
{
  "jobId": "...",
  "overallDecision": "APPROVED_WITH_EDITS",
  "fieldDecisions": [
    { "fieldName": "grossPay", "action": "EDITED", "overriddenValue": "3350.00" },
    { "fieldName": "employerName", "action": "ACCEPTED", "overriddenValue": null }
  ],
  "reviewNotes": "Income figure corrected per physical document review"
}
```

---

## Running Tests

```bash
cd backend/ai-extraction-service
mvn test
# 2 test classes: PiiRedactionServiceTest, DiscrepancyDetectionServiceTest
# 20+ test cases covering all discrepancy types, PII patterns, and edge cases
```

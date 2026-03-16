# 🔔 Notification Service — API Documentation

> **Base URL:** `/api/v1/notifications`
> **Format:** `application/json`
> **Version:** `1.0.0`
> **Access:** Internal only — called by any internal service via `X-Service-Token`

---

## 📋 Table of Contents

- [Overview](#overview)
- [Architecture](#architecture)
- [Communication: HTTP vs Event Queue](#communication-http-vs-event-queue)
- [Channels](#channels)
- [Templates](#templates)
- [Event Types](#event-types)
- [API 1 — Send Notification](#api-1--send-notification)
- [API 2 — Send Bulk Notification](#api-2--send-bulk-notification)
- [Internal Processing Flow](#internal-processing-flow)
- [Retry Mechanism](#retry-mechanism)
- [Database Design](#database-design)
- [Providers](#providers)
- [Error Reference](#error-reference)
- [API Summary](#api-summary)

---

## Overview

The Notification Service is a standalone internal microservice responsible **only for delivering messages**. It contains zero business logic — it does not know about users, OTPs, sessions, or payments. It only knows:

- Who to send to (`recipient`)
- How to send it (`channel`)
- What to send (`template` + `data`)

Any internal service that needs to notify a user calls this service. It is never exposed to the frontend or the public internet.

```
Any internal service  →  Notification Service  →  Email / SMS / Push
```

### What it handles
- Email sending (transactional + bulk)
- SMS sending
- Push notifications (FCM / APNs)
- Template rendering (load template → inject dynamic data)
- Queue/event processing
- Automatic retry with backoff on provider failure
- Delivery logging

### What it does NOT handle
- OTP generation (that's OTP Service)
- User authentication (that's Auth Service)
- Business logic of any kind

---

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│              Callers (any internal service)                     │
│   Auth Service   OTP Service   User Service   Order Service     │
└──────────────────────────┬──────────────────────────────────────┘
                           │  X-Service-Token
                           ▼
┌─────────────────────────────────────────────────────────────────┐
│                    Notification Service                         │
│                                                                 │
│   POST /send              POST /bulk                            │
│         │                       │                              │
│         └───────────┬───────────┘                              │
│                     ▼                                           │
│            Template Engine                                      │
│         Load template from DB                                   │
│         Inject dynamic data                                     │
│         Render HTML / SMS text                                  │
│                     │                                           │
│                     ▼                                           │
│            Channel Router                                       │
│         EMAIL → Email Provider                                  │
│         SMS   → SMS Gateway                                     │
│         PUSH  → FCM / APNs                                      │
│                     │                                           │
│                     ▼                                           │
│            Queue Workers (bulk)                                 │
│         Chunk → parallel dispatch                               │
│                     │                                           │
│                     ▼                                           │
│            Delivery Log (DB)                                    │
│         PENDING → SENT → DELIVERED / FAILED                     │
└─────────────────────────────────────────────────────────────────┘
                           │
           ┌───────────────┼───────────────┐
           ▼               ▼               ▼
    Email Provider     SMS Gateway     Push (FCM/APNs)
   SES / SendGrid    Twilio / MSG91    Firebase / Apple
```

---

## Communication: HTTP vs Event Queue

The Notification Service supports both communication patterns.

### Option A — Direct HTTP (current default)

Any internal service calls `POST /notifications/send` directly.

```
OTP Service  →  POST /notifications/send  →  Notification Service  →  Email/SMS
```

**Pros:** Simple, no extra infrastructure, easy to debug.
**Cons:** OTP Service has to wait for the HTTP response before returning to its caller.

### Option B — Event Queue (recommended for production)

Services publish events to a queue. Notification Service consumes and processes them asynchronously.

```
OTP Service  →  publish event OTP_GENERATED  →  Queue
                                                   ↓
                                      Notification Service (consumer)
                                                   ↓
                                              Email / SMS
```

**Pros:** OTP Service returns instantly. Notification Service processes independently. Failures don't affect callers. Scales independently.
**Cons:** Requires queue infrastructure (Kafka / RabbitMQ / Redis Streams).

### Recommendation

**Start with Option A (HTTP).** It is simpler and correct for your current scale. Migrate to Option B (Event Queue using Redis Streams — you already have Redis) when you need to scale independently or when slow email providers start affecting OTP response times.

### Event types the service listens to (Option B)

| Event | Published by | Action |
|---|---|---|
| `OTP_GENERATED` | OTP Service | Send OTP via EMAIL or SMS |
| `OTP_RESENT` | OTP Service | Resend OTP via EMAIL or SMS |
| `USER_REGISTERED` | Auth Service | Send welcome email |
| `PASSWORD_RESET_REQUESTED` | Auth Service | Send password reset OTP email |
| `PASSWORD_CHANGED` | Auth Service | Send password changed confirmation |
| `EMAIL_VERIFICATION` | Auth Service | Send email verification link |
| `PHONE_VERIFICATION` | Auth Service | Send phone verification OTP |

---

## Channels

| Value | Description | Provider |
|---|---|---|
| `EMAIL` | Transactional or bulk email | SendGrid / AWS SES / Mailgun / SMTP |
| `SMS` | Text message to mobile number | Twilio / MSG91 / Fast2SMS / AWS SNS |
| `PUSH` | Push notification to device | Firebase FCM (Android) / Apple APNs (iOS) |

### Channel routing rules
- `EMAIL` → requires `recipient` to be a valid email address
- `SMS` → requires `recipient` to be a valid phone number with country code (e.g. `+91XXXXXXXXXX`)
- `PUSH` → requires `recipient` to be a device token (FCM token or APNs device token)

---

## Templates

Templates are stored in the database and seeded with defaults. They are not hardcoded in the application code — this means template content (subject, body, SMS text) can be updated without a code deployment.

### Template structure (DB)

```
id           → unique template key e.g. OTP_LOGIN
channel      → EMAIL | SMS | PUSH
subject      → email subject line (EMAIL only)
body         → HTML body (EMAIL) or text body (SMS/PUSH)
variables    → list of required data keys e.g. ["otp", "expiry"]
created_at
updated_at
```

### Available templates

| Template ID | Channel | Variables | Used When |
|---|---|---|---|
| `OTP_LOGIN` | EMAIL / SMS | `otp`, `expiry` | User requests OTP login |
| `OTP_REGISTER` | EMAIL / SMS | `otp`, `expiry` | New user registration OTP |
| `OTP_PASSWORD_RESET` | EMAIL / SMS | `otp`, `expiry` | Forgot password OTP |
| `OTP_VERIFY_EMAIL` | EMAIL | `otp`, `expiry` | Email verification OTP |
| `OTP_VERIFY_PHONE` | SMS | `otp`, `expiry` | Phone verification OTP |
| `WELCOME` | EMAIL | `name` | After successful registration |
| `PASSWORD_CHANGED` | EMAIL | `name`, `changed_at` | After password reset success |
| `ACCOUNT_LOCKED` | EMAIL | `name`, `reason` | Too many failed attempts |

### Template example

```
Template ID:  OTP_LOGIN
Channel:      EMAIL
Subject:      Your login OTP — {{expiry}} remaining

Body:
  Hello,

  Your one-time login code is:

  {{otp}}

  This code expires in {{expiry}}.
  If you did not request this, please ignore this email.
```

Data passed:
```json
{
  "otp": "123456",
  "expiry": "5 minutes"
}
```

Rendered output:
```
Subject: Your login OTP — 5 minutes remaining

Hello,

Your one-time login code is:

123456

This code expires in 5 minutes.
If you did not request this, please ignore this email.
```

---

## API 1 — Send Notification

### `POST /api/v1/notifications/send`

Sends a single notification to one recipient. Loads the template, injects dynamic data, routes to the correct channel provider, and logs the result.

**Auth Required:** `X-Service-Token` (internal header)

**Request Body:**
```json
{
  "channel": "EMAIL",
  "recipient": "user@email.com",
  "template": "OTP_LOGIN",
  "data": {
    "otp": "123456",
    "expiry": "5 minutes"
  }
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `channel` | enum | Yes | `EMAIL`, `SMS`, or `PUSH` |
| `recipient` | string | Yes | Email, phone number, or device token depending on channel |
| `template` | string | Yes | Template ID from the templates table |
| `data` | object | Yes | Key-value pairs to inject into the template variables |

**Success Response `200`:**
```json
{
  "status": "SENT",
  "notification_id": "notif_abc123"
}
```

| Field | Description |
|---|---|
| `status` | Always `SENT` when accepted by provider |
| `notification_id` | ID of the log record — can be used for internal debugging |

**Error — template not found `404`:**
```json
{
  "status": "ERROR",
  "error_code": "TEMPLATE_NOT_FOUND",
  "message": "No template found with ID: OTP_LOGIN_TYPO"
}
```

**Error — missing data variables `422`:**
```json
{
  "status": "ERROR",
  "error_code": "MISSING_TEMPLATE_VARIABLES",
  "message": "Template OTP_LOGIN requires: otp, expiry. Missing: expiry."
}
```

**Error — provider failure `502`:**
```json
{
  "status": "ERROR",
  "error_code": "PROVIDER_ERROR",
  "message": "Email provider failed to accept the message. Retry scheduled."
}
```

### Internal flow

```
POST /notifications/send
        ↓
Validate channel + recipient + template
        ↓
Load template from DB
        ↓  not found → 404 TEMPLATE_NOT_FOUND
Validate all required variables present in data
        ↓  missing → 422 MISSING_TEMPLATE_VARIABLES
Render template (inject data into {{variables}})
        ↓
Route to provider by channel
  EMAIL → SendGrid / SES
  SMS   → Twilio / MSG91
  PUSH  → FCM / APNs
        ↓
Provider accepts?
  Yes → log status: SENT,   return { status: SENT, notification_id }
  No  → log status: FAILED, schedule retry, return 502 PROVIDER_ERROR
```

---

## API 2 — Send Bulk Notification

### `POST /api/v1/notifications/bulk`

Sends the same template to many recipients in one API call. Each recipient gets their own personalised message (individual `data` per recipient). Internally chunks the list, pushes to a queue, and returns immediately — delivery happens in the background via parallel workers.

**Auth Required:** `X-Service-Token` (internal header)

**Why not loop `/send` 1000 times?**
- 1000 HTTP calls = 1000 connections, ~50 seconds, no failure tracking
- `/bulk` → queue → workers = 1 call, ~2-3 seconds, full per-recipient logging

**Why not BCC?**
- BCC is a single email with all recipients hidden — if one bounces, all fail together
- Recipients cannot be personalised (no "Hi John" vs "Hi Sara")
- Mass BCC is flagged as spam by email providers, destroying deliverability
- GDPR risk if BCC leaks
- `/bulk` sends each recipient their own individual email via SendGrid batch API — private, personalised, trackable

**Request Body:**
```json
{
  "channel": "EMAIL",
  "template": "WELCOME",
  "notifications": [
    {
      "recipient": "john@email.com",
      "data": { "name": "John" }
    },
    {
      "recipient": "sara@email.com",
      "data": { "name": "Sara" }
    },
    {
      "recipient": "raj@email.com",
      "data": { "name": "Raj" }
    }
  ]
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `channel` | enum | Yes | `EMAIL`, `SMS`, or `PUSH` — same for all recipients |
| `template` | string | Yes | Template ID — same for all recipients |
| `notifications` | array | Yes | Each item has its own `recipient` and `data` |
| `notifications[].recipient` | string | Yes | Email / phone / device token |
| `notifications[].data` | object | Yes | Per-recipient template variables |

**Success Response `200`:**
```json
{
  "status": "QUEUED",
  "batch_id": "batch_xyz789",
  "count": 1000
}
```

| Field | Description |
|---|---|
| `status` | Always `QUEUED` — delivery happens in background |
| `batch_id` | ID for the batch — all notification log records will reference this |
| `count` | Total number of notifications queued |

**Note:** Response is immediate. The caller does not wait for delivery. Workers process the batch in the background.

### Internal flow

```
POST /notifications/bulk
        ↓
Validate channel + template + notifications array
        ↓
Load template from DB, validate all data objects have required variables
        ↓
Split notifications into chunks of 100
  [user1..user100], [user101..user200] ... [user901..user1000]
        ↓
Push each chunk as a job into queue
        ↓
Return immediately { status: QUEUED, batch_id, count }

Background (queue workers running in parallel):
        ↓
Worker picks up a chunk of 100
        ↓
Render each notification (inject data into template)
        ↓
Send chunk via provider batch API (1 API call per chunk)
  SendGrid sendBatch([100 personalised emails])
        ↓
Log result per recipient in notifications table
        ↓
On failure → retry with backoff (see Retry Mechanism)
```

---

## Internal Processing Flow

### Single send flow

```
Receive request
      ↓
Validate request
      ↓
Load template from DB
      ↓
Render: inject {{variables}} with data values
      ↓
Route by channel:
  EMAIL → format HTML email → call email provider API
  SMS   → format SMS text  → call SMS gateway API
  PUSH  → format payload   → call FCM / APNs API
      ↓
Provider success?
  Yes → update log: SENT → return success
  No  → update log: FAILED → schedule retry
```

### Bulk send flow

```
Receive bulk request
      ↓
Validate + load template
      ↓
Split into chunks of 100
      ↓
Push chunks to queue → return QUEUED immediately

Worker per chunk:
      ↓
Render all 100 notifications
      ↓
Call provider batch API (1 call for 100 recipients)
      ↓
Log each result individually
      ↓
Failed recipients → retry queue
```

---

## Retry Mechanism

Provider failures are handled automatically — no manual retry API needed.

```
Send attempt fails
      ↓
Log status: FAILED, attempts: 1
      ↓
Schedule retry with exponential backoff:
  Attempt 1 → wait 30 seconds
  Attempt 2 → wait 2 minutes
  Attempt 3 → wait 10 minutes
      ↓
Retry attempt 3 still fails?
      ↓
Log status: PERMANENTLY_FAILED, attempts: 3
      ↓
Alert monitoring system (Sentry / CloudWatch)
```

| Attempt | Wait before retry |
|---|---|
| 1st retry | 30 seconds |
| 2nd retry | 2 minutes |
| 3rd retry | 10 minutes |
| After 3rd | Mark PERMANENTLY_FAILED, alert |

---

## Database Design

### `notifications` table

| Column | Type | Description |
|---|---|---|
| `id` | UUID | Primary key |
| `batch_id` | UUID | Null for single sends, set for bulk |
| `recipient` | string | Email / phone / device token |
| `channel` | enum | `EMAIL`, `SMS`, `PUSH` |
| `template` | string | Template ID used |
| `status` | enum | See status values below |
| `provider` | string | `sendgrid`, `ses`, `twilio`, `msg91`, `fcm`, `apns` |
| `provider_message_id` | string | ID returned by provider (for their tracking) |
| `attempts` | int | How many send attempts (including retries) |
| `error` | string | Last error message if failed |
| `created_at` | timestamp | When the record was created |
| `sent_at` | timestamp | When provider accepted the message |
| `delivered_at` | timestamp | When provider confirmed delivery (if webhook available) |

### Status values

| Status | Meaning |
|---|---|
| `PENDING` | Created, not yet sent |
| `SENT` | Provider accepted the message |
| `DELIVERED` | Provider confirmed delivery (webhook) |
| `FAILED` | Send failed, retry scheduled |
| `PERMANENTLY_FAILED` | All retries exhausted |

### `notification_templates` table

| Column | Type | Description |
|---|---|---|
| `id` | string | Template key e.g. `OTP_LOGIN` |
| `channel` | enum | `EMAIL`, `SMS`, `PUSH` |
| `subject` | string | Email subject (EMAIL only) |
| `body` | text | Template body with `{{variable}}` placeholders |
| `variables` | JSON array | Required variable names e.g. `["otp", "expiry"]` |
| `is_active` | boolean | Soft disable without deleting |
| `created_at` | timestamp | |
| `updated_at` | timestamp | |

---

## Providers

### Email

| Provider | Best for | Notes |
|---|---|---|
| AWS SES | High volume, low cost | Best if already on AWS |
| SendGrid | Transactional email | Great deliverability, good free tier |
| Mailgun | Developer-friendly | Good for smaller volumes |
| SMTP | Self-hosted / testing | Use for local dev only |

### SMS

| Provider | Best for | Notes |
|---|---|---|
| Twilio | Global SMS | Most reliable, higher cost |
| MSG91 | India-focused | Cheaper for Indian numbers |
| Fast2SMS | India budget | Good for testing |
| AWS SNS | If already on AWS | Works globally |

### Push Notifications

| Provider | Platform | Notes |
|---|---|---|
| Firebase FCM | Android + Web | Free, reliable |
| Apple APNs | iOS | Required for iOS push |

### Provider abstraction

The Notification Service uses a provider interface internally — swapping SendGrid for SES requires changing one config value, not the code:

```
channel: EMAIL → reads EMAIL_PROVIDER env var → loads correct provider adapter
channel: SMS   → reads SMS_PROVIDER env var   → loads correct provider adapter
channel: PUSH  → reads PUSH_PROVIDER env var  → loads correct provider adapter
```

---

## Error Reference

All error responses follow this structure:

```json
{
  "status": "ERROR",
  "error_code": "ERROR_CODE",
  "message": "Human readable description"
}
```

| HTTP | `error_code` | When |
|---|---|---|
| `400` | `INVALID_REQUEST` | Missing or malformed fields |
| `400` | `INVALID_RECIPIENT` | Recipient format invalid for chosen channel |
| `404` | `TEMPLATE_NOT_FOUND` | No template with this ID in the database |
| `422` | `MISSING_TEMPLATE_VARIABLES` | Required template variables not provided in data |
| `429` | `RATE_LIMIT_EXCEEDED` | Too many requests from this service token |
| `502` | `PROVIDER_ERROR` | Email / SMS / Push provider rejected the request |
| `500` | `INTERNAL_ERROR` | Unexpected server error |

---

## API Summary

| # | Method | Endpoint | Purpose |
|---|---|---|---|
| 1 | `POST` | `/api/v1/notifications/send` | Send one notification to one recipient |
| 2 | `POST` | `/api/v1/notifications/bulk` | Send to many recipients — queued, parallel, background |

---

> ⚠️ This service is **internal only**. Never expose through API Gateway to the public internet.
> 🔒 All calls must include `X-Service-Token` header.
> 📦 OTP plaintext arrives here from the OTP Service event — it is rendered into the template and dispatched immediately. It is never stored in this service.
> 🚫 Never use BCC for bulk sends — use `/bulk` which sends individual personalised emails via provider batch API.

# 📟 OTP Service — API Documentation

> **Base URL:** `/api/v1/otp`
> **Format:** `application/json`
> **Version:** `1.0.0`
> **Access:** Internal only — called by Auth Service, not exposed to frontend directly

---

## 📋 Table of Contents

- [Overview](#overview)
- [Purpose Values](#purpose-values)
- [Channel Values](#channel-values)
- [API 1 — Generate OTP](#api-1--generate-otp)
- [API 2 — Verify OTP](#api-2--verify-otp)
- [API 3 — Resend OTP](#api-3--resend-otp)
- [Backend Architecture](#backend-architecture)
- [Redis Key Design](#redis-key-design)
- [Security Rules](#security-rules)
- [Error Reference](#error-reference)
- [API Summary](#api-summary)

---

## Overview

The OTP Service is a standalone internal microservice responsible for the full lifecycle of one-time passwords — generation, delivery, verification, and resending. It is **never called directly by the frontend**. All calls come from the Auth Service.

```
Frontend  →  Auth Service  →  OTP Service  →  Notification Service  →  Email / SMS
```

The OTP Service does not know about users, sessions, or tokens. It only knows about:
- An `identifier` (email or phone)
- A `purpose` (why the OTP was requested)
- A `channel` (how to deliver it)

### Why there is no `/invalidate` endpoint

There is no need for a separate invalidate call because `/verify` **always deletes the OTP record on success** (single-use guaranteed). By the time Auth Service calls `/register`, `/reset-password`, or anything else after OTP verification, the OTP is already gone from Redis. The natural 300s TTL handles abandoned flows.

---

## Purpose Values

| Value | Used By Auth Service When |
|---|---|
| `LOGIN` | Existing user chooses OTP login |
| `REGISTER` | New user needs to verify identity before account creation |
| `PASSWORD_RESET` | User initiates forgot password flow |
| `VERIFY_EMAIL` | Post-registration email verification |
| `VERIFY_PHONE` | Post-registration phone verification |

> **Critical:** Purpose namespaces the OTP. A `LOGIN` OTP cannot be used to verify a `PASSWORD_RESET` request — they are stored and verified as separate records in Redis.

---

## Channel Values

| Value | Description |
|---|---|
| `EMAIL` | OTP sent via transactional email provider (SES / SendGrid) |
| `SMS` | OTP sent via SMS gateway (Twilio / MSG91) |

> Channel is stored in the OTP record so `/resend` can re-deliver to the same channel without requiring the caller to pass it again.

---

## API 1 — Generate OTP

### `POST /api/v1/otp/generate`

Generates a new OTP, stores a hashed version in Redis with TTL, publishes a delivery event to the Notification Service, and returns send metadata to the Auth Service.

**Auth Required:** Internal service token — `X-Service-Token` header

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "channel": "EMAIL",
  "purpose": "LOGIN"
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `identifier` | string | Yes | Email address or phone number (e.g. `+91XXXXXXXXXX`) |
| `channel` | enum | Yes | `EMAIL` or `SMS` |
| `purpose` | enum | Yes | One of the purpose values above |

**Success Response `200`:**
```json
{
  "status": "OTP_SENT",
  "expires_in": 300,
  "cooldown": 30
}
```

| Field | Description |
|---|---|
| `status` | Always `OTP_SENT` on success |
| `expires_in` | Seconds until the OTP expires (default: 300s = 5 min) |
| `cooldown` | Seconds the caller must wait before requesting a resend |

**Error — cooldown active `429`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_COOLDOWN_ACTIVE",
  "message": "Please wait before requesting a new OTP.",
  "retry_after": 18
}
```

**Error — invalid request `400`:**
```json
{
  "status": "ERROR",
  "error_code": "INVALID_REQUEST",
  "message": "identifier, channel, and purpose are required."
}
```

**Backend Flow:**
```
Auth Service
     │
     ▼
Validate identifier + channel + purpose
     │
     ▼
Check cooldown key (otp:cooldown:{identifier}:{purpose})
     │  active → return 429 OTP_COOLDOWN_ACTIVE with retry_after
     ▼
Generate 6-digit OTP
     │
     ▼
Hash OTP (SHA-256 + salt)
     │
     ▼
Store in Redis
  Key:   otp:record:{identifier}:{purpose}
  Value: { hash, channel, attempts: 0, resend_count: 0, created_at }
  TTL:   300s
     │
     ▼
Set cooldown key
  Key:   otp:cooldown:{identifier}:{purpose}
  TTL:   30s
     │
     ▼
Publish event → Notification Service
  { identifier, channel, otp_plaintext, purpose }
     │
     ▼
Return { status: "OTP_SENT", expires_in: 300, cooldown: 30 }
```

---

## API 2 — Verify OTP

### `POST /api/v1/otp/verify`

Verifies the OTP submitted by the user. Enforces expiry, attempt limits, and hash comparison. **Deletes the OTP record on success** — single-use is guaranteed at this layer, no cleanup needed by the caller.

**Auth Required:** Internal service token — `X-Service-Token` header

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "otp": "123456",
  "purpose": "LOGIN"
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `identifier` | string | Yes | Must match the identifier used in `/generate` |
| `otp` | string | Yes | The 6-digit code entered by the user |
| `purpose` | string | Yes | Must match the purpose used in `/generate` |

**Success Response `200`:**
```json
{
  "status": "OTP_VALID"
}
```

**Error — wrong OTP `422`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_INVALID",
  "message": "The OTP entered is incorrect.",
  "attempts_remaining": 2
}
```

**Error — OTP expired `410`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_EXPIRED",
  "message": "The OTP has expired. Please request a new one."
}
```

**Error — too many attempts `429`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_ATTEMPTS_EXCEEDED",
  "message": "Too many incorrect attempts. Please request a new OTP."
}
```

**Error — no OTP found `404`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_NOT_FOUND",
  "message": "No active OTP found. Please request a new one."
}
```

**Backend Flow:**
```
Auth Service
     │
     ▼
Fetch record from Redis
  Key: otp:record:{identifier}:{purpose}
     │  not found → return 404 OTP_NOT_FOUND
     │  TTL expired → return 410 OTP_EXPIRED
     ▼
Check attempts counter
     │  attempts >= 5 → return 429 OTP_ATTEMPTS_EXCEEDED
     ▼
Hash submitted OTP, compare with stored hash
     │  mismatch → increment attempts, return 422 OTP_INVALID + attempts_remaining
     ▼
Delete OTP record from Redis   ← single-use enforced here
     │
     ▼
Return { status: "OTP_VALID" }
```

---

## API 3 — Resend OTP

### `POST /api/v1/otp/resend`

Re-sends an OTP to the user. Enforces a cooldown window and a maximum resend count per session. Reads the channel from the existing Redis record — the caller does not need to pass it again.

**Auth Required:** Internal service token — `X-Service-Token` header

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "purpose": "LOGIN"
}
```

> `channel` is **not required** — it is read from the existing OTP record in Redis so the OTP is always re-sent to the same channel as the original request.

| Field | Type | Required | Description |
|---|---|---|---|
| `identifier` | string | Yes | Must match the identifier used in `/generate` |
| `purpose` | string | Yes | Must match the purpose used in `/generate` |

**Success Response `200`:**
```json
{
  "status": "OTP_RESENT",
  "expires_in": 300,
  "resend_count": 1,
  "max_resend": 3
}
```

| Field | Description |
|---|---|
| `status` | Always `OTP_RESENT` on success |
| `expires_in` | Seconds until the new OTP expires (TTL is reset to 300s) |
| `resend_count` | How many times resend has been called this session |
| `max_resend` | Maximum allowed resends — frontend uses this to disable the button |

**Error — cooldown active `429`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_COOLDOWN_ACTIVE",
  "message": "Please wait before resending.",
  "retry_after": 12
}
```

**Error — max resends reached `429`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_MAX_RESEND_EXCEEDED",
  "message": "Maximum resend limit reached. Please restart the flow.",
  "max_resend": 3
}
```

**Error — no active session `404`:**
```json
{
  "status": "ERROR",
  "error_code": "OTP_NOT_FOUND",
  "message": "No active OTP session found. Please generate a new OTP."
}
```

**Resend Rules:**

| Rule | Value | Behaviour |
|---|---|---|
| `cooldown` | 30 seconds | Must wait 30s between resend requests |
| `max_resend` | 3 | After 3 resends the user must restart the flow |
| TTL reset | Yes | Fresh 300s TTL on every resend |
| Channel | Preserved | Re-uses channel from the original `/generate` call |
| Attempts | Reset to 0 | Fresh attempt counter on the new OTP |

**Backend Flow:**
```
Auth Service
     │
     ▼
Fetch existing record from Redis
  Key: otp:record:{identifier}:{purpose}
     │  not found → return 404 OTP_NOT_FOUND
     ▼
Check cooldown key (otp:cooldown:{identifier}:{purpose})
     │  active → return 429 OTP_COOLDOWN_ACTIVE with retry_after
     ▼
Check resend_count on existing record
     │  resend_count >= 3 → return 429 OTP_MAX_RESEND_EXCEEDED
     ▼
Read channel from existing record
     │
     ▼
Delete old OTP record
     │
     ▼
Generate new 6-digit OTP, hash, store in Redis
  Value: { hash, channel, attempts: 0, resend_count: previous + 1, created_at }
  TTL:   300s (fresh reset)
     │
     ▼
Set new cooldown key  TTL: 30s
     │
     ▼
Publish delivery event → Notification Service
     │
     ▼
Return { status: "OTP_RESENT", expires_in: 300, resend_count: N, max_resend: 3 }
```

---

## Backend Architecture

```
┌─────────────────────────────────────────────────┐
│              Auth Service (caller)              │
└──────────────────────┬──────────────────────────┘
                       │  X-Service-Token
                       ▼
┌─────────────────────────────────────────────────┐
│                  OTP Service                    │
│                                                 │
│      /generate    /verify    /resend            │
│            │          │         │               │
│            └──────────┴─────────┘               │
│                       │                         │
│              Redis OTP Cache                    │
│    otp:record:{identifier}:{purpose}            │
│    otp:cooldown:{identifier}:{purpose}          │
└──────────────────────┬──────────────────────────┘
                       │  Publish delivery event
                       ▼
┌─────────────────────────────────────────────────┐
│            Notification Service                 │
│                                                 │
│  ┌─────────────────┐   ┌─────────────────────┐  │
│  │  Email Provider │   │  SMS / WhatsApp GW  │  │
│  │ (SES/SendGrid)  │   │  (Twilio / MSG91)   │  │
│  └─────────────────┘   └─────────────────────┘  │
└─────────────────────────────────────────────────┘
```

---

## Redis Key Design

| Key Pattern | TTL | Stores |
|---|---|---|
| `otp:record:{identifier}:{purpose}` | 300s | Hashed OTP + channel + attempts + resend_count |
| `otp:cooldown:{identifier}:{purpose}` | 30s | Existence-only key — prevents rapid re-requests |

**Record value structure:**
```json
{
  "hash":         "sha256_hashed_otp_with_salt",
  "channel":      "EMAIL",
  "attempts":     0,
  "resend_count": 0,
  "created_at":   "2026-03-16T10:00:00Z"
}
```

**Key examples:**
```
otp:record:user@email.com:LOGIN
otp:record:+919876543210:REGISTER
otp:cooldown:user@email.com:PASSWORD_RESET
```

---

## Security Rules

| Rule | Value | Reason |
|---|---|---|
| OTP length | 6 digits | Balance between usability and entropy |
| Expiry (TTL) | 300 seconds | Short window limits brute force exposure |
| Max attempts | 5 per OTP | Prevents brute forcing the 1-in-1,000,000 space |
| Resend cooldown | 30 seconds | Prevents OTP flooding and SMS spam costs |
| Max resends | 3 per session | Forces flow restart after repeated failures |
| Storage | Hashed (SHA-256 + salt) | Raw OTP is never persisted anywhere |
| Single-use | Deleted on successful verify | Prevents OTP reuse even within TTL window |
| Purpose scope | Separate record per purpose | LOGIN OTP cannot be used for PASSWORD_RESET |
| Transport | Internal only | OTP Service is never routed through API Gateway |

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
| `404` | `OTP_NOT_FOUND` | No active OTP for this identifier + purpose |
| `410` | `OTP_EXPIRED` | OTP TTL has elapsed in Redis |
| `422` | `OTP_INVALID` | Submitted OTP does not match stored hash |
| `429` | `OTP_COOLDOWN_ACTIVE` | Generate/resend called within cooldown window |
| `429` | `OTP_ATTEMPTS_EXCEEDED` | Too many wrong OTP submissions (>= 5) |
| `429` | `OTP_MAX_RESEND_EXCEEDED` | Resend called more than 3 times this session |
| `500` | `INTERNAL_ERROR` | Redis failure or Notification Service unreachable |

---

## API Summary

| # | Method | Endpoint | Called When |
|---|---|---|---|
| 1 | `POST` | `/api/v1/otp/generate` | Auth Service needs to send a new OTP |
| 2 | `POST` | `/api/v1/otp/verify` | User submits OTP for validation |
| 3 | `POST` | `/api/v1/otp/resend` | User clicks "Resend OTP" |

---

> ⚠️ This service is **internal only**. Never expose OTP Service endpoints through the API Gateway to the public internet.
> 🔒 All inter-service calls must include the `X-Service-Token` header.
> 📦 OTP plaintext exists only in memory during generation and in the Notification Service event payload — it is never logged or stored.

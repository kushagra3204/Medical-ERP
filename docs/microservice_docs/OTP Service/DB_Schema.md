# 🗄️ OTP Service — Database Schema

> **Database:** Redis only — no PostgreSQL
> **Type:** Redis (key-value cache)

---

## Overview

The OTP Service uses **Redis exclusively**. There is no relational database. OTPs are temporary by nature — Redis TTL (time-to-live) handles expiry automatically without any cleanup jobs.

```
Redis
├── otp:record:{identifier}:{purpose}    TTL: 300s
└── otp:cooldown:{identifier}:{purpose}  TTL: 30s
```

---

## Key: `otp:record:{identifier}:{purpose}`

Stores the hashed OTP and its metadata. Created by `/otp/generate`, deleted by `/otp/verify` on success, or expires automatically after 300 seconds.

| Field | Type | Description |
|---|---|---|
| `hash` | String | SHA-256 hash of the OTP with salt. Raw OTP is never stored |
| `channel` | String | `EMAIL` or `SMS` — where the OTP was sent |
| `attempts` | Integer | Number of wrong attempts so far. Max allowed: 5 |
| `resend_count` | Integer | Number of times resend was called this session. Max allowed: 3 |
| `created_at` | ISO 8601 String | When this OTP was generated |

**TTL:** 300 seconds (5 minutes)

**Key examples:**
```
otp:record:user@email.com:LOGIN
otp:record:+919876543210:REGISTER
otp:record:user@email.com:PASSWORD_RESET
otp:record:user@email.com:VERIFY_EMAIL
otp:record:+919876543210:VERIFY_PHONE
```

**Stored as JSON:**
```json
{
  "hash":         "sha256_hashed_otp_with_salt",
  "channel":      "EMAIL",
  "attempts":     0,
  "resend_count": 0,
  "created_at":   "2026-03-16T10:00:00Z"
}
```

---

## Key: `otp:cooldown:{identifier}:{purpose}`

An existence-only key. Its presence means the user must wait before requesting another OTP. Created by `/otp/generate` and `/otp/resend`. Expires automatically after 30 seconds.

| Field | Description |
|---|---|
| Value | `1` (just a marker — only the key's existence matters) |

**TTL:** 30 seconds

**Key examples:**
```
otp:cooldown:user@email.com:LOGIN
otp:cooldown:+919876543210:REGISTER
otp:cooldown:user@email.com:PASSWORD_RESET
```

---

## Purpose Values

| Value | Used When |
|---|---|
| `LOGIN` | Existing user chooses OTP login |
| `REGISTER` | New user verifies identity before account creation |
| `PASSWORD_RESET` | User initiates forgot password flow |
| `VERIFY_EMAIL` | Post-registration email verification |
| `VERIFY_PHONE` | Post-registration phone verification |

> Purpose namespaces every key. A `LOGIN` OTP and a `PASSWORD_RESET` OTP for the same email are completely separate keys and cannot be used interchangeably.

---

## Key Lifecycle

```
POST /otp/generate
  └── Creates: otp:record:{id}:{purpose}    TTL 300s
  └── Creates: otp:cooldown:{id}:{purpose}  TTL 30s

POST /otp/resend
  └── Deletes: old otp:record key
  └── Creates: new otp:record key           TTL 300s (reset)
  └── Creates: new otp:cooldown key         TTL 30s  (reset)

POST /otp/verify (success)
  └── Deletes: otp:record:{id}:{purpose}    ← single-use enforced

POST /otp/verify (wrong OTP)
  └── Increments attempts in otp:record

TTL expires (user abandoned flow)
  └── Redis auto-deletes both keys          ← no cleanup job needed
```

---

## Redis Config (Spring Boot)

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:}
      timeout: 2000ms
```

---

## Notes

- No PostgreSQL database is needed for this service.
- The raw OTP plaintext only ever exists in memory (during generation) and in the Notification Service event payload. It is never persisted.
- Redis TTL eliminates the need for any cleanup jobs or cron tasks.
- Each `{identifier}:{purpose}` combination is completely isolated — changing your `LOGIN` OTP does not affect your `REGISTER` OTP.

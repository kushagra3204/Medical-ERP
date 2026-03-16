# 🗄️ Notification Service — Database Schema

> **Database:** `notification_db`
> **Type:** PostgreSQL
> **Migration Tool:** Flyway

---

## Overview

The Notification Service owns two tables. Templates are seeded with defaults on first run. Notifications are the delivery log — one row per message sent.

```
notification_db
├── notification_templates
└── notifications
```

---

## Table: `notification_templates`

Stores message templates. The service loads a template by ID, injects dynamic data into `{{variable}}` placeholders, and sends the rendered message. Templates are stored in the database (not hardcoded) so content can be updated without a code deployment.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | VARCHAR(100) | NOT NULL | — | Primary key — template name e.g. `OTP_LOGIN`, `WELCOME` |
| `channel` | VARCHAR(10) | NOT NULL | — | `EMAIL`, `SMS`, or `PUSH` |
| `subject` | VARCHAR(500) | NULL | — | Email subject line. Null for SMS and PUSH |
| `body` | TEXT | NOT NULL | — | Template body with `{{variable}}` placeholders |
| `variables` | JSONB | NOT NULL | `'[]'` | Array of required variable names e.g. `["otp", "expiry"]` |
| `is_active` | BOOLEAN | NOT NULL | `true` | `false` = disabled without deletion |
| `created_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-set on insert |
| `updated_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-updated on change |

**Indexes:**
- `idx_templates_channel` on `channel`
- `idx_templates_is_active` on `is_active`

---

### Seeded Templates

These rows are inserted by migration `V3__seed_notification_templates.sql` on first run.

| `id` | `channel` | `variables` | Used When |
|---|---|---|---|
| `OTP_LOGIN` | `EMAIL` | `["otp", "expiry"]` | User requests OTP login via email |
| `OTP_LOGIN` | `SMS` | `["otp", "expiry"]` | User requests OTP login via SMS |
| `OTP_REGISTER` | `EMAIL` | `["otp", "expiry"]` | New user registration OTP |
| `OTP_REGISTER` | `SMS` | `["otp", "expiry"]` | New user registration OTP via SMS |
| `OTP_PASSWORD_RESET` | `EMAIL` | `["otp", "expiry"]` | Forgot password OTP |
| `OTP_PASSWORD_RESET` | `SMS` | `["otp", "expiry"]` | Forgot password OTP via SMS |
| `OTP_VERIFY_EMAIL` | `EMAIL` | `["otp", "expiry"]` | Post-registration email verification |
| `OTP_VERIFY_PHONE` | `SMS` | `["otp", "expiry"]` | Post-registration phone verification |
| `WELCOME` | `EMAIL` | `["name"]` | After successful registration |
| `PASSWORD_CHANGED` | `EMAIL` | `["name", "changed_at"]` | After password reset success |
| `ACCOUNT_LOCKED` | `EMAIL` | `["name", "reason"]` | Too many failed login attempts |

---

## Table: `notifications`

Delivery log. One row is created per notification sent — whether single or part of a bulk batch. Tracks the full lifecycle from `PENDING` through `SENT`, `DELIVERED`, or `FAILED`.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | UUID | NOT NULL | `uuid_generate_v4()` | Primary key |
| `batch_id` | UUID | NULL | — | Groups all rows from a single `/bulk` request. Null for single sends |
| `recipient` | VARCHAR(500) | NOT NULL | — | Email address, phone number, or device token |
| `channel` | VARCHAR(10) | NOT NULL | — | `EMAIL`, `SMS`, or `PUSH` |
| `template_id` | VARCHAR(100) | NOT NULL | — | FK → `notification_templates.id` |
| `data` | JSONB | NOT NULL | `'{}'` | Key-value data injected into the template at send time |
| `status` | VARCHAR(30) | NOT NULL | `'PENDING'` | See status values below |
| `provider` | VARCHAR(20) | NULL | — | `SENDGRID`, `SES`, `TWILIO`, `MSG91`, `FCM`, `APNS` |
| `provider_message_id` | VARCHAR(500) | NULL | — | Message ID returned by the provider (for their tracking) |
| `attempts` | INT | NOT NULL | `0` | Total send attempts including retries |
| `error` | TEXT | NULL | — | Last error message from provider on failure |
| `created_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | When this notification was queued |
| `sent_at` | TIMESTAMPTZ | NULL | — | When provider accepted the message |
| `delivered_at` | TIMESTAMPTZ | NULL | — | When provider confirmed delivery (via webhook, if supported) |

**Constraints:**
- FK: `template_id` → `notification_templates.id`

**Indexes:**
- `idx_notifications_batch_id` on `batch_id` (partial — where batch_id is not null)
- `idx_notifications_recipient` on `recipient`
- `idx_notifications_status` on `status`
- `idx_notifications_created_at` on `created_at`

---

### Status Values

| Status | Meaning |
|---|---|
| `PENDING` | Created, not yet attempted |
| `SENT` | Provider accepted the message |
| `DELIVERED` | Provider confirmed delivery (webhook — not all providers support this) |
| `FAILED` | Send attempt failed — retry scheduled |
| `PERMANENTLY_FAILED` | All retry attempts exhausted — monitoring alerted |

---

### Retry Tracking

The `attempts` column and `status` column together drive the retry logic:

| `attempts` | `status` | Meaning |
|---|---|---|
| 0 | `PENDING` | Not yet attempted |
| 1 | `FAILED` | 1st attempt failed — retry after 30s |
| 2 | `FAILED` | 2nd attempt failed — retry after 2 min |
| 3 | `PERMANENTLY_FAILED` | 3rd attempt failed — give up, alert |

---

## Migration Files

| File | What It Creates |
|---|---|
| `V1__create_notification_templates_table.sql` | `notification_templates` table + indexes |
| `V2__create_notifications_table.sql` | `notifications` table + indexes |
| `V3__seed_notification_templates.sql` | Inserts all default templates as seed data |

---

## Table Relationships

```
notification_templates (1)
  └── notifications (many) — template_id FK → notification_templates.id
```

---

## Notes

- `data` is stored as JSONB so the exact payload that was used to render the notification is always preserved in the log — useful for debugging delivery issues.
- `batch_id` links all notification rows from a single `/bulk` call so you can query the delivery status of an entire batch in one query.
- `delivered_at` is only set if the provider supports delivery webhooks (SendGrid and Twilio do — basic SMTP does not).
- Templates are never deleted — only deactivated via `is_active = false`. This preserves the template reference for all historical notification log rows.

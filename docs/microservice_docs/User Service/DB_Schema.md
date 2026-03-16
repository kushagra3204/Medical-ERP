# 🗄️ User Service — Database Schema

> **Database:** `user_db`
> **Type:** PostgreSQL
> **Migration Tool:** Flyway

---

## Overview

The User Service is the single source of truth for all user data. It owns four tables covering profile, addresses, preferences, and device tokens for push notifications.

```
user_db
├── users
├── user_addresses
├── user_preferences
└── user_device_tokens
```

---

## Table: `users`

Core user record. Every other table in this database references this one.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | UUID | NOT NULL | `uuid_generate_v4()` | Primary key |
| `name` | VARCHAR(255) | NOT NULL | — | Full name |
| `email` | VARCHAR(255) | NULL | — | Unique. Null if mobile-only registration |
| `mobile` | VARCHAR(20) | NULL | — | Unique, with country code. Null if email-only |
| `password_hash` | VARCHAR(255) | NULL | — | bcrypt hash (cost 12). Null for OTP-only users |
| `email_verified` | BOOLEAN | NOT NULL | `false` | Set to true after email OTP verification |
| `mobile_verified` | BOOLEAN | NOT NULL | `false` | Set to true after mobile OTP verification |
| `pending_email` | VARCHAR(255) | NULL | — | New email stored during identifier change flow |
| `pending_mobile` | VARCHAR(20) | NULL | — | New mobile stored during identifier change flow |
| `login_methods` | VARCHAR[] | NOT NULL | `{OTP}` | Array: `PASSWORD`, `OTP` |
| `avatar_url` | TEXT | NULL | — | URL to profile picture |
| `is_active` | BOOLEAN | NOT NULL | `true` | `false` = soft deleted. Auth Service rejects login |
| `deletion_reason` | TEXT | NULL | — | Optional reason provided on account deactivation |
| `created_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-set on insert |
| `updated_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-updated via PostgreSQL trigger |
| `deleted_at` | TIMESTAMPTZ | NULL | — | Set when soft deleted |

**Constraints:**
- `UNIQUE (email)`
- `UNIQUE (mobile)`
- `CHECK (email IS NOT NULL OR mobile IS NOT NULL)` — at least one contact method required

**Indexes:**
- `idx_users_email` on `email` (partial — where email is not null)
- `idx_users_mobile` on `mobile` (partial — where mobile is not null)
- `idx_users_is_active` on `is_active`

---

## Table: `user_addresses`

Stores multiple saved addresses per user. Used by delivery, billing, and any other service that needs a physical address.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | UUID | NOT NULL | `uuid_generate_v4()` | Primary key |
| `user_id` | UUID | NOT NULL | — | FK → `users.id` (CASCADE DELETE) |
| `label` | VARCHAR(100) | NOT NULL | `'Home'` | User-defined label e.g. Home, Office, Other |
| `line1` | VARCHAR(255) | NOT NULL | — | Street address |
| `line2` | VARCHAR(255) | NULL | — | Apartment, suite, floor (optional) |
| `city` | VARCHAR(100) | NOT NULL | — | City name |
| `state` | VARCHAR(100) | NOT NULL | — | State or province |
| `pincode` | VARCHAR(20) | NOT NULL | — | Postal/ZIP code |
| `country` | CHAR(2) | NOT NULL | `'IN'` | ISO 3166-1 alpha-2 e.g. IN, US, GB |
| `is_default` | BOOLEAN | NOT NULL | `false` | Only one address per user can be `true` |
| `created_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-set on insert |
| `updated_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-updated via PostgreSQL trigger |

**Constraints:**
- FK: `user_id` → `users.id` ON DELETE CASCADE

**Indexes:**
- `idx_addresses_user_id` on `user_id`

> When `is_default` is set to `true` for a new address, the application sets all other addresses for that user to `false` before inserting.

---

## Table: `user_preferences`

Stores per-user preferences. One row per user (1-to-1 with `users`). Notification Service reads this table before sending — if a channel is disabled, that notification is skipped.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `user_id` | UUID | NOT NULL | — | Primary key + FK → `users.id` (CASCADE DELETE) |
| `language` | VARCHAR(10) | NOT NULL | `'en'` | ISO 639-1 language code e.g. en, hi, ta, mr |
| `timezone` | VARCHAR(100) | NOT NULL | `'Asia/Kolkata'` | IANA timezone e.g. Asia/Kolkata, America/New_York |
| `notif_email` | BOOLEAN | NOT NULL | `true` | Email notifications enabled |
| `notif_sms` | BOOLEAN | NOT NULL | `true` | SMS notifications enabled |
| `notif_push` | BOOLEAN | NOT NULL | `true` | Push notifications enabled |
| `updated_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-updated via PostgreSQL trigger |

**Constraints:**
- PK + FK: `user_id` → `users.id` ON DELETE CASCADE

> A row is auto-created with defaults when a new user registers. The user never needs to explicitly create preferences — only update them.

---

## Table: `user_device_tokens`

Stores FCM (Android/Web) and APNs (iOS) device tokens for push notifications. A user can have tokens from multiple devices simultaneously.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | UUID | NOT NULL | `uuid_generate_v4()` | Primary key |
| `user_id` | UUID | NOT NULL | — | FK → `users.id` (CASCADE DELETE) |
| `token` | TEXT | NOT NULL | — | FCM token or APNs device token. Unique across all users |
| `platform` | VARCHAR(10) | NOT NULL | — | `ANDROID`, `IOS`, or `WEB` |
| `device_name` | VARCHAR(255) | NULL | — | Human-readable label e.g. Pixel 8, iPhone 15 |
| `created_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-set on insert |
| `updated_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Updated when token is refreshed |

**Constraints:**
- `UNIQUE (token)` — a token can only belong to one user at a time
- FK: `user_id` → `users.id` ON DELETE CASCADE

**Indexes:**
- `idx_device_tokens_user_id` on `user_id`

> Token registration is an **upsert** operation. FCM/APNs may silently refresh tokens — calling register again with a new token is safe and expected. If the same token exists for a different user (device ownership changed), it is reassigned.

---

## Migration Files

| File | What It Creates |
|---|---|
| `V1__create_users_table.sql` | `users` table with constraints and indexes |
| `V2__create_user_addresses_table.sql` | `user_addresses` table with FK |
| `V3__create_user_preferences_table.sql` | `user_preferences` table (1-to-1) |
| `V4__create_user_device_tokens_table.sql` | `user_device_tokens` with ENUM platform |
| `V5__add_updated_at_trigger.sql` | PostgreSQL trigger — auto-updates `updated_at` on all tables |

---

## Table Relationships

```
users (1)
  ├── user_addresses     (many) — user_id FK → users.id
  ├── user_preferences   (1)    — user_id PK+FK → users.id
  └── user_device_tokens (many) — user_id FK → users.id
```

---

## Notes

- Soft delete only — `is_active = false` + `deleted_at` timestamp. Data is never removed.
- Password hash lives only in `users.password_hash`. No other service stores or receives it.
- `pending_email` and `pending_mobile` are temporary fields used during the identifier change flow. They are cleared once the OTP is verified and the new identifier is applied.
- `user_id` in other services (Auth, Notification) has no FK constraint because they are in separate databases. Application-level integrity is maintained via service-to-service API calls.

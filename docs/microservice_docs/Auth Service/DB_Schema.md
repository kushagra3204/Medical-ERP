# 🗄️ Auth Service — Database Schema

> **Database:** `auth_db`
> **Type:** PostgreSQL
> **Migration Tool:** Flyway

---

## Overview

The Auth Service owns two tables. It does **not** store user profile data — that lives in `user_db` (User Service). It only manages tokens.

```
auth_db
├── refresh_tokens
└── token_blacklist
```

---

## Table: `refresh_tokens`

Stores refresh tokens issued to users on login. Each row represents one active session on one device.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | UUID | NOT NULL | `uuid_generate_v4()` | Primary key |
| `user_id` | UUID | NOT NULL | — | References the user (no FK — cross-service) |
| `token_hash` | VARCHAR(255) | NOT NULL | — | SHA-256 hash of the refresh token. Never store raw token. Unique |
| `device_info` | VARCHAR(255) | NULL | — | Browser or device info (e.g. Chrome on macOS) |
| `ip_address` | VARCHAR(45) | NULL | — | IPv4 or IPv6 address at time of login |
| `is_revoked` | BOOLEAN | NOT NULL | `false` | True = invalidated by logout or token rotation |
| `expires_at` | TIMESTAMPTZ | NOT NULL | — | Natural expiry of this token |
| `created_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | Auto-set on insert |
| `revoked_at` | TIMESTAMPTZ | NULL | — | Set when `is_revoked` becomes true |

**Constraints:**
- `UNIQUE (token_hash)`

**Indexes:**
- `idx_refresh_tokens_user_id` on `user_id`
- `idx_refresh_tokens_token_hash` on `token_hash`
- `idx_refresh_tokens_expires_at` on `expires_at`

---

## Table: `token_blacklist`

Stores access tokens that have been explicitly invalidated (logout, password change, suspicious activity). Auth Service checks this table on every token validation request.

| Column | Type | Nullable | Default | Description |
|---|---|---|---|---|
| `id` | UUID | NOT NULL | `uuid_generate_v4()` | Primary key |
| `token_hash` | VARCHAR(255) | NOT NULL | — | SHA-256 hash of the blacklisted access token. Unique |
| `user_id` | UUID | NOT NULL | — | Which user this token belonged to |
| `reason` | VARCHAR(100) | NOT NULL | `'LOGOUT'` | `LOGOUT`, `PASSWORD_CHANGE`, `SECURITY` |
| `expires_at` | TIMESTAMPTZ | NOT NULL | — | Cleanup job deletes records after this timestamp |
| `blacklisted_at` | TIMESTAMPTZ | NOT NULL | `NOW()` | When the token was blacklisted |

**Constraints:**
- `UNIQUE (token_hash)`

**Indexes:**
- `idx_blacklist_token_hash` on `token_hash`
- `idx_blacklist_expires_at` on `expires_at`

> Records in this table are cleaned up automatically by a scheduled job once `expires_at` has passed — no point keeping them after the token's natural expiry.

---

## Migration Files

| File | What It Creates |
|---|---|
| `V1__create_refresh_tokens_table.sql` | `refresh_tokens` table + indexes |
| `V2__create_token_blacklist_table.sql` | `token_blacklist` table + indexes |

---

## Notes

- `user_id` has no foreign key constraint because User Service lives in a separate database (`user_db`). Cross-service data integrity is maintained at the application level, not the database level.
- Access tokens are short-lived (15 min). Only tokens blacklisted before their natural expiry need to be stored here.
- A scheduled cleanup job should run daily to delete rows where `expires_at < NOW()`.

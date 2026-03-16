# 👤 User Service — API Documentation

> **Base URL:** `/api/v1/users`
> **Format:** `application/json`
> **Version:** `1.0.0`

---

## 📋 Table of Contents

- [Overview](#overview)
- [Authentication](#authentication)
- [Internal APIs — called by Auth Service](#internal-apis--called-by-auth-service)
  - [POST /users/lookup](#post-userslookup)
  - [POST /users](#post-users)
  - [POST /users/verify-password](#post-usersverify-password)
  - [PATCH /users/:id/password](#patch-usersidpassword)
- [Profile APIs — called by frontend](#profile-apis--called-by-frontend)
  - [GET /users/me](#get-usersme)
  - [PATCH /users/me](#patch-usersme)
  - [POST /users/me/request-identifier-change](#post-usersmererequest-identifier-change)
  - [POST /users/me/confirm-identifier-change](#post-usersmereconfirm-identifier-change)
  - [DELETE /users/me](#delete-usersme)
- [Address APIs](#address-apis)
  - [GET /users/me/addresses](#get-usersmereaddresses)
  - [POST /users/me/addresses](#post-usersmereaddresses)
  - [PATCH /users/me/addresses/:id](#patch-usersmereaddressesid)
  - [DELETE /users/me/addresses/:id](#delete-usersmereaddressesid)
- [Preferences APIs](#preferences-apis)
  - [GET /users/me/preferences](#get-usersmerepreferences)
  - [PATCH /users/me/preferences](#patch-usersmerepreferences)
- [Device Token APIs](#device-token-apis)
  - [POST /users/me/device-tokens](#post-usersmeredevice-tokens)
  - [DELETE /users/me/device-tokens/:token](#delete-usersmeredevice-tokenstoken)
- [Database Design](#database-design)
- [Error Reference](#error-reference)
- [API Summary](#api-summary)

---

## Overview

The User Service is the **single source of truth** for everything about a user. It owns the user record, profile, addresses, preferences, and device tokens. It does not handle authentication logic — it only stores and serves user data.

### Two types of callers

| Caller | Auth Method | What it can do |
|---|---|---|
| Auth Service, OTP Service | `X-Service-Token` header | Internal operations — lookup, create, verify password, update password |
| Frontend (user themselves) | `Authorization: Bearer <access_token>` | Profile, addresses, preferences, device tokens |

### What User Service does NOT do
- Generate OTPs — that is OTP Service
- Issue tokens — that is Auth Service
- Send emails or SMS — that is Notification Service
- Validate JWTs — that is Auth Service

---

## Authentication

### Internal APIs
All internal endpoints require:
```
X-Service-Token: <internal_service_token>
```

### User-facing APIs
All user-facing endpoints require:
```
Authorization: Bearer <access_token>
```
The Auth Service validates this token via `GET /auth/validate-token` before the request reaches User Service (handled at API Gateway level).

---

## Internal APIs — called by Auth Service

---

### `POST /users/lookup`

Checks whether a user exists by email or phone number. Called by Auth Service during `POST /auth/check-user`. Returns minimal data — existence flag and login methods only. Never returns password hash.

**Auth:** `X-Service-Token`

**Request Body:**
```json
{
  "identifier": "user@email.com"
}
```

**Response `200` — user found:**
```json
{
  "exists": true,
  "user_id": "uuid",
  "login_methods": ["password", "otp"],
  "is_active": true
}
```

**Response `200` — user not found:**
```json
{
  "exists": false
}
```

> Always returns `200` — a `404` would mean "endpoint not found", not "user not found". The caller checks the `exists` field.

---

### `POST /users`

Creates a new user account. Called by Auth Service after OTP verification during registration. The `registration_token` from OTP verification is not validated here — Auth Service validates it before calling this endpoint.

**Auth:** `X-Service-Token`

**Request Body:**
```json
{
  "name": "John Doe",
  "email": "john@email.com",
  "mobile": "+91XXXXXXXXXX",
  "password": "plainTextPassword"
}
```

> Password is received in plaintext and **hashed immediately** inside User Service before storage (bcrypt, cost factor 12). User Service is the only place the password hash ever lives.

| Field | Required | Description |
|---|---|---|
| `name` | Yes | Full name |
| `email` | Either email or mobile required | Must be unique |
| `mobile` | Either email or mobile required | Must be unique, with country code |
| `password` | No | Optional — users can register without password (OTP-only) |

**Success Response `201`:**
```json
{
  "user_id": "uuid",
  "name": "John Doe",
  "email": "john@email.com",
  "mobile": "+91XXXXXXXXXX",
  "created_at": "2026-03-16T10:00:00Z"
}
```

**Error — duplicate `409`:**
```json
{
  "success": false,
  "error_code": "USER_ALREADY_EXISTS",
  "message": "An account with this email or mobile already exists."
}
```

---

### `POST /users/verify-password`

Verifies a user's password. Called by Auth Service during `POST /auth/password-login`. Fetches the stored bcrypt hash and compares. Never returns the hash.

**Auth:** `X-Service-Token`

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "password": "plainTextPassword"
}
```

**Response `200` — password matches:**
```json
{
  "valid": true,
  "user_id": "uuid",
  "name": "John Doe",
  "email": "john@email.com",
  "mobile": "+91XXXXXXXXXX"
}
```

**Response `200` — password does not match:**
```json
{
  "valid": false
}
```

> Always returns `200` — Auth Service maps `valid: false` to a `401 INVALID_CREDENTIALS` response to the frontend.

---

### `PATCH /users/:id/password`

Updates a user's password. Called by Auth Service after successful OTP verification during `POST /auth/reset-password`. Receives plaintext, hashes with bcrypt, stores.

**Auth:** `X-Service-Token`

**Request Body:**
```json
{
  "new_password": "newSecurePassword123"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "updated_at": "2026-03-16T10:00:00Z"
}
```

**Error — user not found `404`:**
```json
{
  "success": false,
  "error_code": "USER_NOT_FOUND",
  "message": "No user found with this ID."
}
```

---

## Profile APIs — called by frontend

---

### `GET /users/me`

Returns the authenticated user's full profile.

**Auth:** `Bearer <access_token>`

**Response `200`:**
```json
{
  "user_id": "uuid",
  "name": "John Doe",
  "email": "john@email.com",
  "mobile": "+91XXXXXXXXXX",
  "avatar_url": "https://cdn.example.com/avatars/uuid.jpg",
  "email_verified": true,
  "mobile_verified": true,
  "login_methods": ["password", "otp"],
  "is_active": true,
  "created_at": "2026-03-16T10:00:00Z",
  "updated_at": "2026-03-16T10:00:00Z"
}
```

---

### `PATCH /users/me`

Updates the authenticated user's name or avatar. Email and phone cannot be changed here — they require OTP re-verification via the identifier change flow.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "name": "John Updated",
  "avatar_url": "https://cdn.example.com/avatars/new.jpg"
}
```

> All fields are optional. Only provided fields are updated.

**Success Response `200`:**
```json
{
  "success": true,
  "user": {
    "user_id": "uuid",
    "name": "John Updated",
    "avatar_url": "https://cdn.example.com/avatars/new.jpg",
    "updated_at": "2026-03-16T10:05:00Z"
  }
}
```

---

### `POST /users/me/request-identifier-change`

Initiates a change of email or phone number. Since the identifier is used for login and OTP delivery, changing it requires OTP verification on the **new** identifier before the change is applied.

This endpoint validates the new identifier is not already taken, then calls OTP Service to send a verification OTP to the new identifier.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "type": "email",
  "new_value": "newemail@example.com"
}
```

| Field | Description |
|---|---|
| `type` | `email` or `mobile` |
| `new_value` | The new email address or phone number |

**Success Response `200`:**
```json
{
  "status": "OTP_SENT",
  "message": "An OTP has been sent to newemail@example.com to verify ownership.",
  "expires_in": 300
}
```

**Error — already taken `409`:**
```json
{
  "success": false,
  "error_code": "IDENTIFIER_ALREADY_TAKEN",
  "message": "This email is already associated with another account."
}
```

**Internal flow:**
```
User calls POST /users/me/request-identifier-change
        ↓
Validate new_value format
        ↓
Check new_value not already taken in users table
        ↓  taken → 409 IDENTIFIER_ALREADY_TAKEN
Store pending change in users table
  pending_email / pending_mobile = new_value
        ↓
Call OTP Service: POST /otp/generate
  { identifier: new_value, channel: EMAIL/SMS, purpose: VERIFY_EMAIL/VERIFY_PHONE }
        ↓
Return { status: OTP_SENT, expires_in: 300 }
```

---

### `POST /users/me/confirm-identifier-change`

Confirms the identifier change by verifying the OTP sent to the new identifier. On success, the new email/phone replaces the old one in the user record.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "type": "email",
  "otp": "123456"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Email updated successfully.",
  "updated_identifier": "newemail@example.com"
}
```

**Internal flow:**
```
User calls POST /users/me/confirm-identifier-change
        ↓
Read pending_email / pending_mobile from user record
        ↓  no pending change → 400 NO_PENDING_CHANGE
Call OTP Service: POST /otp/verify
  { identifier: pending_value, otp, purpose: VERIFY_EMAIL/VERIFY_PHONE }
        ↓  OTP_INVALID / OTP_EXPIRED → pass error to frontend
Update user record
  email = pending_email (clear pending_email)
  email_verified = true
        ↓
Return { success: true, updated_identifier: new_value }
```

---

### `DELETE /users/me`

Soft deletes the authenticated user's account. Sets `is_active: false` and `deleted_at` timestamp. Data is preserved. Auth Service will reject all future login attempts for inactive accounts.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "reason": "No longer needed"
}
```

> `reason` is optional but recommended for analytics.

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Your account has been deactivated.",
  "deleted_at": "2026-03-16T10:00:00Z"
}
```

> After this call, the user's access token will be rejected by Auth Service on the next request (Auth Service checks `is_active` via User Service lookup).

---

## Address APIs

---

### `GET /users/me/addresses`

Returns all saved addresses for the authenticated user.

**Auth:** `Bearer <access_token>`

**Response `200`:**
```json
{
  "addresses": [
    {
      "id": "addr_uuid",
      "label": "Home",
      "line1": "123 Main Street",
      "line2": "Apt 4B",
      "city": "Mumbai",
      "state": "Maharashtra",
      "pincode": "400001",
      "country": "IN",
      "is_default": true
    }
  ]
}
```

---

### `POST /users/me/addresses`

Adds a new address. If `is_default: true`, any previously default address is unset.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "label": "Home",
  "line1": "123 Main Street",
  "line2": "Apt 4B",
  "city": "Mumbai",
  "state": "Maharashtra",
  "pincode": "400001",
  "country": "IN",
  "is_default": true
}
```

**Success Response `201`:**
```json
{
  "id": "addr_uuid",
  "label": "Home",
  "is_default": true
}
```

---

### `PATCH /users/me/addresses/:id`

Updates an existing address. All fields optional — only provided fields updated.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "label": "Office",
  "line1": "456 Business Park",
  "is_default": false
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "id": "addr_uuid",
  "updated_at": "2026-03-16T10:00:00Z"
}
```

---

### `DELETE /users/me/addresses/:id`

Permanently deletes an address. If the deleted address was the default, no new default is auto-assigned — the user must manually set one.

**Auth:** `Bearer <access_token>`

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Address deleted."
}
```

**Error — not found or not owned `404`:**
```json
{
  "success": false,
  "error_code": "ADDRESS_NOT_FOUND",
  "message": "Address not found."
}
```

---

## Preferences APIs

---

### `GET /users/me/preferences`

Returns the authenticated user's preferences. Default values are returned if preferences have never been set.

**Auth:** `Bearer <access_token>`

**Response `200`:**
```json
{
  "language": "en",
  "timezone": "Asia/Kolkata",
  "notifications": {
    "email": true,
    "sms": true,
    "push": true
  },
  "updated_at": "2026-03-16T10:00:00Z"
}
```

---

### `PATCH /users/me/preferences`

Updates one or more preference fields. All fields optional — only provided fields updated.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "language": "hi",
  "notifications": {
    "sms": false
  }
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "preferences": {
    "language": "hi",
    "timezone": "Asia/Kolkata",
    "notifications": {
      "email": true,
      "sms": false,
      "push": true
    },
    "updated_at": "2026-03-16T10:05:00Z"
  }
}
```

> Notification Service checks these preferences before sending — if `sms: false`, SMS notifications are skipped for this user.

---

## Device Token APIs

Device tokens are used by Notification Service to send push notifications via FCM (Android) or APNs (iOS). A user can have multiple tokens (multiple devices).

---

### `POST /users/me/device-tokens`

Registers a device token for push notifications. If the token already exists for this user it is updated (upsert). If the same token exists for a different user (device ownership changed), it is reassigned.

**Auth:** `Bearer <access_token>`

**Request Body:**
```json
{
  "token": "fcm_device_token_string",
  "platform": "ANDROID",
  "device_name": "Pixel 8"
}
```

| Field | Required | Description |
|---|---|---|
| `token` | Yes | FCM token or APNs device token |
| `platform` | Yes | `ANDROID`, `IOS`, or `WEB` |
| `device_name` | No | Human-readable label e.g. "Pixel 8" |

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Device token registered."
}
```

---

### `DELETE /users/me/device-tokens/:token`

Removes a device token. Called when the user logs out of a specific device to stop push notifications to that device.

**Auth:** `Bearer <access_token>`

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Device token removed."
}
```

---

## Database Design

### `users` table

| Column | Type | Description |
|---|---|---|
| `id` | UUID | Primary key |
| `name` | string | Full name |
| `email` | string | Unique, nullable if mobile-only |
| `mobile` | string | Unique, nullable if email-only |
| `password_hash` | string | bcrypt hash, nullable for OTP-only users |
| `email_verified` | boolean | Set to true after email OTP verification |
| `mobile_verified` | boolean | Set to true after mobile OTP verification |
| `pending_email` | string | Stores new email during identifier change flow |
| `pending_mobile` | string | Stores new mobile during identifier change flow |
| `login_methods` | JSON array | `["password", "otp"]` — what login methods are enabled |
| `avatar_url` | string | URL to profile picture |
| `is_active` | boolean | False = soft deleted, Auth Service rejects login |
| `deletion_reason` | string | Optional reason provided during account deletion |
| `created_at` | timestamp | |
| `updated_at` | timestamp | |
| `deleted_at` | timestamp | Set when soft deleted |

### `user_addresses` table

| Column | Type | Description |
|---|---|---|
| `id` | UUID | Primary key |
| `user_id` | UUID | Foreign key → users.id |
| `label` | string | e.g. Home, Office, Other |
| `line1` | string | Street address |
| `line2` | string | Apartment, suite (optional) |
| `city` | string | |
| `state` | string | |
| `pincode` | string | |
| `country` | string | ISO 3166-1 alpha-2 e.g. IN, US |
| `is_default` | boolean | Only one address per user can be default |
| `created_at` | timestamp | |
| `updated_at` | timestamp | |

### `user_preferences` table

| Column | Type | Description |
|---|---|---|
| `user_id` | UUID | Primary key + foreign key → users.id |
| `language` | string | ISO 639-1 e.g. en, hi, ta |
| `timezone` | string | IANA timezone e.g. Asia/Kolkata |
| `notif_email` | boolean | Email notifications enabled |
| `notif_sms` | boolean | SMS notifications enabled |
| `notif_push` | boolean | Push notifications enabled |
| `updated_at` | timestamp | |

### `user_device_tokens` table

| Column | Type | Description |
|---|---|---|
| `id` | UUID | Primary key |
| `user_id` | UUID | Foreign key → users.id |
| `token` | string | FCM token or APNs device token (unique) |
| `platform` | enum | ANDROID, IOS, WEB |
| `device_name` | string | Optional human-readable label |
| `created_at` | timestamp | |
| `updated_at` | timestamp | Last time this token was refreshed |

---

## Error Reference

All error responses follow this structure:

```json
{
  "success": false,
  "error_code": "ERROR_CODE",
  "message": "Human readable description"
}
```

| HTTP | `error_code` | When |
|---|---|---|
| `400` | `INVALID_REQUEST` | Missing or malformed fields |
| `400` | `NO_PENDING_CHANGE` | Confirm identifier change called with no pending request |
| `401` | `UNAUTHORIZED` | Missing or invalid Bearer token |
| `403` | `FORBIDDEN` | Authenticated user trying to access another user's data |
| `404` | `USER_NOT_FOUND` | No user with this ID |
| `404` | `ADDRESS_NOT_FOUND` | Address not found or not owned by this user |
| `409` | `USER_ALREADY_EXISTS` | Email or mobile already registered |
| `409` | `IDENTIFIER_ALREADY_TAKEN` | New email/mobile already used by another account |
| `500` | `INTERNAL_ERROR` | Unexpected server error |

---

## API Summary

### Internal APIs (X-Service-Token)

| # | Method | Endpoint | Called When |
|---|---|---|---|
| 1 | `POST` | `/api/v1/users/lookup` | Auth Service checks if user exists |
| 2 | `POST` | `/api/v1/users` | Auth Service creates account after registration |
| 3 | `POST` | `/api/v1/users/verify-password` | Auth Service verifies password on login |
| 4 | `PATCH` | `/api/v1/users/:id/password` | Auth Service updates password after reset |

### User-Facing APIs (Bearer Token)

| # | Method | Endpoint | Purpose |
|---|---|---|---|
| 5 | `GET` | `/api/v1/users/me` | Get own profile |
| 6 | `PATCH` | `/api/v1/users/me` | Update name or avatar |
| 7 | `POST` | `/api/v1/users/me/request-identifier-change` | Request email or phone change |
| 8 | `POST` | `/api/v1/users/me/confirm-identifier-change` | Confirm change with OTP |
| 9 | `DELETE` | `/api/v1/users/me` | Soft delete own account |
| 10 | `GET` | `/api/v1/users/me/addresses` | List all addresses |
| 11 | `POST` | `/api/v1/users/me/addresses` | Add new address |
| 12 | `PATCH` | `/api/v1/users/me/addresses/:id` | Update address |
| 13 | `DELETE` | `/api/v1/users/me/addresses/:id` | Delete address |
| 14 | `GET` | `/api/v1/users/me/preferences` | Get preferences |
| 15 | `PATCH` | `/api/v1/users/me/preferences` | Update preferences |
| 16 | `POST` | `/api/v1/users/me/device-tokens` | Register device for push |
| 17 | `DELETE` | `/api/v1/users/me/device-tokens/:token` | Remove device token |

---

> 🔒 Internal APIs (`/lookup`, `POST /users`, `/verify-password`, `/:id/password`) are never exposed through the API Gateway to the frontend.
> 🗑️ Soft deleted users (`is_active: false`) retain all their data. Auth Service checks `is_active` on every login attempt and rejects inactive accounts.
> 🔄 Email/phone changes require OTP verification on the **new** identifier — the old identifier remains active until the new one is verified.
> 📱 Device tokens should be registered every time the app starts (tokens can be refreshed by FCM/APNs). The upsert behaviour on `POST /device-tokens` handles this safely.

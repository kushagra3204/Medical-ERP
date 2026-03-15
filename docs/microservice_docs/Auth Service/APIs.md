# 🔐 Auth Service — API Documentation

> **Base URL:** `/api/v1/auth`
> **Format:** `application/json`
> **Version:** `1.0.0`

---

## 📋 Table of Contents

- [Overview](#overview)
- [Authentication](#authentication)
- [Flow 1 — Login / Registration](#flow-1--login--registration)
  - [POST /check-user](#post-check-user)
  - [POST /send-otp](#post-send-otp)
  - [POST /verify-otp](#post-verify-otp)
  - [POST /password-login](#post-password-login)
  - [POST /register](#post-register)
- [Flow 2 — Token Validation (Session Check)](#flow-2--token-validation-session-check)
  - [GET /validate-token](#get-validate-token)
  - [POST /refresh-token](#post-refresh-token)
- [Flow 3 — Forgot Password](#flow-3--forgot-password)
  - [POST /forgot-password/send-otp](#post-forgot-passwordsend-otp)
  - [POST /forgot-password/verify-otp](#post-forgot-passwordverify-otp)
  - [POST /reset-password](#post-reset-password)
- [Flow 4 — Logout](#flow-4--logout)
  - [POST /logout](#post-logout)
- [Internal Microservice Dependencies](#internal-microservice-dependencies)
- [Error Codes](#error-codes)
- [API Summary Table](#api-summary-table)

---

## Overview

The Auth Service manages all authentication and authorization operations. It exposes **11 REST APIs** across four flows and internally communicates with two downstream services.

When a user first enters their email or phone number, the frontend only needs to know **if the user exists or not** — it does not need to send an OTP yet. Separating these concerns means:

- Password login users **never trigger** an OTP send unnecessarily
- New users are routed to registration **before** any OTP is sent
- OTP is only sent when the user has explicitly chosen OTP login or registration

```
User enters email/phone
        │
        ▼
POST /check-user
        │
   ┌────┴────┐
   │         │
exists    not found
   │         │
   ▼         ▼
Choose    POST /send-otp (registration)
login     └──→ POST /verify-otp
method         └──→ POST /register
   │
   ├── Password Login ──→ POST /password-login
   │
   └── OTP Login ──→ POST /send-otp ──→ POST /verify-otp
```

| Downstream Service | Role |
|---|---|
| **User Service** | Check user existence, create accounts, update passwords |
| **OTP Service** | Generate, send, and verify OTPs |

---

## Authentication

Most endpoints are **public** (no token required). Protected endpoints require a Bearer token in the Authorization header.

```
Authorization: Bearer <access_token>
```

| Token | Lifetime | Used For |
|---|---|---|
| `access_token` | Short (e.g. 15 min) | Authenticate API requests |
| `refresh_token` | Long (e.g. 7 days) | Obtain a new access token |
| `reset_token` | Very short (e.g. 10 min) | Password reset flow only |
| `registrationToken` | Very short (e.g. 10 min) | Secure the register call after OTP verify |

---

## Flow 1 — Login / Registration

### How it works (Frontend → Backend)

```
Step 1:  User enters email/mobile
         │
Step 2:  POST /check-user
         │
         ├── userExists: false ──────────────────────────────────┐
         │                                                        ▼
         │                                              POST /send-otp  { purpose: "registration" }
         │                                                        │
         │                                              POST /verify-otp { purpose: "registration" }
         │                                                        │
         │                                              POST /register  { registrationToken, ...userInfo }
         │
         └── userExists: true ──→ Show login method choice
                                          │
                          ┌──────────────┴──────────────┐
                          ▼                             ▼
                    OTP Login                    Password Login
                          │                             │
              POST /send-otp                 POST /password-login
              { purpose: "login" }                      │
                          │                          tokens
              POST /verify-otp
                          │
                       tokens
```

---

### `POST /check-user`

The **first API called** on every login/registration attempt. Simply checks whether the identifier is registered in the system via User Service. Does **not** send any OTP or reveal any sensitive user data.

**Auth Required:** No

**Request Body:**
```json
{
  "identifier": "user@email.com"
}
```
> `identifier` can be an email address or mobile number (e.g. `+91XXXXXXXXXX`)

**Success Response `200` — User exists:**
```json
{
  "success": true,
  "userExists": true,
  "loginMethods": ["password", "otp"]
}
```

**Success Response `200` — User does not exist:**
```json
{
  "success": true,
  "userExists": false
}
```
> Frontend routes to registration flow when `userExists: false`

**Error Response `400`:**
```json
{
  "success": false,
  "error": "BAD_REQUEST",
  "message": "identifier is required and must be a valid email or mobile number."
}
```

---

### `POST /send-otp`

Sends an OTP to the user's email or mobile via OTP Service. Called **only** when OTP is actually needed — for OTP-based login or for new user registration. Never called during password login.

**Auth Required:** No

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "purpose": "login"
}
```
> `purpose`: `"login"` or `"registration"`

**Success Response `200`:**
```json
{
  "success": true,
  "message": "OTP sent successfully.",
  "expiresInSeconds": 120
}
```

**Error Response `429`:**
```json
{
  "success": false,
  "error": "RATE_LIMIT_EXCEEDED",
  "message": "Too many OTP requests. Please wait before trying again."
}
```

---

### `POST /verify-otp`

Verifies the OTP via OTP Service. Behaviour differs by `purpose`:
- `"login"` → returns `accessToken` + `refreshToken`
- `"registration"` → returns a short-lived `registrationToken` to proceed to `/register`

**Auth Required:** No

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "otp": "123456",
  "purpose": "login"
}
```

**Success Response `200` — Login:**
```json
{
  "success": true,
  "accessToken": "<jwt_token>",
  "refreshToken": "<refresh_token>",
  "user": {
    "id": "uuid",
    "name": "John Doe",
    "email": "user@email.com"
  }
}
```

**Success Response `200` — Registration:**
```json
{
  "success": true,
  "registrationToken": "<short_lived_token>"
}
```
> Use `registrationToken` in the `/register` request body

**Error Response `422`:**
```json
{
  "success": false,
  "error": "OTP_INVALID",
  "message": "The OTP entered is incorrect."
}
```

**Error Response `410`:**
```json
{
  "success": false,
  "error": "OTP_EXPIRED",
  "message": "OTP has expired. Please request a new one."
}
```

---

### `POST /password-login`

Authenticates a user using their identifier and password. Only called when `check-user` confirms the user exists **and** the user selects password login. No OTP involved whatsoever.

**Auth Required:** No

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "password": "yourSecurePassword"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "accessToken": "<jwt_token>",
  "refreshToken": "<refresh_token>",
  "user": {
    "id": "uuid",
    "name": "John Doe",
    "email": "user@email.com"
  }
}
```

**Error Response `401`:**
```json
{
  "success": false,
  "error": "INVALID_CREDENTIALS",
  "message": "Incorrect password."
}
```

---

### `POST /register`

Creates a new user account via User Service. Only called after OTP verification succeeds for a new user. Requires the `registrationToken` from `/verify-otp` to prevent bypassing OTP verification.

**Auth Required:** Registration Token (in body)

**Request Body:**
```json
{
  "registrationToken": "<token_from_verify_otp>",
  "name": "John Doe",
  "email": "john@email.com",
  "mobile": "+91XXXXXXXXXX",
  "password": "yourSecurePassword"
}
```

**Success Response `201`:**
```json
{
  "success": true,
  "accessToken": "<jwt_token>",
  "refreshToken": "<refresh_token>",
  "user": {
    "id": "uuid",
    "name": "John Doe",
    "email": "john@email.com"
  }
}
```

**Error Response `401`:**
```json
{
  "success": false,
  "error": "REGISTRATION_TOKEN_INVALID",
  "message": "Registration token is invalid or has expired. Please verify OTP again."
}
```

**Error Response `409`:**
```json
{
  "success": false,
  "error": "USER_ALREADY_EXISTS",
  "message": "An account with this email/mobile already exists."
}
```

---

## Flow 2 — Token Validation (Session Check)

### How it works (Frontend → Backend)

```
Every protected API request
        │
        ▼
API Gateway: GET /validate-token
        │
        ├── valid: true  ──→ Allow API access
        │
        └── valid: false ──→ POST /refresh-token
                                    │
                    ┌───────────────┤
                    │               │
             success: true    success: false
                    │               │
            New access token   Redirect to Login
            retry request
```

---

### `GET /validate-token`

Validates the JWT access token. Called by the API Gateway on every protected request. No request body needed.

**Auth Required:** Yes — `Authorization: Bearer <access_token>`

**Success Response `200`:**
```json
{
  "valid": true,
  "userId": "uuid",
  "roles": ["user"]
}
```

**Error Response `401`:**
```json
{
  "valid": false,
  "error": "TOKEN_EXPIRED",
  "message": "Access token has expired."
}
```

---

### `POST /refresh-token`

Validates the refresh token and issues a new access token. If refresh token is invalid or expired, signals the frontend to redirect to login.

**Auth Required:** No (refresh token sent in body)

**Request Body:**
```json
{
  "refreshToken": "<refresh_token>"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "accessToken": "<new_jwt_token>"
}
```

**Error Response `401`:**
```json
{
  "success": false,
  "error": "REFRESH_TOKEN_INVALID",
  "redirect": "login"
}
```

---

## Flow 3 — Forgot Password

### How it works (Frontend → Backend)

```
Step 1: User clicks "Forgot Password", enters email/mobile
        │
Step 2: POST /forgot-password/send-otp
        │
        ├── USER_NOT_FOUND ──→ Show error
        │
        └── OTP sent ──→ User enters OTP
                                │
Step 3:                 POST /forgot-password/verify-otp
                                │
                        resetToken returned
                                │
Step 4:                 User enters new password
                                │
                        POST /reset-password
                                │
                        Redirect to Login
```

---

### `POST /forgot-password/send-otp`

Checks if the user exists via User Service, then sends a reset OTP via OTP Service. Returns an error if user is not found — does not reveal account existence ambiguously.

**Auth Required:** No

**Request Body:**
```json
{
  "identifier": "user@email.com"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "message": "OTP sent to your registered email/mobile.",
  "expiresInSeconds": 120
}
```

**Error Response `404`:**
```json
{
  "success": false,
  "error": "USER_NOT_FOUND",
  "message": "No account found with this email/mobile."
}
```

---

### `POST /forgot-password/verify-otp`

Verifies the password reset OTP via OTP Service. Returns a short-lived `resetToken` on success, required for the next step.

**Auth Required:** No

**Request Body:**
```json
{
  "identifier": "user@email.com",
  "otp": "654321"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "resetToken": "<short_lived_reset_token>"
}
```

**Error Response `422`:**
```json
{
  "success": false,
  "error": "OTP_INVALID",
  "message": "The OTP entered is incorrect."
}
```

---

### `POST /reset-password`

Sets the new password using the `resetToken` from the previous step. Updates the password via User Service. Token is single-use and invalidated after this call.

**Auth Required:** Reset Token (in body)

**Request Body:**
```json
{
  "resetToken": "<reset_token>",
  "newPassword": "yourNewSecurePassword"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Password updated successfully. Please login with your new password."
}
```

**Error Response `401`:**
```json
{
  "success": false,
  "error": "RESET_TOKEN_INVALID",
  "message": "Reset token is invalid or has expired."
}
```

---

## Flow 4 — Logout

### How it works (Frontend → Backend)

```
Step 1: User clicks logout
        │
Step 2: POST /logout  (sends access token header + refresh token in body)
        │
        └── Backend: invalidates refresh token + blacklists access token
                │
Step 3: Frontend clears tokens from storage
        │
Step 4: Redirect to Login screen
```

---

### `POST /logout`

Invalidates the refresh token and adds the access token to a blacklist so it cannot be reused even before expiry.

**Auth Required:** Yes — `Authorization: Bearer <access_token>`

**Request Body:**
```json
{
  "refreshToken": "<refresh_token>"
}
```

**Success Response `200`:**
```json
{
  "success": true,
  "message": "Logged out successfully."
}
```

---

## Internal Microservice Dependencies

These are **not exposed to the frontend**. Internal calls made by the Auth Service only.

| Endpoint | Calls | Purpose |
|---|---|---|
| `/check-user` | User Service | Check if user exists |
| `/send-otp` | OTP Service | Generate and send OTP |
| `/verify-otp` | OTP Service | Verify OTP entered by user |
| `/password-login` | User Service | Verify user credentials |
| `/register` | User Service | Create new user account |
| `/forgot-password/send-otp` | User Service, OTP Service | Check user exists, send reset OTP |
| `/forgot-password/verify-otp` | OTP Service | Verify password reset OTP |
| `/reset-password` | User Service | Update user password |

---

## Error Codes

All error responses follow this structure:

```json
{
  "success": false,
  "error": "ERROR_CODE",
  "message": "Human readable description"
}
```

| HTTP Status | Error Code | Description |
|---|---|---|
| `400` | `BAD_REQUEST` | Missing or invalid request parameters |
| `401` | `UNAUTHORIZED` | Missing or invalid access token |
| `401` | `INVALID_CREDENTIALS` | Incorrect password |
| `401` | `REFRESH_TOKEN_INVALID` | Refresh token is invalid or expired |
| `401` | `RESET_TOKEN_INVALID` | Reset token is invalid or expired |
| `401` | `REGISTRATION_TOKEN_INVALID` | Registration token is invalid or expired |
| `403` | `FORBIDDEN` | Access denied for the requested resource |
| `404` | `USER_NOT_FOUND` | User does not exist in User Service |
| `409` | `USER_ALREADY_EXISTS` | Registration attempted for an existing user |
| `410` | `OTP_EXPIRED` | OTP has expired, request a new one |
| `422` | `OTP_INVALID` | OTP entered is incorrect |
| `429` | `RATE_LIMIT_EXCEEDED` | Too many requests, please slow down |
| `500` | `INTERNAL_ERROR` | Internal server error in Auth or a downstream service |

---

## API Summary Table

| # | Method | Endpoint | Auth Required | Flow |
|---|---|---|---|---|
| 1 | `POST` | `/api/v1/auth/check-user` | No | Login / Registration |
| 2 | `POST` | `/api/v1/auth/send-otp` | No | Login / Registration |
| 3 | `POST` | `/api/v1/auth/verify-otp` | No | Login / Registration |
| 4 | `POST` | `/api/v1/auth/password-login` | No | Login / Registration |
| 5 | `POST` | `/api/v1/auth/register` | Registration Token | Login / Registration |
| 6 | `GET` | `/api/v1/auth/validate-token` | Bearer Token | Token Validation |
| 7 | `POST` | `/api/v1/auth/refresh-token` | Refresh Token | Token Validation |
| 8 | `POST` | `/api/v1/auth/forgot-password/send-otp` | No | Forgot Password |
| 9 | `POST` | `/api/v1/auth/forgot-password/verify-otp` | No | Forgot Password |
| 10 | `POST` | `/api/v1/auth/reset-password` | Reset Token | Forgot Password |
| 11 | `POST` | `/api/v1/auth/logout` | Bearer Token | Logout |

---

> 📝 **Note:** All timestamps in responses follow ISO 8601 format (`YYYY-MM-DDTHH:mm:ssZ`).
> 🔒 Tokens should be stored securely — use `HttpOnly` cookies or secure encrypted storage on the client side.
> ⚠️ `registrationToken` and `resetToken` are single-use and expire in 10 minutes.
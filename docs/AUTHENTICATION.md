# Authentication and email delivery

## Supported sign-in methods

### Email one-time code

The sign-in and registration screens share the same passwordless flow:

1. The user enters an email address.
2. Android sends `POST /api/v1/auth/email/request-code` over HTTPS.
3. The backend validates its SMTP and HMAC configuration, resolves or creates the email identity, stores a hash of a randomly generated six-digit code and sends the code by email.
4. The code expires after 10 minutes, can be used once, and is invalidated after five incorrect attempts.
5. Android sends `POST /api/v1/auth/email/verify-code` to complete sign-in.

The resend route is `POST /api/v1/auth/email/resend-code`. The backend enforces per-IP and per-account rate limits and a 60-second cooldown between code issues.

### Telegram

Telegram sign-in creates a short-lived server-side session, opens the bot confirmation link and polls the session status. Keep this option available for customers whose existing subscriptions are linked to a Telegram ID.

### Google

Google sign-in uses a server-issued nonce and verifies the returned identity token on the backend. Google and email identities must not be silently combined based only on matching email text.

## SMTP configuration (backend)

The Android client does not send SMTP mail. The production backend reads these variables from its private environment:

| Variable | Requirement |
| --- | --- |
| `EMAIL_SMTP_HOST` | SMTP hostname, for example `smtp-relay.brevo.com` |
| `EMAIL_SMTP_PORT` | `587` (STARTTLS) or `465` (SMTP over TLS) |
| `EMAIL_SMTP_FROM` | Sender address verified by the provider |
| `EMAIL_SMTP_USERNAME` | SMTP login supplied by the provider |
| `EMAIL_SMTP_PASSWORD` | SMTP key/password |
| `EMAIL_CODE_PEPPER` | Optional independent secret; otherwise `JWT_SECRET` is used |

The HMAC pepper must contain at least 32 bytes. `EMAIL_SMTP_FROM` is not the SMTP username; it must be a sender identity that the Brevo account is allowed to use.

Do not place production values in `.env.example`, Gradle files, Android resources, source code, GitHub commits or build logs. Use the private VPS environment or the deployment secret manager. Rotate credentials if they were exposed.

## Troubleshooting

The backend validates the SMTP settings and HMAC pepper before persisting a new challenge. A missing setting causes the request to fail with HTTP 503. The public API intentionally returns a generic delivery error and does not expose SMTP credentials or provider internals.

Check, on the backend host:

1. The deployed API contains the email OTP routes.
2. All six configuration requirements above are satisfied in the environment actually loaded by the running service.
3. The sender address is verified and permitted for transactional sending.
4. The SMTP port is reachable from the VPS and STARTTLS negotiation succeeds.
5. The running service was restarted after environment changes.
6. Backend logs show the exception class for an email delivery failure; never log the code, recipient credentials or SMTP password.

The Android app uses a 35-second HTTP timeout for code request/resend because the API response is returned only after the backend completes SMTP delivery. This is a client timeout allowance, not a guarantee that the provider accepted or delivered the message.

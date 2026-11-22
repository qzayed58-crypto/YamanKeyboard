# Yaman account, recovery, and browser sign-in status

## Implemented locally

The Android settings flow includes email/password sign-in and signup, email-code verification, and password recovery. Recovery requests an email, verifies a recovery code, and updates the password with a short-lived recovery session held only in memory. Signup sessions are withheld until email verification succeeds. The optional browser route is also implemented locally: the app creates a one-use state and Android Keystore RSA key, the browser page posts credentials directly to Supabase over HTTPS, then returns an RSA/AES-GCM-encrypted session envelope to the app. The callback consumes the state once, checks expiry and user identity with Supabase, and asks the user to confirm before saving the session. The Supabase Edge Function source is at `supabase/functions/browser-yaman-auth/index.ts`.

These are code-level implementations, not verified end-to-end services. A local Edge Function file is not a deployed endpoint, and the browser URL currently points at the project’s function route. No Edge Function was deployed or enabled during this work. The Android callback is therefore not yet verified against a live browser sign-in.

## Current verification and blockers

The current Android debug build and unit-test task completed successfully after the latest sync changes. The Node WebCrypto tests for the production Edge Function handler and generated browser page passed (2 tests). These checks do not prove that real confirmation/recovery emails arrive, that a live browser round-trip works, or that data sync works on a device.

The project’s default Supabase SMTP does not support signup/recovery emails to ordinary friends’ addresses; it is restricted to authorized organization-team addresses and has a low hourly limit. The owner directed that SMTP and Google security settings remain unchanged, and no domain or paid service may be added. Consequently, real friend signup and password recovery are blocked until a genuinely compatible free mail transport is available and explicitly configured. Do not disable email confirmation or describe email delivery as tested.

The Android emulator remains `offline`; no device smoke test has succeeded. Do not publish a release APK or deploy the Edge Function until the required account, sync, email recovery, browser-return, and no-freeze checks have been completed twice. The current task remains local-only; Google Search and its published behavior are unchanged.

## Security and remaining test coverage

The browser handoff uses an ephemeral state plus an Android Keystore private key. The server page is intentionally public and needs only the Supabase publishable key; never add a service-role key. The callback does not accept credentials or plaintext access/refresh tokens in its URL, and browser sign-in asks for explicit confirmation before persisting the session. Same-device account switching is deliberately blocked while local preferences are not partitioned by user.

Before enabling the browser button for users, deploy the Edge Function to the approved Supabase project and verify the exact public endpoint, authorization behavior, callback round-trip, replay/expiry rejection, malformed callback rejection, process recreation behavior, and real confirmed-email login. Before release, also test signup verification, full password recovery/password update, same-account restore on a clean device, conflicts, and no-freeze behavior twice. Fix or explicitly resolve the documented races in preference restoration and in-flight requests before claiming full synchronization safety.

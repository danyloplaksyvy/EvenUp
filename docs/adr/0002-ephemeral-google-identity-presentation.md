# ADR 0002: Present Google identity ephemerally

- Status: Superseded in part by ADR 0003
- Date: 2026-07-29
- Owners: Android
- Supersedes: The utility-style authentication-status UI only

## Context

ADR 0001 established Google-backed Firebase authentication as a narrow cost boundary for AI
interpretation and receipt parsing. The first MVP UI proved the boundary but exposed only a
technical signed-in state. Users could not readily tell which Google session was active or
which features required it.

EvenUp still has no server account or profile system. Creating one merely to polish the
authentication UI would add PostgreSQL ownership, deletion, recovery, and privacy obligations
that the MVP does not need.

## Decision

Android presents Google identity directly from the current Firebase session:

- `AuthIdentity` exposes provider, optional display name, optional email, optional HTTPS photo
  URL, and the existing email-verification boolean.
- Mapping prefers the `google.com` provider record and falls back to Firebase's primary user
  fields only for missing display values.
- The Account screen renders those fields as session presentation, not as an EvenUp profile.
- The Google photo request disables Coil memory and disk caching and always has an initial
  fallback.
- Identity presentation fields never enter DataStore, SavedState, analytics, diagnostics,
  pending actions, Worker DTOs, D1, or QA evidence.
- Sign-in remains contextual to AI and receipt actions; the signed-out Account screen makes
  anonymous manual creation and sharing explicit.

## Consequences

Benefits:

- Users can identify the active Google session without a new backend account model.
- Authentication screens explain why sign-in is needed and retain the original expense
  context.
- Identity exposure and retention are narrowly bounded to the live Firebase session.

Trade-offs:

- Identity display depends on Firebase/Google data and may be incomplete or temporarily
  unavailable.
- Signing out removes the identity presentation because there is intentionally no local
  profile cache.
- Google identity is not ownership of anonymous D1 expense shares and cannot be used for
  profile editing, history, or recovery.

## Revisit criteria

Replace this presentation model only when a shipped feature requires a durable internal
EvenUp account. That work must follow `PRODUCTION_ARCHITECTURE.md` and include deletion,
provider recovery, ownership migration, and a privacy review.

ADR 0003 satisfies this criterion for users who explicitly activate a Friends-ready profile.
The ephemeral presentation rules still apply before activation and to live Google email.

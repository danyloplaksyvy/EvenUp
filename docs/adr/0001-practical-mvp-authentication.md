# ADR 0001: Google authentication only at the MVP cost boundary

- Status: Accepted
- Date: 2026-07-26
- Owners: Android and Worker
- Implementation: Verified on Samsung SM-A175F; App Check enforced in development

## Context

The first authentication implementation coupled Firebase sign-in to account bootstrap,
PostgreSQL profiles, usernames, avatar storage, email links, provider linking, and deletion
recovery. The deployed Worker rejected the Android request before Hyperdrive access because
Firebase/App Check verification runs first. Requiring `email_verified` was also unnecessary:
the MVP does not authorize by email or import account profiles.

The pitch-critical product still needs a server-enforced identity boundary for operations
that incur OpenAI cost. Manual expense creation, immutable save/share, and passcode-gated
guest access already work anonymously with D1.

## Decision

For the MVP:

- Firebase Google sign-in protects only AI interpretation and receipt parsing.
- The Worker verifies the Firebase JWT and uses its verified `sub` as the principal.
- Email and `email_verified` are diagnostic booleans, not authorization requirements.
- Android starts at New Expense and asks for Google sign-in contextually.
- Pending authentication actions cover AI description, AI clarification, and opening receipt
  scan only.
- Manual save/share and guest access remain anonymous and D1-backed.
- App Check begins in observation mode and is enforced only after a registered real-device
  smoke test succeeds.
- Neon, Hyperdrive, Room profile cache, R2 avatars, email links, profiles, usernames,
  provider linking, and deletion recovery are inactive.

The PostgreSQL migration and `PRODUCTION_ARCHITECTURE.md` remain the accepted future design.
Existing Neon, Hyperdrive, and private R2 resources remain provisioned but detached.

ADR 0003 reattaches those resources only for explicit Friends-ready account activation. The
Firebase-only AI/receipt boundary defined here remains unchanged.

## Consequences

Benefits:

- Authentication no longer depends on unfinished account infrastructure.
- AI cost authorization can ship without creating a product-data identity system.
- Manual and guest MVP flows retain compatibility.
- Fewer providers and destinations reduce sign-in failure modes.
- App Check problems are distinguishable from Firebase identity failures.

Trade-offs:

- There is no account profile, history, cross-device ownership, email sign-in, account
  deletion workflow, or provider recovery in the MVP.
- Firebase `sub` is sufficient only for the narrow cost boundary; future product data must
  map it to an internal EvenUp UUID.
- Anonymous expense shares are not claimable by the signed-in identity.

## Revisit criteria

Reintroduce the production account architecture only when a shipped feature needs stable
server-side ownership, such as profiles, history, friends, subscriptions, account deletion,
or cross-device expense access. That release requires its own migration, privacy review,
revocation-aware sensitive operations, and rollback plan.

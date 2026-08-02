# ADR 0003: Activate durable accounts only for Friends

- Status: Accepted
- Date: 2026-08-02
- Owners: Android and Worker

## Context

Google authentication already reliably protects AI interpretation and receipt parsing without
a product account. Friends requires a stable internal UUID, searchable username, durable
public profile, cross-account cache isolation, and deletion lifecycle. Requiring this setup
for every AI sign-in would add unrelated friction.

## Decision

- Google remains the only authentication provider.
- AI and receipt routes continue to authorize Firebase identity directly.
- Opening Friends later, or choosing **Set up EvenUp profile**, explicitly activates an
  internal PostgreSQL account.
- The stored public profile contains user-confirmed display name and exact-search username.
  Email is never stored.
- A Google photo is copied once into private R2 only after explicit consent; removal and
  explicit re-import are supported, with no automatic Google refresh.
- Account/profile responses are cached in owner-scoped Room storage. Sign-out locks it and an
  account switch clears the previous owner's server cache before rendering.
- Sensitive deletion uses recent Google authentication, revocation-aware verification, an
  immediate social lock, and a 14-day recovery window.
- Manual expense save/share remains anonymous and D1-backed. Friends, history, provider
  linking, uploaded avatars, and expense ownership are separate releases.

## Consequences

Friends can rely on one internal user contract without destabilizing the pitch-critical MVP.
The account service now carries PostgreSQL, R2, legal, deletion, and operational obligations,
but failures remain isolated from AI/receipt and anonymous expense flows.

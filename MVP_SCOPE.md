# Split Pay MVP Scope

## Product definition

Split Pay MVP is an Android app for creating one-off shared expenses from an English natural-language description, a real receipt, or manual entry; allocating the expense transparently; and sharing a passcode-gated read-only web result link.

## Pitch narrative

Split Pay reduces money conflicts by making shared expenses transparent: describe or scan the expense, review exactly how it is divided, see who owes whom, and share a clear passcode-gated breakdown.

## Must have

- Android-only native app
- Natural-language text creation as the primary Add expense action
- Android `SpeechRecognizer` dictation that sends text only
- English AI clarification and editable extracted-details flow
- Receipt scan and manual-entry fallbacks
- Camera capture
- Gallery import
- Real OpenAI receipt scanning through Cloudflare Worker
- Google sign-in before AI interpretation or receipt parsing
- Account screen backed by the live Google Firebase session, with optional Friends-ready profile activation
- Durable internal Split Pay UUID, exact-search username, display name, and disclosed Google-photo copy
- Profile editing, Google reauthentication, and 14-day account-deletion recovery
- Firebase ID token verification at the Worker cost boundary
- Manual entry and save/share remain available without an account
- Manual fallback
- Receipt review and editing
- Manual participants by name
- Local saved reusable participant names
- Delete saved participant names
- Color avatars
- Payer selection from participants
- Item-level assignment
- Tap-person-then-tap-items interaction
- Quantity/unit-based split
- Shared item split
- Custom amount item split
- Percentage item split
- Tax/tip/fee allocation
- Equal fee allocation default
- Proportional fee allocation
- Custom fee allocation
- Final settlement summary
- Expandable calculation details
- Save finalized immutable expense
- Real share link
- App-generated four-letter guest passcode for every new shared expense
- Share message containing both the guest link and passcode as separate values
- Passcode-gated read-only guest web page for new shares
- Legacy no-passcode guest links remain public
- Guest page remembers successful passcode entry
- Guest page rate-limits repeated passcode failures
- Person-level guest breakdown showing each participant's items, fees, discounts, paid amount, share, and settlement result
- Total-only equal expenses with unpriced descriptive items and explicit base allocation
- A minimum of two participants before AI readiness or final save
- No login required for guest page

## Out of scope

The following remain outside the pitch-ready MVP baseline. Friends, linked participants, and the
bounded Activity feed/read-only detail are accepted post-MVP deliveries governed by
`PRD_FRIENDS.md` and `PRD_ACTIVITY.md`. Groups, balances across expenses with Settle up,
notifications, contacts import, PRO, and the Activity filter are accepted for Redesign v2
(`docs/REDESIGN_V2_PLAN.md`), together with payment reminders sent as push notifications,
contacts matching, and converted balance totals (decided 2026-12-15). None of these are part
of this deferred list.

- In-app payments, payment links, or bank integration (no money moves through Split Pay)
- A separate searchable expense history browser beyond the Redesign v2 Activity filter
- Reminders by email, SMS or other channels, and automatic or scheduled reminders
- Editing finalized expense after save
- Email-link sign-in (email + 6-digit code sign-in came into scope in Redesign v2 Phase 6.1)
- User-uploaded profile avatars
- Provider linking or non-Google recovery
- Server-backed history beyond the accepted Activity projection and immutable detail read

## Primary screens (MVP baseline)

Redesign v2 replaces this list with the Figma `ux v2` flow: Home, Amount, Split, Scan,
Items found, Type the items, Describe it, Saved, and the guest page. See
`docs/REDESIGN_V2_PLAN.md` for the current screens.


1. New Expense / AI Composer
2. Contextual Google Sign-in / Account / Profile setup
3. AI Clarification / Extracted Details
4. Receipt Scan
5. Receipt Review
6. Manual Receipt Entry
7. Choose People
8. Assign Receipt
9. Item Detail Bottom Sheet
10. Fees Allocation
11. Review Expense
12. Saved / Share
13. Guest Web View

## Demo critical path (MVP baseline)

In Redesign v2 the path is Home → **+** → Amount (or Scan / Type the items / Describe it) →
Split → Save → Saved with link and passcode → guest page.


```text
New Expense
|-- Describe by text/voice
|   -> Clarify missing AI facts when needed
|   -> Review Expense
|-- Scan receipt or enter manually
|   -> Receipt Review
|   -> Choose People
|   -> Assign Items
|   -> Allocate Fees
|   -> Review Settlement
-> Save Expense
-> Share Link + Passcode
-> Guest Enters Passcode
-> Guest Web View
```

## Delivery priority

### P0

- Manual full flow
- AI text/voice expense input with review
- Google authentication for AI and receipt cost control
- Polished identity-only Account presentation
- Calculation engine
- Save/share backend
- Guest page
- Receipt scanner integration
- Premium UI polish for main flow

### P1

- Receipt image preview
- Copy link polish
- Parsing confidence UI
- More polished error recovery

### P2

Post-MVP work only. Friends follows `PRD_FRIENDS.md` and `TASK_FRIENDS_IMPLEMENTATION.md`;
everything else listed as out of scope remains deferred.

---

## Design reference package

The Figma file **SPLIT PAY** (`design system`, `ui v2`, and `ux v2` pages) is the design source
of truth. `DESIGN_SYSTEM.md` summarizes it.

The Figma design is the visual reference for the MVP screens, while this file remains the product scope source of truth. If any generated design includes out-of-scope UI, do not implement that out-of-scope UI.

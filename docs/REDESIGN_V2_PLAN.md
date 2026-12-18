# Redesign v2 plan

Source: Figma SPLIT PAY, pages `ux v2` (flows, `docs/design/figma/ux-v2-structure.xml`),
`ui v2` (29 screens, `ui-v2-structure.xml`), and `design system` (`tokens.md`).

Status: **in delivery**. Phases 0–6 are done and merged (PRs #16–#19); Phase 6.1 (Welcome flow fidelity) is in
delivery, then Phase 7 (PRO, planned 2026-12-18).
Each phase is its own set of small tasks and needs approval before it starts.

## What v2 changes

| Area | Today | v2 |
|---|---|---|
| Entry | New Expense with AI composer, scan, manual | Home with overall balance; center **+** on every tab |
| Navigation | Friends · Add · Activity | Home · Groups · **+** · Friends · Activity; Profile from the Home avatar |
| Add expense | Describe/scan/manual → review → people → payer → assign → fees → review → save → share | **Amount** (keypad, group, name, date) → **Split** (Paid by; Equal / Amount / % / Items) → Save → back in the group |
| Receipt scan | Free, signed-in | PRO branch from Amount; "type the items instead" fallback |
| Balances | Per expense only | Overall, per group, per friend, across expenses |
| Settling | Guest link + passcode | **Settle up**: record a cash/bank payment; friend gets a note; Undo |
| Groups | Out of scope | Groups list, new group (name, type, people), Expenses and Balances tabs |
| Account | Contextual Google sign-in | First run: splash → 3 onboarding scenes → log in or sign up (email code or Google) → pick character → Home |
| Avatars | Google photo / initials | Mascot character |
| Activity | Timeline | Timeline with chips and one filter sheet (when, who, category) |
| PRO | None | PRO screen; receipt scan is PRO |

## Decisions (2026-12-15)

- **AI text/voice input:** kept as an extra entry. A "Describe it" action on the Amount screen
  fills amount, name, items, and split through the existing AI flow and clarification.
- **Guest link + passcode:** kept. After saving, "Share with someone not on Split Pay" creates
  the link and four-letter passcode; the guest web page is restyled to v2.
- **Sign-in:** v2 screens with Google first. Email + 6-digit code came into scope on
  2026-12-17 (Phase 6.1).
- **Scope:** Groups, balances across expenses with Settle up (recorded payments, no money
  moves), notifications, contacts import, and PRO all come into scope.

Before Phase 0 starts, `AGENTS.md` and `MVP_SCOPE.md` move these from out of scope to in
scope: Groups, multi-expense settlement, notifications, contacts import, and PRO. In-app
payments stay out of scope. Payment reminders came into scope on 2026-12-15, as push
notifications only (Phase 3).

## Phases

Each phase ships on its own branch, keeps the app working, and keeps calculation rules
(integer minor units, deterministic rounding, stable participant order) with domain tests.

### Phase 0 — Design system foundation (no product change) (done 2026-12-15)

- Tokens in `:core:designsystem` from `tokens.md`: colors, Rubik/Lato typography, spacing,
  radius, elevation.
- Components from the `design system` page: buttons, icon button, inputs, code cell, keypad,
  chips, segmented control, checkbox/radio/switch, status pill, category tile, person/expense/
  activity/setting rows, avatar stack, nav bar, tab bar, sheet header, toast, section header.
- Assets: 33 icons as vector drawables, 8 characters × poses, avatars, scenes, logo.
- Restyle existing screens onto the new components so the whole app adopts the look.

### Phase 1 — App shell and Home (done 2026-12-15)

- Tab bar Home · Groups · + · Friends · Activity; Profile from the Home avatar.
- Home: overall balance, You get back / You owe, groups, "Settle up next"; first-open empty
  state.
- Depends on the balance read model from Phase 3 for real numbers; ships first with the
  empty state and per-friend data that exists today.
- Decided 2026-12-15: Home shows no amounts until Phase 3 (never a placeholder or wrong
  number). The Groups tab shows an empty state with "Add a single expense"; "Create a group"
  waits for Phase 4.

### Phase 2 — Add expense v2 (done 2026-12-15)

- Amount screen: keypad, group preselected, name, date, "Scan receipt" entry.
- Split screen: Paid by + Change; Equal / Amount / % / Items in one segmented control; running
  totals; Save.
- Split by items: tap + to assign people per item; running per-person totals.
- Scan receipt: reading state, items found, "Type the items instead".
- "Describe it": the existing AI text/voice input and clarification, restyled, feeding the
  Split screen.
- After Save: "Share with someone not on Split Pay" creates the guest link and passcode;
  restyle the guest web page with the v2 tokens.
- Reuses the existing domain split engine. Fees, tax, tip, and discounts need a place in v2
  (not in the Figma screens yet).

Decided 2026-12-15 for Phase 2:

- People: Split starts with You; an "Add people" row opens a sheet with friends search, recent
  names, and a new-name (guest) field. Groups replace this source in Phase 4.
- Fees, tax, tip, discounts: a typed amount is the total and has no fees. Fees found on a
  receipt (scan or typed items) are split by what each person ordered, shown as one line on
  Split with Change (the fee screen, restyled, as a sheet).
- Rollout: **+** opens Amount. Scan and "Describe it" keep their review step (items found,
  AI details), restyled, then land on Split. The old people, assign, and final review screens
  are removed once Split covers them.
- A typed total is saved as one priced line named after the expense, so Amount and Percent
  splits use the existing item modes (custom amount, percentage basis points) and the
  existing `/v1/expenses` contract. No backend change.
- Hidden until their phase: the group chip (Phase 4) and the PRO pill (Phase 7). Figma's
  category icon on the name field has no data model yet; the field uses the receipt icon.

Phase 2 steps (one commit each, checked on the emulator):

- 2a (done 2026-12-15) Domain: split a total Equal / Amount / Percent into item shares with live "left to
  assign" and validation; tests for remainder cents, payer-first order, basis points.
- 2b (done 2026-12-15) Amount screen: keypad, currency chip, name, date, Scan receipt and
  Describe it entries. **+** opens Amount; Describe it is its own destination on top of it.
  Until 2c, "Choose who pays what" continues to the old people step. The chips wrap onto a
  second line on narrow screens, since Describe it is not in the Figma row.
- 2c (done 2026-12-15) Split screen: Paid by + Change sheet, segmented control, people rows,
  Add people sheet, footer totals, Save; Items mode with per-item assign sheet; receipt fee
  line. `BuildExpenseSplitUseCase` (domain) turns each mode into item assignments, fee shares
  and totals. Amount and Percent show for a single priced line (a typed total); Items shows
  for a receipt with several lines. The fee sheet offers "by what each person ordered" or
  "equally" for all fees together; per-fee custom amounts from the old fee screen are not on
  Split. People left out (no share, not the payer) are not saved on the expense. Amount,
  typed items and reviewed scans now continue to Split; Describe it still ends on the old
  review until 2d. Signed out, Split starts with nobody instead of You.
- 2c follow-up (done 2026-12-15): Split matches Figma's four segments everywhere and keeps the
  old flow's options. On a receipt, Amount and Percent cover the whole bill (tax, tip and
  discounts included) and each person pays exactly their share. Each line's sheet splits it
  equally, by units, by amount or by percent; the fee sheet adds custom amounts per fee.
  A draft that already has a split opens with it.
- 2d (done 2026-12-15) Scan, items found, type-the-items, and Describe it into Split. Scan is
  rebuilt to Figma 13 (dark viewfinder, yellow corners, shutter, "Type the items instead",
  plus "Choose a photo"); the PRO pill waits for Phase 7. Scan from Amount now asks for
  sign-in first, as the old entry did. Receipt review is titled "Items found" and manual entry
  "Type the items"; their layouts are unchanged. Describe it and its details screen continue
  to Split. A total-only AI draft becomes one priced line on Split; an everyone-equal split
  saves it back as total-only so its descriptive items are kept.
- 2e (done 2026-12-15) Saved screen with "Share with someone not on Split Pay" (link + passcode);
  remove the replaced screens. Figma has no saved screen; it follows "22 All square" (cheering
  mascot) and keeps the link, the guest code next to it, the QR code, and share text with
  both. "Done" closes the flow. Choose people, assign items, fees allocation and the final
  review are removed; the save logic moved to `ExpenseSaver` with its tests, and the people
  rules stay in `ChoosePeoplePresenter`, which Split uses.
- 2f (done 2026-12-15) Guest web page restyled with v2 tokens: Rubik and Lato from Google
  Fonts, the Figma colors, radii and card shadow as CSS variables, a green header, and
  sentence-case headings. Structure, passcode gate and breakdown are unchanged. The Figma
  logo exports read "SPLIT PAY", so the page keeps the current Setry logo until the name is
  decided.

### Phase 3 — Balances and Settle up (backend + domain) (done 2026-12-16)

Figma: ui v2 › 09 Home (numbers), 19 Friends, 20 Friend you owe, 21 Settle up, 22 All square,
23 Friend owes you, 28 Friends first open. Status: approved 2026-12-15; 3a done.

Decided 2026-12-15 for Phase 3:

- Balances count only signed-in (v2) expenses between linked friends: the payer and the other
  person must both be Split Pay accounts. Guests and anonymous v1 shares have no balance.
- A recorded payment counts right away (Figma "All square"). The friend gets a note and can
  confirm it or say "Not received", which undoes it. The person who recorded it can Undo.
- One total per friend: balances are kept per currency underneath and shown as one amount in
  your default currency, converted at the latest daily rate and marked as approximate when
  more than one currency is involved. A payment is recorded in one currency and stored with
  the rate it was converted at, so history never changes when rates move.
- "Find from contacts" matches contacts with Split Pay accounts (privacy design below).
- "Send a reminder" is in scope, but only as a push notification: the button appears once push
  notifications exist (last step of this phase) and is rate-limited per friend.
- The instruction files (AGENTS.md, backend/AGENTS.md, MVP_SCOPE.md, API_CONTRACT.md,
  PRODUCTION_ARCHITECTURE.md, TASKS.md, DESIGN_SYSTEM.md, CALCULATIONS.md) are reviewed first
  so they describe the v2 product instead of the MVP.

How it works:

- Ledger: each v2 expense gives, for every linked person who is not the payer, a debt of their
  share to the payer (in the expense currency). Payments move money the other way. A friend's
  balance per currency is the sum; the server computes it in SQL from stored shares and
  payments, and the same rules are unit-tested as pure functions.
- Friend detail splits the ledger at the last time the balance was zero: entries after it are
  "What it's for", payments before it are "Earlier".
- Conversion uses integer minor units and rates stored as fixed-point integers; rounding is
  half-even and documented in CALCULATIONS.md with tests.
- Contacts matching (privacy design, needs review before 3f ships): users opt in to "Let
  people find me by email" (Google sign-in gives an email; no phone number is collected).
  The app asks for contacts permission with a clear explanation, normalizes and hashes
  emails (SHA-256) on the device and sends only the hashes; the server applies its keyed hash
  and compares them with opted-in users and keeps
  nothing. Matches show as "Add friend". Contacts are never uploaded in plain text or stored.

Steps (one commit each, checked on the emulator and with backend tests):

- 3a (done 2026-12-15) Docs pass: update the instruction files listed above for the v2 scope (groups, balances,
  settle up, notifications, reminders via push, contacts matching, PRO), and record the
  Phase 3 decisions. No code.
- 3b (done 2026-12-15) Backend data: Postgres migration 0005 — per-participant share column (backfilled from
  saved summaries), `payments` table (payer, payee, amount, currency, method cash/bank
  transfer, created by, status recorded/confirmed/undone, timestamps, idempotency), activity
  event types for payments, `exchange_rates` table and a daily fetch on the existing cron.
- 3c (done 2026-12-15) Backend API: `GET /v2/balances` (per friend, per currency, plus converted total),
  `GET /v2/balances/:userId` (the ledger; under `/v2/balances` so it stays apart from the
  Friends router), `POST /v2/payments`, `POST /v2/payments/:id/undo`,
  `/confirm`, `/not-received`; block and friendship rules apply; payment activity projected
  for both people. API_CONTRACT.md updated. Pure-function tests for balance and conversion
  math; route tests with the existing fakes.
- 3d (done 2026-12-15) Android data and domain (`:domain:balance`, `:data:balance`; balances are
  cached in memory per account for now, not in Room): balance and payment repositories (Room cache per
  PRODUCTION_ARCHITECTURE), domain use cases for overall totals, friend list filters
  (All / Owe you / You owe / Settled), the "What it's for / Earlier" split, settle-up amount
  rules (default full balance, partial allowed, never more than owed), with unit tests.
- 3e (done 2026-12-15; also includes the Settle up sheet and All square with Undo) Friends v2: list with search, chips and balances; first open ("Splitting takes two",
  Share invite link, Find from contacts); friend detail for "You owe" and "Owes you" with the
  character header, Settle up / Add expense, Mark as paid, and the "…" menu (remove, block).
- 3f (done 2026-12-16) Payment notes in Activity with Confirm / Not received, and Home numbers (overall, you get
  back, you owe, settle up next). Contacts matching (opt-in setting, permission, match list).
- 3g (done 2026-12-16) Push notifications (Firebase Cloud Messaging, already in the Firebase
  project) for payment notes, then "Send a reminder" (one per friend per 24 hours, only when they
  owe you). Sent from the outbox through a Cloudflare Queue (`setry-dev-outbox`, with a DLQ) and a
  5-minute cron sweeper; the notification permission is asked when recording a payment or sending
  a reminder.

Needs your decision before its step:

- 3b (decided 2026-12-15): Open Exchange Rates, USD base, fetched once per UTC day on the
  hourly cron when the `OPEN_EXCHANGE_RATES_APP_ID` Worker secret is set.
- 3f: the contacts-matching privacy text and default (opt-in proposed above).
- 3g (decided 2026-12-16): Firebase Messaging dependency and Cloudflare Queues approved. FCM
  uses the existing Firebase service-account secrets.

### Phase 4 — Groups (backend + domain + UI) (done 2026-12-17)

Figma: ui v2 › 15 Groups, 16 New group, 17 Group expenses, 18 Group balances, and the group chip
on 10 Amount; ux v2 › 17 Back in the group. Status: approved 2026-12-17; done 2026-12-17 on branch `feature/groups` (migration 0008 applied
and the Worker deployed; checked on both devices).

Decided 2026-12-17 for Phase 4:

- Group balances are per pair and not simplified ("Ervin owes Adrienne · Groceries"). They use
  the same ledger as Friends: a friend's total includes group expenses, and a group shows only
  its own part. A group expense or payment carries its group; expenses outside groups stay as now.
- Members are added by an existing member from their own friends (the creator first). Members
  who are not friends with each other see each other's names inside the group and can share its
  expenses and record payments between them there. "Share invite link" reuses the friend invite
  link; joining a group by link is a later step.
- A member can leave only when their balance in the group is zero. The group is marked deleted
  when its last member leaves. Expenses stay uneditable after save.
- No due dates: a row shows "N people · updated …" or Settled.

Steps (one commit each, checked on both devices and with backend tests):

- 4a (done) Docs: these decisions in this plan and the instruction files. No code.
- 4b (done) Backend data: Postgres migration 0008 — `groups` (name, type Trip/Flat/Dinner/Gift/Other,
  creator, state), `group_members` (added by, joined, left), optional group on v2 expenses and
  payments (immutable), a `GROUP_MEMBER` participant source for members who are not friends,
  and activity types for being added to a group.
- 4c (done) Backend API: `GET/POST /v2/groups`, `GET /v2/groups/:id`, add members, leave; group
  expenses and group balances (yours and between others); group on `POST /v2/expenses` and
  `POST /v2/payments`; activity for members. API_CONTRACT.md updated; route tests.
- 4d (done) Android data and domain (`:domain:group`, `:data:group`) with the group balance rules as
  tested pure functions.
- 4e (done) Groups list (overall, balance or Settled per row, empty state) and New group (name, type
  tiles, pick friends).
- 4f (done; also Add people, Leave group and group notes in Activity) Group detail: header, "You get back / You owe" with Settle up, Expenses and Balances tabs.
- 4g (done) Add expense in a group: the group chip on Amount (last group preselected), members as the
  people, and back in the group after Save.

### Phase 5 — Activity and Profile (done 2026-12-17)

Figma: ui v2 › 24 Activity, 25 Activity filter, 27 Profile (from the avatar on Home). Status:
approved 2026-12-17; done 2026-12-17 on branch `feature/activity-profile` (migration 0009 applied
and the Worker deployed; checked on both devices). Friends' picked characters on Home, Friends,
Balances and Groups followed in Phase 6 (6g).

Decided 2026-12-17 for Phase 5:

- Category comes from the expense name through a fixed keyword list (Taxi → Transport,
  Dinner → Food, anything else → Other). It is a tested domain function, nothing new is stored,
  and older expenses get one too.
- The Receipt section of the filter waits for Phase 7, when receipts are recorded with PRO.
- The chosen character is saved on the server profile (migration 0009) so friends see it.
  People who have not chosen keep the character derived from their account.
- Appearance shows Light only; the dark theme and the PRO card wait for Phase 7. Help and
  feedback stays hidden until there is a support address.
- The Notifications switch is for this device: off removes its push token, on registers it
  again. Currency uses the existing default-currency setting.
- Filters run on the device over the notes already loaded; "Show N results" counts those.

Steps (one commit each, checked on both devices and with backend tests):

- 5a Docs: these decisions. No code.
- 5b Backend: Activity expense notes carry who paid, the viewer's share and the group name;
  migration 0009 adds the profile character, set through the profile API. API_CONTRACT.md
  updated; route tests.
- 5c Domain: category from name and the chip and filter rules (All / You paid / You owe /
  Settled; Today / Week / Month / Pick dates; who; category), with unit tests.
- 5d Activity screen: chips, notes grouped by day in cards, character avatars, amounts coloured
  by lent or owed, group names.
- 5e Filter activity sheet: When, Who, Category, Clear all and Show N results.
- 5f Profile: character, name and email, Change character, Notifications, Currency,
  Appearance, Privacy and security (blocked users, privacy, terms, delete account), Log out.

### Phase 6 — First run and sign-in (done 2026-12-17)

Figma: ui v2 › 01 Splash, 02–04 Onboarding, 05 Log in or sign up, 07 Pick your character,
08 Home first open. Status: approved 2026-12-17; done 2026-12-17 on branch `feature/first-run`
(no backend change). Checked on the emulator from a fresh install: splash, onboarding, Log in or
sign up, Google sign-in back to Home, first run shown once, Home first open, friends' picked
characters. Pick your character needs a Google account new to Split Pay and is still to be tried by hand.

Today the app opens straight on Home. Sign-in starts from a feature that needs it (Friends,
Activity, Profile) and then a setup screen asks for a display name, a username, an optional
Google photo and a terms checkbox. Phase 6 puts a first run in front of Home and replaces that
setup screen with Pick your character.

Decided 2026-12-17 for Phase 6:

- Sign-in stays optional. Onboarding Skip and a "Not now" on Log in or sign up both go to Home
  signed out, so anonymous expenses and passcode guest links keep working as today.
- The first run is shown once per install, to people who are signed out on first open. People
  already signed in when they update go straight to Home. The "seen" flag is kept on the device.
- Splash: Android draws its own launch screen (the app icon) and we add no new dependency for
  it. The Figma splash art is shown only while the app works out where to start, with no extra
  wait. It uses the Setry wordmark, not the "SPLIT PAY" placeholder in Figma.
- Log in or sign up shows Google only. The email field and "Send code" (screens 05, 06, 06b)
  stay out until the email-code task is approved separately, as AGENTS.md says.
- Terms: Figma replaces the checkbox with "By continuing you agree to the Terms of Service and
  Privacy Policy" under the buttons, both linked. Continuing with Google records the same
  acceptance (terms and privacy versions) on the server as the checkbox does today.
- Pick your character asks only for a character and your name (prefilled from Google). The
  username the server needs is suggested from the name, with a number added if it is taken, and
  can be changed later in Edit profile. The character is saved with the Phase 5 API.
- The Google photo is no longer offered at sign-up: v2 shows characters everywhere. Importing
  the photo stays available in Edit profile.
- Home first open follows Figma 08: "Start your first group" with Create a group, and Add a
  single expense.
- Friends' picked characters (left over from Phase 5) are shown on Home, Friends, Balances and
  Groups. The Worker already sends them; this is Android only.
- No backend change and no new production dependency are expected.

Steps (one commit each, checked on both devices):

- 6a Docs: these decisions. No code.
- 6b Domain and data: the first-run rules (who sees onboarding, where the app starts) and the
  username suggestion from a name, with unit tests; the "first run seen" flag on the device.
- 6c Splash and the three onboarding scenes (01–04): pager, dots, Next, Skip.
- 6d Log in or sign up (05): Continue with Google, Not now, the terms line and links.
- 6e Pick your character (07): character grid with the large waving character, your name,
  Start splitting; activates the account and saves the character, then opens Home. Replaces
  the old setup screen wherever sign-in leads to it.
- 6f Home first open (08).
- 6g Friends' characters on Home, Friends, Balances and Groups.

Email + 6-digit code sign-in and the wrong-code state (06, 06b) moved to Phase 6.1.

### Phase 6.1 — Welcome flow matches Figma, Split Pay name, email-code sign-in

Figma: ui v2 › 01–08. Status: approved 2026-12-17, in delivery on branch
`feature/welcome-fidelity`. Found by walking the Welcome flow on a Samsung Galaxy A17 next to the
Figma PNGs.

Decided 2026-12-17 (these replace the Phase 6 decisions they contradict):

- The app is called **Split Pay** everywhere people see it: app name, screens, share text, the
  guest web page and the docs. The Android package, applicationId (`com.dps.setry`), modules,
  `Setry*` code names, Firebase projects and the `setry.app` domain stay as they are.
- The splash and every logo use the Figma "SPLIT PAY" wordmark, at Figma size (88% of the width,
  34 dp under the status bar).
- The "EU" launcher icon is replaced by the Split Pay icon from Figma. Android's own launch
  screen is brand green (window splash attributes on Android 12+, window background on 10–11),
  with no new dependency.
- The branded splash stays until the first screen is in place: Home is never seen before
  onboarding, and Home does not greet a signed-in person as "Hi there" while the account loads.
- Onboarding Skip goes to Log in or sign up, as in Figma. "Not now" stays on Log in or sign up
  and goes to Home signed out, so sign-in stays optional.
- Log in or sign up follows Figma 05: art filling the top, white card, light status bar icons,
  the email field with Send code, "or", and Continue with Google as the grey secondary button,
  then "Not now".
- Email-code sign-in comes into scope. The Worker creates a 6-digit code, stores only its hash
  with a 10-minute expiry and at most 5 tries, limits sends per email and per IP, and sends it
  with **Resend** over its HTTP API (no SDK). A correct code returns a Firebase custom token,
  signed in the Worker with a service-account key kept as a Worker secret (WebCrypto, no new
  dependency); the app signs in to Firebase with it, so every v2 route keeps using Firebase ID
  tokens. New people then see Pick your character, as with Google.
- Pick your character follows Figma 07 spacing and art size.

Steps (one commit each, checked on the Samsung):

- 6.1a (done 2026-12-17) Docs: these decisions; AGENTS.md scope update. No code.
- 6.1b (done 2026-12-17) Startup: splash wordmark size, splash kept until the first screen is in place, green
  launch screen.
- 6.1c (done 2026-12-17) Split Pay launcher icon from Figma.
- 6.1d (done 2026-12-17) Onboarding (02–04): white card, Figma spacing, art cropped from the top, Skip to Log in.
- 6.1e (done 2026-12-17) Log in or sign up (05) restyle with Google and Not now (email field arrives in 6.1h).
- 6.1f (done 2026-12-17) Pick your character (07) spacing and art size.
- 6.1g (done 2026-12-17) Rename to Split Pay in app text, share text, guest web page and docs.
- 6.1h (built 2026-12-17; off until there is a sending domain) Backend: email-code start and verify routes, Resend sender, custom token, tests.
- 6.1i (built 2026-12-17; hidden by EMAIL_SIGN_IN_ENABLED until 6.1h is on) Android: email field on 05, Check your email (06) and wrong code (06b), sign-in with the
  custom token.

Needs from the owner before 6.1h can be deployed (see `API_CONTRACT.md`, Email-code sign-in):

- A Resend account with a verified sending domain, and `EMAIL_CODE_FROM` set to a sender on it.
- Worker secrets `RESEND_API_KEY` and `EMAIL_CODE_KEY` (a long random string).
- The Firebase Authentication Admin role for the service account already used for push.
- Migration `0010_email_sign_in_codes.sql` applied, then `EMAIL_SIGN_IN_ENABLED = "true"`.

### Phase 7 — PRO

Decided 2026-12-18:

- **Model:** freemium. Everything core stays free and unlimited: expenses, friends, groups,
  Settle up, reminders, guest links, typing the items. No caps on daily use.
- **PRO unlocks:** receipt scan, unlimited Describe it, and the dark theme. Free users get
  5 Describe it uses a month (UTC calendar month); scan is PRO only. Both cost OpenAI money,
  so the Worker decides, never the app.
- **PRO screen (Figma 26):** benefits are "Scan receipts and split by item", "Unlimited
  friends and groups", "Dark theme", and "Unlimited scans and Describe it" in place of
  Figma's "No ads" (the app shows no ads). Friends and groups are already unlimited for
  everyone; the line stays as Figma has it.
- **Plans:** Monthly about $3.99 and Yearly about $29.99 with a 7-day free trial, plus a Trip
  pass about $4.99 for 30 days for the buyer, not renewing. No Weekly plan. Prices come
  from Google Play at runtime, never from app code.
- **Billing:** RevenueCat on top of Google Play Billing, as in `PRODUCTION_ARCHITECTURE.md`.
  RevenueCat's SDK is a new production dependency, approved with this plan. The Worker keeps
  an entitlement mirror in Postgres from RevenueCat webhooks and answers who is PRO.
- **Old app versions:** the anonymous v1 AI routes (`/v1/receipts/parse`,
  `/v1/expenses/interpret`) are only reached by app versions before Redesign v2. They stay as
  they are in 7a; turning them off is a separate decision before PRO goes on sale.

Steps (one commit each, checked on the Samsung):

- 7a (done 2026-12-18, `PRO_GATING_ENABLED` off) Backend: `entitlements` table, `ai_usage` monthly counters, `GET /v2/entitlements`,
  PRO check on `/v2/receipts/parse`, free allowance on `/v2/ai/jobs` with an atomic
  increment, clear 402-style errors; a dev-only script to grant or remove PRO by hand. Tests.
- 7b (done 2026-12-18) Android domain and data (`:domain:entitlement`, `:data:entitlement`): entitlement model and repository (`GET /v2/entitlements`),
  cached for display only; tests.
- 7c (done 2026-12-18) PRO screen (Figma 26, `:feature:subscription`, purchases behind `:core:billing`) with the plan cards; "Get PRO" says PRO isn't on sale yet until
  7e. Opened from the PRO card on Profile (Figma 27); the other entries come with 7d.
- 7d (done 2026-12-18) Gating in the app, with the PRO pill on Scan receipt and uses left on Describe it: free users tapping Scan receipt see the PRO screen; Describe it shows
  uses left and opens PRO at zero. "Type the items" stays free.
- 7e (code done 2026-12-18) Purchases: `RevenueCatProStore` in `:core:billing:impl` (RevenueCat
  11.10.1, logged in with the account id), the Worker's `/v2/webhooks/revenuecat` with its Bearer
  secret, restore purchases, the trial from Play's free phase. Selling starts once the owner's
  setup below is done; builds without a RevenueCat key keep "PRO isn't on sale yet".
- 7f (done 2026-12-18) Dark theme: `SetryDarkColorScheme` in the design system (Figma has light
  values only, so the dark values keep each token's role; `textOnAccent` for text on the PRO
  yellow), applied app-wide with matching system bar icons. Profile > Appearance offers Light
  and Dark; Dark opens the PRO screen without PRO, and the app turns light again if PRO ends.

Owner setup for 7e (none of it is in the repository):

1. Play Console: subscriptions `pro_yearly` (7-day free trial) and `pro_monthly`, and the
   one-time product `pro_trip_pass` (consumable).
2. RevenueCat: a project with the Play app and its service-account credentials; entitlement
   `pro` with the two subscriptions attached; a current offering with Annual and Monthly packages
   and a custom package for `pro_trip_pass`.
3. RevenueCat webhook to `https://<worker>/v2/webhooks/revenuecat` with the Authorization header
   `Bearer <secret>`, and the same secret on the Worker: `npx wrangler secret put
   REVENUECAT_WEBHOOK_SECRET`.
4. The public Android SDK key in `~/.gradle/gradle.properties` as
   `SETRY_DEV_REVENUECAT_API_KEY` (and the staging and prod ones later).
5. Apply migrations 0011 and 0012, deploy the Worker, then turn on `PRO_GATING_ENABLED`.
   Purchases are tested with Play license testers on an internal-testing build.

## Figma references

- All 29 `ui v2` screens are exported at 2x in `docs/design/figma/ui-v2/` (`NN_screen_name.png`),
  with section overviews in `docs/design/figma/ui-v2/sections/`.
- The frames are drawn on an iPhone canvas (9:41 status bar, home indicator). On Android use
  the system status and navigation bars with edge-to-edge insets instead of drawing them.
- About 15 Figma MCP calls remain this month. Use them only for exact measurements on dense
  screens (`get_design_context`), never to re-read what the PNGs already show.

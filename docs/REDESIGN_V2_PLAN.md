# Redesign v2 plan (draft for approval)

Source: Figma SPLIT PAY, pages `ux v2` (flows, `docs/design/figma/ux-v2-structure.xml`),
`ui v2` (29 screens, `ui-v2-structure.xml`), and `design system` (`tokens.md`).

Status: **draft**. Nothing below is implemented. Each phase is its own set of small tasks and
needs approval before it starts.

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
- **Sign-in:** v2 screens with Google first. Email + 6-digit code is a separate later task
  (new backend auth path).
- **Scope:** Groups, balances across expenses with Settle up (recorded payments, no money
  moves), notifications, contacts import, and PRO all come into scope.

Before Phase 0 starts, `AGENTS.md` and `MVP_SCOPE.md` move these from out of scope to in
scope: Groups, multi-expense settlement, notifications, contacts import, and PRO. In-app
payments and payment reminders stay out of scope.

## Phases

Each phase ships on its own branch, keeps the app working, and keeps calculation rules
(integer minor units, deterministic rounding, stable participant order) with domain tests.

### Phase 0 — Design system foundation (no product change)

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

### Phase 2 — Add expense v2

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
- 2e (done 2026-12-15) Saved screen with "Share with someone not on Setry" (link + passcode);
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

### Phase 3 — Balances and Settle up (backend + domain)

- Domain: balances across expenses per friend and per group, with tests.
- Backend: balance queries; payment records (method: cash, bank transfer); undo.
- Friends v2: first open (invite link, contacts), list with All / Owe you / You owe / Settled
  chips, friend detail with You owe / Owes you states.
- Settle up: amount prefilled, method, Record payment; All square celebration with Undo.
- Notifications: the friend gets a note to confirm a recorded payment (push setup is its own
  task). Contacts import for "Find from contacts".

### Phase 4 — Groups (backend + domain + UI)

- Postgres schema and v2 endpoints for groups, membership, group expenses.
- Groups list with your balance per row; New group (name, type, members); group Expenses and
  Balances tabs; Settle up from a group.

### Phase 5 — Activity and Profile

- Activity chips (All, You paid, Settled) and filter sheet (when, who, category).
- Profile: character, currency, notifications, appearance, PRO entry.

### Phase 6 — First run and sign-in

- Splash, three onboarding scenes with Skip, log in or sign up with Google, pick your
  character, first-open Home.
- Later task: email + 6-digit code sign-in and the wrong-code state (new backend auth path;
  today only Google via Firebase).

### Phase 7 — PRO

- PRO screen and gating of receipt scan. Billing is a separate decision.

## Figma references

- All 29 `ui v2` screens are exported at 2x in `docs/design/figma/ui-v2/` (`NN_screen_name.png`),
  with section overviews in `docs/design/figma/ui-v2/sections/`.
- The frames are drawn on an iPhone canvas (9:41 status bar, home indicator). On Android use
  the system status and navigation bars with edge-to-edge insets instead of drawing them.
- About 15 Figma MCP calls remain this month. Use them only for exact measurements on dense
  screens (`get_design_context`), never to re-read what the PNGs already show.

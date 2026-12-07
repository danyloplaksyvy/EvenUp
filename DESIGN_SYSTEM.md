# Setry Design System

## Purpose

This file defines the normalized implementation design system for Setry.

The generated Stitch output under `docs/design/stitch/` is a visual reference. This file is the implementation contract that should guide native Android Compose components.

## Visual direction

Setry should feel like a premium, minimal fintech product.

Use:

- White background
- Near-black text
- Black primary actions
- Light gray cards and inputs
- Subtle borders
- Rounded cards and bottom sheets
- Green only for success states
- Red only for errors
- Amber only for warnings
- Minimal purple only as an optional tiny brand accent

Avoid:

- Heavy purple surfaces
- Overly colorful UI
- Dense tables
- Skeuomorphic receipt styling
- Payment-provider UI
- Gamified social feeds, group imagery, or decorative friend-network visuals

## Design references

Primary design reference:

```text
docs/design/STITCH_REFERENCE.md
docs/design/stitch/
```

Original references:

```text
docs/design/original_refs/functionality_flow_reference.png
docs/design/original_refs/premium_ui_reference.png
```

The Stitch HTML files are not production code. Translate them into native Compose.

## Design tokens

### Color roles

Use semantic tokens. Do not hardcode raw colors inside feature screens.

Recommended token names:

```kotlin
SetryColors.background
SetryColors.surface
SetryColors.surfaceElevated
SetryColors.primary
SetryColors.onPrimary
SetryColors.textPrimary
SetryColors.textSecondary
SetryColors.textTertiary
SetryColors.border
SetryColors.divider
SetryColors.success
SetryColors.successContainer
SetryColors.error
SetryColors.errorContainer
SetryColors.warning
SetryColors.warningContainer
SetryColors.avatarPalette
```

Suggested visual values:

```text
background: #FFFFFF
surface: #F7F7F5
surfaceElevated: #FFFFFF
primary: #111111
onPrimary: #FFFFFF
textPrimary: #111111
textSecondary: #666666
textTertiary: #999999
border: #E6E6E2
divider: #EEEEEA
success: #1F7A4D
successContainer: #EAF7EF
error: #B42318
errorContainer: #FDECEC
warning: #A15C07
warningContainer: #FFF4E5
```

These values may be adjusted during implementation, but feature screens must use token names rather than raw colors.

### Typography roles

Recommended roles:

```text
DisplayLargeTotal
ScreenTitle
SectionTitle
CardTitle
Body
BodyStrong
BodySmall
Caption
Button
MoneyValue
ReceiptItemName
ReceiptItemMeta
```

Priorities:

- Large totals must be easy to read.
- Settlement rows must be scan-friendly.
- Receipt rows should be compact but readable.
- Labels should use secondary text color.
- Four-letter passcodes should use clear, spaced, high-legibility text.

### Shape roles

Recommended shapes:

```text
ScreenCard: 24dp
Input: 16dp
Button: 16dp to 999dp depending on component
BottomSheet: 28dp top corners
Avatar: circle
Chip: 999dp
```

### Spacing roles

Use consistent spacing tokens:

```text
space4 = 4dp
space8 = 8dp
space12 = 12dp
space16 = 16dp
space20 = 20dp
space24 = 24dp
space32 = 32dp
space40 = 40dp
```

## Core components

Build reusable components in `:core:designsystem` before implementing feature-specific UI.

Required P0 components:

- `SetryTheme`
- `SetryPrimaryButton`
- `SetrySecondaryButton`
- `SetryTextButton`
- `SetryIconButton`
- `SetryTextField`
- `SetryMoneyField`
- `SetryComposerField`
- `SetryCard`
- `SetryTopBar`
- `SetryBottomActionBar`
- `SetryBottomSheet`
- `SetryParticipantAvatar`
- `SetryParticipantChip`
- `SetryReceiptItemRow`
- `SetrySettlementRow`

## Authentication and Account

Authentication is contextual, not an onboarding wall. New Expense remains the app entry point,
and manual creation and sharing stay available without sign-in.

### Contextual Google sign-in

- Use a pinned **Sign in** top bar with back navigation.
- Lead with the protected capability: organizing a description, continuing an AI
  clarification, or scanning a receipt.
- Use the standard-color Google `G` and the label **Continue with Google** in a light outlined
  button. Google brand colors are the only approved feature-local color exception.
- Keep the privacy statement visible: **Google verifies your sign-in. Setry does not send
  your expense details to Google.**
- Show progress inline, disable all duplicate actions while busy, and announce progress
  politely and errors assertively.
- Back, system back, and **Cancel** have identical behavior: cancel the pending protected
  action, preserve the expense draft, and return to its origin.
- A cancelled account chooser is neutral and leaves the contextual screen available.

### Profile and Friends

- Use a pinned **Profile** top bar and a single-column, scrollable hierarchy. Open it from the
  avatar on the Add or Friends root and return to the root that opened it.
- Before activation, the identity card shows the live Google-backed Firebase display name,
  optional email, and photo. Use **Google account** and a deterministic initial when absent.
- A Google-signed-in user sees **Set up Setry profile**; AI and receipt access remain enabled
  without taking this action.
- Profile setup uses one focused form: editable display name, exact username, optional
  **Use my Google photo**, explicit Terms/Privacy acceptance, and one Create action.
- A ready profile shows display name and `@username`; editing uses optimistic conflict recovery.
- Deletion uses a separate screen, typed `DELETE`, recent Google authentication, and clear
  14-day recovery copy.
- The Google photo is presentation-only. Disable Coil memory and disk caching.
- A ready Profile contains only public avatar/name/username, their visibility explanation, edit
  and photo controls, Blocked users, Terms, Privacy, Sign out, and Delete account. Do not duplicate
  Friends or Requests navigation in Profile and do not show implementation-status rows.
- Place the secondary **Sign out** action after the identity privacy explanation. Always show
  a confirmation dialog before signing out.
- Signed-out Account explains that manual creation and sharing remain available and offers
  the same branded Google button. Successful sign-in updates the screen in place.

- Friends follows Telegram-like information density without imitating Telegram branding: compact
  avatar rows, subtle dividers, immediate search feedback, restrained surfaces, and direct actions.
  Keep Setry's black/white palette, typography, shapes, semantic state colors, and TalkBack rules.
- The root shell is `Friends · Add · Activity`. Friends and Activity use tab semantics. Center Add
  uses button semantics, has no selected state, and opens a full-screen transient expense flow.
  Hide the bar for the complete expense flow and other focused sub-destinations.

### Accessibility and privacy

- All copy comes from string resources.
- Names and emails wrap naturally and must not clip at large font scales.
- Merge each feature label and status into one TalkBack announcement.
- Give the top-bar navigation action and Google photo meaningful semantics; keep decorative
  Google branding silent.
- Never persist, log, analyze, or screenshot the live email or external Google photo URL.
  Profile activation sends only user-confirmed name/username, legal versions, and consent;
  the Worker obtains the photo claim from the verified token.
- `SetrySummaryCard`
- `SetryValidationMessage`
- `SetryLoadingState`
- `SetryErrorState`
- `SetrySuccessState`

## Screen-level patterns

### Primary screen layout

Use this general structure:

```text
Top area:
- optional back affordance
- title
- short helper text

Content:
- cards/lists/forms
- immediate validation where needed

Bottom action:
- fixed or sticky primary CTA
- optional secondary action
```

### Bottom action bars

Use bottom CTAs for forward progress:

- Continue
- Save expense
- Share link
- Add another expense

Buttons should be large, high contrast, and easy to tap.

### Cards

Use cards for:

- Receipt summary
- Participant groups
- Fee allocation
- Settlement summary
- Share link
- Guest passcode

Cards should have light surface color, rounded corners, and subtle border/shadow.

### Bottom sheets

Use bottom sheets for:

- Item edit
- Complex item split configuration
- Custom fee allocation if needed

Bottom sheets should include:

- Clear title
- Item/fee summary
- Inputs
- Validation message
- Save CTA

## Screen references and requirements

### New Expense

Reference:

```text
docs/design/stitch/new_expense/
```

Use:

- Premium hero layout
- Multiline AI expense composer as the primary action
- Pure white composer container with a subtle idle outline, 2dp black focus outline, four-line writing area, footer utilities, and a solid-black circular send action
- Clear send, recording, stop, cancel, processing, retry, clarification, error, and offline states
- A small editable `Defaults: name · currency` action below the composer
- Receipt scan and manual entry as visible fallback actions below the composer
- Keep the original description visible while showing a separate clarification answer composer
- Show processing as a blocking root overlay that does not resize the underlying content
- Do not show example chips or the “Secure & private” card
- Do not show history, groups, contacts, or unrelated social UI on New Expense; Friends has its
  own focused surfaces defined by `PRD_FRIENDS.md`

### AI extracted details

Use a full-screen, button-first review hub for title, date, currency, total, pricing mode, payer, participants, items, fees/discounts, and split intent. Match Manual Entry and Receipt Review with a pinned top bar, section cards, tappable rows with chevrons, and a sticky contextual CTA. All values are edited in typed bottom sheets; Apply commits local sheet state and dismissal discards it. Do not place an extracted-details card inline on New Expense.

### Review Expense

AI-created expenses expand the existing Review screen rather than introducing another final-preview visual language. Show editable sections for the original description, expense facts, payer/participants, item or total-only allocation, fees/discounts, and per-person settlement. Derived/defaulted title, date, and currency appear normally and remain editable. Reserve amber review treatment for actionable ambiguity or inconsistency and use section-level user-facing notices, never internal field paths.

### Receipt Scan

Reference:

```text
docs/design/stitch/receipt_scan/
```

Known export issue:

- `screen.png` may be invalid. Use `code.html`, this design system, and original references if needed.

Use:

- Camera/gallery options
- Loading state
- Error state
- Manual fallback

### Receipt Review and Manual Entry

References:

```text
docs/design/stitch/receipt_review/
docs/design/stitch/manual_entry/
```

Use:

- Receipt-like card structure
- Editable item rows
- Fees section
- Total summary
- Continue CTA

### Choose People

Reference:

```text
docs/design/stitch/choose_people/
```

Use:

- Participant name input
- Avatar chips/cards
- Saved suggestions
- Delete affordance
- Payer selector

### Assign Items

Reference:

```text
docs/design/stitch/assign_items/
```

Use:

- Participant selector row
- Tap-person-then-tap-item behavior
- Assignment progress card
- Receipt item states
- Continue disabled until all assigned

### Item Split Bottom Sheet

Reference:

```text
docs/design/stitch/item_split/
```

Use:

- Segmented mode selector: Units, Shared, Custom, Percent
- Steppers for units
- Amount inputs for custom
- Percentage inputs for percent mode
- Remaining quantity/amount validation

### Fees Allocation

Reference:

```text
docs/design/stitch/fees_allocation/
```

Use:

- Fee cards
- Equal/proportional/custom mode selection
- Participant previews
- Default equal allocation

### Review Expense

Reference:

```text
docs/design/stitch/review_expense/
```

Use:

- Large settlement summary
- Payer and total
- Expandable calculation details
- Save CTA
- No payment button

### Expense Saved / Share

Reference:

```text
docs/design/stitch/expense_saved/
```

Use:

- Success state
- Share link card
- Four-letter passcode card or row near the share link
- Share link CTA
- Copy link CTA if available
- Share message CTA that includes both the link and passcode
- Add another expense CTA

Keep the link and passcode visually separate. The share-sheet text may include both values in one message.

### Guest Web View

Reference:

```text
docs/design/stitch/guest_view_web/
```

Use for backend-rendered guest page.

Guest page states:

- Passcode gate for new protected shares.
- Legacy direct page for no-passcode rows.
- Remembered-access page after a successful passcode entry.
- Safe missing-link, wrong-passcode, and rate-limited states.

Guest page content:

- Person-level participant list is the primary interaction.
- Participant rows expand to show item shares, fee shares, discount credits, paid amount, total share, and settlement result.
- Full participant names are shown, not initials-only labels.
- Item and fee rows include split/allocation method labels when available.
- Payer's own share is shown separately from money others owe the payer.
- Keep the page read-only and avoid payment affordances.

### Validation States

Reference:

```text
docs/design/stitch/validation_states/
```

Use for:

- Empty participant state
- Unassigned item warning
- Invalid custom split warning
- Receipt parse error
- Save error with retry
- No internet error
- Loading while saving

## Interaction rules

- Primary action should be obvious and reachable.
- Each screen should have one dominant task.
- Validation should be inline and immediate where possible.
- Complex split editing belongs in bottom sheets.
- Users must always understand what remains incomplete.
- Avoid dialogs unless confirmation is truly required.

## Accessibility basics

For MVP:

- Use sufficient contrast.
- Buttons and rows must have accessible tap targets.
- Important icons require content descriptions.
- Do not rely on color alone for errors or selection.
- Support dynamic text reasonably where practical.

## Friends, Activity, and app-shell measurements

Friends uses a compact, Telegram-like list hierarchy expressed through Setry components rather
than Material defaults:

- `SetryNavigationBar` is a flush white surface with a one-pixel semantic divider, 64 dp content
  height, and the system navigation inset below it.
- Each of the three targets owns one third of the width and the complete 64 dp target. A selected
  Friends or Activity tab uses a two-dp by 32-dp black top indicator, filled icon, and black label;
  unselected items use outlined icons and secondary text.
- The Friends item may show only the cached exact incoming-request count. Its TalkBack label must
  include the count without exposing account data.
- Activity may show only its cached exact unread count. Add is announced as a button, never a tab.
- `SetrySearchField` has a 48 dp minimum height, tonal background, leading search icon, cancellable
  progress, and a 48 dp clear target.
- Friends and request identity rows use 48 dp avatars, 8 dp vertical padding, subtle inset
  dividers, and no enclosing card. Profile identity may use a 72 dp avatar.
- Requests, Invite, and friend rows are list actions. Cards are reserved for a link or another
  value that needs a distinct boundary.
- Social errors use slim inline banners. Successful mutations use a Snackbar and a polite
  accessibility announcement.

Activity uses a compact monochrome timeline grouped by date. Preserve rows during refresh and show
only inline progress or a pull-refresh affordance when cached content exists. Actor avatars use the
private Setry copy. Expense detail is read-only and visually separates saved items, fees,
discounts, paid totals, shares, and settlements without editable controls.

At large font scales rows may grow beyond these minimums. Never constrain text to preserve a
fixed visual height, and keep every action at least 48 dp touch size.

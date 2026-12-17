# Split Pay Design System

## Source of truth

The Figma file **SPLIT PAY** is the design source of truth:

- File key: `3PRXWpVbe3JStiSAfcODyc`
- `design system` page (`2001:7256`): foundations, controls, rows and cards, navigation and
  surfaces, icons, cast and illustrations.
- `ui v2` page: screen designs.
- `ux v2` page: flows and screen states.

The pages `ux`, `ui`, `app flow`, and `dump` are outdated and must not be used.

Snapshots pulled from Figma live in `docs/design/figma/`:

- `tokens.md`: every token value (colors, typography, spacing, radius, elevation).
- `design-system-structure.xml`: component and frame map of the `design system` page.
- `ui-v2/`: every `ui v2` screen as a 2x PNG (`NN_screen_name.png`), plus section overviews.
- `ui-v2-structure.xml`, `ux-v2-structure.xml`: layer maps of the `ui v2` and `ux v2` pages.

When the Figma file and these snapshots disagree, Figma wins; refresh the snapshot.
Figma reference code is never production code. Implement native Jetpack Compose components in
`:core:designsystem` and use them from feature screens.

## Visual direction

A friendly, warm fintech product: near-white canvas, white surfaces, deep-green text, a green
brand, soft tints, and a cast of mascot characters for empty states, onboarding, and celebration.

- Green is the brand and primary-action color, not only a success color.
- Money direction is semantic: `status-owed` (green) when others owe you, `status-owe` (orange)
  when you owe, `status-danger` (red) for errors and destructive actions.
- Character tints and stage colors are for avatars, illustrations, and onboarding only. Never use
  them to signal state.
- Feature screens never hardcode colors, sizes, or font values. Use design system tokens.

## Tokens

Exact values: `docs/design/figma/tokens.md`. Kotlin token names mirror the Figma names in
camelCase (for example `bg-brand-soft` → `bgBrandSoft`, `Heading/M` → `headingM`).

### Color roles

| Group | Tokens |
|---|---|
| Background | `bg-canvas`, `bg-surface`, `bg-subtle`, `bg-brand`, `bg-brand-soft`, `bg-inverse` |
| Text | `text-primary`, `text-secondary`, `text-disabled`, `text-inverse`, `text-link` |
| Action | `action-primary`, `action-primary-pressed`, `action-secondary`, `action-disabled` |
| Border | `border-subtle`, `border-strong`, `border-focus` |
| Status | `status-owed(-bg)`, `status-owe(-bg)`, `status-danger(-bg)`, `status-pro` |
| Character tints | `tint-blue`, `tint-pink`, `tint-red`, `tint-yellow`, `tint-sky`, `tint-orange`, `tint-green`, `tint-purple` |
| Onboarding stages | `stage-yellow`, `stage-blue`, `stage-pink` |

The design defines a light theme only.

### Typography

Two bundled font families (Google Fonts, SIL OFL; licenses in `core/designsystem/api/src/main/assets/licenses/`): **Rubik** (display: titles, headings, amounts, button labels) and
**Lato** (body, captions, tab labels). Bundle the font files under `res/font`; do not use
downloadable fonts.

Styles: `Display/Amount`, `Display/Title`, `Heading/L`, `Heading/M`, `Heading/S`, `Amount/M`,
`Body/L`, `Body/L Strong`, `Body/M`, `Body/M Strong`, `Caption/Regular`, `Caption/Strong`,
`Label/Button`, `Label/Button S`, `Label/Tab`.

Use `Display/Amount` and `Amount/M` for money. Use `sp` for font sizes so text scales.

### Spacing, radius, elevation

- Spacing: 4, 8, 16, 20, 24, 32, 40, 48 dp.
- Radius: `sm` 12, `md` 16, `lg` 24, `xl` 32, `full`.
- Elevation: `Card`, `Float`, `Sheet` shadows tinted with `text-primary`.

## Components

Build each component in `:core:designsystem` before using it in a feature. Match the variants
and states defined in Figma (`Style`, `Size`, `State` properties).

| Figma frame | Components |
|---|---|
| Controls | Button (Primary, Secondary, Inverse, Text; sizes; Default, Pressed, Disabled), Icon button, Checkbox, Radio, Switch, Chip, Action chip, Segment, Segmented control, Status pill, Category tile, Input, Icon field, Amount display, Code cell, Search |
| Rows and cards | Person row, Expense row, Avatar stack, Activity row, Setting row, Group card, Group row, Plan card |
| Navigation and surfaces | Status bar, Nav bar, Tab bar (with count badges), Keypad, Sheet header, Toast, Section header, Empty state |
| Icons | 42 icons, shipped as vector drawables |
| Cast and illustrations | 8 characters (Boo, Puff, Rosie, Nova, Tri, Lovey, Clover, Gum) in Wave and Cheer poses, character avatars in S/M/L, scenes, logo |

Code lives in `:core:designsystem:api`: `SetryControls.kt` (controls, keypad), `SetryRows.kt`
(rows and cards), `SetrySurfaces.kt` (nav bar, tab bar, sheet header, toast, section header),
`SetryAssets.kt` (`SetryIcon`, `SetryCharacter`, `SetryLogo`, `SetryScene`) and `SetryShadow.kt`.
`SetryEntryControls.kt` holds the Add expense entry controls from `ui v2` › 10: action chip
(icon chips such as Scan receipt, the date, and the currency picker), the label-less icon
field, the auto-shrinking amount display, and `SetryDatePickerDialog` (Material date picker in
Split Pay colors; later days can be blocked).
`SetrySplitComponents.kt` holds the Split screen pieces from `ui v2` › 11–14: payer card, the
editable share field for amounts and percents, the item row with its + assign button, and the
per-person total under the Items split. `SetryIconSize` gives the S (20 dp) and M (24 dp) icon sizes.
`SetryScanComponents.kt` holds the scan viewfinder corners and the shutter button (`ui v2` › 13).
`SetryCountBadge` has no Figma component yet; it uses `status-danger` with inverse text.
Screens with a brand-colored top call `SetryLightStatusBarIcons()`.
`SetryDesignSystemGallery` shows every component; in debug builds open it with
`adb shell am start -n com.dps.setry.dev/com.dps.setry.debug.DesignSystemGalleryActivity`.

Icons and illustrations are exported from Figma as assets (SVG → vector drawable for icons;
SVG or WebP for illustrations). Never redraw them in code.

## Behavior rules

These rules are product behavior and apply regardless of visual design.

### Screens and interaction

- Each screen has one dominant task and an obvious, reachable primary action.
- Validation is inline and immediate; users always understand what remains incomplete.
- Complex item split and fee configuration use bottom sheets.
- Avoid dialogs unless a confirmation is truly required (for example sign-out or discarding a
  draft).
- No UI that moves money. Settle up only records a cash or bank payment made outside Split Pay,
  and says so.
- Reminders are a push notification the user sends on purpose; never automatic.

### Saved and share

- Show the four-letter guest passcode near the share link, visually separate from it.
- The share message includes the link and the passcode as separate values.

### Guest web view

- Read-only and passcode-gated for new shares; legacy no-passcode rows open directly.
- Safe states for a missing link, wrong passcode, and rate limiting.
- Person-first: expanding a participant shows item shares, fee shares, discount credits, paid
  amount, total share, and settlement result, with full names and split/allocation method
  labels.
- The payer's own share is shown separately from money others owe the payer.

### Authentication and account

- Sign-in is contextual, not an onboarding wall. Manual creation and sharing work without
  sign-in.
- Google sign-in uses the standard Google `G` and **Continue with Google**. Google brand colors
  are the only approved feature-local color exception.
- Keep the privacy statement visible: Google verifies the sign-in and Split Pay does not send expense
  details to Google.
- Back, system back, and Cancel on a contextual sign-in all cancel the protected action, keep
  the draft, and return to its origin.
- Sign-out always asks for confirmation. Account deletion uses a separate screen, typed
  `DELETE`, recent Google authentication, and clear 14-day recovery copy.
- The Google photo is presentation-only; disable Coil memory and disk caching for it.

### Accessibility and privacy

- All copy comes from string resources.
- Every action has at least a 48 dp touch target. At large font scales rows grow; never clip text
  to keep a fixed height.
- Important icons have content descriptions; decorative illustrations and characters are silent.
- Do not rely on color alone for errors, selection, or money direction.
- Merge a row's label and status into one TalkBack announcement.
- Never persist, log, analyze, or screenshot the live email or external Google photo URL.

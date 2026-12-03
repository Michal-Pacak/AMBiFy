# ✨ Luxury Theme

> Version: **1.0**
>
> Status: **Approved** (2026-10-27)

---

← **[Back to README](../README.md)**

---

## Purpose

The one look of **AMBiFy**: graphite surfaces and metallic gold, the same on every phone. Every new screen follows it; a change to it is approved by the owner first (mock-ups on the design canvas, then the test app).

The code lives in `app/.../ui/theme/`: colors in `Color.kt` (`Luxury`), the card in `LuxuryCard.kt`, the Material color scheme in `Theme.kt`.

---

## Rules

- **Dark only.** No light variant and no colors taken from the phone's wallpaper (Android dynamic color is off).
- **Gold, not copper.** Pure metallic gold without brown or red; brown shades (e.g. `#C9A85B`, `#8A6A2B`) were rejected.
- **Cards** (`LuxuryCard`): graphite vertical gradient, 1 dp gold gradient border, 20 dp corners and a shadow under them, so they stand out of the background.
- **Card titles** (`LuxurySectionTitle`): small gold capitals with wide letter spacing, e.g. "BASIC · W CENIE".
- **Rows** in a card are separated by a thin gold line (`LuxuryDivider`).
- **Popups** look like cards with a brighter border (`PopupBorderBrush`) and a stronger shadow.
- **Switches**: gold track with a dark thumb when on.
- **Secondary buttons** ("Kup"): gold outline, faint gold fill, gold text.
- **Floating cards** (a rigid raft on water): a card is not a button. Touched anywhere outside its controls, it tips up to 5° towards the finger (the far side rises) and sinks slightly; the edge on that side touches the water and two gold rings, 0.9 s apart, spread lazily from that edge **on the water under the cards** (`ui/theme/Water.kt`, drawn behind all content — never on the card): about 27 dp/s to 120 dp, thinning and fading over 4.5 s. Let go, the raft rocks to and fro with a shrinking swing (~1.1 s per swing) before it settles: each time an edge dips it sends new, fainter rings, and each time it passes level the two edges across the swing send one much weaker ring each (a fifth of the last dip). The splash points are on the real (tilted, rounded) outline. A touch on a control inside (button, switch, link, clickable row) does only what the control does — no rocking, no rings; a card that opens something has a round gold `LuxuryOpenButton`. Screens are transparent so the water shows between cards. Scrolling cancels the effect. Off in Ustawienia → Aplikacja → "Animacje kart" (per phone) and when Android's animations are off.
- **"Dalej" is always the gold circle with an arrow**: `LuxuryOpenButton` (44 dp) on a card that opens a section, `LuxuryOpenMark` (36 dp) at the end of a row that opens a screen, a popup or a choice (the whole row answers the touch). Never a bare "›" or a "Zmień" text instead.
- **Avatars** (`ui/components/PersonAvatar.kt`, the only place that draws a person): initials of the first and last word of the name on the person's color, thin gold rim. Same initials in one community → a different shape, in the order circle, square, triangle, star, hexagon, diamond. Shape and color are handed out once per community by the server and never change when others join.

---

## Colors

| Name | Value | Use |
|------|-------|-----|
| Background | `#121214` | Screen background |
| CardTop → CardBottom | `#232327` → `#19191C` | Card gradient |
| PopupTop | `#2A2A2F` | Popup and dialog surface |
| Text | `#F1ECE0` | Main text |
| TextMuted | `#A9A9B1` | Secondary text |
| Disabled | `#85858D` | Greyed-out items (e.g. an extra of a switched-off module) |
| GoldBase | `#D4AF37` | Classic metallic gold |
| GoldLight | `#F7E08A` | Highlight: start of borders, top of gold fills |
| GoldHighlight | `#FFF1B8` | Brightest highlight (popup border) |
| GoldDeep / GoldShadow | `#8C7322` / `#A88A2A` | Dark side of the gold gradients |
| GoldButton | `#C9A227` | Bottom of gold fills, switch track |
| GoldText | `#E6C65C` | Gold text and marks on graphite |
| GoldLink | `#D9B840` | Small links, button outlines |

Borders: linear gradient GoldLight → GoldDeep → GoldBase → GoldShadow.

---

## Messages

Official for every module (owner accepted 2026-11-17, canvas "AMBiFy · Komunikaty": https://claude.ai/artifact/4h5Vr7MxKh5DubZTy7VDdC). In code: `app/.../ui/components/Messages.kt` (`MessageBar`, `BubbleHost`, `FieldError`, `MessageChip`, `FullScreenMessage`).

| Kind | Colour | Icon | For |
|------|--------|------|-----|
| Error | red `#FF8A8A`, border `#FF6B6B` | circle with "!" | something failed, a conflict |
| Warning | orange `#F6B66E` | triangle | works, but needs attention (connection expires soon, overdue) |
| Status | gold `#E6C65C` | depends (no network: crossed-out Wi-Fi) | how things are now (offline with a copy on the phone) |
| Success | green `#9FD3A0` | circle with a tick | an action worked — only for a moment |
| Info | grey `#C9C9CF` | circle with "i" | for information (waiting for approval) |

Places: **bar under the title** (a lasting state, at most one per screen), **bubble at the bottom** (result of an action; success and info go away after 4 s, an error stays until closed), **under a field** (form validation: red border + text), **chip by an item** (Konflikt, Czeka na wysłanie…), **dialog** (a decision; a red button for what cannot be undone), **whole screen** (no data and no copy, with "Spróbuj ponownie").

Rules: one cause = one message (no network is said once, in the bar — not again for every failed request); text = what happened + what next, never codes or technical words; colour always with the icon and a title; no network with a copy on the phone is a *status*, not an error.

## Buttons (B-026)

Official since 0.7.10 (owner accepted 2026-12-02, canvas "AMBiFy · Standardy", board 9). One component for the whole app: `AppButton` in `app/.../ui/components/AppButton.kt` (`GoldButton`, `FramedButton`, `DangerButton` are thin wrappers kept for old call sites). "A button is a button": same height (52 dp), shape (theme's `ButtonShape`), lettering (theme's heading font, 16 sp) in every role; only the role (colour) differs.

| Role | Look | For |
|------|------|-----|
| `MAIN` (Główny) | gold, full | the most important action — at most one per screen or window |
| `NORMAL` (Zwykły) | full dark middle, gold frame and lettering | every other action, "Anuluj" too |
| `DANGER` (Niebezpieczny) | full dark middle, red frame and lettering | deletes or leaves; always opens a decision window first |
| `DANGER_CONFIRM` | red, full, white lettering | the decision itself in that window ("Usuń", "Opuść", "Odłącz") |
| not active (`enabled = false`) | same shape, grey | never disappears without a word |

- The middle is always full, never see-through — readable on a card and on any wallpaper.
- Pressed: sinks by 3 %, the middle darkens; `MAIN` also gives a short tick (haptic). No ripple.
- `busy = true`: a small spinner instead of the label, not clickable.
- Footer: "Anuluj" on the left, the main action on the right, sharing the width equally; pinned above the keyboard (`SettingsLayout(footer = …)`, `PopupButtons`).
- Deleting never stands next to saving: it goes at the end of the content (own "Usuwanie" card on screens).
- Not buttons under this standard: the gold "dalej" circle, links in text (e.g. "Nie pamiętam hasła", the action in a bubble), choosing one of a few options (chips, tabs).

## Forms

After "Zapisz"/"Wyślij" with something missing: the screen scrolls to the **first** missing or wrong field (with a margin above it), the cursor goes into it, the field gets a red border and `FieldError` under it. Tapping again with something still missing goes to the first missing one again. First used in the theme editor (B-019).

## Related Documents

| Document | Description |
|----------|-------------|
| [README](../README.md) | Project overview |
| [Naming Convention](03_Naming_Convention.md) | Naming standards, module bar labels |
| [Modules](05_Modules.md) | Planned modules |

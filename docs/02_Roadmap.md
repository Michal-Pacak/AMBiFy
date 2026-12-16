# 🗺 Roadmap

> Version: **2.0**
>
> Status: **Approved** (2026-10-14)

---

← **[Back to README](../README.md)**

---

## Purpose

This document describes the development roadmap for the **AMBiFy** platform.

Features are delivered in small, vertical stages. Every stage is one release (`v0.x`, git tag) approved by the owner, ends with an app running on a real phone and leaves room for improvements found while testing.

---

## Key Decisions

| Topic | Decision |
|-------|----------|
| Backend | Own server on the home server (`serverek`): Ktor + SQLite, LAN-only until stage 9 |
| Repository | Monorepo: `:app` (Android), `:shared` (API models, permissions, module keys), `:server` (Ktor) |
| First users | Parents first; children start as profiles without accounts and get accounts in stage 7 |
| Calendar | AMBiFy's own calendar first, Google Calendar sync later |
| Module order | Accounts first, then Timetable, Shopping list and Calendar (changed 2026-10-24); the AI gateway (Stage 1A) is built when convenient, nothing depends on it |
| AI | Own gateway (`llm_gateway`) over the official Claude / GPT / Gemini / Copilot CLIs running on our subscriptions; the paid API only as a fallback |
| Messages (errors, warnings, status, success, info) | Official patterns for **every module** (owner accepted 2026-11-17): canvas "AMBiFy · Komunikaty" https://claude.ai/artifact/4h5Vr7MxKh5DubZTy7VDdC, described in [Luxury Theme → Messages](06_Luxury_Theme.md#messages). One cause = one message; each new screen uses the shared `Message` components, never its own coloured text |
| Name of the group (owner's decision 2026-11-27, after v0.8, B-023) | Each person chooses on their phone how the app calls a community: asked once after the first sign-in (can be skipped), changed in Ustawienia → Aplikacja; predefined Rodzina, Ekipa, Grono or an own word (declension guessed like list units, preview of sentences, manual fix); skipped = "Społeczność"; server texts use a neutral word |
| Who sees / edits (owner's decision 2026-11-18) | In **every module** the choice "kto widzi / edytuje" offers people **and roles** of the community (e.g. "everyone with the role Dziecko"); a person who gets a chosen role later gains access automatically |

---

## Stages

### Stage 0 — Skeleton complete (v0.2)

- [x] Brand logo at 83% height, launcher icon (Onyx), black launch screen
- [x] Navigation bar: 2 + logo + 2, pull-up panel for further modules
- [x] Module placeholders: Missions, Shopping, Communication, Timetable, School
- [x] Roadmap updated

### Stage 0.1 — Module bar carousel (v0.2.1)

- [x] Modules form one circular list; the collapsed bar shows four of them around the fixed logo
- [x] Swiping the collapsed bar left/right moves the modules any distance and snaps to the nearest one (resets on app restart); near the logo modules shrink and fade as if turning around a sphere
- [x] Choosing a module from the panel collapses the bar and shows that module first
- [x] Long press in the open panel drags a module to a new place (confirmed by vibration)
- [x] Module order stored on the phone (moves to the user account in stage 2)
- [x] Panel grip shown only when there are more than four modules
- [x] Bar labels: 11 sp, at most 2 lines x 10 characters ("Komunikacja" shown as "Czat")
- [x] Dashboard: larger logo without a label, transparent around the symbol (1 px outline), level with the labels; flatter cradle
- [x] Back on the Dashboard leaves the app without asking: the real app goes to the background, the test app closes (changed 2026-10-24)

### Stage 1 — Server foundation (v0.3)

- [x] `:shared` and `:server` modules, `GET /health`, migrations, tests
- [x] Deployment on the home server: system service under a dedicated `ambify` account, LAN-only nginx, daily database backup to the NAS
- [x] `GET /diagnostics`: checks registered by each module (database, migrations, disk space, NAS backup, app/server version compatibility)
- [x] App: network layer, fixed server address (changed only by an app update), connection status on the Account screen (connected / server works — other problem / no connection / checking) and a full diagnostics popup under "Check connection" (parents only from Stage 3)

### Stage 1A — AI Gateway (v0.3.1)

The gateway service does not depend on Stage 1 and can be built in parallel; the app part needs `:server` and the network layer.

- [ ] `llm_gateway` service on the home server: one HTTP API for the Claude / GPT (Codex) / Gemini / Copilot CLIs running on our subscriptions; `auto` routing by task type or a forced (`manual`) model; fallback when a limit is hit
- [ ] Text + file attachments, streamed answers, conversation history kept on the server (model-independent)
- [ ] `:server` route that forwards app requests to the gateway (LAN + token; per-child limits come with Stage 3)
- [ ] Assistant module in the app: chat with a model picker (Auto / Claude / GPT / Gemini) and attachments — layout approved first
- [ ] Optional for other modules: vulcan_digest switches from the paid API to the gateway (paid API stays as a fallback)
- Later, optional: voice conversation (speech-to-text → gateway → text-to-speech), then a true live mode (Gemini Live API)

### Stage 2 — Accounts, organization, child profiles (v0.4)

Decisions (2026-10-24): login with e-mail + password; the phone stays signed in until logout (session renewed while the app is used, expires after 90 days of inactivity, a parent can sign out a lost phone); new people join only with an invitation code.

- [x] Registration and login (Argon2 password hashes, JWT access + refresh tokens with rotation)
- [x] The first person creates the family and becomes its Owner; everyone else registers only with a one-time invitation code (valid 7 days)
- [x] Organization, members, invitation codes
- [x] Child profiles without accounts: name and color (the link to the student in Vulcan moves to Stage 4)
- [x] Signed-in devices per member; sign out a lost phone remotely
- [x] App flow: Splash → Login → Home; Account screen with profile, members, invitations and child profiles — layout approved first
- [x] Module order saved per user on the server

### Stage 3 — Roles & Permissions (v0.5)

Done early (2026-10-24, owner's decision): the group is called a **community** ("Społeczność") instead of a family; roles are shown in English — **Owner / Admin / User**; people without an account are **"Nieletni"** (minor) profiles.

Business model (2026-10-27, owner's decision): anyone can found a community. The first community where a person is the Owner is free and has the **basic** modules (the light, text-only ones: Calendar, Lists, Communication); every next one needs a one-time founding fee. **Premium** modules and features (Timetable, School, Missions, AI Assistant, attachments, extras inside modules) are always paid, per community, by its Owner. Payments come after Stage 9; until then only the Platform Admin grants them, free of charge. The Guest role is dropped: people outside the family are Users or found their own community.

- [x] Roles Owner, Admin, User: the Owner grants and takes back Admin; Owner and Admin manage only people with a lower role (invitations, minors, password reset codes, signing out, removing)
- [x] One account in many communities, a role per community; switcher on the Account screen; founding a new community and joining with a code while signed in
- [x] Sign-up without a code (account first, then found or join a community); e-mail addresses without Polish letters
- [x] Module catalog in `:shared` (basic / premium modules and premium features inside modules), enforced by the server
- [x] Owner and Admins switch the community's modules on and off; the module bar shows only the enabled ones
- [x] Platform Admin (the oldest Owner on the server): panel with all communities, grants premium modules and features, a free founding of one more community, password reset code for an Owner
- [x] Luxury theme on every screen (graphite and metallic gold, [06_Luxury_Theme.md](06_Luxury_Theme.md)); every module has its place on the module bar

### Stage 3.1 — Settings, avatars, floating cards (v0.5.1)

- [x] Ustawienia on the module bar instead of Konto: Konto (own data, e-mail change with the password, devices, connected accounts later), Społeczności (list; a popup with the role and the actions it allows, also for a community that is not the current one), Aplikacja (settings of this phone)
- [x] Owner renames the community; Admin and User can leave it (the Owner cannot until handing the role over exists)
- [x] Avatars: initials on a color; same initials in a community get a different shape; handed out once per community and never changed by others joining
- [x] Floating Luxury cards (sink towards the touch, gold rings), switchable in Ustawienia → Aplikacja

### Stage 4 — Roles, permissions, Timetable (v0.6)

- [x] Nieletni removed: children are Users with their own e-mail
- [x] Own roles of a community: Owner is fixed, the others (start: Admin, User) are named and ordered by the Owner
- [x] Permission table (role × action × allowed / after approval / not allowed) with defaults; the Owner changes it, everyone can read it; requests "after approval" wait for an Admin or the Owner ([04_User_Roles.md](04_User_Roles.md))
- [x] The timetable comes straight from the school diary: an Owner/Admin connects eduVulcan in the app (sign-in on eduvulcan.pl inside the app, the password never reaches AMBiFy), several parent accounts per community, daily update at 18:00 and "Odśwież teraz", substitutions and cancelled lessons ([Timetable](Modules/Timetable.md)); vulcan_digest is no longer needed
- [x] Timetable screen: tab per student, day/week view, current lesson highlighted, lesson details
- [x] Extra activities: for one or more students, recurrence (every N days/weeks/months/years, weekdays, end, skipping days off), reminders per person (notification or alarm), "Dodaj do kalendarza" with a choice of calendars (works with Stage 6)
- [x] Offline copy of the timetable: the phone keeps the server's range (a week back to four ahead) and shows it without a connection, read-only ("Bez połączenia z serwerem · plan z …")
- [ ] Later: adding and changing extra activities offline (sent when the connection is back)
- [x] Dashboard widget "Lekcje" (v0.6.8): next lessons of one or more people (person switch), footer with today's end of lessons or the next school day's start, "+ N kolejne" expands the day, height Mała/Średnia/Duża, ⋮ settings, gold arrow opens the module
- [x] Dashboard (v0.6.8): "Dodaj widget" by module, own layout per person and community (server + phone copy, works offline), hold and drag to move (full width or half, left/right), delete with undo
- [ ] Later: more Timetable widgets (e.g. extra activities today)

### v0.6.1 — Download and self-update from the home server

- [x] `http://192.168.1.122:8090/pobierz`: download page for new phones in the home Wi‑Fi (the link is also in every shared invitation)
- [x] The app checks the server (at start, then at most every 6 h; "Sprawdź aktualizacje" in Ustawienia → Aplikacja) and offers "Zaktualizuj" / "W nocy" (3:00) / "Odłóż o 1 h"; SHA‑256 checked, data and sign-in kept
- [x] Forced update when the server needs a newer app (`minVersionCode`)
- [x] Publishing: `server/deploy/publish-app.sh [--test]`; the signing key is backed up on the NAS

### Stage 5 — Lists (v0.7)

One list engine for several list types: shopping, tasks, deadlines (a new type is configuration, not new code).

- [ ] Basic: shared lists of every type, items with quantity or date, who added it, check off
- [ ] Units: szt., kg, dag, l, opak., siatka, zgrzewka + own units; optional pack size; the unit remembered per product — all shared by the whole community, on every list
- [ ] Dashboard widgets of Lists
- [x] (done in v0.6.8, Stage 4) Dashboard: "Dodaj widget" → Widgety screen grouped by module; a chosen widget stays on the Dashboard, the button moves below the widgets. Each person has their own Dashboard, separate in every community. A widget with a setting (whose timetable, which list) can be added many times, each copy with a different setting; a widget without settings once. Widgets of a premium module without premium are shown locked ("Kup premium")
- [ ] Offline first: local database + synchronization (reused by later modules)
  - [x] Server (2026-11-17): migration V008, `POST /lists/sync` (the phone sends its waiting changes with its own ids — a change sent twice is done once — and gets everything newer than its rev; a list it was just added to comes whole), `POST /lists/conflicts/{id}`; tasks for others need `LISTS_TASKS_OTHERS` (User: after approval, shown "czeka na zatwierdzenie", refused = removed); recurring tasks/deadlines come back with the next date when checked; unknown units become the community's own; reminders only with `LISTS_REMINDERS`
  - [x] App (2026-11-17): the copy and the queue of changes in a file per community (`ListRepository`, `ListsState`: server base + waiting changes on top); sync triggers and background sync come with the screens
  - [x] Screens 1–6 and 9, units popup, offline line, background sync, conflict notifications — messages per the Komunikaty canvas (2026-11-17, TEST 0.7.0)
- [x] After the first test (2026-11-18, TEST 0.7.0 code 27): patterns of lists of things, history, "co z listą?" at 100%, kind of a product, duplicates and "Połącz", PILNE, sorting per screen, access per role and person (canvas boards 10–18, V009)
- [x] 0.7.1: Lists without end ("Kupione"), the community's product memory, Dashboard widgets, the changelog page
- [x] 0.7.2 (released 2026-11-22): forms of the community's own units (board 24); premium sub-lists unfolding in place with their own access (`LISTS_SUBITEMS`); premium links (`LISTS_ATTACHMENTS`); "−8 dni" in every widget
- [x] 0.7.3 (released 2026-11-22, boards 25–26): photos and files (`LISTS_ATTACHMENTS`) in lists-files/ next to the database (V012, copied to the NAS by ambify-backup), opened on tap, waiting offline; the separate screen of a sub-list
- [x] 0.7.5 (released 2026-11-23): conflicts decided by the list's creator (board 9); sorting of sub-lists per level (board 17); the list widget shows what is left ("5 do kupienia", the list's open label) instead of the checked count (accepted 2026-11-23); the Dashboard logo on the bar no longer vanishes (it was sized before the view had a size; TEST 49); Dashboard header: "Witaj" and the community grow with the phone font only up to 115%, at most 2 lines each; a tap on the community switches it (popup, "Zarządzaj społecznościami") (accepted 2026-11-23, TEST 52)
- [x] 0.7.5 also (boards 13–16 of the Dashboard canvas, accepted 2026-11-23, TEST 53): weather widget (Open-Meteo, up to 5 places, swipe / arrows); timetable widgets "Zajęcia dodatkowe" and "Jutro w szkole"; the community switcher with "Opuść" and search; handing the Owner role over with the other person's consent (V013 owner_transfers, 7 days), the Owner alone removes the community; older screens' dialogs and notices in the messages style
- [x] 0.7.6 (PROD 2026-11-24, canvas "Zdjęcia profilowe" accepted 2026-11-24): profile photos — one per account, set in Ustawienia → Konto (camera or gallery, round crop, 1024 px JPEG); shown in a circle wherever the person's icon is; a tap shows it big (where a tap picks a person: holding the finger); the community switches photos off or hides one person's photo (`PHOTOS_MODERATE`, V014); stored in /var/lib/ambify/avatars, copied by ambify-backup
- [x] Shared message components (`ui/components/Messages.kt`, Komunikaty canvas) used by Lists and the Timetable's plan (2026-11-17)
- [x] The older screens (Timetable, Settings, Platform, Account, Diary, Extra form) moved over to them (0.7.5)
- [x] Conflicts (owner's decision 2026-11-16; built in 0.7.0, checked 2026-11-23): when two people change the same item at the same time, the list's creator gets a notification and decides: keep one version, or "Wprowadź inne" (both versions go away; the creator may type a new value, leave it empty or remove the item). Until then the later version is shown with "do rozstrzygnięcia"; after 48 h the Owner/Admin decides. Checking off and changes of different fields are never conflicts. Marker: red outline "Konflikt" with a warning triangle, right of a short name, under a long name (mock-up approved 2026-11-16: Lists canvas, board 9; check the look on the phone in TEST)
- [x] "Kto widzi i edytuje" (2026-11-18; in Lists since 0.7.0: roles and people per list and per item, checked 2026-11-23 — other modules take it over when they get sharing): besides the whole community or chosen people, also chosen roles; the server keeps roles next to people (standard for every module, see Key Decisions)
- [x] Premium features: reminders (`LISTS_REMINDERS`) — planned on each person's phone (2026-11-17, TEST)
- [ ] Moving items between lists (owner, 2026-12-16; version to be set, mock-up first): move one or several items (with quantity, notes, sub-items and attachments) from one list to another list of the same community; who may move = access of both lists (taking out of the source, adding to the target); open: between list types (shopping ↔ tasks), keeping or dropping the checked state, history of the move
- [ ] Shown locked with "wkrótce" (owner's decision 2026-11-16), built together with their modules: shopping list generated from planned meals (`LISTS_MEAL_PLAN`, needs a meal plan), moving a task to Missions (`LISTS_TO_MISSIONS`, needs Missions)

### Platform Admin panel v2 (version to be set)

Requested 2026-11-18; mock-ups approved first.

- [ ] One tile "Społeczności": number of communities, a search field and a "Wszystkie" button
- [ ] Search → popup with the matching communities; each shows, as today, basic/premium, number of modules and number of people; actions "Ustawienia" (open its setup) and "Dołącz"
- [ ] The Platform Admin can join any community at any time with the highest permissions (Owner level), done by the server and written to the community's history

### Dashboard header (version to be set)

Requested 2026-11-18; mock-ups approved first.

- [ ] "Witaj, <name>" centred; below it a small tile with the current community's name and the actions Zmień / Opuść
- [x] Zmień → popup with the user's communities; a search field when there are more than 10 (0.7.5)
- [x] Opuść → warning and confirmation (the Owner cannot leave, as in Ustawienia today) (0.7.5)
- [ ] Later: leaving confirmed with the phone's lock (PIN / pattern / fingerprint), see "Later — Quick unlock"

### Stage 6 — Calendar v1 (v0.8)

- [ ] Events: title, time, all-day, location, description, participants (members)
- [ ] Extra activities marked "Dodaj do kalendarza" appear in the chosen calendars
- [ ] Month view, day/week agenda, create/edit/delete, filter by person
- [ ] Google Calendar (0.8.3, decided 2026-12-16): the group's own Google calendar synchronized 1:1 both ways + personal Google calendars with a filter (see [Calendar](Modules/Calendar.md#calendar-connections))
- [ ] Later (owner's decision 2026-11-27): private event categories — up to 5 per person, visible only to that person, mainly for filtering (next to the community's up to 12 shared categories)
- [ ] After v0.8 (owner's decision 2026-11-27): events shown in other communities — both Owners agree (receiving: off / after approval / on; sending: a role permission), only a member of both communities can share, the event stays LINKED (read-only there, follows changes, can be hidden), names of people outside the target community are hidden ("+N osób z …"). v0.8 prepares the data model only
- [ ] To consider (owner, 2026-11-27): limits of categories (community + private) and colours — show all palette colours with used ones crossed out; above some number of people person colours probably have to give way (e.g. only categories / own colour). Needs a separate design
- [ ] After v0.8 (owner, 2026-11-27): one "Czeka na Ciebie" hub for everything waiting for my action (calendar and timetable approvals, community requests, answers to my reports, new reports for the Platform Admin) — icon with a count in the Dashboard header, maybe a widget; people must not have to look for such places
- [ ] To consider (owner, 2026-12-02): the AMBiFy logo on the module bar changes with the theme (colours/style of the active theme)
- [ ] Later (owner, 2026-12-02, B-024): a theme option "navigation bar style" — today (0.7.10) the module bar and Android's buttons are one pane of glass (blurred wallpaper); other styles (e.g. solid, pedestal, axis — canvas https://claude.ai/artifact/1x2vERxEk17WmjZhNMC2xj) could be picked per theme

### Stage 7 — School & Dashboard (v0.9)

Direction (owner's decision 2026-12-02): everything about school is ONE module "Szkoła" — no separate school modules on the module bar. Work starts after Calendar (Stage 6): first the whole module is designed once (screens, sources, permissions, widgets, mock-ups approved by the owner), then it is delivered in small releases.

- [ ] One module "Szkoła" with a tab per child and sections inside (timetable, lunches, grades, remarks, tests and homework, packing list)
- [ ] Plan lekcji moves into Szkoła as one of its sections (the TIMETABLE module disappears from the module bar; permissions, widgets and people's settings are carried over)
- [ ] School sources in one place ("Połączenia szkolne"): eduVulcan (already on the server since Stage 4) and e-Stołówka (loca.pl, new) — both connected on the AMBiFy server, not in vulcan_digest
- [ ] Lunches from e-Stołówka: from the weekly menu image only the OBIAD column (soup + main course, without the blue diet rows) cut out per day and shown as an image (prototype works 2026-12-02); the whole week's image with zoom as a fallback; later the meal calendar (ordered / cancelled) and the balance per child
- [ ] Grades and remarks from eduVulcan
- [ ] Planned order of releases (owner, 2026-12-02): 0.9.0 skeleton + Plan lekcji moved in → 0.9.1 lunches → 0.9.2 grades and remarks → 0.9.3 tests, homework, packing list
- [ ] Structured school summaries (tests, homework, reminders) from the same eduVulcan connection
- [ ] School screen per child
- [ ] Packing list (2026-11-18): what to pack for the next school day (from the timetable and extra activities), built on the Lists engine as one more list type — details and mock-ups approved first
- [ ] Dashboard: today's events, children's lessons today/tomorrow, upcoming tests

### Stage 8 — Children as users (v0.10)

- [x] Done differently in Stage 4: children are Users with their own e-mail; what they may do is set in the permission table (e.g. a role "Dziecko")

### Later — Android home screen widgets

- [ ] The Dashboard widgets also as Android widgets on the phone's home screen (outside the app) — separate stage, mock-ups first

### Later — Quick unlock

- [ ] The phone remembers the signed-in person; the app opens with a fingerprint, PIN or pattern instead of the password (a lock of the app on the phone, not a second password on the server) — layout approved first
- [ ] Password recovery by e-mail link (needs Stage 9)
- [ ] Sensitive actions (e.g. leaving a community from the Dashboard) confirmed with the phone's lock (PIN / pattern / fingerprint)

### Later — Large screens (tablet, Chromebook) and a Windows version

Owner, 2026-12-05 (AMBiFy 0.7.12 on a Chromebook, landscape 1366×912): every card stretches across the whole screen — the timetable rows, the five day tiles and the Settings cards are a few centimetres tall and over 30 cm wide, with empty space on the right. On wide screens the layout has to change. Screenshots: `images/roadmap/chromebook-plan.png`, `images/roadmap/chromebook-ustawienia.png`.

- [ ] Mock-ups first (canvas): for a wide window, cards in columns / a grid instead of one stretched column (Dashboard widgets side by side, Plan lekcji day + week, Settings as a list beside the open section), a maximum width for forms and popups, the module bar
- [ ] Mouse and keyboard on a Chromebook (hover, scroll wheel, Esc / Enter), window resizing
- [ ] Check on ChromeOS: widgets, self-update, notifications; the phone silence makes no sense there (hide it)
- [ ] Tablets (owner, 2026-12-12): size and look of the app on Android tablets, portrait and landscape — the same wide-screen layout as on a Chromebook, plus portrait on a tablet (two columns where it fits, larger touch targets and text than on a phone, popups and sheets not stretched to the full width)
- [ ] One set of size classes for phone / tablet / Chromebook (compact / medium / expanded width), so every module is designed once for all three; the "Standardy" canvas gets a board for it and every new module's mock-ups show the wide version too
- [ ] Windows version (owner, 2026-12-12): AMBiFy as a program on a Windows computer, the same account and data from the AMBiFy server. Android on Windows is gone, so it needs its own build — to decide (analysis + owner's choice): Compose Multiplatform desktop (shares most of the Kotlin code with the Android app) or a web version (browser, also usable on any computer). Self-update, notifications and the look per theme as on the phone; phone-only features (silence, kids monitoring) hidden

### Stage 9 — Access outside home (v1.0)

Moved forward (owner's decision 2026-11-16): released as **v0.6.10, before Stage 5 Lists**, so changes made away from home reach the server at once and list conflicts stay rare. Steps: DNS A `ambify.pacak.waw.pl` → home IP (owner, cyberFolks); ports 443 and 80 forwarded on the Archer C6 (owner); Let's Encrypt certificate and a separate nginx block that exposes only the AMBiFy API (owner runs the sudo commands); login rate limit, fail2ban, account lockout; app switched to `https://ambify.pacak.waw.pl` (phones take it over the self-updater at home); check from LTE that the app works and the OMV panel / NAS are not reachable.

- [x] (v0.6.10) `ambify.pacak.waw.pl` over HTTPS (Let's Encrypt, renews itself), rate limiting, fail2ban; `/diagnostics` from outside shows no disk/NAS/backup details
- [x] (v0.6.10) Admin panel of the NAS restricted to LAN before router ports are opened
- [x] (v0.6.11) Offline copy of the timetable was never written: the app module had no kotlinx-serialization plugin (`SavedWeek`, `PlannedReminder` had no serializer, the error was swallowed; reminders of extra activities were lost after a phone restart). Plugin added + test. Offline the plan says "no connection" once, in a status bar (Komunikaty canvas)

### Later

Missions → Communication → Google Calendar sync → push notifications → Finance, Documents.

Other school diaries (after v1.0 of the current scope): Librus Synergia first, then Mobidziennik and others — each one more implementation of `SchoolDiary` on the server.

Circle options (owner, 2026-12-02): the circle's menu (Kręgi → ⋮) has many options (members, invitations, modules, roles, look, photos, name, avatar, Google, hand over, leave) — organise them (groups/order); mock-up first.

---

## Module Recipe

Every new module is delivered the same way:

0. Mock-ups for the owner's approval — the module's screens **and at least one Dashboard widget** (more only when each one is really useful: quality, not quantity). A module without a widget is not finished.
1. `:shared` — data models, module key, permissions.
2. `:server` — tables (migration), API routes, permission checks, tests.
3. `:app` — `features/<module>/{data, domain, ui}`, navigation entry, line icon.
4. `docs/Modules/<Module>.md` and status in the [Modules Index](Modules/README.md).
5. Release — tests, installation on a phone, screenshots, tag.

---

## Milestones

| Milestone | Status |
|-----------|:------:|
| Project Setup | ✅ |
| Documentation | ✅ |
| App Skeleton (v0.2) | ✅ |
| Server & Accounts (v0.3–v0.5) | ⏳ |
| Calendar & Timetable (v0.6–v0.7) | ⏳ |
| Family Release (v1.0) | 🔮 |

---

## Related Documents

| Document | Description |
|----------|-------------|
| [README](../README.md) | Project overview |
| [Vision](00_Vision.md) | Product vision |
| [Architecture](01_Architecture.md) | Platform architecture |
| [User Roles](04_User_Roles.md) | Roles and permissions |
| [Naming Convention](03_Naming_Convention.md) | Naming standards |

---

➡ **Next document:** [Naming Convention →](03_Naming_Convention.md)

### After v1.0 — Payments

- [ ] One-time founding fee for every next community, premium modules and features per community paid by its Owner (Google Play Billing for digital features in the Android app)

# 📅 Calendar

> Status: **In development**

---

← **[Back to Modules](README.md)**

---

## Purpose

The Calendar module provides organization-wide scheduling while allowing each user to selectively synchronize events with a personal Google Calendar.

## Calendar connections

Decided 2026-12-16 (owner), replaces the model of 2026-10-27. Plan: Google Calendar sync (0.8.3).

- **Group Google calendar**: an Owner/Admin (new permission "Kalendarz Google grupy") signs in to a Google account (their AMBiFy e-mail or "Inne konto") and picks any calendar of it they can write to, or creates a new one from AMBiFy (named after the group); a warning says it should not be a personal calendar. Synchronized **1:1 both ways**, everything (also events with a limited "Kto widzi"). Events created there come to the group as author "Kalendarz Google", "Dla kogo: wszyscy", "Bez kategorii". Deleting there deletes in AMBiFy. Rules: in a group the group calendar is never one of its members' personal calendars for that group; a group calendar of one group may be a personal calendar in another; one calendar is the group calendar of one group only. On the first connection the events already in that Google calendar come to the group "dla wszystkich"; an event already in both (same title and time) is merged, not duplicated.
- **Personal Google calendar**: each person connects their own Google account once (Ustawienia → Konto → Podłączone kalendarze Google; the AMBiFy account is not linked to the Google account, only calendars are connected) and picks the same way an account and a calendar per group, without that group's group calendar on the list; one calendar may get several groups. By default it gets the events the person takes part in, narrowed by a filter (category/colour, kind, people). **One way only, AMBiFy → Google** (owner, 2026-12-16): changes and deletions in a personal Google calendar never change AMBiFy; every event the person takes part in has "Usuń z mojego Google" (and "Przywróć") in AMBiFy.
- Nothing is sent to Google until a calendar is connected.
- **Releases**: 0.8.3 the group Google calendar, 0.8.4 personal Google calendars. Canvas board 17 (accepted 2026-12-16).
- Deleting an event directly in a personal Google calendar works like "Usuń z mojego Google".
- **Conflicts**: the later change wins; logged only on the server (sync log), no notices to people.
- Sync runs on the AMBiFy server (Google Calendar API, OAuth through the browser with a callback on the server).

## Implementation boundary

The current app contains the Calendar navigation destination and initial screen. Google authorization, calendar discovery, event CRUD, and synchronization are not implemented yet; they require a configured Google Cloud project and explicit OAuth scopes.


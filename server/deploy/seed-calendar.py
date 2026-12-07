#!/usr/bin/env python3
"""Dane testowe Kalendarza (0.8.0) dla serwera TEST — wywoływane z seed-test.sh, można uruchamiać wiele razy.

Stałe identyfikatory zdarzeń i zmian: drugi raz serwer odpowiada „już zrobione” i nic się nie dubluje.
Daty liczone od poniedziałku bieżącego tygodnia, żeby dane były „na teraz” także przy późniejszym uruchomieniu.
"""
import datetime as dt
import json
import os
import sqlite3
import urllib.request

B = "http://127.0.0.1:18090"
DB = os.path.expanduser("~/.local/share/ambify-test/ambify.db")


def call(method, path, token=None, body=None):
    req = urllib.request.Request(B + path, method=method, data=None if body is None else json.dumps(body).encode())
    req.add_header("Content-Type", "application/json")
    req.add_header("X-AMBiFy-Api", "2")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req) as r:
        text = r.read().decode()
        return json.loads(text) if text else None


def login(who):
    return call("POST", "/auth/login", body={"email": f"{who}@test.ambify", "password": "test1234", "deviceName": "seed-calendar"})["accessToken"]


owner, admin, user = login("owner"), login("admin"), login("user")
call("PUT", "/family/modules/CALENDAR", owner, {"enabled": True})
members = {m["name"].split()[0]: m["id"] for m in call("GET", "/family", owner)["members"]}
OLA, ADAM, ULA = members["Ola"], members["Adam"], members["Ula"]

monday = dt.date.today() - dt.timedelta(days=dt.date.today().weekday())
today = dt.date.today()


def d(days):
    return (monday + dt.timedelta(days=days)).isoformat()


def ev(title, start, end=None, time=None, until=None, who=None, all_=False, place=None, kind="EVENT", recurrence=None, desc=None):
    v = {"title": title, "kind": kind, "startDate": start, "endDate": end or start, "allDay": time is None,
         "forAll": all_, "forWho": [{"userId": u} for u in (who or [])]}
    if time:
        v["startTime"], v["endTime"] = time, until
    if place:
        v["place"] = place
    if desc:
        v["description"] = desc
    if recurrence:
        v["recurrence"] = recurrence
    return v


def send(token, changes):
    r = call("POST", "/calendar/sync", token, {"since": 0, "changes": changes})
    for res in r["results"]:
        print(("OK " if res["ok"] else "NIE ") + ("(czeka) " if res.get("queued") else "") + res["id"] + (" — " + res["message"] if res.get("message") else ""))
    return r


def create(cid, eid, values):
    return {"id": "seed-" + cid, "kind": "CREATE_EVENT", "madeAt": 0, "eventId": "seed-" + eid, "values": values}


send(owner, [
    {"id": "seed-region", "kind": "SET_REGION", "madeAt": 0, "region": "MAZOWIECKIE"},
    # Dziś: jak na planszy 1 (urodziny dla wszystkich, wywiadówka, kino).
    create("c1", "urodziny", ev("Urodziny babci Krysi", today.isoformat(), all_=True)),
    create("c2", "wywiadowka", ev("Wywiadówka 4b", today.isoformat(), time="18:00", until="19:00", who=[OLA], place="SP 112, sala 14")),
    create("c3", "kino", ev("Kino", today.isoformat(), time="19:30", until="21:30", who=[OLA, ADAM], place="Cinema City Promenada",
                             desc="Bilety w mailu Adama.")),
    # Poniedziałek za tydzień: dzień wolny w szkole (plansza 6b).
    create("c4", "dyrektor", ev("Dzień dyrektora", d(7), kind="SCHOOL_DAY_OFF", all_=True)),
    # Środa za tydzień: dużo wydarzeń — kółko z liczbą, „Twoje / Pozostali” (plansza 1b).
    create("c5", "b1", ev("Lekarz — kontrola", d(9), time="08:00", until="08:30", who=[OLA], place="Przychodnia Wesoła")),
    create("c6", "b2", ev("Zakupy na weekend", d(9), time="12:00", until="13:00", who=[OLA])),
    create("c7", "b3", ev("Zebranie wspólnoty", d(9), time="18:30", until="20:00", who=[OLA])),
    create("c8", "b4", ev("Fryzjer", d(9), time="10:00", until="11:00", who=[ADAM])),
    create("c9", "b5", ev("Serwis auta", d(9), time="14:00", until="15:00", who=[ADAM], place="ASO Marki")),
    create("c10", "b6", ev("Dentysta", d(9), time="16:00", until="16:30", who=[ULA])),
    create("c11", "b7", ev("Urodziny Kasi", d(9), time="17:00", until="19:00", who=[ULA], place="u Kasi")),
    # Trzy wyjazdy, które się nakładają (plansze 1c–1e).
    create("c12", "mazury", ev("Wyjazd na Mazury", d(11), d(14), all_=True, place="Mikołajki")),
    create("c13", "delegacja", ev("Delegacja", d(13), d(15), who=[ADAM], place="Gdańsk")),
    # Powtarzane: trening Adama w środy, bez dni wolnych.
    create("c14", "trening", ev("Trening siatkówki", d(2), time="18:00", until="19:30", who=[ADAM], place="Hala OSiR",
                                recurrence={"frequency": "WEEKLY", "weekdays": [3], "skipSchoolFree": True})),
    # Co tydzień (od tego poniedziałku), żeby każdy dzień — także dziś — miał coś w widgetach „Kalendarz” i „Wydarzenia”.
    create("c16", "odbior", ev("Odebrać dzieci ze szkoły", d(0), time="15:30", until="16:00", who=[OLA], place="SP 112",
                               recurrence={"frequency": "WEEKLY", "weekdays": [1, 2, 3, 4, 5]})),
    create("c17", "spacer", ev("Spacer z Burkiem", d(0), time="19:00", until="19:30", who=[ADAM],
                               recurrence={"frequency": "WEEKLY", "weekdays": [1, 2, 3, 4, 5, 6, 7]})),
    create("c18", "zebranie", ev("Zebranie w pracy", d(0), time="10:00", until="11:00", who=[ADAM],
                                 recurrence={"frequency": "WEEKLY", "weekdays": [1, 3, 5]})),
    create("c19", "zakupy", ev("Zakupy spożywcze", d(0), time="14:00", until="15:00", who=[OLA], place="Biedronka",
                               recurrence={"frequency": "WEEKLY", "weekdays": [1, 4]})),
    # Krótkie (Michał 07.12: jak wyglądają 15 i 5 minut na osi godzin).
    create("c20", "telefon", ev("Telefon do mamy", d(0), time="17:15", until="17:30", who=[OLA],
                                recurrence={"frequency": "WEEKLY", "weekdays": [1, 2, 3, 4, 5]})),
    create("c21", "leki", ev("Leki dla babci", d(0), time="16:45", until="16:50", who=[ULA],
                             recurrence={"frequency": "WEEKLY", "weekdays": [1, 2, 3, 4, 5, 6, 7]})),
    # Wigilia: święto + przerwa świąteczna.
    create("c15", "wigilia", ev("Wigilia u dziadków", f"{today.year}-12-24", time="17:00", until="22:00", all_=True)),
])
# Ula: własna zielona szkoła i wydarzenie dla Oli „po zatwierdzeniu” (plansza 5.1).
send(user, [
    create("u1", "zielona", ev("Zielona szkoła", d(13), d(16), who=[ULA], place="Białka Tatrzańska")),
    create("u2", "janek", ev("Urodziny Janka", d(12), time="15:00", until="18:00", who=[ULA, OLA])),
])

# Zajęcia z Planu lekcji z ptaszkiem „Dodaj do kalendarza: Kalendarz kręgu” (plansza 6.4).
c = sqlite3.connect(DB)
n = c.execute("update extra_activities set add_to_calendar=1, calendars='[\"community\"]' where name in ('Basen','Gitara')").rowcount
c.commit()
print("zajęcia w kalendarzu:", n)

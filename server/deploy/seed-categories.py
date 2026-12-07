#!/usr/bin/env python3
"""Kategorie dla wydarzeń testowych Kalendarza (serwer TEST) — po seed-calendar.py, można uruchamiać wiele razy.

Przypisuje kategorię tylko wydarzeniom, które jeszcze jej nie mają (zmiana „EDIT_EVENT” jako Owner, jak z telefonu),
więc ręczne zmiany z telefonu zostają. Część wydarzeń celowo zostaje „bez kategorii”.
"""
import json
import urllib.request

B = "http://127.0.0.1:18090"

# tytuł wydarzenia → nazwa kategorii kręgu
CATEGORY_OF = {
    "Wywiadówka 4b": "Szkoła",
    "Zielona szkoła": "Szkoła",
    "Trening siatkówki": "Sport",
    "Lekarz — kontrola": "Zdrowie",
    "Dentysta": "Zdrowie",
    "Kino": "Rodzina",
    "Wigilia u dziadków": "Rodzina",
    "Wyjazd na Mazury": "Rodzina",
    "Wyjazd do babci": "Rodzina",
    "Zakupy na weekend": "Dom",
    "Serwis auta": "Dom",
    "Zebranie wspólnoty": "Dom",
    "Fryzjer": "Dom",
    "Urodziny babci Krysi": "Urodziny i imieniny",
    "Urodziny Kasi": "Urodziny i imieniny",
    "Odebrać dzieci ze szkoły": "Szkoła",
    "Spacer z Burkiem": "Dom",
    "Zakupy spożywcze": "Dom",
    "Telefon do mamy": "Rodzina",
    "Leki dla babci": "Zdrowie",
}


def call(method, path, token=None, body=None):
    req = urllib.request.Request(B + path, method=method, data=None if body is None else json.dumps(body).encode())
    req.add_header("Content-Type", "application/json")
    req.add_header("X-AMBiFy-Api", "3")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req) as r:
        text = r.read().decode()
        return json.loads(text) if text else None


token = call("POST", "/auth/login", body={"email": "owner@test.ambify", "password": "test1234", "deviceName": "seed-categories"})["accessToken"]
state = call("POST", "/calendar/sync", token, {"since": 0, "changes": []})
categories = {c["name"]: c["id"] for c in state["categories"] if not c.get("deleted")}

changes = []
for event in state["events"]:
    values = event["values"]
    if event.get("deleted") or event.get("pending") or values.get("categoryId"):
        continue
    name = CATEGORY_OF.get(values["title"])
    if name not in categories:
        continue
    changes.append({
        "id": f"seed-cat-{event['id']}", "kind": "EDIT_EVENT", "madeAt": 0, "eventId": event["id"],
        "values": {**values, "categoryId": categories[name]},
    })

if changes:
    results = call("POST", "/calendar/sync", token, {"since": 0, "changes": changes})["results"]
    bad = [r for r in results if not r.get("ok")]
    print(f"kategorie: {len(results) - len(bad)} przypisane" + (f", {len(bad)} odrzucone: {bad}" if bad else ""))
else:
    print("kategorie: nic do zmiany")

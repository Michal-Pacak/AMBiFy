package pl.ambif.ambify.ui.help

import pl.ambif.ambify.ui.components.HowTo
import pl.ambif.ambify.core.words.G

/**
 * The help behind "?" (0.7.8, canvas board 6 — the standard): every screen has one. Title = the screen's title;
 * 1–3 sentences; topics (nouns of doing), each with steps, or with an intro and subtopics (one level deep at most);
 * steps start with a verb, ≤ 14 words; names with the markers of [Names] (plansza 12 Standardy): **screen**, [[button]],
 * ##tile##, „option”. Change a screen → change its help in the
 * same release (Michał, 25.11).
 */
data class HelpScreen(val title: String, val intro: String, val topics: List<HelpTopic>)

data class HelpTopic(
    val name: String,
    val steps: List<HelpStep> = emptyList(),
    val intro: String? = null,
    val subs: List<HelpTopic> = emptyList(),
    /** "Kto może" — only where a role or Premium decides. */
    val who: String? = null,
    val premium: Boolean = false,
)

data class HelpStep(val text: String, val mock: Mock, val label: String = "")

/** The step's little picture: what the finger does. */
enum class Mock { TAP, HOLD, DRAG, DROP, SWIPE, MENU, CHECK, TYPE, TOGGLE }

private fun s(text: String, mock: Mock, label: String = "") = HelpStep(text, mock, label)

object Help {
    val LOGIN get() = HelpScreen(
        "Logowanie", "Wejście do AMBiFy kontem z e-mailem i hasłem. Jedno konto działa w ${G.ALL.adj("każdym Twoim", "każdej Twojej", "każdym Twoim")} ${G.ALL.loc}.",
        listOf(
            HelpTopic("Logowanie", listOf(s("Wpisz e-mail i hasło.", Mock.TYPE, "ola@…"), s("Stuknij [[Zaloguj]].", Mock.TAP, "Zaloguj"))),
            HelpTopic("Zakładanie konta", listOf(s("Stuknij [[Załóż konto]].", Mock.TAP, "Załóż konto"), s("Podaj imię, e-mail i hasło — ${G.ALL.acc} wybierzesz potem.", Mock.TYPE, "Ola"))),
            HelpTopic("Zapomniane hasło", listOf(
                s("Stuknij [[Nie pamiętam hasła]].", Mock.TAP, "Nie pamiętam"),
                s("Wpisz kod od Ownera albo Admina ${G.ALL.gen} i nowe hasło.", Mock.TYPE, "K7Q-2M"),
            ), who = "Kod daje Owner lub Admin ${G.ALL.gen}, jeśli należysz tylko do ${G.ALL.adj("niego", "niej", "niego")}. Ownerowi i osobie z kilku ${G.ALL.genPl} — zespół AMBiFy."),
        ),
    )

    val START get() = HelpScreen(
        "Witaj w AMBiFy", "Masz konto, ale nie należysz jeszcze do żadnej grupy. Załóż własną albo dołącz kodem.",
        listOf(
            HelpTopic("Zakładanie grupy", listOf(
                s("Stuknij kartę ##Załóż grupę##.", Mock.TAP, "Załóż grupę"),
                s("Wpisz nazwę, np. „Pacakowie”.", Mock.TYPE, "Pacakowie"),
                s("Stuknij złoty [[Załóż grupę]] — zostaniesz jej Ownerem.", Mock.TAP, "Załóż grupę"),
            )),
            HelpTopic("Typ grupy", listOf(
                s("Przed założeniem stuknij [[✎ Zmień]] przy „Typ grupy”.", Mock.TAP, "✎ Zmień"),
                s("Wybierz typ, np. „Rodzina”, albo wpisz własny („Własne…”) i stuknij [[Zapisz]].", Mock.TAP, "Zapisz"),
            ), intro = "Domyślnie „grupa”. Typ widzisz tylko Ty i tylko w tej grupie — zmienisz go też później."),
            HelpTopic("Dołączanie z kodem", listOf(
                s("Stuknij kartę ##Mam kod zaproszenia##.", Mock.TAP, "Mam kod"),
                s("Wpisz kod od Ownera albo Admina.", Mock.TYPE, "AB12CD"),
                s("Stuknij [[Dołącz do grupy]].", Mock.TAP, "Dołącz"),
            )),
        ),
    )

    val DASHBOARD get() = HelpScreen(
        "Pulpit", "Twoje widgety w jednym miejscu — ułóż je po swojemu. Dla każdej grupy możesz ustawić inne widgety na **Pulpicie**.",
        listOf(
            HelpTopic("Dodawanie widgetu", listOf(
                s("Stuknij [[Dodaj widget]] na dole Pulpitu.", Mock.TAP, "Dodaj widget"),
                s("Wybierz moduł i widget z listy.", Mock.MENU),
                s("Ustaw rozmiar i stuknij [[Dodaj]].", Mock.TAP, "Dodaj"),
            )),
            HelpTopic("Zmiana pozycji widgetu", listOf(
                s("Przytrzymaj widget, aż się uniesie.", Mock.HOLD),
                s("Przesuń go w górę albo w dół.", Mock.DRAG),
                s("Upuść w nowym miejscu.", Mock.DROP),
            )),
            HelpTopic("Rozmiar i ustawienia widgetu", listOf(
                s("Stuknij trybik w nagłówku widgetu.", Mock.TAP, "⚙"),
                s("Wybierz szerokość, wysokość i to, co ma pokazywać.", Mock.MENU),
                s("Stuknij [[Zapisz]].", Mock.TAP, "Zapisz"),
            )),
            HelpTopic("Usuwanie widgetu", listOf(s("Stuknij trybik w nagłówku widgetu.", Mock.TAP, "⚙"), s("Stuknij [[Usuń z pulpitu]].", Mock.TAP, "Usuń z pulpitu"))),
            HelpTopic("Pogoda", listOf(
                s("Przesuń widget w bok albo stuknij strzałki, żeby zmienić miejsce.", Mock.SWIPE),
                s("Stuknij widget, żeby zobaczyć prognozę na 16 dni.", Mock.TAP, "Pogoda"),
                s("W trybiku stuknij nazwę miejsca, żeby ją zmienić.", Mock.TAP, "Dom"),
                s("Przeciągnij miejsce za uchwyt, żeby zmienić kolejność.", Mock.DRAG),
            )),
            HelpTopic("Kalendarz i Nadchodzące wydarzenia", listOf(
                s("W trybiku ##Kalendarza## wybierz zakres: „Dzień”, „Tydzień” albo „Miesiąc”.", Mock.TAP, "Tydzień"),
                s("Złota kropka przy dniu to coś Twojego, szare kółko — tylko innych osób.", Mock.TAP, "9"),
                s("W tygodniu stuknij dzień, żeby zobaczyć jego wydarzenia pod spodem.", Mock.TAP, "12"),
                // B-042 (0.8.1)
                s("Wysokość to liczba wierszy: Mała 1, Średnia 3, Duża 5. Brakujące wiersze uzupełniają kolejne dni.", Mock.MENU, "Średnia"),
                s("Stuknij wydarzenie, żeby otworzyć jego szczegóły w **Kalendarzu**.", Mock.TAP, "Kino"),
            )),
            HelpTopic("Przełączanie grupy", listOf(s("Stuknij nazwę grupy na górze.", Mock.TAP, "Pacakowie ▾"), s("Wybierz inną grupę z listy.", Mock.MENU))),
        ),
    )

    val WIDGETS get() = HelpScreen(
        "Widgety", "Wszystkie widgety modułów włączonych w ${G.adj("Twoim", "Twojej", "Twoim")} ${G.loc}. Każdy moduł ma co najmniej jeden.",
        listOf(
            HelpTopic("Wybór widgetu", listOf(s("Stuknij moduł, żeby zobaczyć jego widgety.", Mock.TAP, "Listy"), s("Stuknij widget, żeby go ustawić i dodać.", Mock.TAP, "Dodaj"))),
            HelpTopic("Podgląd i rozmiar", listOf(s("Wybierz „Pół szerokości” albo całą i wysokość.", Mock.MENU), s("Sprawdź podgląd i stuknij [[Dodaj]].", Mock.TAP, "Dodaj"))),
        ),
    )

    /** Plansza 8 kanwy Kalendarza; also the event's details, the settings and the school days (the parent screen). */
    val CALENDAR get() = HelpScreen(
        "Kalendarz", "Wspólny kalendarz ${G.gen}. Widzisz w nim wydarzenia, zajęcia dodatkowe, święta i przerwy szkolne.",
        listOf(
            HelpTopic("Dodawanie wydarzenia", listOf(
                s("Stuknij złoty [[+]] w rogu ekranu.", Mock.TAP, "+"),
                s("Albo przytrzymaj dzień w miesiącu — data wpisze się sama.", Mock.HOLD),
                s("Wpisz tytuł i wybierz godziny albo „Cały dzień”.", Mock.TYPE, "Kino"),
                s("Stuknij [[Zapisz]].", Mock.TAP, "Zapisz"),
            ), who = "Dla siebie — każdy. Dla innych osób zależy od roli; czasem wydarzenie czeka na zatwierdzenie."),
            HelpTopic("Zmiana widoku i miesiąca", listOf(
                s("Stuknij „Dzień”, „Tydzień”, „Miesiąc” albo „Agenda”.", Mock.TAP, "Miesiąc"),
                s("Przesuń kalendarz palcem w bok — przejdziesz do następnego miesiąca albo tygodnia.", Mock.SWIPE),
                s("Stuknij [[Dziś]], żeby wrócić do dzisiejszego dnia.", Mock.TAP, "Dziś"),
            )),
            HelpTopic("Pokazywanie wybranych osób", listOf(
                s("Stuknij lejek obok trybika.", Mock.TAP, "⏷"),
                s("Wybierz osoby, role i kategorie albo „Tylko ja”.", Mock.CHECK, "Tylko ja"),
                s("Złota kropka na lejku przypomina, że coś jest ukryte.", Mock.TAP, "⏷"),
            )),
            HelpTopic("Zmiana i usuwanie wydarzenia", listOf(
                s("Stuknij wydarzenie na liście dnia.", Mock.TAP, "Kino"),
                s("Stuknij [[Edytuj]] albo [[Usuń]].", Mock.TAP, "Edytuj"),
                s("Przy powtarzanym wybierz „Tylko to”, „To i następne” albo „Wszystkie”.", Mock.MENU),
                // B-043 (0.8.1)
                s("Zajęcia dodatkowe zmieniasz w **Planie lekcji** — stuknij je tutaj, a otworzy się ich formularz.", Mock.TAP, "Basen"),
            ), who = "Swoje — każdy. Cudze zależy od roli."),
            HelpTopic("Kolory osób i kategorii", listOf(
                s("Stuknij trybik — otworzą się **Ustawienia Kalendarza**.", Mock.TAP, "⚙"),
                s("W „Koloruj według” wybierz „Osób” albo „Kategorii”.", Mock.TAP, "Kategorii"),
                s("Stuknij osobę albo kategorię i wybierz kolor; przekreślone są już zajęte.", Mock.TAP, "Szkoła"),
            ), who = "Kolory i kategorie zmienia Owner i role z uprawnieniem „Kategorie ${G.gen}”. Koloruj według — każdy dla siebie."),
            HelpTopic(
                "Zatwierdzanie wydarzeń",
                intro = "Owner ${G.gen} może ustawić, że wydarzenia dla innych osób najpierw zatwierdza Admin albo Owner.",
                subs = listOf(
                    HelpTopic("Gdy Twoje wydarzenie czeka", listOf(
                        s("Zobaczysz je przygaszone, z napisem „czeka na zatwierdzenie”.", Mock.TAP, "czeka"),
                        s("Po zatwierdzeniu widzą je wszyscy, dla których jest.", Mock.CHECK),
                        s("Gdy ktoś je odrzuci, zniknie, a Ty dostaniesz krótką informację.", Mock.TAP, "Nie zatwierdzono"),
                    )),
                    HelpTopic("Zatwierdzanie cudzych", listOf(
                        s("Stuknij ##Do zatwierdzenia## na górze Kalendarza.", Mock.TAP, "Do zatwierdzenia"),
                        s("Stuknij [[Zatwierdź]] albo [[Odrzuć]].", Mock.TAP, "Zatwierdź"),
                    )),
                ),
                who = "Zatwierdza Admin albo Owner.",
            ),
            HelpTopic("Święta i przerwy szkolne", listOf(
                s("Święta mają pomarańczową datę, przerwy i dni wolne — turkusowy pasek.", Mock.TAP, "24"),
                s("Stuknij szarą linię na górze dnia, żeby zobaczyć szczegóły.", Mock.TAP, "PRZERWA ›"),
                s("Stuknij trybik na górze **Kalendarza** i wybierz województwo — od niego zależą ferie.", Mock.MENU, "mazowieckie"),
                s("Tam też dopisz dni wolne ustalone przez szkołę.", Mock.TAP, "+ Dodaj dzień wolny"),
            ), who = "Województwo i dni wolne zmienia Owner i role z uprawnieniem „Dni wolne w szkole”."),
            HelpTopic("Przypomnienia", listOf(
                s("W formularzu wydarzenia stuknij „Przypomnienia”.", Mock.TAP, "Przypomnienia"),
                s("Wybierz, ile wcześniej i komu przypomnieć.", Mock.MENU, "1 godz."),
                // B-046 (0.8.1, plansza 4b): an own time.
                s("Innego czasu? Stuknij „Inne”, wpisz liczbę i wybierz jednostkę — do 30 dni.", Mock.TYPE, "2 tyg."),
                // B-047 (0.8.1, Michał 10.12): all-day events count from 8:00 on their day.
                s("Przy wydarzeniu na cały dzień czas liczy się od 8:00 tego dnia.", Mock.MENU, "dzień wcześniej"),
            ), who = if (pl.ambif.ambify.shared.Entitlements.allFree) null else "Przypomnienia działają w ${G.ALL.locPl} z Premium.", premium = true),
            // 0.8.3, plansza 17 ekran 5.
            HelpTopic("Wydarzenia z Kalendarza Google", listOf(
                s("Wydarzenie dodane w Kalendarzu Google ${G.gen} ma niebieski znaczek „z Google”.", Mock.TAP, "z Google"),
                s("Popraw je jak każde inne — zmiana wróci do Google.", Mock.TAP, "Edytuj"),
                s("Połączenie ustawisz w ${HowTo.path("Ustawienia", G.ALL.NomPl)}: przy ${G.loc} stuknij ${HowTo.OPEN} i wybierz „Kalendarz Google ${G.gen}”.", Mock.MENU),
            )),
        ),
    )

    /** 0.8.3, plansza 17 (ekrany 2–4): the group's calendar kept 1:1 with one Google calendar. */
    val GOOGLE_CALENDAR get() = HelpScreen(
        "Kalendarz Google ${G.gen}",
        "Kalendarz ${G.gen} w Google, każde wydarzenie 1:1, w obie strony. Zmiany wysyłamy od razu, a z Google pobieramy co kilka minut.",
        listOf(
            HelpTopic("Łączenie", listOf(
                s("Wybierz konto Google: Twój e-mail z AMBiFy albo „Inne konto”.", Mock.CHECK, "Inne konto"),
                s("Stuknij [[Dalej]] i zaloguj się w Google; zaznacz wszystkie pola zgody.", Mock.TAP, "Dalej"),
                s("Wybierz kalendarz albo [[+ Utwórz nowy kalendarz w Google]] i wpisz jego nazwę.", Mock.CHECK, "+ Utwórz nowy"),
                s("Stuknij [[Połącz]].", Mock.TAP, "Połącz"),
            ), who = "Owner i role z uprawnieniem „Kalendarz Google ${G.gen}”. Pozostali widzą tylko stan."),
            HelpTopic("Co trafia gdzie", listOf(
                s("Wszystkie wydarzenia ${G.gen} trafiają do kalendarza Google.", Mock.TAP),
                s("Wydarzenia z Google trafiają do ${G.gen} „dla wszystkich”, ze znaczkiem „z Google”.", Mock.TAP, "z Google"),
                s("To samo w obu miejscach (tytuł i czas) łączymy w jedno.", Mock.CHECK),
                s("Zajęcia dodatkowe idą tylko do Google; święta i przerwy szkolne zostają w AMBiFy.", Mock.TAP, "Basen"),
            )),
            HelpTopic("Zmiany w obu miejscach", listOf(
                s("Zmień albo usuń wydarzenie w AMBiFy lub w Google — druga strona zrobi to samo.", Mock.TAP, "Usuń"),
                s("Gdy ktoś zmieni to samo w obu miejscach, zostaje późniejsza zmiana.", Mock.TAP),
                s("Stuknij [[Synchronizuj teraz]], żeby nie czekać na zmiany z Google.", Mock.TAP, "Synchronizuj teraz"),
            )),
            HelpTopic("Zmiana i odłączanie", listOf(
                s("Stuknij [[Zmień kalendarz]], żeby połączyć inny.", Mock.TAP, "Zmień kalendarz"),
                s("Stuknij [[Odłącz kalendarz]] — kopia w Google zostanie, ale przestanie się zmieniać.", Mock.TAP, "Odłącz"),
            ), who = "Owner i role z uprawnieniem „Kalendarz Google ${G.gen}”."),
        ),
    )

    /** Plansza 8.4: the form is a full screen of its own. */
    val CALENDAR_FORM get() = HelpScreen(
        "Nowe wydarzenie", "Wystarczy tytuł. Resztę uzupełnij, jeśli się przyda.",
        listOf(
            HelpTopic("Dla kogo i kto widzi", listOf(
                s("Stuknij „Dla kogo” i zaznacz osoby albo role.", Mock.CHECK, "Ula"),
                s("W „Kto widzi” zostaw ${G.adj("cały", "całą", "całe")} ${G.acc} albo zawęź do wybranych.", Mock.MENU, "${G.adj("Cały", "Cała", "Całe")} ${G.nom}"),
                s("Stuknij [[Gotowe]].", Mock.TAP, "Gotowe"),
            ), who = "Dodawanie dla innych zależy od roli; czasem wydarzenie czeka na zatwierdzenie."),
            HelpTopic("Powtarzanie", listOf(
                s("Stuknij „Powtarzanie”.", Mock.TAP, "Powtarzanie"),
                s("Wybierz, co ile i w które dni.", Mock.CHECK, "śr"),
                s("Ustaw koniec i stuknij [[Gotowe]].", Mock.TAP, "Gotowe"),
            )),
            HelpTopic("Cały dzień i kilka dni", listOf(
                s("Włącz „Cały dzień”, żeby nie podawać godzin.", Mock.TOGGLE, "Cały dzień"),
                s("Ustaw inną datę w „Do” — wyjazd pokaże się paskiem pod dniami.", Mock.TAP, "Do"),
            )),
            HelpTopic("Kategoria", listOf(
                s("Stuknij „Kategoria” i wybierz z listy ${G.gen}.", Mock.MENU, "Szkoła"),
            )),
            HelpTopic("Przypomnienia", listOf(
                s("Stuknij „Przypomnienia”.", Mock.TAP, "Przypomnienia"),
                s("Wybierz, ile wcześniej i komu przypomnieć.", Mock.MENU, "1 godz."),
                // B-046 (0.8.1, plansza 4b): an own time.
                s("Innego czasu? Stuknij „Inne”, wpisz liczbę i wybierz jednostkę — do 30 dni.", Mock.TYPE, "2 tyg."),
                // B-047 (0.8.1, Michał 10.12): all-day events count from 8:00 on their day.
                s("Przy wydarzeniu na cały dzień czas liczy się od 8:00 tego dnia.", Mock.MENU, "dzień wcześniej"),
            ), who = if (pl.ambif.ambify.shared.Entitlements.allFree) null else "Przypomnienia działają w ${G.ALL.locPl} z Premium.", premium = true),
        ),
    )

    val FORECAST get() = HelpScreen(
        "Prognoza", "Pogoda teraz, dziś co godzinę i na 16 dni dla miejsc z widgetu Pogoda.",
        listOf(
            HelpTopic("Zmiana miejsca", listOf(s("Stuknij nazwę miejsca na górze.", Mock.TAP, "Dom"))),
            HelpTopic("Godziny wybranego dnia", listOf(s("Stuknij dzień na liście.", Mock.TAP, "Pt. 27.11"), s("Przewiń godziny w bok.", Mock.SWIPE))),
            HelpTopic("Kolory temperatur", listOf(s("Sprawdź kolor: granat lodowato, niebieski mróz, czerwony upał.", Mock.TAP)),
                intro = null),
        ),
    )

    val LISTS get() = HelpScreen(
        "Listy", "Zakupy, rzeczy do spakowania i zadania — wspólne dla ${G.adj("całego", "całej", "całego")} ${G.gen}. Każdą zmianę wszyscy widzą od razu.",
        listOf(
            HelpTopic("Nowa lista", listOf(s("Stuknij [[+ Nowa lista]] pod listami.", Mock.TAP, "+ Nowa lista"), s("Wybierz rodzaj i wpisz nazwę.", Mock.TYPE, "Biedronka"))),
            HelpTopic("Filtry", listOf(s("Stuknij „Wszystkie”, „Listy rzeczy”, „Zadania” albo „Terminy”.", Mock.TAP, "Zadania"))),
            HelpTopic("Ustawienia, dostęp, archiwum i usuwanie", listOf(
                s("Przytrzymaj listę.", Mock.HOLD),
                s("Wybierz „Ustawienia”, „Dostęp”, „Archiwizuj” albo „Usuń”.", Mock.MENU),
            ), who = "Dostęp i usuwanie: autor listy, Owner i role z uprawnieniem."),
        ),
    )

    val LIST get() = HelpScreen(
        "Lista", "Pozycje jednej listy. Odhaczone spadają na dół, a pamięć podpowiada to, co już kupowaliście.",
        listOf(
            HelpTopic("Dodawanie pozycji", listOf(
                s("Stuknij [[Dodaj pozycję]].", Mock.TAP, "Dodaj pozycję"),
                s("Wpisz nazwę i stuknij [[Dodaj]].", Mock.TYPE, "Mleko"),
                s("Stuknij [[Z pamięci]], żeby wybrać kilka używanych wcześniej.", Mock.TAP, "Z pamięci"),
                s("W pamięci przytrzymaj produkt, żeby go z niej usunąć.", Mock.HOLD),
            )),
            HelpTopic("Odhaczanie", listOf(s("Stuknij kwadrat przy pozycji.", Mock.CHECK))),
            HelpTopic("Ilość i jednostki", listOf(
                s("Stuknij liczbę przy pozycji i wpisz dowolną ilość, np. 0,5.", Mock.TYPE, "0,5"),
                s("Przytrzymaj własną jednostkę, żeby poprawić jej odmianę.", Mock.HOLD),
            )),
            HelpTopic(
                "Grupowanie w liście",
                intro = "W listach możesz grupować pozycje pod jedną nazwą — np. zakupy w konkretnym sklepie, zadania na dany dzień albo dla jednej osoby. Ile grup, zależy od Ciebie.",
                subs = listOf(
                    HelpTopic("Tworzenie grupy", listOf(
                        s("Przytrzymaj pozycję, żeby zacząć zaznaczanie.", Mock.HOLD),
                        s("Stuknij kolejne pozycje, które mają być razem.", Mock.CHECK),
                        s("Stuknij [[Do grupy]], potem [[Nowa grupa]] i wpisz nazwę.", Mock.TAP, "Do grupy"),
                    )),
                    HelpTopic("Dodawanie do grupy", listOf(s("Zaznacz pozycje przytrzymaniem.", Mock.HOLD), s("Stuknij [[Do grupy]] i wybierz grupę.", Mock.MENU))),
                    HelpTopic("Wyjmowanie z grupy", listOf(s("Zaznacz pozycję w grupie przytrzymaniem.", Mock.HOLD), s("Stuknij [[Wyjmij z grupy]].", Mock.TAP, "Wyjmij z grupy"))),
                    HelpTopic("Zwijanie grupy", listOf(s("Stuknij nazwę grupy, żeby ją zwinąć albo rozwinąć.", Mock.TAP, "Biedronka ▾"))),
                ),
                premium = true,
            ),
            HelpTopic("Kilka pozycji naraz", listOf(
                s("Przytrzymaj pozycję, potem stuknij kolejne.", Mock.CHECK),
                s("Stuknij [[Odhacz]] albo [[Usuń]] na dole.", Mock.TAP, "Odhacz"),
            )),
            HelpTopic("Zdjęcia, pliki i szczegóły", listOf(s("Stuknij nazwę pozycji.", Mock.TAP), s("Dodaj zdjęcie, plik, osobę albo termin.", Mock.MENU)), premium = true),
        ),
    )

    val TIMETABLE get() = HelpScreen(
        "Plan lekcji", "Lekcje dzieci z dziennika eduVulcan, zastępstwa i zajęcia dodatkowe. Dziennik odświeża się codziennie o 4:00 i 18:00.",
        listOf(
            HelpTopic("Dzień i tydzień", listOf(s("Stuknij „Dzień” albo „Tydzień”.", Mock.TAP, "Tydzień"), s("Przesuń w bok, żeby przejść do innego dnia.", Mock.SWIPE))),
            HelpTopic("Inne dziecko", listOf(s("Stuknij imię dziecka na górze.", Mock.TAP, "Filip"))),
            HelpTopic("Szczegóły lekcji", listOf(s("Stuknij lekcję: sala, nauczyciel, zastępstwo.", Mock.TAP))),
            HelpTopic("Zajęcia dodatkowe", listOf(s("Stuknij [[+ Zajęcia dodatkowe]].", Mock.TAP, "+ Zajęcia"), s("Wpisz nazwę, dni, godziny i miejsce.", Mock.TYPE, "Basen"),
                // B-043 (0.8.1)
                s("Żeby je zmienić, stuknij zajęcia w planie — otworzy się ich formularz.", Mock.TAP, "Basen")),
                who = "Dodają: Owner i role z uprawnieniem „Zajęcia dodatkowe”."),
            HelpTopic("Połączenie z dziennikiem", listOf(s("Stuknij trybik, potem [[Połącz z eduVulcan]].", Mock.TAP, "Połącz"), s("Zaloguj się w eduVulcan w trzech krokach.", Mock.TYPE)),
                who = "Łączy: Owner albo Admin."),
            // B-014 pkt 3.
            HelpTopic("„Plan może być nieaktualny”", listOf(
                s("Stuknij [[Sprawdź]] na pomarańczowym pasku.", Mock.TAP, "Sprawdź"),
                s("Stuknij [[Odśwież teraz]]. Jeśli dziennik dalej nie odpowiada — [[Połącz ponownie]].", Mock.TAP, "Odśwież teraz"),
            ), intro = "Pasek pojawia się, gdy dziennik nie odpowiedział o 4:00 albo 18:00 — w planie może brakować zastępstw. Gdy plan jest aktualny, nic się nie pokazuje. Ten sam znak widać na widgecie Lekcje.",
                who = "Odświeża: Owner albo Admin. Pozostali widzą tylko pasek."),
            HelpTopic("Bez połączenia", listOf(
                s("Plan pokazuje kopię z telefonu i godzinę, z której jest.", Mock.TAP),
            ), intro = "Gdy wróci internet, plan odświeży się sam."),
            // 0.7.10: school silence.
            HelpTopic("Głośnik przy uczniu", listOf(
                s("Stuknij głośnik przy imieniu, żeby zobaczyć stan telefonu.", Mock.TAP),
                s("Wyciszony: stuknij [[Włącz dźwięk]] — kończy ciszę, która trwa teraz (szkoła, harmonogram). Ma dźwięk: stuknij [[Wycisz]] i wybierz, na jak długo.", Mock.TAP, "Wycisz"),
                s("Po kilku sekundach telefon potwierdzi — głośnik zmieni kolor.", Mock.TAP),
            ), intro = "Zielony — telefon ucznia ma dźwięk. Czerwony — wyciszony. Szary — cisza nie działa (brak zgody na telefonie albo telefon się nie odzywa). Wyłączony telefon wykona polecenie, gdy wróci do sieci.",
                who = "Widzą i przełączają: Owner i Admin."),
        ),
    )

    val EXTRAS get() = HelpScreen(
        "Zajęcia dodatkowe", "Basen, szachy, angielski — stałe zajęcia po szkole. Widać je w planie i na Pulpicie.",
        listOf(
            HelpTopic("Dodawanie zajęć", listOf(s("Wpisz nazwę i miejsce.", Mock.TYPE, "Basen"), s("Zaznacz dzieci, dni i godziny.", Mock.CHECK), s("Stuknij [[Zapisz]] na dole ekranu. Jeśli czegoś brakuje, ekran pokaże to pole na czerwono.", Mock.TAP, "Zapisz"))),
            // B-043 (0.8.1): also straight from the plan (day and week).
            HelpTopic("Zmiana i usuwanie", listOf(s("Stuknij zajęcia w planie (dzień albo tydzień).", Mock.TAP, "Basen"), s("Albo na tej liście stuknij ⋮ przy zajęciach i wybierz „Edytuj”.", Mock.MENU), s("Zmień i zapisz albo stuknij [[Usuń]].", Mock.TAP, "Usuń"))),
        ),
    )

    val DIARY get() = HelpScreen(
        "Ustawienia planu", "Połączenie ${G.gen} z dziennikiem eduVulcan i to, co plan pokazuje.",
        listOf(
            HelpTopic("Łączenie z dziennikiem", listOf(
                s("Stuknij [[Połącz z eduVulcan]].", Mock.TAP, "Połącz"),
                s("Zaloguj się na stronie eduVulcan.", Mock.TYPE, "rodzic@…"),
                s("Zaznacz dzieci, których plan ma się pojawić.", Mock.CHECK),
            ), who = "Owner albo Admin."),
            // 0.7.10: school silence.
            HelpTopic("Wyciszanie w szkole", listOf(
                s("W karcie ##Wyciszanie telefonu## włącz przełącznik „W szkole” przy uczniu.", Mock.TOGGLE),
                s("Na telefonie ucznia: stuknij [[Zezwól]] i włącz AMBiFy w „Nie przeszkadzać” (raz).", Mock.TAP, "Zezwól"),
                s("Pod uczniem widać stan jego telefonu i kiedy wyłączył ciszę.", Mock.TAP),
            ), intro = "Telefon ucznia sam milknie całkowicie od pierwszej do ostatniej lekcji — według planu, także bez internetu. Uczeń może wyłączyć ciszę; zobaczysz to tutaj.",
                who = "Włącza: Owner albo Admin. Uczeń musi mieć konto AMBiFy."),
            // 0.7.12: silence schedules.
            HelpTopic("Harmonogramy ciszy", listOf(
                s("Pod uczniem stuknij [[+ Dodaj harmonogram]].", Mock.TAP, "+ Dodaj"),
                s("Wpisz nazwę, godziny od–do (może być przez północ) i zaznacz dni.", Mock.TYPE, "Noc"),
                s("Stuknij [[Zapisz]]. Przełącznik przy harmonogramie włącza go i wyłącza.", Mock.TOGGLE),
            ), intro = "Np. „Noc” 21:00–6:00 codziennie. Telefon liczy godziny sam, także bez internetu. Kilka naraz: telefon jest cichy, gdy działa którykolwiek. Uczeń może wyłączyć bieżący okres; zobaczysz to tutaj.",
                who = "Ustawia: Owner albo Admin. Uczeń musi mieć konto AMBiFy."),
            // 0.8.0 (B-033, plansza 15b): a one-time schedule.
            HelpTopic("Harmonogram jednorazowy", listOf(
                s("Stuknij [[+ Dodaj harmonogram]], wpisz nazwę i godziny.", Mock.TYPE, "Egzamin"),
                s("W „Powtarzaj” wybierz „Jednorazowo”.", Mock.TAP, "Jednorazowo"),
                s("Stuknij „Dzień”, wybierz datę w kalendarzu, potem [[Zapisz]].", Mock.TAP, "Dzień"),
            ), intro = "Cisza tylko w jednym dniu, np. egzamin albo wesele — także w przyszłym roku. Po tym dniu harmonogram jest szary z dopiskiem „minął”; usuń go albo zmień datę.",
                who = "Ustawia: Owner albo Admin."),
            HelpTopic("Wstrzymanie na jakiś czas", listOf(
                s("Stuknij harmonogram, potem [[Wstrzymaj]].", Mock.TAP, "Wstrzymaj"),
                s("Wybierz: Tylko dziś, Do dnia… albo Do odwołania.", Mock.CHECK),
                s("Wróci sam. Wcześniej: stuknij harmonogram, potem [[Wznów]].", Mock.TAP, "Wznów"),
            ), intro = "Godziny zostają. Wstrzymany harmonogram widać na liście na pomarańczowo, z datą."),
        ),
    )

    val SETTINGS get() = HelpScreen(
        "Ustawienia", "Trzy części: Aplikacja (z wyglądem), Konto i ${G.ALL.NomPl}.",
        listOf(
            HelpTopic("Aplikacja", listOf(s("Stuknij ${HowTo.OPEN} przy ##Aplikacja##: motyw, animacje, aktualizacje.", Mock.TAP, "›"))),
            HelpTopic("Konto", listOf(s("Stuknij ${HowTo.OPEN} przy ##Konto##: dane, hasło, zdjęcie, telefony.", Mock.TAP, "›"))),
            HelpTopic(G.ALL.NomPl, listOf(s("Stuknij ${HowTo.OPEN} przy ##${G.ALL.NomPl}##: ludzie, moduły, uprawnienia.", Mock.TAP, "›"))),
        ),
    )

    val APP get() = HelpScreen(
        "Aplikacja", "Ustawienia tego telefonu: wygląd, animacje, połączenie z serwerem i wersja.",
        listOf(
            HelpTopic("Motyw", listOf(s("Stuknij [[Mój motyw]].", Mock.TAP, "Mój motyw"), s("Wybierz motyw — cała aplikacja zmieni się od razu.", Mock.MENU))),
            HelpTopic("Animacje kart", listOf(s("Przełącz „Animacje kart”, żeby karty stały nieruchomo.", Mock.TOGGLE))),
            HelpTopic("Aktualizacja", listOf(s("Stuknij [[Sprawdź]], żeby poszukać nowej wersji.", Mock.TAP, "Sprawdź"))),
            HelpTopic("Błąd albo pomysł", listOf(
                s("Stuknij [[Zgłoś błąd lub pomysł]] w karcie ##Błędy i pomysły##.", Mock.TAP, "Zgłoś błąd lub pomysł"),
                s("Napisz, co nie działa albo co poprawić, i stuknij [[Wyślij]].", Mock.TAP, "Wyślij"),
            ), intro = "Najprościej z „?” na ekranie, którego to dotyczy (przycisk [[Błąd lub pomysł]]) — wtedy dołączy się zrzut tego ekranu."),
            HelpTopic("Moje zgłoszenia", listOf(
                s("Stuknij [[Moje zgłoszenia]], żeby zobaczyć stan i odpowiedzi.", Mock.TAP, "Moje zgłoszenia"),
            ), intro = "Niebieskie kółko z „!” znaczy, że coś naprawiliśmy albo odpowiedzieliśmy."),
        ),
    )

    val REPORT get() = HelpScreen(
        "Zgłoś błąd lub pomysł", "Napisz, co nie działa albo co poprawić. Zgłoszenie trafi do zespołu AMBiFy razem ze zrzutem ekranu.",
        listOf(
            HelpTopic("Opis", listOf(
                s("Napisz, co nie działa albo co poprawić — nie musisz wybierać, czy to błąd, czy pomysł.", Mock.TYPE, "Dodałem zdjęcie…"),
                s("Stuknij [[Wyślij]].", Mock.TAP, "Wyślij"),
            )),
            HelpTopic("Zrzut ekranu", listOf(
                s("Stuknij krzyżyk na zrzucie, jeśli nie chcesz go wysyłać.", Mock.TAP, "×"),
                s("Stuknij [[Z galerii]], żeby dodać zdjęcie — razem najwyżej trzy.", Mock.TAP, "Z galerii"),
            ), intro = "Zrzut robi się sam, gdy stukasz „?” — pokazuje ekran pod pomocą."),
            HelpTopic("Co dołączamy", listOf(
                s("Stuknij [[Co dołączymy]], żeby zobaczyć wersję, telefon i ekran.", Mock.TAP, "Co dołączymy"),
            )),
            HelpTopic("Bez internetu", listOf(
                s("Stuknij [[Wyślij]] jak zwykle — zgłoszenie poczeka w telefonie.", Mock.TAP, "Wyślij"),
            ), intro = "Wyśle się samo, gdy wróci sieć. Do tego czasu ma stan „Czeka na wysłanie”."),
        ),
    )

    val MY_REPORTS get() = HelpScreen(
        "Moje zgłoszenia", "Twoje zgłoszone błędy i pomysły i co się z nimi dzieje. Otwarte są na górze, naprawione i odrzucone same trafiają do zwiniętej sekcji ##Zamknięte## na dole.",
        listOf(
            HelpTopic("Stany", listOf(
                s("Sprawdź znaczek przy zgłoszeniu.", Mock.TAP, "Przyjęte"),
            ), intro = "Wysłane — czeka na przejrzenie. Przyjęte — wiemy, o co chodzi. W naprawie — będzie w nowej wersji. Naprawione — już działa. Odrzucone — nie będziemy tego zmieniać; jeśli zespół coś dopisał, przeczytaj komentarz."),
            HelpTopic("Szczegóły i odpowiedź", listOf(
                s("Stuknij zgłoszenie, żeby zobaczyć opis, zrzut i historię zgłoszenia.", Mock.TAP),
            ), intro = "Komentarz zespołu AMBiFy (jeśli jest) jest na górze. Nie da się na niego odpisać."),
            HelpTopic("Gdy błąd wraca", listOf(
                s("Otwórz ekran, na którym jest błąd, i stuknij [[?]].", Mock.TAP, "?"),
                s("Stuknij [[Zgłoś]] i opisz, co się dzieje.", Mock.TAP, "Zgłoś"),
            ), intro = "Także gdy zgłoszenie jest „Odrzucone” albo „Naprawione”, a Ty nadal widzisz błąd — wyślij nowe zgłoszenie."),
            HelpTopic("Znak „!”", listOf(
                s("Zajrzyj tutaj, a znak zniknie.", Mock.TAP),
            ), intro = "Niebieskie kółko z „!” w Ustawieniach znaczy: błąd naprawiony albo zgłoszenie odrzucone (może z komentarzem)."),
            HelpTopic("Dołączone dane", listOf(
                s("W zgłoszeniu stuknij [[Dołączone dane]].", Mock.TAP, "Dołączone dane"),
            ), intro = "Wersja aplikacji, telefon, Android i sieć — to, co wysłało się razem z Twoim opisem."),
        ),
    )

    val PLATFORM_REPORTS get() = HelpScreen(
        "Zgłoszenia", "Wszystkie błędy i pomysły zgłoszone z aplikacji, z opisem, zrzutem i danymi telefonu.",
        listOf(
            HelpTopic("Przeglądanie", listOf(
                s("Stuknij listę „Rodzaj” i wybierz: Wszystkie, Błędy albo Pomysły.", Mock.TAP, "Rodzaj ▾"),
                s("Obok, w liście „Stan”, wybierz: Nowe, Przyjęte, W naprawie, Naprawione albo Odrzucone. Wybrany filtr świeci na złoto.", Mock.TAP, "Stan ▾"),
                s("Stuknij zgłoszenie, żeby zobaczyć szczegóły.", Mock.TAP),
            )),
            HelpTopic("Błąd czy pomysł", listOf(
                s("W zgłoszeniu stuknij „Błąd” albo „Pomysł”.", Mock.TAP, "Pomysł"),
            ), intro = "Zgłaszający tego nie wybiera — decyduje zespół."),
            HelpTopic("Przyjęcie do rejestru", listOf(
                s("Stuknij [[Przyjmij do rejestru]] — numer B-NNN nada serwer.", Mock.TAP, "Przyjmij"),
            )),
            HelpTopic("Ten sam błąd jeszcze raz", listOf(
                s("Stuknij [[To już jest w rejestrze…]].", Mock.TAP, "To już jest"),
                s("Wybierz błąd z listy — zgłoszenie dostanie jego numer.", Mock.MENU),
            )),
            HelpTopic("Naprawa", listOf(
                s("Stuknij „W naprawie” — podpowiada się następna wersja.", Mock.TYPE, "0.7.10"),
            ), intro = "Po wydaniu tej wersji stan zmieni się sam na „Naprawione”. Wpisanie wersji, która już wyszła, pokaże ostrzeżenie."),
            HelpTopic("Odrzucenie", listOf(
                s("Stuknij [[Odrzuć]].", Mock.TAP, "Odrzuć"),
                s("Jeśli chcesz, dopisz komentarz (np. wybierz „Tak ma działać”) i stuknij [[Odrzuć]].", Mock.TAP, "Tak ma działać"),
            ), intro = "Komentarz jest opcjonalny. Wpisany — zgłaszający go zobaczy; bez niego zobaczy samo „Odrzucone”."),
        ),
    )

    val ACCOUNT get() = HelpScreen(
        "Konto", "Twoje dane, hasło i zdjęcie — wspólne dla wszystkich ${G.ALL.genPl} — oraz zalogowane telefony.",
        listOf(
            HelpTopic("Dane i hasło", listOf(s("Stuknij [[Zmień dane]] albo [[Zmień hasło]].", Mock.TAP, "Zmień dane"))),
            HelpTopic("Zdjęcie profilowe", listOf(
                s("Stuknij [[Zrób zdjęcie]] albo [[Wybierz z galerii]].", Mock.TAP, "Z galerii"),
                s("Przesuń i powiększ zdjęcie w kółku, stuknij [[Zapisz]].", Mock.DRAG),
            )),
            HelpTopic("Zalogowane telefony", listOf(s("Stuknij [[Wyloguj]] przy telefonie, którego już nie używasz.", Mock.TAP, "Wyloguj"))),
        ),
    )

    val CIRCLES get() = HelpScreen(
        "Grupy", "Grupy, do których należysz: rodzina, klasa, drużyna. W każdej masz swoją rolę i swój typ grupy.",
        listOf(
            HelpTopic("Ustawienia grupy", listOf(s("Stuknij ${HowTo.OPEN} przy grupie.", Mock.TAP, "›"), s("Wybierz: członkowie, zaproszenia, moduły, uprawnienia, wygląd.", Mock.MENU))),
            HelpTopic("Typ grupy", listOf(
                s("Stuknij ${HowTo.OPEN} przy grupie.", Mock.TAP, "›"),
                s("W części ##Tylko u mnie## wybierz „Typ grupy”.", Mock.MENU),
                s("Stuknij kafelek, np. „Klasa”, sprawdź zdania pod spodem i stuknij [[Zapisz]].", Mock.TAP, "Zapisz"),
            ), intro = "Słowo, którym AMBiFy nazywa tę grupę — kafelki to tylko podpowiedzi. Typ widzisz tylko Ty; każda grupa może mieć inny, pod nazwą grupy widać, jaki."),
            HelpTopic("Własny typ", listOf(
                s("W wyborze typu stuknij „Własne…” i wpisz słowo, np. „paczka znajomych”.", Mock.TYPE, "paczka znajomych"),
                s("Wybierz rodzaj: „Twój”, „Twoja” albo „Twoje”.", Mock.TAP, "Twój"),
                s("Jeśli odmiana jest zła, stuknij „Popraw odmianę”, popraw formę i stuknij [[Gotowe]].", Mock.TAP, "Gotowe"),
                s("Stuknij [[Zapisz]].", Mock.TAP, "Zapisz"),
            ), intro = "Odmianę zgadujemy sami — przy kilku wyrazach odmienia się pierwszy. Wpisuj małymi literami."),
            HelpTopic("Nowa grupa i dołączanie", listOf(s("Stuknij [[+ Załóż nową]] albo [[+ Dołącz z kodem]].", Mock.TAP, "+ Załóż nową"), s("Wpisz nazwę albo kod zaproszenia.", Mock.TYPE, "AB12CD"))),
            HelpTopic("Nazwa i awatar grupy", listOf(s("Stuknij ${HowTo.OPEN} przy grupie i wybierz „Nazwa i awatar ${G.gen}”. Nazwę zmienisz, stukając ją obok awatara.", Mock.MENU), s("Wybierz zdjęcie z galerii albo kolor liter.", Mock.TAP, "Z galerii"), s("Żeby wrócić do liter, stuknij „Usuń awatar” i potwierdź — zmianę zobaczą wszyscy w grupie.", Mock.TAP, "Usuń awatar")), who = "Tylko Owner. To prawdziwa nazwa — widzą ją wszyscy."),
            HelpTopic("Opuszczanie grupy", listOf(s("Stuknij ${HowTo.OPEN} przy grupie, przewiń okno na sam dół i wybierz „Opuść ${G.acc}”.", Mock.MENU)), who = "Owner najpierw przekazuje rolę komuś innemu."),
        ),
    )

    val PEOPLE get() = HelpScreen(
        "Członkowie", "Osoby w ${G.loc} i ich role. Tu też zapraszasz nowe osoby.",
        listOf(
            HelpTopic("Zapraszanie", listOf(s("Stuknij [[Utwórz kod]].", Mock.TAP, "Utwórz kod"), s("Wyślij kod — działa raz, przez 7 dni.", Mock.TAP, "Wyślij")), who = "Owner i role z uprawnieniem „Zapraszanie osób”."),
            HelpTopic("Rola i usuwanie osoby", listOf(s("Stuknij ⋮ przy osobie.", Mock.TAP, "⋮"), s("Wybierz rolę, „Resetuj hasło” albo „Usuń z ${G.gen}”.", Mock.MENU)), who = "Hasło zresetujesz tylko osobie, która nie należy do innych ${G.ALL.genPl}."),
            HelpTopic("Zdjęcie osoby", listOf(s("Stuknij awatar, żeby go powiększyć.", Mock.TAP), s("Stuknij [[Ukryj zdjęcie w ${G.adj("tym", "tej", "tym")} ${G.loc}]], jeśli trzeba.", Mock.TAP, "Ukryj")), who = "Ukrywa: rola z uprawnieniem „Zdjęcia profilowe”."),
        ),
    )

    val MODULES get() = HelpScreen(
        "Moduły", "Co jest na pasku u wszystkich w ${G.loc}." + if (pl.ambif.ambify.shared.Entitlements.allFree) "" else " Moduły basic są w cenie, premium kupuje się osobno.",
        listOf(
            HelpTopic("Włączanie i wyłączanie", listOf(s("Przełącz moduł — zniknie albo pojawi się na pasku u wszystkich.", Mock.TOGGLE)), who = "Owner i role z uprawnieniem „Włączanie modułów”."),
        ) + if (pl.ambif.ambify.shared.Entitlements.allFree) emptyList() else listOf(
            HelpTopic("Dodatki premium", listOf(s("Stuknij link pod modułem, żeby zobaczyć dodatki.", Mock.TAP, "Dodatki")), premium = true),
        ),
    )

    val PERMISSIONS get() = HelpScreen(
        "Role i uprawnienia", "Kto w ${G.loc} co może. Owner może wszystko i ustala uprawnienia pozostałych ról.",
        listOf(
            HelpTopic("Zmiana uprawnienia", listOf(s("Wybierz zakładkę: „${G.Nom}” albo moduł.", Mock.TAP, "Listy"), s("Stuknij ustawienie przy roli i wybierz: może, nie może, za zgodą.", Mock.MENU)), who = "Tylko Owner."),
            HelpTopic("Nowa rola", listOf(s("Stuknij [[+ Dodaj rolę]] i wpisz nazwę.", Mock.TAP, "+ Dodaj rolę"))),
            HelpTopic("Za zgodą", listOf(s("Ustaw „za zgodą”: prośba trafia do **Prośby do zatwierdzenia**.", Mock.MENU))),
        ),
    )

    val REQUESTS get() = HelpScreen(
        "Prośby do zatwierdzenia", "Rzeczy, które ktoś chce zrobić „za zgodą” — czekają na Twoją decyzję.",
        listOf(HelpTopic("Decyzja", listOf(s("Stuknij [[Zgoda]] albo [[Odmowa]] przy prośbie.", Mock.TAP, "Zgoda")))),
    )

    val LOOK get() = HelpScreen(
        "Wygląd", "Twój motyw w całej aplikacji. Motyw przynosi też swoje pismo i efekt dotknięcia.",
        listOf(
            HelpTopic("Mój motyw", listOf(s("Stuknij kafelek motywu — zmiana jest od razu.", Mock.TAP), s("Zaznacz „Używaj motywu ${G.gen}”, żeby wrócić do motywu ${G.gen}.", Mock.CHECK))),
            HelpTopic("Efekt dotknięcia", listOf(s("Stuknij kartę: Luxury fale, Perła iskry, Neon laser, Kod znaki, Gaming trafienie.", Mock.TAP))),
            HelpTopic("Własne motywy", listOf(s("Stuknij [[+ Nowy motyw]].", Mock.TAP, "+ Nowy motyw"), s("Ułóż kolory, tło, styl i tapetę, stuknij [[Zapisz motyw]].", Mock.MENU)), premium = true),
            HelpTopic("Inny motyw w jednej grupie", listOf(s("Otwórz ${HowTo.path("Ustawienia", G.ALL.NomPl)}, przy grupie stuknij ${HowTo.OPEN} i wybierz „Wygląd”.", Mock.MENU))),
        ),
    )

    val CIRCLE_LOOK get() = HelpScreen(
        "Wygląd ${G.gen}", "Motyw ${G.adj("tego", "tej", "tego")} ${G.gen} i Twój wybór w ${G.adj("nim", "niej", "nim")}. Owner może ustawić motyw dla wszystkich i go zablokować.",
        listOf(
            HelpTopic("Mój motyw w ${G.adj("tym", "tej", "tym")} ${G.loc}", listOf(s("Stuknij kafelek motywu.", Mock.TAP))),
            HelpTopic("Motyw ${G.gen} i blokada", listOf(s("Wybierz motyw ${G.gen}.", Mock.TAP), s("Przełącz „Zablokuj”, żeby wszyscy widzieli ten sam.", Mock.TOGGLE)), who = "Owner i role z uprawnieniem „Motyw ${G.gen}”."),
            HelpTopic("Motywy ${G.gen} z tapetą", listOf(s("Stuknij [[+ Nowy motyw ${G.gen}]].", Mock.TAP, "+ Nowy motyw")), premium = true),
        ),
    )

    val THEME_EDITOR get() = HelpScreen(
        "Edytor motywu", "Własny motyw: kolory, tło, styl, efekt i tapeta. Cała aplikacja od razu pokazuje zmiany.",
        listOf(
            HelpTopic("Kolory", listOf(s("Stuknij pole 1, 2 albo 3.", Mock.TAP, "1 · Akcent"), s("Wybierz kolor z palety pod spodem.", Mock.TAP))),
            HelpTopic("Tło", listOf(s("Wybierz „Ciemne” albo „Jasne”.", Mock.TAP, "Ciemne"), s("Przesuń suwaki odcienia i ilości koloru.", Mock.SWIPE))),
            HelpTopic("Styl i efekt", listOf(s("Wybierz styl obwódek i efekt dotknięcia.", Mock.TAP, "Pasy"))),
            HelpTopic("Tapeta", listOf(s("Wybierz „Wzór z kolorów” albo „Zdjęcie”.", Mock.TAP, "Zdjęcie"), s("Ustaw kadr i przyciemnienie suwakami.", Mock.SWIPE))),
            HelpTopic("Zapisywanie", listOf(
                s("Wpisz nazwę motywu — bez niej zapis pokaże pole nazwy na czerwono.", Mock.TYPE, "Mój motyw"),
                s("Stuknij [[Zapisz motyw]] na dole ekranu albo [[Anuluj]], żeby wrócić do poprzedniego.", Mock.TAP, "Zapisz motyw"),
            )),
            HelpTopic("Usuwanie", listOf(s("Na końcu ekranu stuknij [[Usuń motyw]] i potwierdź. Motyw ${G.gen} zniknie u wszystkich.", Mock.TAP, "Usuń motyw"))),
        ),
    )

    val PLATFORM get() = HelpScreen(
        "Platform Admin", "Wszystkie ${G.ALL.nomPl} na serwerze, ich moduły i przywileje kont.",
        listOf(
            HelpTopic("Szukanie ${G.gen}", listOf(s("Wpisz nazwę ${G.gen} albo Ownera — lista zawęża się po każdej literze.", Mock.TYPE, "Pac"))),
            HelpTopic("Moduły i Premium ${G.gen}", listOf(s("Stuknij ${HowTo.OPEN} przy ${G.loc}.", Mock.TAP, "›"), s("Przełącz moduł albo „Premium ${G.gen}: motywy”.", Mock.TOGGLE))),
            HelpTopic("Premium konta i ${G.adj("darmowy", "darmowa", "darmowe")} ${G.nom}", listOf(
                s("Wpisz e-mail albo imię i stuknij podpowiedź.", Mock.TYPE, "ula"),
                s("Stuknij [[Przyznaj]], [[Nadaj]] albo [[Odbierz]].", Mock.TAP, "Przyznaj"),
            )),
            HelpTopic("Kod resetu dla Ownera", listOf(s("Wpisz e-mail Ownera i stuknij [[Utwórz kod]].", Mock.TAP, "Utwórz kod"))),
            HelpTopic("Błędy i pomysły", listOf(s("Stuknij ${HowTo.OPEN} w karcie ##Błędy i pomysły##.", Mock.TAP, "›"))),
        ),
    )
}

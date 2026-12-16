# Rejestr błędów AMBiFy

Zgłoszenia Michała z dosłownym tekstem zgłoszenia i analizą przyczyny. Każdy otwarty błąd wchodzi do najbliższego wydania.
Po naprawie: status „naprawiony w X.Y.Z”, wpis zostaje (historia).

Statusy: **otwarty** → **w TEST** (naprawa na AMBiFy TEST) → **naprawiony w X.Y.Z** (na PROD).

**Stan w aplikacji (od 0.8.1, pilnuje Claude):** linia `- **Stan:**` jest źródłem prawdy dla statusu zgłoszenia w bazie —
po każdej zmianie rejestru `server/deploy/register-sync.py` zapisuje stany, a serwer (PROD i TEST) przepisuje je
do bazy w ciągu minuty. Zgłoszenie z telefonu łączy linia `- **Aplikacja:** PROD 1a2b3c4d` (PROD/TEST + początek id
zgłoszenia, kilka po przecinku). Słowa w linii „Stan”:
- `w analizie` — patrzę na to albo czeka na decyzję Michała (telefon: „W analizie”);
- `przyjęty` — w rejestrze, do naprawy („Przyjęte · B-NNN”);
- `w naprawie 0.8.1` — naprawa trwa, wejdzie w 0.8.1 („W naprawie”);
- `naprawiony 0.8.1` — naprawa jest w 0.8.1; „Naprawione” serwer ustawia sam, gdy 0.8.1 wyjdzie na PROD;
- `odrzucony — komentarz` — tylko po decyzji Michała; komentarz widzi zgłaszający.

---

## B-001 · Plan lekcji na ½ szerokości: dziecko wychodzi poza widget
- **Zgłoszenie (oryginał):**
  > widget plan lekcji (pól szerokości)- jeśli >1 dziecko to przełaczanie dzieci musi być możliwe a obecnie dziecko wychodzi poza widget.
- **Zgłoszony:** 25.11.2026 (po 0.7.7)
- **Status:** naprawiony w 0.7.8 (PROD 26.11.2026)
- **Co się dzieje:** przy >1 dziecku przełącznik dzieci (chipy z awatarem i imieniem) jest szerszy niż połówka widgetu; drugie dziecko wystaje poza kartę.
- **Przyczyna:** `PersonSwitch` w `app/.../features/home/LessonsWidget.kt` układa wszystkie dzieci w jednym rzędzie (przewijanym w bok), z imionami przy ≤2 dzieciach — nie sprawdza szerokości widgetu.
- **Naprawa (uzgodniona na kanwie, plansza 4):** na ½ szerokości strzałki „‹ dziecko ›” jak przy miejscach w Pogodzie (+ przesunięcie palcem), imię i nazwisko w dwóch liniach.

## B-002 · Pogoda: Średnia prawie nie różni się od Dużej
- **Zgłoszenie (oryginał):**
  > Widget pogoda - pomiędzy średnią a duża opcją praktycznie nie ma różnic poza 1 pozycją, która nie zmienia rozmiaru. Po co nam w takim razie średnia?
  > Moze dać na stałe jutro a w średniej usunąć tnapisy pod deszcz ?
  > Albo pozbywamy się średniej - ale wolałbym zobaczyć najpierw jak będzie wygladać bez tych napisów - kanwa najpierw.
- **Zgłoszony:** 25.11.2026
- **Status:** naprawiony w 0.7.8 (PROD 26.11.2026)
- **Co się dzieje:** Duża ma tylko jedną kolumnę więcej („Jutro”) przy tej samej wysokości.
- **Przyczyna:** `WeatherWidget.kt` — różnica rozmiarów to tylko `if (widget.height == LARGE)` dla kolumny „Jutro”.
- **Naprawa (kanwa, plansza 2):** Średnia: 4 godziny + Jutro, bez linii „odczuwalna · pochmurno” i bez % pod godzinami (do porównania układ z temperaturą na środku). Duża: + odczuwalna, wilgotność, ciśnienie, wschód/zachód, % godzinowo, 3 kolejne dni. Kolorowe ikony. Stuknięcie → prognoza 16 dni (plansza 5).

## B-003 · Platform Admin: po przyznaniu e-mail zostaje w polu, brak potwierdzenia
- **Zgłoszenie (oryginał):**
  > Po dodaniu wyglądu premium dla użytkownika jego email powinien zniknąć z pola adresu i powinno pojawiać się potwierdzenie.
- **Zgłoszony:** 25.11.2026
- **Status:** naprawiony w 0.7.8 (PROD 26.11.2026)
- **Co się dzieje:** po „Przyznaj” pole e-mail się nie czyści, a komunikat pojawia się tylko na górze ekranu (poza widokiem przy przewiniętej liście).
- **Przyczyna:** `EmailAction` w `app/.../features/platform/PlatformScreen.kt` nie czyści swojego stanu po sukcesie; `notice` jest wspólny dla całego ekranu i nie znika po wyjściu.
- **Naprawa (kanwa, plansza 4):** komunikat sukcesu w karcie, pole czyszczone; przy błędzie pole zostaje. Komunikat znika po kolejnym wpisie i po wyjściu z ekranu. Jedna karta Premium z Przyznaj/Odbierz, podpowiedź pokazuje „ma / bez Premium” (to samo dla darmowej społeczności).

## B-004 · Wygląd: kafelek „Jak w społeczności” myli się z motywem Luxury
- **Zgłoszenie (oryginał):**
  > Motyw "Jak w społecznmości" - to jest mylkące szczególnie skoro ma ikonę jak motyw luxury. Ja bym to dał chyba jako checkbox z tekstem: "Używaj motywu danej społeczności" (default) a jak ktoś  wybiuerze inny to tutaj pteszek z aautomatu znika.
- **Zgłoszony:** 26.11.2026
- **Status:** naprawiony w 0.7.8 (PROD 26.11.2026)
- **Co się dzieje:** w Ustawienia → Wygląd → Mój motyw pierwszy kafelek „Jak w społeczności” wygląda jak zwykły motyw (w Społeczności testowej/Pacakach — dokładnie jak Luxury), więc nie wiadomo, że to „brak własnego wyboru”.
- **Przyczyna:** `AccountThemeScreen` w `app/.../features/settings/ThemeScreens.kt` (ok. l. 168–173) wstawia „Jak w społeczności” jako `TileItem` na równi z motywami i maluje go paletą motywu bieżącej społeczności (`session.paletteOf(state, it.theme)`, domyślnie `Palettes.LUXURY`).
- **Naprawa (propozycja Michała):** zamiast kafelka — pole wyboru „Używaj motywu danej społeczności” nad kafelkami, domyślnie zaznaczone (`accountTheme == null`). Wybór dowolnego motywu z kafelków sam odznacza pole (ustawia motyw konta); zaznaczenie pola z powrotem = `setAccountTheme(null)`. Gdy pole zaznaczone, żaden kafelek nie jest wyróżniony. Słowo „społeczność” wg decyzji o nowej nazwie. Zmiana wyglądu → najpierw dorysować na kanwie. Pomoc ekranu Wygląd uwzględnia pole.

## B-005 · Edytor motywu: po „Anuluj” tapeta znika z wyraźnym opóźnieniem
- **Zgłoszenie (oryginał):**
  > przy tworzeniu nowego motywu, jeśli dodam tapetę ale finalnie stuknę anuluj to tapeta znika po widocznie dłuższym czasie. Chciałbym żeby od tegop zaczynało się przywracanie starych ustawien bo to najbardziej widoczne,
- **Zgłoszony:** 26.11.2026
- **Status:** naprawiony w 0.7.8 (PROD 26.11.2026)
- **Co się dzieje:** po „Anuluj” (i po strzałce wstecz) ekran wraca, ale tapeta z podglądu i kolory edytowanego motywu zostają jeszcze przez ok. 0,7 s.
- **Przyczyna:** podgląd na żywo jest wyłączany w `DisposableEffect { onDispose { session.previewTheme(null) } }` w `ThemeEditorScreen` (`app/.../features/settings/ThemeScreens.kt`). `onDispose` wykonuje się dopiero, gdy ekran edytora całkiem zniknie — po domyślnej animacji przejścia `NavHost` (zanikanie ok. 700 ms, `AppNavHost.kt` nie ustawia własnych przejść). Do tego czasu `Luxury.palette` (z tapetą, którą rysuje `WallpaperLayer`) to wciąż edytowany motyw.
- **Naprawa:** wywołać `session.previewTheme(null)` od razu w chwili wyjścia — w „Anuluj”, strzałce wstecz, `BackHandler` i przy stuknięciu paska modułów — zanim ruszy nawigacja; `onDispose` zostaje jako zabezpieczenie. Kolejność przywracania wg Michała: najpierw tapeta (najbardziej widoczna), potem kolory — tzn. `WallpaperLayer` ma od razu brać tapetę z prawdziwego motywu (bez przejścia), a reszta palety może zmienić się razem z przejściem ekranu. Po „Zapisz motyw” bez zmian (motyw zostaje).

## B-006 · Ekran nowej osoby bez kręgu nie jest w stylu Luxury
- **Zgłoszenie (oryginał):**
  > ekran dla noweo usera (bez kręgu jest beznadziejny) powinien być w stylu Luxury a jest jakiś taki nijaki,
- **Zgłoszony:** 26.11.2026 (po 0.7.8)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST (0.7.91–0.7.92, 26.11.2026) · plan: 0.7.9 — nowa oprawa także logowania, rejestracji, dołączenia z kodem i nowego hasła (kanwa 0.7.9, plansze 5–6)
- **Co się dzieje:** ekran „Witaj, …! Nie należysz jeszcze do żadnego kręgu” (wybór „Załóż krąg” / „Dołącz do kręgu”) wygląda jak ekran logowania: czarne tło, zwykłe przyciski Material, pola bez złotych kart.
- **Przyczyna:** `StartScreen` w `app/.../features/auth/AuthScreens.kt` używa `AuthLayout` (stałe czarne tło `Color.Black`, bez `LuxuryCard`, bez fal/efektów) i `StartChoice` (Material `Button`/`OutlinedButton` z zaokrągleniem 20 dp i kolorami `AuthColors`, w tym niezwiązane z motywem `Tonal #3B4258`). Ekran powstał razem z logowaniem, przed złotymi kartami.
- **Proponowana naprawa:** przerobić na styl aplikacji — tło motywu, dwie `LuxuryCard` („Załóż krąg” z polem nazwy i złotym przyciskiem, „Dołącz do kręgu” z polem kodu), nagłówek pismem motywu, logo AMBiFy; kolory z palety zamiast `AuthColors.Tonal`. Przy okazji ujednolicić rejestrację i reset hasła. Zmiana wyglądu → najpierw makieta na kanwie do akceptacji.

## B-007 · Filipa (kids, Realme) wylogowało
- **Zgłoszenie (oryginał):**
  > Filip mówi, że go wylogowało - możesz to sprawdzic ?
- **Zgłoszony:** 26.11.2026 (PROD 0.7.8)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST (0.7.91–0.7.92, 26.11.2026) · plan: 0.7.9 — zrobione (1) serwer: poprzedni token działa, dopóki telefon nie użyje nowego (najdłużej 7 dni), V017; (2) `commit()` zamiast `apply()`; (3) wpis „wylogowanie: …” w logu kids. Do zrobienia przez Michała: (4) bateria AMBiFy na Realme Filipa „Bez ograniczeń”.
- **Co się dzieje (logi kids, `/var/lib/ambify-monitor`, telefon RMX3493):** ostatnia udana wysyłka 26.11 07:55. Potem przez 7,5 h zero wysyłek i zero wpisów „wysyłka nieudana” (choć telefon był używany 13:44–15:11). 15:22:01 Filip otwiera AMBiFy (jeszcze 0.7.7) → 15:22:03 „wysyłka nieudana: ServerError: Zaloguj się ponownie.” → serwer odrzucił też odświeżenie sesji → aplikacja wylogowała. 15:22:46 samoaktualizacja do 0.7.8 (nie ona wylogowała — była 40 s później). Wdrożenie serwera 0.7.8 o 9:27 nie ruszało sesji (inni nie zostali wylogowani).
- **Przyczyna (najbardziej prawdopodobna):** jednorazowe tokeny odświeżania. Każde odświeżenie (co ≥1 h, token dostępu żyje 60 min) daje nowy token odświeżania, a stary od razu przestaje działać (`AccountService.refresh`). Jeśli serwer zmienił token, ale telefon nie zapisał nowego — odpowiedź zgubiona przy przełączaniu Wi-Fi/LTE albo słabym zasięgu (limit 6 s), albo Android (Realme agresywnie ubija procesy) zabił aplikację zanim `SharedPreferences.apply()` zapisało token na dysk — przy następnym odświeżeniu telefon wysyła stary token → 401 → wylogowanie. Inne możliwe (nie do sprawdzenia bez dostępu do bazy PROD): ktoś wylogował Filipa w „Członkowie”/„Urządzenia”, reset hasła Filipa, logowanie na jego konto z telefonu o tej samej nazwie.
- **Poboczne:** między 7:55 a 15:22 nie ruszyła ani jedna godzinna wysyłka w tle (brak nawet wpisu o błędzie) — WorkManager na Realme prawdopodobnie wstrzymany przez oszczędzanie baterii.
- **Proponowana naprawa:** (1) serwer: okres łaski — poprzedni token odświeżania działa jeszcze np. 2 min / do pierwszego użycia nowego (zapamiętać `prevTokenHash`); (2) aplikacja: zapis tokenów przez `commit()` (synchronicznie) zamiast `apply()`; (3) log w kids przy wylogowaniu z kodem błędu serwera (`session_expired` vs `unauthorized`), żeby następnym razem było wiadomo; (4) sprawdzić na Realme ustawienia baterii dla AMBiFy („Bez ograniczeń”).

## B-008 · Panel Platformy: plakietka „3 nowych” łamie się na litery
- **Zgłoszenie (oryginał):**
  > mam 3 nowych zgłoszęń błedów 3 nowych się rozjeżdża - zobacz screen
  >
  > na s24
- **Zgłoszony:** 26.11.2026 (TEST 0.7.92, S24, konto Platform Admin)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.94 — sprawdzone przez Michała 27.11 („jest ok”) · plan: 0.7.9
- **Co się dzieje:** na karcie „Zgłoszenia błędów” w panelu Platform Admin plakietka obok tytułu łamie się w trzy linie: „3 / nowyc / h”. Przez nią karta jest wysoka, a wiersz „Nowe: 3 · W naprawie: 0 · Wszystkie: 8” też zawija się w dwie linie. Przy okazji zła odmiana: powinno być „3 nowe” (2–4 → „nowe”, 5+ → „nowych”, 22–24 → „nowe”).
- **Przyczyna:** `PlatformReportsCard` w `app/.../features/platform/PlatformReports.kt:86-88`. Tytuł `LuxurySectionTitle("Zgłoszenia błędów")` (wersaliki z dużym odstępem liter) i plakietka `MessageChip` siedzą w jednym `Row` w kolumnie o `weight(1f)`, obok przycisku „>”. Tytuł zabiera prawie całą szerokość, a `MessageChip` nie ma `softWrap = false`/`maxLines = 1`, więc dostaje resztkę miejsca i zawija tekst po literach. Na S10+ (węższy font/skala) tego nie było widać. Odmiana: `if (fresh == 1) "nowe" else "nowych"` nie zna reguły 2–4.
- **Proponowana naprawa:** plakietkę przenieść pod tytuł (do wiersza ze statystykami albo osobno nad nim) i dać jej `maxLines = 1`. Statystyki skrócić do „3 nowe · 0 w naprawie · 8 razem”. Odmianę liczby wziąć z jednej funkcji (np. `plural(n, "nowe", "nowe", "nowych")`) — sprawdzić, czy taka już jest w projekcie. Drobna zmiana układu tej samej karty, zgodna z kanwą (plansza 4) — pokazać zrzut przed PROD.
- **Zrzut:** `docs/images/bledy/B-008.png`

## B-009 · „Moje zgłoszenia”: brak danych telefonu i Androida
- **Zgłoszenie (oryginał):**
  > Tam gdzie sa moje zgloszenia nie ma informacji o tel, androidzie ito
- **Zgłoszony:** 26.11.2026 (TEST 0.7.92, S24)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.96 — sprawdzone przez Michała 27.11 („Ok”) · plan: 0.7.9 — plansza 8; `MyReport` + appVersion/appCode/phone/android/network, zwinięta karta „Dołączone dane”, temat w pomocy MY_REPORTS
- **Co się dzieje:** szczegóły zgłoszenia w Ustawienia → Aplikacja → Błędy → Moje zgłoszenia pokazują tekst, ekran, zrzuty, stan i historię, ale nie pokazują tego, co aplikacja dołączyła: wersji aplikacji, telefonu, Androida i sieci. Okno zgłoszenia obiecuje „Co dołączymy (wersja, telefon, ekran)”, a potem użytkownik tego nigdzie nie widzi. Panel Platform Admin te dane pokazuje.
- **Przyczyna:** to luka w projekcie, nie w kodzie. Plansza 3 kanwy 0.7.9 (`Moje.dc.html`) nie miała tych danych, a kod zrobiono według kanwy. Serwer zapisuje je (`bug_reports`: app_version, phone, android, network), ale `MyReport` w `shared/.../Reports.kt:67` nie ma tych pól. `ReportService.mine` ich nie wysyła, a `MyReportScreen` (`app/.../features/reports/ReportScreens.kt:235`) nie ma ich czym pokazać.
- **Proponowana naprawa:**
  - dopisać do `MyReport` pola `appVersion`, `phone`, `android` i `network` z wartościami domyślnymi (starsze aplikacje je pominą); wypełnić je w `ReportService.mine`;
  - w `MyReportScreen` dodać zwiniętą sekcję „Dołączone dane” (wersja · telefon · Android · sieć), taką samą jak „Co dołączymy” w oknie zgłoszenia;
  - wersja kids: pole `kids` nadal NIE trafia do `MyReport`; test `aReportSentTwice…NeverSeesKids` musi nadal przechodzić;
  - zgłoszenie czekające na wysłanie pokazać z danych w telefonie (`NewReport` ma te pola);
  - zmiana wyglądu: najpierw dopisać ją do planszy 3 na kanwie do akceptacji i zaktualizować pomoc „?” (MY_REPORTS).

## B-010 · Pulpit: nazwa kręgu w nagłówku łamie się w środku słowa
- **Zgłoszenie (oryginał):** Claude zauważył to na zrzutach ze zgłoszeń TEST i zapytał, czy zapisać. Michał odpowiedział:
  > rodzaj moze ten sama ale inne miejsce wiec oddzielnie je rozwiazujemy
- **Zgłoszony:** 26.11.2026 (TEST 0.7.92, S24; zrzuty ze zgłoszeń Uli 23:02 i Pata 22:55)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.95 — sprawdzone przez Michała 27.11 („działa”) · plan: 0.7.9
- **0.7.94 — nie działa (Michał, 27.11, zgłoszenie z S10+ „b010” ze zrzutem `docs/images/bledy/B-010.jpg`):** „Druga społeczność test…” nadal ucięte przy 28 sp. Przyczyna: pomiar szerokości (`rememberTextMeasurer`) nie znał odstępów między literami z motywu (`LocalTextStyle`, 0,5 sp), więc liczył nazwę jako węższą, niż jest naprawdę, i uznawał, że się mieści.
- **0.7.95:** pomiar tym samym stylem co tekst (`LocalTextStyle.current.merge(…)`) + zabezpieczenie: gdy prawdziwy układ wciąż się nie mieści (`onTextLayout` → `hasVisualOverflow`), czcionka maleje o 1 sp, do 20 sp.
- **Co się dzieje:** nazwa kręgu na górze Pulpitu jest pisana dużą czcionką. Na S24 „Społeczność testowa” łamie się w środku słowa na „Społeczno / ść testowa”. „Druga społeczność testowa” skraca się do „Druga / społeczno…”, więc nie widać końca nazwy. Prawdziwe kręgi z długim pojedynczym słowem (np. „Pacakowie-Kowalscy”) będą wyglądać tak samo.
- **Przyczyna:** `HomeHeader` w `app/.../features/home/HomeHeader.kt:79-83`. Tytuł ma stałe 28 sp (`capped(28f)`) i `maxLines = 2`. Siedzi w wąskiej kolumnie między odznaką kręgu (60 dp), strzałką zmiany kręgu i przyciskiem „?”. Gdy jedno słowo jest szersze niż kolumna, Compose tnie je w dowolnym miejscu (bez dzielenia wyrazów), a trzecia linia zamienia się w „…”. Na S10+ czcionka systemowa jest mniejsza, więc tego nie było widać. To ten sam rodzaj problemu co B-008, ale w innym miejscu, więc naprawiamy go osobno.
- **Proponowana naprawa:**
  - tytuł zmniejsza się sam, aż najdłuższe słowo zmieści się w jednej linii (np. 28 → 20 sp, krokami), a dopiero potem łamie się między słowami; maks. 2 linie;
  - poniżej 20 sp zostaje „…” na końcu, a pełną nazwę widać po stuknięciu (przełącznik kręgów);
  - sprawdzić na S24 i S10+ z nazwami: „Społeczność testowa”, „Druga społeczność testowa”, „Pacakowie”.
  - Wygląd się nie zmienia (ta sama czcionka i układ), więc nie trzeba kanwy; przed PROD pokazać zrzut.
- **Zrzuty:** `~/.local/share/ambify-test/reports/3a818c40-512f-4e5a-935a-04ca88df6ec2/0.jpg`, `…/60febd9d-00cb-4129-8aaa-c5ae9c4163e6/0.jpg` (serwer TEST)

## B-011 · Złota kropka przy „Moje zgłoszenia” jest prawie niewidoczna
- **Zgłoszenie (oryginał):** z aplikacji TEST (Ula User, S24, ekran „Aplikacja”, 26.11 23:09, ze zrzutem). W panelu TEST ma numer B-104. Treść:
  > kropka przy moj3 zgloszenia jest niebwidoczna. może wykrzyknuk w kółku?

  W czacie dodał: „jest jeszcze bug dotyczaący kropki” / „B-104”.
- **Zgłoszony:** 26.11.2026 (TEST 0.7.92)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.97 (27.11.2026, po poprawce odświeżania) · plan: 0.7.9 — wariant A z planszy 9: niebieskie (kolor informacji) kółko 14 dp z „!”; STANDARD dla całej aplikacji: „masz tu coś do przeczytania albo zrobienia”
- **Co się dzieje:** przy „Moje zgłoszenia” (i wyżej, przy „Aplikacja” w Ustawieniach) jest kropka 8 dp w kolorze złota, tuż obok złotej liczby „2” i „›”. Na ciemnym tle ginie wśród innych złotych elementów i nie wygląda jak sygnał „masz odpowiedź”.
- **Przyczyna:** `NewsDot` w `app/.../features/reports/ReportScreens.kt:306` to 8 dp `Luxury.GoldBase`, czyli ten sam kolor co tekst obok. Jest użyta w `SettingsRow` (`SettingsScreens.kt:292`), w karcie hubu Ustawień (`:88`) i w wierszach listy (`ReportRow`). Kanwa (plansza 3) też miała małą kropkę.
- **Proponowana naprawa:** propozycja Michała: wykrzyknik w kółku. Np. kółko 18–20 dp z „!”, wypełnione kolorem innym niż złoto (kolor STAN/UWAGA z kanwy komunikatów), z opisem dla czytnika „Nowa odpowiedź”. Te same miejsca: hub Ustawień → Aplikacja → Moje zgłoszenia → wiersz zgłoszenia. Zmiana wyglądu: najpierw plansza na kanwie (2–3 warianty), zgodna z kanwą komunikatów; potem pomoc „?” (MY_REPORTS, APP), gdzie dziś jest mowa o „kropce”.

- **0.7.96 — nie widać „!” (Michał, 27.11):**
  > B-011 Nie ma żadnego wykrzyknika na koncie admina pomimo updatu jednego z błędów. Chcę testowac bez przełaczania
- **Przyczyna:** wygląd był dobry, ale lista moich zgłoszeń (`ReportsStore`) pobierała się tylko przy starcie aplikacji i na ekranie „Moje zgłoszenia”. Pat (Platform Admin) zmienił w panelu stan własnego zgłoszenia „b010” na „Wyjaśnione”, ale Ustawienia nadal miały starą listę, więc nie było czego oznaczyć.
- **0.7.97:** Ustawienia pobierają moje zgłoszenia przy każdym otwarciu.
## B-012 · Na dole wyjaśnionego zgłoszenia stoi instrukcja zamiast w pomocy
- **Zgłoszenie (oryginał):** z aplikacji TEST (Ula User, S24, ekran „Moje zgłoszenia”, 26.11 23:10, ze zrzutem). W panelu TEST oznaczone „W naprawie 0.7.92”. Treść:
  > Na dole tego ekranu sa jakies instrukcje o ponobum zgloszeniu zamiast w pomocy
- **Zgłoszony:** 26.11.2026 (TEST 0.7.92)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: dokończenie w 0.7.107 (zbudowane 03.12, czeka na S10+): okno „W naprawie” podpowiada następną wersję (np. 0.7.10 na PROD) i ostrzega pod polem, gdy wpisana wersja już wyszła · wcześniej: naprawiony w 0.7.9
- **Co się dzieje:** pod „Historią zgłoszenia” w zgłoszeniu ze stanem „Wyjaśnione” jest szary dopisek „Jeśli to jednak błąd, zgłoś go jeszcze raz z „?” na ekranie, którego dotyczy.” To instrukcja obsługi, a według standardu pomocy instrukcje są w „?”, nie na ekranie.
- **Przyczyna:** `MyReportScreen`, `app/.../features/reports/ReportScreens.kt:267-269`.
- **Proponowana naprawa:** usunąć dopisek z ekranu. W pomocy MY_REPORTS (`HelpContent.kt`) dodać zwinięty temat „Gdy błąd wraca” (1–2 kroki: otwórz ekran z błędem → „?” → „Zgłoś błąd”). Bez kanwy (tylko usunięcie tekstu).
- **Przy okazji (TEST):** zgłoszenie oznaczone „W naprawie” z wersją 0.7.92 od razu zmieniło się na „Naprawione w 0.7.92”, bo 0.7.92 jest już wydana. Tak działa zasada, ale w panelu łatwo o pomyłkę. Do rozważenia: w arkuszu „W naprawie” podpowiadać następną wersję (np. 0.7.93 na TEST, 0.8.0 na PROD) i ostrzegać, gdy wpisana wersja jest już wydana.

## B-013 · Owner mógł przejąć konto osoby z innych kręgów przez reset hasła
- **Zgłoszenie (oryginał):** wyszło z rozmowy o resecie hasła online. Michał zapytał:
  > Poza tym jełśi ktoś będzie członkiem 10ciu kręgów to który owner ma mu dac kod ?

  Claude znalazł dziurę i zaproponował łatkę. Michał zdecydował:
  > tak blokujemy opcje resetu dla ownera z możliwościa przejęcia konta
- **Zgłoszony:** 26.11.2026
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST (serwer TEST, 26.11.2026) · plan: 0.7.9
- **Co się działo:** każdy Owner/Admin z wyższą rolą w DOWOLNYM kręgu osoby mógł utworzyć kod resetu jej hasła. Kod widzi tylko on, a e-mail osoby zna z listy członków. Mógł więc sam ustawić nowe hasło i zalogować się na jej konto, a tym samym wejść do wszystkich jej kręgów (np. Owner klubu do kręgu rodzinnego).
- **Przyczyna:** `AccountService.createResetCode` (`server/.../accounts/AccountService.kt`) sprawdzał tylko rolę w bieżącym kręgu (`requireManageable`). Hasło należy do konta, nie do kręgu.
- **Naprawa (zrobiona):**
  - **serwer:** kod dla innej osoby tylko wtedy, gdy należy WYŁĄCZNIE do tego kręgu i nie jest Platform Adminem. W przeciwnym razie 409 `other_circles` z tekstem: „Ta osoba należy też do innych kręgów. Nowe hasło może ustawić tylko ona albo zespół AMBiFy.” (aplikacja pokazuje go jak inne błędy na ekranie Członkowie). Kod dla siebie i kod od Platform Admina działają jak dotąd;
  - **test:** `CommunitiesTest.ownerResetsOnlySomeoneWhoBelongsToNoOtherCircle`;
  - **pomoc „?”:** Logowanie → „Zapomniane hasło” i Członkowie → „Rola i usuwanie osoby”.
- **Na później (plan „Odzyskiwanie konta”):** osoba z kilku kręgów, która zapomniała hasła, nie ma dziś sposobu, by z aplikacji poprosić zespół AMBiFy, bo zgłoszenia wymagają zalogowania. Opcje do planu: prośba z ekranu logowania zatwierdzana przez Ownera, kod e-mailem z własnej domeny (wolne: ambif.pl, ambify.com.pl, ambify.eu, ambify.net; ambify.pl zajęta do 16.01.2027), kod awaryjny przy rejestracji.

## B-014 · Widget Lekcje na Pulpicie pokazał wczorajszy plan (Bartek: 8:00 zamiast 8:50)
- **Zgłoszenie (oryginał):**
  > Jeszcze jedna rzecz własnie zauważyłem. AMbifY produkcyjne działało sobie w tle na telefonie. kiedy rano wywołałem aplikację, żeby sprawdzic na która godzinę namają dzieciaki to mieli na 8 rano. Dopiero jak ich obudziłem to Bartek powiedział, że ma na 8:50. Na widgecie jednak nadal pokazywało 8. Dopiero jak przełaczyłem gdziekolwiek (na plan lekcji) to sie zsynchronizowało i pokazało aktualne dane.
  > To spowodowało , że za wcześnie obudziłem Bartka do szkoły.
  > - Jakie są zasady odświeżania danych w planie lekcji ?
  > - Jak możemy zrobic żeby takich sytuuacji uniknąć ?
- **Zgłoszony:** 27.11.2026 (PROD 0.7.8, S24)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.93 (27.11.2026) · plan: 0.7.9 — WYSOKI priorytet (realna szkoda: dziecko obudzone za wcześnie).
- **Decyzja Michała (27.11):**
  > ja bym na pewno dodal kolejne pobranienie danych i ewentualne odświeżanie widgetów na 4 w nocy (raczej nikt nie doda zastępstw między 4 a 6 rano). Dodatkowo może to być przy każdym wywołaniu aplikacji.
- **Zrobione:**
  - serwer pobiera dziennik o 4:00 i 18:00 (`DiarySchedule`, test `nextUpdateAtFourAndEighteen`);
  - Pulpit pobiera plan przy każdym powrocie do aplikacji (`ON_RESUME`, nie częściej niż co minutę), przy zmianie dnia i co 15 min;
  - nowy `TimetableRefreshWorker` raz dziennie ok. 4:30 (z siecią) odświeża kopię planu w telefonie dla każdego kręgu z kopią, a wylogowanie go wyłącza;
  - teksty „codziennie o 18:00” → „o 4:00 i 18:00” (pomoc, ekran dziennika, „następne odświeżenie”).
  - Pkt 3 (03.12, TEST 0.7.110; kanwa Kalendarz plansza 11, Michał wybrał wariant B „cisza, gdy wszystko gra”): serwer wysyła `TimetableWeek.diarySyncedAt` (najstarsza udana aktualizacja dziennika kręgu); `DiaryUpdates.late()` = ostatnia zaplanowana aktualizacja (4:00/18:00) + 30 min jest nowsza niż udana → pomarańczowa uwaga na widgecie Lekcje (na pół szerokości krótko) i pasek „Plan może być nieaktualny” w Planie lekcji z „Sprawdź” (Owner/Admin → ustawienia z „Odśwież teraz”); bez połączenia — złoty komunikat zamiast szarego tekstu; test `aDiaryUpdateIsLateAfterHalfAnHourPastFourOrSix`.
- **Co się dzieje:** aplikacja była w tle z otwartym Pulpitem. Rano po powrocie widget „Lekcje” pokazał stary plan (8:00). Po przejściu na „Plan lekcji” i z powrotem dane się odświeżyły (8:50).
- **Przyczyna:** `HomeScreen` (`app/.../features/home/HomeScreen.kt:144-146`) pobiera plan tylko w `LaunchedEffect(communityId, needsTimetable)`, czyli tylko przy tworzeniu ekranu Pulpitu. Gdy Android trzyma aplikację w pamięci, powrót do niej nie tworzy ekranu od nowa, więc plan się nie odświeża. Odświeża się zegar (`now` co 30 s), więc etykiety „DZIŚ/JUTRO” się przesuwają, ale dane są sprzed wielu godzin. Przejście do innego modułu i powrót tworzy Pulpit od nowa, stąd „synchronizacja” po przełączeniu. Widget nie pokazuje też, z której godziny są dane.
- **Zasady dziś:**
  - serwer pobiera plan z dziennika raz dziennie o 18:00 (`DiarySchedule`, wybór Michała) albo po „Odśwież” w ustawieniach dziennika;
  - ekran „Plan lekcji” pobiera dane przy każdym wejściu;
  - Pulpit tylko przy utworzeniu ekranu;
  - bez sieci oba pokazują kopię z telefonu (`TimetableCache`).
- **Proponowana naprawa:**
  1. **Aplikacja (najważniejsze):** Pulpit pobiera plan przy każdym powrocie aplikacji na ekran (`ON_RESUME`), przy zmianie dnia i co ~15 min, gdy jest otwarty. To samo dla innych widgetów z danymi z serwera (pogoda, listy) — sprawdzić.
  2. **Serwer:** częstsze pobieranie z dziennika, np. dodatkowo o 6:00 (zastępstwa wpisywane wieczorem/rano) albo co 2 h w 6–20 — do decyzji Michała.
  3. **Widget:** gdy dane są starsze niż np. 3 h albo z kopii offline, mały dopisek „stan z 18:05” (zmiana wyglądu → kanwa).
  4. **Test:** aplikacja w tle przez noc → rano Pulpit pokazuje nowe dane bez przełączania.

## B-015 · Okno „Zgłoś błąd”: przyciski chowają się pod klawiaturą
- **Zgłoszenie (oryginał, w czacie):**
  > Dodatkowo zauważyłem , że zgłoszenie błędu nie dostosowuje się wielkością do otwartej klawiatury (lub nie ma przypietych przycisków) a miało to być standardem
- **Zgłoszony:** 27.11.2026 (TEST 0.7.94, S10+)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.95 — sprawdzone przez Michała 27.11 („działa — taki ma być standard”) · plan: 0.7.9
- **Co się dzieje:** podczas pisania opisu klawiatura zasłania „Anuluj” i „Wyślij”; trzeba ją schować albo przewinąć, żeby wysłać.
- **Przyczyna:** „Zgłoś błąd” to zwykły ekran (`SettingsLayout`), a przyciski były na dole karty, w przewijanej części, pod polem tekstowym, zrzutami i „Co dołączymy”. Standard „przyciski przypięte nad klawiaturą” (`PopupButtons`) był zrobiony tylko dla okien (`LuxuryPopup`), nie dla ekranów z formularzem.
- **Naprawa:** `SettingsLayout` dostał parametr `footer` — przyciski stoją pod przewijaną częścią, zawsze na ekranie i tuż nad klawiaturą (cała nawigacja ma `imePadding`). „Zgłoś błąd” używa go dla „Anuluj”/„Wyślij”.
- **Do sprawdzenia później:** inne ekrany z formularzem na `SettingsLayout` i przyciskiem na dole — przejrzeć i przenieść do `footer`.
- **Dokończenie w 0.7.10 (TEST 0.7.105, 02.12.2026, sprawdzone na S10+):** przegląd wszystkich ekranów z polami. Edytor motywu → `footer` (B-019). Formularz zajęć dodatkowych: przypięte „Anuluj | Zapisz” nad klawiaturą + standard formularzy (błąd pod polem, przewinięcie do pierwszego brakującego: Dla kogo / Nazwa / Kiedy). Logowanie, rejestracja, kod zaproszenia, reset hasła: pole z kursorem przewija się razem z miejscem do przycisku („Zaloguj” był pod klawiaturą). Okna (`LuxuryPopup`) miały to już od 0.7.7. Czeka na sprawdzenie Michała.

## B-016 · „Moje zgłoszenia”: brak oddzielenia między zgłoszeniami
- **Zgłoszenie (oryginał):** z aplikacji TEST (Pat, S10+, ekran „Moje zgłoszenia”, 27.11 11:28, ze zrzutem `docs/images/bledy/B-016.jpg`):
  > brak rozdzielenia pomiędzy zgłoszeniami. może być subtelne ale musi byc
- **Zgłoszony:** 27.11.2026 (TEST 0.7.94)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.97 (27.11.2026) · plan: 0.7.9
- **Co się dzieje:** zgłoszenia na liście w jednej karcie stoją jedno pod drugim bez żadnej linii; trudno ocenić, gdzie kończy się jedno, a zaczyna drugie.
- **Przyczyna:** kanwa (plansza 3) miała cienką linię między wierszami (`border-bottom`), a `ReportRow` w kodzie jej nie dostał.
- **Naprawa:** `ReportRow(divider = …)` rysuje `LuxuryDivider` (1 dp, kolor `Luxury.Divider`) nad każdym wierszem poza pierwszym — w „Moje zgłoszenia” i w panelu Platformy → Zgłoszenia.
- **0.7.95 — za subtelne (Michał, 27.11):**
  > jest ale chyba zbyt subtelne jednak - zrób taką samą linię ale podwójnie. Linia nad zgłoszeniem powinna być lekko zaokrąglona w dół na końcach a pod zgłoszeniem zaokrąglona w górę (mały łuk) - bez bocznych linii.
- **0.7.96:** każde zgłoszenie ma linię nad sobą (końce łukiem w dół) i pod sobą (końce łukiem w górę), łuk 7 dp, bez boków; między zgłoszeniami 6 dp przerwy, więc widać podwójną linię. `ReportRow` (`drawBehind`), także w panelu Platformy.
- **0.7.96 — za mały kontrast (Michał, 27.11):**
  > Te linie dają dokładnie taki efekt io jaki mi chodziło ale widoczne są tylkop przy bardzo jasnym ekranie - niue ma prawie w ogóle kontrastu
- **0.7.97:** kształt bez zmian; kolor linii zamiast `Luxury.Divider` (złoto 14 %) → `Luxury.GoldText` 45 %.

## B-017 · Panel Platformy: domyślnie powinien być filtr „Wszystkie”
- **Zgłoszenie (oryginał, w czacie):**
  > Chcę testowac bez przełaczania ale to podało nowy błąd - na platformie admina powinna być opcja sortowania "Wszytkie" ustawiona jako default
- **Zgłoszony:** 27.11.2026 (TEST 0.7.96)
- **Status:** naprawiony w 0.7.9 (PROD 27.11.2026) · wcześniej: w TEST 0.7.97 (27.11.2026) · plan: 0.7.9
- **Co się dzieje:** lista Platforma → Zgłoszenia otwiera się na filtrze „Nowe”. Nie ma filtru pokazującego wszystkie zgłoszenia naraz, więc po zmianie stanu zgłoszenie znika z widoku i trzeba przełączać filtry.
- **Przyczyna:** `Filter` w `PlatformReports.kt` miał tylko stany (Nowe, Przyjęte, W naprawie, Naprawione, Wyjaśnione), domyślnie `Filter.NEW`. Kanwa (plansza 4) też nie miała „Wszystkie”.
- **Naprawa:** nowy filtr `ALL("Wszystkie")` jako pierwszy i domyślny; pomoc PLATFORM_REPORTS wymienia „Wszystkie”.


## B-018 · Strona /zmiany: pogrubienia widać jako gwiazdki
- **Zgłoszenie:** Claude zauważył przy sprawdzaniu PROD 0.7.9 (27.11.2026). Michał: „dobra - to dopisz”.
- **Zgłoszony:** 27.11.2026 (PROD 0.7.9; było już w 0.7.8)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: na serwerze TEST (03.12.2026): `changelogPage` zamienia `**tekst**` na złote pogrubienie (`String.withBold()`, po zabezpieczeniu znaków), test `changelogPageShowsBoldInsteadOfStars`; /zmiany na TEST bez gwiazdek (zrzut sprawdzony) · na PROD z wydaniem serwera 0.7.10 · **naprawa zaakceptowana przez Michała 02.12 → 0.7.10**
- **Co się dzieje:** na stronie „Lista zmian” (`/zmiany`, link „Wszystkie zmiany ›” z „Co nowego”) słowa wyróżnione w `app/changelog.md` przez `**…**` pokazują się dosłownie z gwiazdkami, np. „\*\*prognozę na 16 dni\*\*”. 4 miejsca (1 w 0.7.8, 3 w 0.7.9).
- **Przyczyna:** `server/.../releases/AppReleases.kt` zamienia changelog na HTML (nagłówki, punkty, `escaped()`), ale nie obsługuje pogrubienia.
- **Proponowana naprawa:** po `escaped()` zamieniać `**tekst**` na `<strong>tekst</strong>` (regex nie przechodzący przez koniec linii); test w `server/src/test`; TEST → PROD razem z następnym wydaniem serwera.

## B-019 · Nowy motyw bez nazwy: „Zapisz motyw” nic nie mówi
- **Stan:** naprawiony 0.7.10
- **Aplikacja:** PROD 62449621
- **Zgłoszenie (oryginał, w czacie — błąd od Filipa):**
  > Najpierw kwestia błędów w aktualnym buildzie - mamy juz jeden bład od Filipa. jeśli nie wpiszesz nazwy nowego motywu to nie możesz go zapisac ale po kliknieciu zna zapisz nie wiesz co cie blokuje.
- **To samo z aplikacji PROD** (Filip, Realme RMX3493, Android 13, wersja kids 0.7.9, ekran „Wygląd”, 27.11, zrzut `docs/images/bledy/B-019.jpg`, zgłoszenie 62449621):
  > przy braku nazwy nie pokazuje co trzeba wpisać i nie przenosi cię do góry
- **Zgłoszony:** 27.11.2026 (PROD 0.7.9, telefon Filipa)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: w TEST 0.7.102 (02.12.2026): pole nazwy na czerwono + „Wpisz nazwę motywu.” pod polem, przewinięcie z zapasem i kursor; przyciski przypięte nad klawiaturą; „Usuń motyw” w karcie „Usuwanie” na końcu, z pytaniem. Sprawdzone na S10+ · czeka na sprawdzenie Michała · **naprawa zaakceptowana przez Michała 02.12 → 0.7.10**
- **Co się dzieje:** w edytorze motywu (Ustawienia → Wygląd → Nowy motyw) bez nazwy „Zapisz motyw” nie zapisuje, a na ekranie nic się nie zmienia — nie wiadomo, co blokuje.
- **Przyczyna:** `features/settings/ThemeScreens.kt` (edytor, ok. l. 540): przy pustej nazwie ustawia `notice = "Wpisz nazwę motywu."` i `isError` pola „Nazwa motywu”. Oba są na samej GÓRZE przewijanego ekranu (`SettingsLayout(notice = …)` + pierwsze pole karty), a przycisk jest na samym dole, pod kolorami, tapetą i suwakami — po przewinięciu w dół komunikatu ani czerwonego pola nie widać. Dodatkowo przyciski „Zapisz motyw / Anuluj / Usuń” są w przewijanej części, a nie przypięte nad klawiaturą (standard B-015).
- **Proponowana naprawa:** przy pustej nazwie przewinąć do pola „Nazwa motywu”, ustawić na nim kursor i pokazać pod nim „błąd pola” z kanwy Standardy („Wpisz nazwę motywu.”) zamiast paska u góry; przyciski przenieść do `SettingsLayout(footer = …)` (B-015). Ewentualnie: domyślna nazwa („Mój motyw”) — do decyzji Michała. Bez zmiany wyglądu poza standardami, więc bez nowej planszy.

## B-020 · Okno kręgu: za dużo opcji, nie da się przewinąć
- **Zgłoszenie (oryginał, w czacie):**
  > dodaj że ustawienia kręgu nam się rozrosły (mamy już sporo opcji a ekran jest nieprzesuwalny -
- **Zgłoszony:** 27.11.2026 (PROD 0.7.9)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: w TEST 0.7.106 (02.12.2026, wg planszy 10 Kalendarza): `LuxuryPopup` z przypiętym nagłówkiem (awatar kręgu, nazwa, rola), przewijany środek ze strzałką „więcej”, grupy LUDZIE / KRĄG / TYLKO U MNIE, „Nazwa i awatar kręgu” w jednym oknie (nazwa zmieniana z tego okna), na końcu oddzielone „Przekaż rolę Ownera” i „Opuść krąg”; prośby jako niebieska liczba. Pomoc „?” Kręgów zaktualizowana. Sprawdzone na S10+ (Owner) · czeka na sprawdzenie Michała · **naprawa zaakceptowana przez Michała 02.12 → 0.7.10**
- **Co się dzieje:** Ustawienia → Kręgi → stuknięcie kręgu otwiera okno z opcjami. U Ownera jest ich do 13 (Członkowie, Zaproszenia, Prośby, Moduły, Role i uprawnienia, Wygląd, Zdjęcia profilowe, Zmień nazwę, Awatar kręgu, Kalendarz Google, Ustaw jako bieżącą, Przekaż rolę Ownera, Opuść krąg). Okno nie przewija się, więc na mniejszym ekranie dolne opcje (m.in. „Opuść krąg”) są ucięte i niedostępne.
- **Przyczyna:** `features/settings/CommunitiesScreen.kt`, `CommunityPopup` (ok. l. 232): okno zbudowane ręcznie z `Dialog { Column(...) }`, bez `verticalScroll`. Nie używa `LuxuryPopup` (`ui/theme/LuxuryPopup.kt`), który ma przewijaną środkową część i przypięty nagłówek.
- **Proponowana naprawa:**
  1. Technicznie: przejść na `LuxuryPopup(header = { awatar + nazwa + rola }, …)` — środek się przewija, nagłówek zostaje, strzałka „więcej poniżej” jak w innych oknach.
  2. „Rozrosły się” (Michał): uporządkować okno, zanim Kalendarz doda kolejne pozycje (kategorie, przyjmowanie/wysyłanie wydarzeń z innych kręgów — C1). Propozycja do kanwy: grupy z nagłówkami, np. LUDZIE (Członkowie, Zaproszenia, Prośby), KRĄG (Moduły, Role i uprawnienia, Wygląd, Zdjęcia, Nazwa i awatar razem), MOJE (Kalendarz Google, Ustaw jako bieżącą), na dole oddzielnie Przekaż rolę / Opuść krąg. Albo zamiast okna — pełny ekran „Krąg”. Zmiana wyglądu → najpierw plansza ([[feedback-ui-consult-first]]).

## B-021 · Panel Platformy: „Przyjmij do rejestru” powinno samo nadać numer
- **Zgłoszenie (oryginał, w czacie):**
  > Dopisz do listy błąd admina - jak klikam do rejestru powinien z automattu wskakiwac bład z numerem. Ja nie przegladam rejestry wiec nie wiem jaki numer nadac - jak uznam że musimy nad tym popracować to klikam przyjmij do rejkestru i koniec.
- **Zgłoszony:** 27.11.2026 (PROD 0.7.9)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: serwer na TEST (03.12.2026): V018 (licznik `next_bug_number` w server_info, start max(B-027, najwyższy w bazie+1) — TEST: B-105; „Wyjaśnione” → „Odrzucone” (na łączu nadal `EXPLAINED` dla 0.7.9), kolumna `kind`), „Przyjmij” bez numeru = numer z licznika, odpowiedź PUT = zgłoszenie z numerem; 117/117 testów serwera. Aplikacja zbudowana (0.7.107, panel: jedno stuknięcie, „Odrzuć” z opcjonalnym komentarzem, filtr Błędy/Pomysły) — czeka na sprawdzenie na S10+ (odpięty 03.12) · **naprawa zaakceptowana przez Michała 02.12 → 0.7.10** · B-021a (rejestr w aplikacji, wspólna baza) — później, najpierw plansza
- **Co się dzieje:** „Przyjmij do rejestru” otwiera okno z polem „Numer w rejestrze błędów”. Na PROD pole ma tylko „B-”, bo żadne zgłoszenie nie ma jeszcze numeru; Michał nie zna numeracji rejestru (prowadzi go Claude w docs/09_Rejestr_bledow.md), więc nie wie, co wpisać.
- **Przyczyna:** `features/platform/PlatformReports.kt` (`Sheet.Accept`, ok. l. 221): podpowiedź = najwyższy numer spośród zgłoszeń w TEJ bazie + 1, a przy braku numerów samo „B-”. Baza nie zna rejestru (numery z czatu — B-018…B-021 — nie są w bazie), a TEST i PROD liczą osobno (na TEST jest już B-104). Serwer (`ReportService.update`, ACCEPTED) wymaga numeru od klienta.
- **Proponowana naprawa:** numer nadaje serwer: „Przyjmij do rejestru” = jedno stuknięcie (bez okna z polem), serwer bierze następny wolny numer z licznika (tabela/ustawienie `next_bug_number`, startowo ustawione na następny numer z rejestru przy wdrożeniu) i zwraca go („Przyjęte jako B-022.”). Numery z czatu Claude też bierze z tego licznika (np. przez endpoint Platformy albo przy wdrożeniu), żeby rejestr i baza się nie rozjechały. TEST ma osobny zakres (zostaje jak jest, np. B-1xx). Zmiana okna → pokazać Michałowi na kanwie przed kodem.

- **B-021a (Michał, 02.12.2026):**
  > Platform Admin powinien widzieć listę bugów z numerami, żeby móc w nie wejść i poznać szczegóły w aplikacji - to powinna być jedna Baza dla test i prod
  > jeżeli analizę i propozycję naprawy wpisuję wprost do rejestru (przez serwer) to tam też powinna być opcja decyzji czy propozycja jest ok, czy może nie ok - czy coś skomentować.
  - Rejestr w panelu Platform Admina (lista B-NNN + szczegóły: oryginał, zrzuty, przyczyna, propozycja, historia), jedna baza i numeracja TEST+PROD, przy propozycji naprawy decyzja Michała: OK / Nie OK / komentarz. Najpierw plansza.
  - **Część zrobiona w 0.7.12 (04.12.2026, TEST 0.7.123):** przyjęcie zgłoszenia pod istniejącym numerem — w szczegółach nowego zgłoszenia przycisk „To już jest w rejestrze…” → lista nadanych numerów (najnowsze na górze, z pierwszymi słowami zgłoszenia) → stuknięcie = „Przyjęte” z tym numerem, dymek „Dołączone do B-NNN.”. Tylko aplikacja (serwer od 0.7.10 przyjmuje podany numer i nie cofa licznika). Pomoc „?” panelu: temat „Ten sam błąd jeszcze raz”. Sprawdzone na S10+ (platform@ TEST). Reszta B-021a (rejestr w aplikacji, wspólna baza, decyzje) — później.

## B-022 · Plan lekcji: zawsze startuje od Bartosza, nie od osoby z telefonu
- **Stan:** naprawiony 0.7.10
- **Aplikacja:** PROD bc79a344
- **Zgłoszenie (oryginał):** z aplikacji PROD (Filip, Realme RMX3493, Android 13, wersja kids 0.7.9, ekran „Plan lekcji”, 27.11, zrzuty `docs/images/bledy/B-022.jpg`, zgłoszenie bc79a344):
  > Bartek wyskakuje jako pierwszy i (ja Filip) nie mogę tego zmienić i zawsze muszę zmienić na Filip nawet jak zmienię Wajdę w np. pulpit itd. i wrucę pojawia się Bartek
- **Zgłoszony:** 27.11.2026 (PROD 0.7.9)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: w TEST 0.7.101 (02.12.2026): `StudentChoice` — uczeń powiązany z kontem → ostatnio wybrany (per krąg) → pierwszy; widget „Lekcje” i „Jutro w szkole” też. Sprawdzone na S10+ (Owner/Admin/User) · czeka na sprawdzenie Michała · **naprawa zaakceptowana przez Michała 02.12 → 0.7.10**
- **Co się dzieje:** u Filipa Plan lekcji zawsze otwiera się na „Bartosz” (pierwszy na liście). Po przełączeniu na „Filip” i wyjściu do innego modułu (np. Pulpit) i powrocie znów jest Bartosz.
- **Przyczyna:** `features/timetable/TimetableScreen.kt` l. 128 i 206: `studentId` startuje jako `null`, a wtedy wybierany jest `students.firstOrNull()` (kolejność alfabetyczna). Wybór jest tylko w `rememberSaveable`, który znika przy powrocie na główny ekran modułu z paska (zasada „moduł = jego ekran główny”). `Student.memberId` (powiązanie ucznia z kontem) nie jest używane do wyboru domyślnego.
- **Proponowana naprawa:** domyślnie uczeń powiązany z moim kontem (`memberId == ja`); jeśli brak — ostatnio wybrany, zapamiętany w telefonie na stałe (per krąg), a dopiero potem pierwszy. Ta sama zasada dla widgetu „Lekcje” przy nowym dodaniu. Sprawdzić u Filipa, czy uczeń „Filip” ma ustawione powiązanie z jego kontem.

## B-023 · Sugestia: „społeczność” zamiast „krąg”
- **Stan:** naprawiony w 0.8.2
- **Aplikacja:** PROD 8a4ca242
- **Zgłoszenie (oryginał):** z aplikacji PROD (Filip, Realme RMX3493, Android 13, wersja kids 0.7.9, ekran „Kręgi”, 27.11, zrzut `docs/images/bledy/B-023.jpg`, zgłoszenie 8a4ca242):
  > nazwa społeczności nazywa się kręgiem (moim zdaniem społeczność lepiej brzmi)
- **Zgłoszony:** 27.11.2026 (PROD 0.7.9)
- **Status:** naprawiony w 0.8.2 (PROD 16.12.2026) · wcześniej: w TEST 0.7.195 (16.12.2026; ścieżki wg planszy 14 w całej aplikacji, poziom „wszystko” w Dostępie do listy) · plan: wydanie 0.8.2
- **27.11.2026 (Michał):** na razie nierozwiązane — powrót do „społeczności” mu się nie podoba, ale „krąg” podoba mu się coraz mniej. Szuka nowej nazwy (prompt do innych AI przygotowany w czacie). Nie wchodzi do 0.8.0, dopóki nazwa nie jest wybrana.
- **Decyzja (Michał, 27.11.2026):** każdy użytkownik sam wybiera, jak nazywa grupę u siebie (ustawienie aplikacji, nie grupy):
  > JA myslalem raczej w kontekscie decyzji usera na poziomie aplikacji. My miedzy soba to nazywamy kręgiem, filip ma ekipe, żona rodzinę a bartek [własne słowo]
  - pytanie przy pierwszym logowaniu (można pominąć) + zmiana w Ustawienia → Aplikacja → „Nazwa grupy”;
  - lista predefiniowana: Rodzina, Ekipa, Grono (decyzja 27.11) + „Własne…” od razu (odmiana zgadywana jak jednostki w 0.7.2, podgląd zdań, ręczna poprawka; w wielowyrazowej odmienia się pierwsze słowo);
  - domyślnie (pominięte pytanie): „Społeczność”;
  - teksty z serwera (strony, e-maile, „Co nowego”, odpowiedzi na zgłoszenia) — słowo neutralne;
  - **plan: osobne wydanie po 0.8.0** (ok. 200 miejsc w 29 plikach + pomoc „?”). Zgłoszenie Filipa → po wdrożeniu „Naprawione”.
- **Co się dzieje:** w aplikacji grupa nazywa się „krąg”, a Filip woli „społeczność” (tak nazywała się wcześniej).
- **Przyczyna:** świadoma decyzja o nazewnictwie, nie błąd w kodzie.
- **Proponowana naprawa:** jeśli Michał zmieni zdanie — zamiana słowa w całej aplikacji, pomocy i opisach (z odmianą: kręgu/kręgiem → społeczności/społecznością) w jednym wydaniu; jeśli nie — odpowiedź w panelu „To nie błąd” z wyjaśnieniem.
- **Decyzje Michała 10.12.2026 (kanwa Standardy, plansza 13):** D1 „Krąg” na liście (Rodzina, Ekipa, Grono, Krąg + Własne…); D2 obecni użytkownicy — okno po aktualizacji z tekstem Michała, informacją, gdzie to zmienić, i polem „Nie pytaj więcej” (bez ✓ wraca przy każdym uruchomieniu, [Nie, zostaw] = zostaje „Krąg”); D3 słowo zapisane na koncie; D4 teksty serwera — „grupa”; D5 słowo należy do osoby, Owner nie narzuca.
- **Naprawa (TEST 0.7.186):** `GroupWords` (wspólny moduł: gotowe słowa, zgadywanie odmiany, 9 form + rodzaj), migracja V025 (`users.group_word`, `group_word_ask`; konta sprzed 0.8.2 = „krąg” + pytanie 1b), `PUT /me/group-word`; w aplikacji obiekt `G` (wszystkie teksty i pomoc „?” biorą z niego formy), ekran wyboru (1–3), okno 1b, Ustawienia → Aplikacja → karta SŁOWA. Sprawdzone na S10+: okno 1b, własne słowo „banda kumpli”, nowe konto → ekran 1 → „Załóż ekipę”, „Nie pytaj więcej”. Zrzuty: `docs/images/bledy/B-023-po-1b.png`, `B-023-po-wlasne.png`, `B-023-po-start.png`.
- **Zmiana koncepcji (Michał, 10.12.2026, po teście 0.7.186):** jedna osoba bywa w kilku grupach, a nowa osoba nie wie z góry, do jakich trafi — słowo na całe konto nie ma sensu:
  > jedna osoba moze byc czlonkiem wielu kregow i wtedy zeby wszystkie nazywac rodzina to troche bez sensu. Poza tym osoba nie znajaca ambify nie wie do jakich grup bedzie nalezec w przyszlosci
  - decyzja: domyślnie wszędzie **„grupa”**; własne słowo **osobno dla każdej grupy** (u danej osoby); plansza 13b zaakceptowana („akceptuję, D6 tak, D7 po każdym, koduj”); D6 = kafelki Klasa i Drużyna; D7 = okno „Witaj w grupie” po każdym dołączeniu z kodem.
- **Naprawa (TEST 0.7.187–0.7.188):** migracja V026 (`memberships.group_word`, przepisanie słowa z konta do każdej grupy; NEW → brak pytania), `PUT /me/group-word` z `communityId`, słowo przy zakładaniu (`CreateCommunityRequest.groupWord`), `CommunitySummary.groupWord`. Aplikacja: `G` = słowo bieżącej grupy, `G.ALL` = „grupa” (teksty o wszystkich grupach, logowanie, start), `GroupWordScope` = ekrany innej grupy (popup ⋮, sekcje, motyw); ekran startowy z powitaniem („jak w jednym pokoju”), panel wyboru słowa od dołu, „Jak ją nazywasz?” przy zakładaniu, okno „Witaj w grupie”, Grupy → ⋮ → „Jak ją nazywam”, słowo pod nazwą grupy na liście, okno 1b o bieżącej grupie; karta SŁOWA i ekran 1 usunięte; pomoc „?” (Start, Grupy, Aplikacja, Pulpit, Logowanie). Sprawdzone na S10+: zakładanie „Orly” jako drużyna, dołączenie kodem do Pacakowie → okno → rodzina, popup Orly mówi „drużyna” przy bieżącej Pacakowie, zmiana Orly na klasę, okno 1b → Ekipa tylko dla bieżącej grupy. Zrzuty: `docs/images/bledy/B-023-po-zakladanie.png`, `B-023-po-witaj.png`, `B-023-po-lista.png`.
- **Zmiana 12.12.2026 (Michał, plansza 13b zaakceptowana):** w tekstach „Typ grupy” (zamiast „Jak ją nazywasz / nazywam”); kafelki bez zmian, bez wyjątków, typ osobny dla każdej osoby i grupy; okno 1b = informacja pokazywana raz („Nowość: typ grupy”, *Krąg* [✎ Zmień], [Rozumiem]); neutralne przykłady własnego słowa. Po teście na S10+: linia nad przyciskami złotych okien tylko, gdy treść się przewija (w krótkim oknie wyglądała jak ucięty tekst — dotyczy wszystkich okien); panel typu: przyciski przypięte nad klawiaturą (B-015), także w „Popraw odmianę”. TEST 0.7.191–0.7.192.

## B-024 · Start aplikacji: przez chwilę widać tapetę Premium zamiast czarnego ekranu
- **Stan:** naprawiony 0.7.10
- **Aplikacja:** PROD a6046a15
- **Zgłoszenie (oryginał):** z aplikacji PROD (Filip, Realme RMX3493, wersja kids 0.7.9, ekran „Pulpit”, 28.11, zrzut `docs/images/bledy/B-024.jpg`, zgłoszenie a6046a15):
  > podczas odpalania aplikacji jak ma się tapetę z premium to widać ją zamiast całego czarnego obrazu (to źle wygląda)
- **Zgłoszony:** 28.11.2026 (PROD 0.7.9)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: w TEST 0.7.100 (02.12.2026, wariant B „Szkło” bez szkła u góry) — czeka na sprawdzenie Michała · **naprawa zaakceptowana przez Michała 02.12 → 0.7.10**
- **Co się dzieje:** przy uruchamianiu, przy ustawionej tapecie (Premium), zamiast jednolitego czarnego ekranu startowego pokazuje się tapeta.
- **Przyczyna (wstępnie):** warstwa tapety (`ui/theme/WallpaperLayer.kt`) jest rysowana od razu pod ekranem startowym, zanim pojawi się właściwa treść; do potwierdzenia na TEST z tapetą.
- **Proponowana naprawa:** na czas ekranu startowego tło jednolite (kolor motywu), tapeta dopiero na Pulpicie/ekranach treści.
- **Uzupełnienie Michała (02.12.2026, pierwszy do naprawy w 0.8.0):**
  > Faktycznie jest tak że po uruchomieniu Ambify cały czas pozostajeę włączony górny pasek z powiadomieniami oraz pasek nawigacyjny abdroida. Te paski nie mają tła nie są modyfikowalne przez aplikację. Albo je ukryjemy i zjedziemy na sam dół paskiem aMbify (wtedy całe tło bedzie c zarne na splash) albo musimy odpalać splash z czarnym tłem i dopiero po wejsciu na pulpit ustawiac tapete.
  - Warianty do decyzji: (A) ukryć paski systemowe (tryb pełnoekranowy) i opuścić pasek modułów AMBiFy na sam dół; (B) splash zawsze na czarnym tle, tapeta dopiero po wejściu na Pulpit.
  - **Decyzja wstępna (02.12):** wariant B (splash czarny, tapeta od Pulpitu, pas w kolorze motywu pod paskami systemowymi) — Michał chce najpierw zobaczyć na TEST.

## B-025 · Edytor motywu: nie da się zmienić czcionki
- **Stan:** w analizie
- **Aplikacja:** PROD f3774f04
- **Zgłoszenie (oryginał):** z aplikacji PROD (Filip, Realme RMX3493, wersja kids 0.7.9, ekran „Edytor motywu”, 29.11, zrzut `docs/images/bledy/B-025.jpg`, zgłoszenie f3774f04):
  > nieda się zmienić tcionki
- **Zgłoszony:** 29.11.2026 (PROD 0.7.9)
- **Status:** otwarty · pomysł — decyzja Michała
- **Numer w panelu zgłoszeń (PROD):** B-027 — przy przyjęciu 03.12 serwer nadał kolejny numer zamiast B-025 (pole numeru zostało z samym „B-”); to ta sama sprawa.
- **Co się dzieje:** edytor ma kolory, styl i tapetę, ale nie ma wyboru pisma.
- **Przyczyna:** świadomy zakres edytora (25.11): pismo jest częścią gotowego motywu (`Luxury.HeadingFont`), własny motyw dziedziczy je bez wyboru. To nie błąd, tylko brak funkcji.
- **Proponowana naprawa:** jeśli Michał chce — w edytorze wybór pisma nagłówków z krótkiej listy (np. 4–6 krojów), najpierw plansza; inaczej w panelu „Odrzuć” z komentarzem.

## B-026 · Przyciski z obrysem na tapecie są prawie niewidoczne
- **Zgłoszenie (oryginał, w czacie, TEST 0.7.100, S10+, ekran „Edytor motywu”, zrzut `docs/images/bledy/B-026.png`):**
  > jest ok ale zobacz aktualny screen ekranu edycja motywu - czemu anuluj i usuń motyw są inne?
- **Zgłoszony:** 02.12.2026 (TEST 0.7.100; to samo na PROD 0.7.9 przy tapecie)
- **Status:** naprawiony w 0.7.10 (PROD 03.12.2026) · wcześniej: w TEST 0.7.102 (02.12.2026): standard przycisków zaakceptowany 02.12 (kanwa Standardy, plansza 9) — jeden `AppButton` (Główny/Zwykły/Niebezpieczny/Usuń w oknie/nieaktywny, 52 dp, pełny środek, efekt naciśnięcia), przerobione wszystkie przyciski aplikacji, stopki „Anuluj | akcja”, usuwanie na końcu treści; opis w docs/06_Luxury_Theme.md · czeka na sprawdzenie Michała
- **Co się dzieje:** pod kartami edytora są „Zapisz motyw” (pełny złoty) oraz „Anuluj” i „Usuń motyw” (sam szary obrys i szary napis). Te dwa stoją bezpośrednio na tapecie — wzór prześwituje, napisy zlewają się z tłem i wyglądają na wyłączone.
- **Przyczyna:** `FramedButton` (`features/timetable/DiaryScreens.kt:104`) to `OutlinedButton` z przezroczystym środkiem — zaprojektowany na ciemną kartę. Bez tapety tło ekranu jest ciemne, więc nie było tego widać; z tapetą (od 0.7.7) każdy taki przycisk poza kartą traci czytelność.
- **02.12 Michał:** „przycisk to przycisk — musi być jakiś standard” → propozycja standardu: kanwa Standardy, plansza 9.
- **Proponowana naprawa (pierwsza wersja):** `FramedButton` dostaje nieprzezroczysty środek w kolorze karty (na kartach bez zmian, bo kolor ten sam; poza kartą czytelny na każdej tapecie). Do tego (B-019/B-015) przyciski edytora przypięte w stopce nad klawiaturą. Sprawdzić inne przyciski z obrysem poza kartami.

## B-027 · (numer zajęty w panelu PROD przez B-025)
- Numer B-027 dostało w panelu zgłoszeń PROD zgłoszenie z B-025 („nieda się zmienić tcionki”). W rejestrze nie używać; kolejne numery od B-028.

## B-028 · Ekran ucięty prostą linią nad paskiem modułów (przerwa przy „garbie”)
- **Stan:** naprawiony 0.7.12
- **Aplikacja:** PROD af9650d3
- **Zgłoszenie (oryginał):** z aplikacji PROD (Michał, Samsung SM-S928B, Android 17, wersja 0.7.11, ekran „Aplikacja”, 04.12 11:19, zrzut `docs/images/bledy/B-028.jpg`, zgłoszenie af9650d3):
  > ekran pulpitu jest uciety nad paskiem nawigacji. jest widoczna przerwa. czy da sie go uciac nizej - wzdlu linii paska nawigacji (krzywej)?
- **Połączone z B-029** (04.12, decyzja Michała): z aplikacji PROD (Filip, Realme RMX3493, Android 13, kids 0.7.10, ekran „Pulpit”, 04.12 11:07, zrzuty `docs/images/bledy/B-028b.jpg`, `B-028c.jpg` — Filip zaznaczył przerwę na niebiesko, zgłoszenie 461824b4):
  > ucina trochę nad paskiem
- **Zgłoszony:** 04.12.2026 (PROD 0.7.10 i 0.7.11)
- **Status:** naprawiony w 0.7.12 (PROD 04.12.2026) · wcześniej: w TEST 0.7.122 (04.12.2026) · naprawa zatwierdzona przez Michała 04.12: dolny odstęp ekranów mniejszy o `CradleDepth` (`AppNavHost.kt`), treść pod szkłem garbu; sprawdzone na S10+ (Pulpit, Ustawienia, Plan lekcji, Listy)
- **Co się dzieje:** treść ekranu (karty, listy) kończy się prostą poziomą linią na wysokości szczytu „garbu” z logo. Po obu stronach garbu, między tą linią a złotą linią paska, zostaje pas ok. 15 dp, w którym widać tylko tapetę/tło — wygląda jak ucięty ekran.
- **Przyczyna:** `Scaffold` w `ui/navigation/AppNavHost.kt` daje ekranom dolny odstęp równy całej wysokości `ModuleBar` razem z garbem (`CradleDepth = 15.dp` w `ModuleBar.kt`). Garb jest tylko na środku, ale odstęp jest na całej szerokości.
- **Proponowana naprawa:** odstęp dolny ekranów mniejszy o `CradleDepth` (tylko gdy pasek jest widoczny) — treść dochodzi do złotej linii paska, a na środku chowa się pod szkłem garbu, więc jest ucięta wzdłuż krzywej. Sprawdzić końce przewijanych list (ostatni element nie może zostać pod garbem — dolny margines list ≥ 16 dp).

## B-029 · (połączone z B-028)
- **Stan:** naprawiony 0.7.12
- **Aplikacja:** PROD 461824b4
- Zgłoszenie Filipa „ucina trochę nad paskiem” (panel PROD: B-029) — ta sama sprawa co B-028, opis tam. W panelu przy naprawie oznaczyć oba.

## B-030 · Panel 0.7.9: „Przyjęte jako B-.” zamiast nadanego numeru
- **Stan:** naprawiony 0.7.10
- **Aplikacja:** PROD 9400723c
- **Zgłoszenie (oryginał):** z aplikacji PROD (Michał, Samsung SM-S928B, Android 17, wersja 0.7.9, ekran „Zgłoszenia”, 03.12 18:09, zrzut `docs/images/bledy/B-030.jpg`, zgłoszenie 9400723c):
  > zobacz numeracje
- **Numer w panelu zgłoszeń (PROD):** B-030 (04.12 przenumerowane z B-028 — w panelu B-028 i B-029 dostały zgłoszenia o pasku).
- **Zgłoszony:** 03.12.2026 (PROD 0.7.9 z serwerem 0.7.10)
- **Status:** naprawiony w 0.7.10 (zamknięte 04.12.2026 za zgodą Michała; od 0.7.10 dymek pokazuje numer nadany przez serwer, bez zmian w kodzie) · analiza: dotyczy tylko starej 0.7.9 z nowym serwerem; w 0.7.10 nie występuje
- **Co się dzieje:** w oknie „Przyjmij do rejestru” (0.7.9) pole numeru podpowiada samo „B-” (na PROD nie było jeszcze żadnego numeru). Po „Przyjmij” z tym „B-” dymek mówi „Przyjęte jako B-.”, a zgłoszenie dostaje B-027 — numer, którego w rejestrze nie było w planie (sprawa to B-025).
- **Przyczyna:** serwer 0.7.10 (B-021) traktuje „B-” jak brak numeru i nadaje kolejny z licznika; aplikacja 0.7.9 pokazuje w dymku to, co wpisano, a nie numer z odpowiedzi serwera. Podpowiedź „B-” w 0.7.9 wynika z tego, że na PROD żadne zgłoszenie nie miało numeru.
- **Proponowana naprawa:** nic w kodzie — 0.7.10 nie ma już pola numeru i dymek pokazuje numer od serwera („Przyjęte jako B-027.”). Po aktualizacji telefonu Michała problem znika. Zostaje kwestia przyjmowania z istniejącym numerem (sprawy już w rejestrze): w 0.7.10 nie da się go wpisać — do decyzji, czy dodać opcjonalne pole (B-021a / 0.7.11). → zrobione w 0.7.12: „To już jest w rejestrze…” (wybór z listy, bez wpisywania).

## B-031 · Ustawienia planu: mała ikonka dźwięku przy Filipie
- **Stan:** naprawiony 0.8.0
- **Aplikacja:** PROD 5f1874bd
- **Zgłoszenie (oryginał):** z aplikacji PROD (Michał, Samsung SM-S928B, Android 17, wersja 0.7.11, ekran „Ustawienia planu”, 04.12 15:39, 1 zrzut, id 5f1874bd):
  > czenu filip ma taka malabikonke dzwiekow?
- **Zgłoszony:** 04.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.139): przyciski uczniów w FlowRow — zawijają się do drugiej linii — Michał zaakceptował propozycję 05.12.
- **Analiza (05.12, po doprecyzowaniu Michała: „telefon normalny, głośniczek miniaturowy”, teraz OK):** rząd przycisków uczniów (TimetableScreen, StudentChips) jest jednym `Row` bez zawijania; S24 przy gęstości 510 = ~340 dp, kolejność Bartosz, Filip + szeroka czcionka nagłówków dawnego motywu → przycisk Filipa dostaje resztę miejsca, ostatni element (głośnik 20 dp) się proporcjonalnie zmniejsza. Teraz OK, bo złoty motyw ma węższą czcionkę. Propozycja: przyciski zawijają się do drugiej linii (FlowRow). Zrzut S10+ jak S24: `docs/images/bledy/B-031b.png`. Czeka na zgodę (bledy-080.md).

## B-032 · Ustawienia planu: tydzień się nie mieści (niedziela)
- **Stan:** naprawiony 0.8.0
- **Aplikacja:** PROD 2bd01dab
- **Zgłoszenie (oryginał):** z aplikacji PROD (Michał, Samsung SM-S928B, Android 17, wersja 0.7.12, ekran „Ustawienia planu”, 04.12 16:00, 1 zrzut, id 2bd01dab):
  > tydzuen sie nie zmiescil. xobacz niedziele
- **Zgłoszony:** 04.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.139): kółka dni dzielą szerokość (max 38 dp); po: `docs/images/bledy/B-032-po.png` — Michał zaakceptował propozycję 05.12.
- **Analiza (05.12):** ScheduleUi.kt — 7 kółek po 38 dp + odstępy 6 dp = 302 dp; przy gęstości 510 karta węższa, „Nd” ściśnięte. Zrzut `docs/images/bledy/B-032.jpg`. Propozycja: kółka dzielą szerokość po równo (max 38 dp). Czeka na zgodę (bledy-080.md).

## B-033 · Harmonogram ciszy: brak jednorazowej daty
- **Stan:** naprawiony 0.8.0
- **Aplikacja:** PROD 17dc024e
- **Zgłoszenie (oryginał):** z aplikacji PROD (Google octopus = Chromebook, wersja 0.7.12, ekran „Ustawienia planu”, 04.12 23:02, id 17dc024e):
  > Brakuje opcji daty - np jednorazowe ustawienie na 28 nastepnego roku
- **Zgłoszony:** 04.12.2026
- **Status:** zrobione w 0.8.0 (TEST 0.7.140, serwer V024): „Powtarzaj: Co tydzień / Jednorazowo”, pole „Dzień”, „minął”; stara aplikacja (API < 3) nie dostaje jednorazowych. Po: `docs/images/bledy/B-033-po.png`.
- **Analiza (05.12):** nowa funkcja; zrzut `docs/images/bledy/B-033.jpg`. Propozycja: „Powtarzaj: Co tydzień / Jednorazowo” + pole „Dzień”, po dniu wpis „minął”; zmiana serwera; najpierw makieta (plansza 15b). Czeka na zgodę (bledy-080.md).

## B-034 · Pulpit: nazwa kręgu łamie się w środku słowa przy powiększonym ekranie
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście 16b (05.12, S10+ ustawiony jak S24 Michała: `wm density 510`); Michał: „dopisz to jako błąd do 0.8.0”. Zrzut `docs/images/bledy/B-034.jpg`.
- **Zgłoszony:** 05.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.139): 20 → 16 sp, potem 1 linia z „…”; po: `docs/images/bledy/B-034-po.png` — Michał zaakceptował propozycję 05.12.
- **Co się dzieje:** w nagłówku Pulpitu „Społeczność testowa” wychodzi jako „Społecz / ność te…” — słowo pocięte, a potem i tak „…”.
- **Przyczyna:** `features/home/HomeHeader.kt` (B-010) zmniejsza nazwę 28 → 20 sp, aż każde słowo zmieści się w linii. Przy powiększonym rozmiarze wyświetlacza (ok. 340 dp szerokości) obok logo, strzałki, dzwonka i „?” zostaje tak mało miejsca, że „Społeczność” nie mieści się nawet przy 20 sp — pętla kończy na minimum, a `Text` łamie słowo.
- **Propozycja naprawy (do akceptacji):** gdy przy 20 sp któreś słowo się nie mieści, schodzić dalej do 16 sp; jeśli nadal nie — nazwa w jednej linii z „…” na końcu (bez łamania w środku słowa). Najpierw zrzut przed/po do akceptacji.

## B-035 · Widget Pogoda: „odczuwalna” styka się z „wiatr” przy powiększonym ekranie
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście B-034 (05.12, S10+ ustawiony jak S24 Michała: `wm density 510`, czcionka 1,0); Michał: „dopisz”. Zrzut `docs/images/bledy/B-035.png`.
- **Zgłoszony:** 05.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.141): „odczuwalna” w prawej kolumnie pod wiatrem, odstęp 12 dp między kolumnami, linie prawej kolumny w 1 wierszu (TextAutoSize 12 → 10 sp); po: `docs/images/bledy/B-035-po.png` — Michał zaakceptował propozycję 07.12.
- **Co się dzieje:** w widgecie Pogoda (rozmiar duży) w wierszu pod temperaturą „odczuwalna −1°” i „wiatr 10 km/h” stoją bez odstępu: „odczuwalna −1°wiatr 10 km/h”. Przy większej czcionce „wiatr 10 km/h” łamie się na 3 linie.
- **Analiza:** „odczuwalna −1°” była pod temperaturą w środkowej kolumnie (bez wagi) — szersza od „2°”, rozpychała środek; prawa kolumna (weight) zaczynała się bez odstępu i przy mniejszej szerokości łamała linie. Sprawdzone na S10+ przy `wm density 510`, czcionka 1,0 i 1,3.

## B-036 · Pasek modułów: napisy łamią się w środku słowa przy większej czcionce
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście B-035 (07.12, S10+ ustawiony jak S24: `wm density 510`, czcionka 1,3); Michał: „Dopisz i napraw zanim pójdziemy dalej”. Zrzut `docs/images/bledy/B-036.png`.
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.142); po: `docs/images/bledy/B-036-po.png`.
- **Co się dzieje:** „Ustawieni / a”, „Kalendar / z”, „Plan / lekcji” — napisy pod ikonami w dwóch liniach, słowa pocięte.
- **Analiza:** napis w ModuleBar miał `maxLines = 2`; gdy jedno słowo nie mieści się w szerokości przycisku, Compose tnie je w środku. Naprawa: 1 linia, `softWrap = false`, `TextAutoSize` 11 → 7 sp.

## B-037 · „Czeka na Ciebie”: liczba spada do drugiej linii
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście B-035 (07.12, jak wyżej); Michał: „Dopisz i napraw zanim pójdziemy dalej”. Zrzut `docs/images/bledy/B-036.png` (ten sam).
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.142); po: `docs/images/bledy/B-036-po.png`.
- **Co się dzieje:** nagłówek karty na Pulpicie: „CZEKA NA CIEBIE ·” w pierwszej linii, „5” w drugiej.
- **Analiza:** LuxurySectionTitle zawijał tekst obok przycisków. Nowa opcja `oneLine` (1 linia, `TextAutoSize` 12 → 9 sp, na końcu „…”); użyta w nagłówku karty i w nagłówkach modułów na ekranie „Czeka na Ciebie”.

## B-038 · Widget Pogoda: ucięta godzina w kafelku „słońce”, stykające się godziny
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście B-036 (07.12, S10+ `wm density 510`, czcionka 1,3); Michał: „Tak” (dopisać i naprawić). Zrzut przed: `docs/images/bledy/B-036-po.png` (dół widgetu).
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.143); po: `docs/images/bledy/B-038-po.png`.
- **Co się dzieje:** kafelek „słońce” pokazywał „7:30–15:2” (ucięte), w rzędzie godzin „12:00” i „15:00” prawie bez odstępu.
- **Analiza:** stałe rozmiary czcionki (13/12 sp) bez dopasowania do szerokości. Naprawa: FitText (1 linia, `TextAutoSize`): wartość kafelka 13 → 9 sp, etykieta 11 → 8 sp, godzina 12 → 9 sp; kolumny godzin z odstępem 2 dp z każdej strony.

## B-039 · Kalendarz: daty wyjazdu łamią się na liście dnia
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście 6d (07.12, S10+); Michał: „nie widzę co się łamie (jakie daty wyjazdu?)” → zrzut → „tak” (dopisać i naprawić). Zrzut przed: `docs/images/bledy/B-039.png`.
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.154); po (S10+ jak S24: `wm density 510`, czcionka 1,3): `docs/images/bledy/B-039-po.png`.
- **Co się dzieje:** lista dnia, wiersz wyjazdu: w kolumnie godziny „11–14.1”, a „2” w drugiej linii.
- **Analiza:** kolumna godziny ma 56 dp (pod „15:00”); zakres dat dwucyfrowych jest szerszy. Naprawa: przy wydarzeniach wielodniowych 1 linia, `softWrap = false`, `TextAutoSize` 12 → 8 sp; szerokość kolumny bez zmian.

## B-040 · Ekran startowy w poziomie: widać tylko logo
- **Zgłoszenie (oryginał):** „podczas uruchamiania aplikacji w poziomie splash screen źle się pokazuje - widać tylko logo apki” (Michał, 07.12). Zrzut (S10+, TEST 0.7.154, poziomo): `docs/images/bledy/B-040.png`.
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.165) — Michał zaakceptował propozycję 07.12; po: `docs/images/bledy/B-040-po.png`.
- **Co się dzieje:** w poziomie logo stoi nisko, pod nim „AMBiFy”, motto „Achieve. Manage. Balance.” jest ucięte u dołu, a „Powered by”, logo AMBiF i numer wersji są poza ekranem.
- **Analiza:** `modules/splash/Splashscreen.kt` układa wszystko w jednej kolumnie od stałego odstępu 135 dp od góry: logo 180 dp + napis + motto + „Powered by” 80 dp + wersja + 40 dp ≈ 560 dp wysokości. W poziomie telefon ma ok. 360–410 dp wysokości, więc dół wypada poza ekran (kolumna nie ma przewijania ani dopasowania do wysokości).
- **Propozycja naprawy:** gdy ekran jest szerszy niż wyższy — układ w dwóch kolumnach: po lewej animowane logo (mniejsze, ok. 140 dp), po prawej „AMBiFy”, motto, a niżej „Powered by” + logo AMBiF + wersja; wszystko wyśrodkowane w pionie, bez stałego odstępu 135 dp. Pion bez zmian.

## B-041 · Kalendarz: znacznik „czeka na zatwierdzenie” łamie się w dwie linie
- **Zgłoszenie (oryginał):** znalezione przez Claude przy teście B-039 (07.12, S10+ jak S24: `wm density 510`, czcionka 1,3); Michał: „B-041 też tak”. Zrzut przed: `docs/images/bledy/B-041.png`.
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.0 (TEST 0.7.165); po: `docs/images/bledy/B-041-po.png`.
- **Co się dzieje:** na liście dnia pod tytułem wydarzenia czekającego: „czeka na” w pierwszej linii, „zatwierdzenie” w drugiej.
- **Analiza:** `Tag` w CalendarScreen.kt miał stałe 10 sp i zawijał tekst. Naprawa: 1 linia, `softWrap = false`, `TextAutoSize` 10 → 7 sp (dotyczy też ŚWIĘTO / PRZERWA / WOLNE).

## B-042 · Widget Kalendarz (tydzień): wysokość nic nie zmienia, ● i ○ prawie nie do odróżnienia
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** „DODAJ BLAD - WYSOKOSC WIDGETU DLA KALENDARZA NIE MA ZNACZENIA (PRZYNAJMNIEJ DL A WERSJI 1 TYDZIEN a kroopi/kółka sa mało różniące się” (Michał, 07.12, po wydaniu 0.8.0).
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.184 (10.12.2026) · plansza 4c, wariant A (Michał 10.12): wysokość = liczba wierszy (Mała 1, Średnia 3, Duża 5), brakujące uzupełniają kolejne dni (do 14 dni) z nagłówkami „DZIŚ · CZW 10.12” / „JUTRO · …”; znacznik 8 dp — złota kropka / szare kółko. Pomoc „?” (widgety). Sprawdzone na S10+ jak S24: `docs/images/bledy/B-042-po.png`, `B-042-po-dni.png`.
- **Co się dzieje:** w widgecie „Kalendarz”, zakres Tydzień, pełna szerokość, karta ma tę samą wysokość niezależnie od Mała/Średnia/Duża. Kropka „jest coś Twojego” (●) i kółko „tylko inni” (○) wyglądają prawie tak samo.
- **Analiza:** `CalendarWidgets.kt`, `WeekRow`: wysokość jest tylko limitem wierszy listy wybranego dnia (2/4/6), a karta kurczy się do treści. Gdy wybrany dzień ma 0–2 wydarzenia, Mała, Średnia i Duża wyglądają identycznie. `Marker` ma 6 dp: pełna kropka obok obrysu 1,3 dp, na ciemnym tle przy tej wielkości różnią się kilkoma pikselami.
- **Propozycja naprawy (do akceptacji):** (1) wysokość = stała liczba miejsc pod paskiem dni: Mała = sam pasek dni + 1 wiersz, Średnia = 3 wiersze, Duża = 5 wierszy; gdy wybrany dzień ma mniej wydarzeń, dobieramy kolejne dni („jutro”, „śr. 9.12”) jak w liście nadchodzących, więc karta ma zawsze swoją wysokość. (2) znacznik większy (8 dp) i wyraźniej różny: ● złota kropka, ○ szare (Faint) kółko; albo liczba wydarzeń zamiast znacznika. Najpierw makieta.

## B-043 · Plan lekcji: stuknięcie w zajęcia dodatkowe nie otwiera ich edycji
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** „Kolejny błąd: kliknięcie w zajęcie dodatkowe z planu lekcji nie wchodzi w edycję tego ustawienia - z tego co pamietam to mielismy miec mozliwosc edycji w obie strony.” (Michał, 07.12).
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.174 (10.12.2026) · Michał: „rób” (10.12): stuknięcie w zajęcia w Planie lekcji (widok dnia i tygodnia) otwiera ich formularz, „Wstecz”/[Anuluj]/[Zapisz] wracają na plan (`Page.Form.back`); w Kalendarzu zajęcia na liście dnia, w agendzie i na osi czasu widoku Dzień otwierają formularz w Planie lekcji (`TimetableNavigation`); przy okazji bloki wydarzeń na osi czasu widoku Dzień otwierają szczegóły (wcześniej nie reagowały). Pomoc „?” (Plan lekcji, Zajęcia dodatkowe, Kalendarz). Sprawdzone na S10+, zrzut `docs/images/bledy/B-043-po.png`.
- **Co się dzieje:** na planie lekcji (widok dnia) wiersz zajęć dodatkowych nie reaguje na stuknięcie. W widoku tygodnia stuknięcie przenosi tylko do dnia. Edycja działa wyłącznie z listy [[Zajęcia dodatkowe]] (Edytuj).
- **Analiza:** `features/timetable/TimetableScreen.kt`: `ExtraRow` (widok dnia, ok. l. 525) nie ma `clickable`; w tygodniu (ok. l. 683) klik = `onDay(date)`. Formularz `ExtraFormScreen` jest dostępny tylko przez `Page.Extras → onEdit`. Z Kalendarza (wydarzenie z zajęć) też trzeba sprawdzić, dokąd prowadzi „Edytuj” — „w obie strony” = z planu do formularza zajęć i z Kalendarza do tego samego formularza.
- **Propozycja naprawy (do akceptacji):** stuknięcie w zajęcia na planie (dzień i tydzień) → `Page.Form(activity)` (dla tych, którzy mogą edytować; reszta → szczegóły tylko do odczytu); „Wstecz” wraca na plan, nie na listę. W Kalendarzu wydarzenie z zajęć → [[Edytuj]] otwiera formularz zajęć w Planie lekcji.

## B-044 · Kalendarz, widok tygodnia: brak linii oddzielających dni
- **Stan:** naprawiony 0.8.1
- **Aplikacja:** PROD adee3269
- **Zgłoszenie (oryginał):** „brakuje jakichs linii oddzielajacych dni. subtelne nie dochodzace do konca” (zgłoszenie z aplikacji PROD 0.8.0, Samsung SM-S928B, ekran Kalendarz, 07.12 16:00). Zrzut: `docs/images/bledy/B-044.jpg`.
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.173 (10.12.2026) · Michał: „rób” (10.12): między dniami widoku Tydzień cienka linia `Luxury.Faint` 35%, od kolumny daty (50 dp) do 24 dp przed prawą krawędzią. Sprawdzone na S10+, zrzut `docs/images/bledy/B-044-po.png`.
- **Co się dzieje:** w widoku Tydzień dni (1 PN, 2 WT, …) idą jeden pod drugim bez żadnego podziału; przy kilku wydarzeniach trudno zobaczyć, gdzie kończy się dzień.
- **Analiza:** `CalendarScreen.kt`, `WeekView` (ok. l. 1023): wiersze dni w kolumnie tylko z odstępem, bez `LuxuryDivider`.
- **Propozycja naprawy (do akceptacji):** między dniami cienka linia `Luxury.Faint` ok. 35% przezroczystości, z wcięciem — zaczyna się za kolumną daty i nie dochodzi do prawej krawędzi (jak w liście dnia).

## B-045 · Moje zgłoszenia: naprawione zostają na liście, nie da się ich usunąć
- **Stan:** naprawiony 0.8.1
- **Aplikacja:** PROD e3a49662
- **Zgłoszenie (oryginał):** „zostaje zrobione i nieda się usunąć naprawionego” (zgłoszenie z aplikacji PROD 0.7.12 kids, Realme RMX3493 — telefon Filipa, ekran Moje zgłoszenia, 07.12 15:46). Zrzut: `docs/images/bledy/B-045.jpg`.
- **Zgłoszony:** 07.12.2026
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.184 (10.12.2026) · plansza 4c, wariant A (Michał 10.12): otwarte na górze, Naprawione/Odrzucone w zwiniętej sekcji „Zamknięte (N)” na dole (kropka, gdy w środku jest świeża odpowiedź; stan zwinięcia w telefonie). Pomoc „?”. Sprawdzone na S10+: `docs/images/bledy/B-045-po.png`, `B-045-po-rozwiniete.png`.
- **Co się dzieje:** zgłoszenia „Naprawione w 0.7.10” stoją na liście razem z otwartymi i nie ma jak ich schować.
- **Analiza:** `features/reports/ReportScreens.kt` — lista pokazuje wszystkie zgłoszenia użytkownika od najnowszego; nie ma ani usuwania, ani archiwum. Dopuszczone było tylko usuwanie zrzutów przed wysłaniem.
- **Propozycja naprawy (do akceptacji):** zamknięte (Naprawione/Odrzucone) przechodzą do zwiniętej sekcji „Zamknięte (N)” na dole listy (bez usuwania z serwera — zostaje historia). Alternatywa: [[Ukryj]] na zgłoszeniu zamkniętym (ukrycie tylko na telefonie).

## B-046 · Przypomnienia: tylko gotowe czasy, nie da się wpisać własnego (np. 7 min, 2 tyg.)
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** „dodaj błąd, że w przypomnieniach (kalendarz) brakuje opcji wpisywania liczby i wyboru jednostek (min, godz, tydz). Tak żeby każdy mógł ustawić np (7 min przed, 2 tyg przed, 12 min przed etc...).” (Michał, 10.12, w czacie).
- **Zgłoszony:** 10.12.2026 (PROD 0.8.0)
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.171 (10.12.2026) · plansza 4b zaakceptowana 10.12 (siatka 2 × 4: „1 dzień”, „Inne”; liczba + min / godz. / dni / tyg.; do 30 dni): `ReminderDialog` (ExtraForm.kt) + `ReminderTime.kt` (jednostki, odmiana), `Reminder.MAX_MINUTES` = 30 dni także w Planie lekcji (serwer), teksty powiadomień zajęć jak w Kalendarzu, pomoc „?”. Sprawdzone na S10+ jak S24 (gęstość 510, czcionka 1,3): siatka w 2 liniach, błąd „Najwyżej 30 dni/4 tyg. wcześniej.” (`docs/images/bledy/B-046-blad.png`), podgląd (`B-046-po.png`), lista „2 tygodnie przed” (`B-046-lista.png`), ponowne otwarcie wraca do „Inne” 2 tyg.
- **Co się dzieje:** w oknie **Przypomnienie** (sekcja ##KIEDY##) są tylko chipy 5 / 15 / 30 / 45 min, 1 / 2 godz., „dzień wcześniej”. Nie da się ustawić 7 min, 12 min, 3 godz., 2 dni ani 2 tygodni.
- **Przyczyna:** `features/timetable/ExtraForm.kt`, `ReminderDialog` (ok. l. 637): stała lista `listOf(5, 15, 30, 45, 60, 120, 1440)`, brak pola liczby. To samo okno jest użyte w Kalendarzu (`CalendarForm.kt`) i w zajęciach dodatkowych Planu lekcji. Dane (`Reminder.minutesBefore`) już przyjmują dowolną liczbę minut — ograniczenie jest tylko w wyglądzie.
- **Ograniczenia do uwzględnienia:** serwer Kalendarza przyjmuje do 30 dni (`CalendarService.MAX_REMINDER_MINUTES`), serwer Planu lekcji tylko do 7 dni (`TimetableService` l. 744) — „2 tyg.” w zajęciach dodatkowych zostałoby odrzucone. `beforeLabel` (ExtraForm.kt l. 325) i `inMinutes` (ReminderScheduler.kt l. 74) nie znają tygodni ani odmiany („1 tydzień / 2 tygodnie / 5 tygodni”, „1 godzinę / 2 godziny”). Stara aplikacja pokaże 2 tygodnie jako „14 dni” — bez błędu.
- **Propozycja naprawy (do akceptacji, najpierw plansza):** zostają chipy najczęstszych czasów + chip [[Inny…]] → pole liczby (klawiatura numeryczna) i wybór jednostki „min / godz. / dni / tydz.”, podgląd zdania „Kalendarz: Wywiadówka za 2 tygodnie”. Walidacja wg standardu formularzy (puste / 0 / ponad 30 dni → czerwona ramka + komunikat pod polem). Ujednolicić limit Planu lekcji do 30 dni (serwer). Etykiety z odmianą w jednym miejscu (`beforeLabel` + powiadomienie). Aktualizacja pomocy „?” okna przypomnienia.

## B-047 · Kalendarz: przypomnienia wydarzeń w ogóle się nie odzywają
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** znalezione przez Claude przy analizie B-046 (10.12) — w kodzie; do potwierdzenia testem na S10+.
- **Zgłoszony:** 10.12.2026 (PROD 0.8.0)
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.169 (10.12.2026): `features/calendar/data/CalendarReminders.kt` planuje przypomnienia moje na 31 dni naprzód przy każdym zapisie kopii Kalendarza (zmiana, synchronizacja, także w tle co ~15 min), osobny slot na krąg, po restarcie telefonu wracają; wydarzenia czekające na zatwierdzenie — bez przypomnień; pomoc „?” uzupełniona. Sprawdzone na S10+: powiadomienie o czasie, zrzut `docs/images/bledy/B-047-po.png` · **Decyzja Michała (10.12):** wydarzenia całodniowe — „X przed” liczone od 8:00 w dniu wydarzenia.
- **Co się dzieje:** przypomnienie ustawione przy wydarzeniu Kalendarza zapisuje się i widać je w szczegółach („powiadomienie 15 min przed”), ale telefon go nie planuje — ani powiadomienie, ani budzik nie przychodzą.
- **Przyczyna:** `modules/timetable/ReminderScheduler.kt`, `refresh()` (l. 48) pobiera tylko tygodnie Planu lekcji (`api.timetable`) i planuje przypomnienia zajęć dodatkowych (osobno `ListReminders` dla List). Wydarzeń Kalendarza nikt nie czyta — serwer nie wysyła też przypomnień przez FCM. Przypomnienia Kalendarza (Premium) są więc dziś tylko zapisem.
- **Propozycja naprawy:** w `refresh()` dodatkowo wydarzenia Kalendarza z najbliższych 31 dni (z `CalendarRepository`, z powtórzeniami) → przypomnienia z `memberId == ja` w osobnym slocie (jak `SLOT_LISTS`); odświeżanie po zapisaniu/zmianie wydarzenia i przy synchronizacji. Do decyzji Michała: wydarzenia całodniowe — „X przed” liczone od północy czy od ustalonej godziny (np. 9:00 dnia wydarzenia / dnia wcześniej)? Test na S10+: powiadomienie i budzik, wydarzenie powtarzalne, zmiana godziny wydarzenia.

## B-048 · Plan lekcji, widok Tydzień: „teraz” przekreślone ramką bieżącej lekcji
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** „zobacz screen z s10 - napis teraz jest przekreslony obramowaniem.” (Michał, 10.12, w czacie; S10+, TEST 0.7.174, czcionka 1,1). Zrzut: `docs/images/bledy/B-048.png`.
- **Zgłoszony:** 10.12.2026 (to samo na PROD 0.8.0)
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.177 (10.12.2026): w `WeekCell` i w kafelkach dni (`DayPicker`, ten sam problem: data przecięta krawędzią przy czcionce 1,3) wysokość linii = rozmiar pisma, bez odstępu fontu, `TextAutoSize` do 70 %. Sprawdzone na S10+ przy czcionce 1,1 (`docs/images/bledy/B-048-po.png`) i jak S24 (gęstość 510, czcionka 1,3).
- **Co się dzieje:** w siatce tygodnia komórka trwającej lekcji ma złotą ramkę; drugi napis („teraz”, a w innych komórkach sala / „zast.”) schodzi na dolną krawędź — przy bieżącej lekcji ramka przecina „teraz”.
- **Przyczyna:** `TimetableScreen.kt`, `WeekCell`: komórka ma stałe 44 dp, a oba `Text` dziedziczą wysokość linii stylu domyślnego (24 sp). Dwie linie po 24 sp × czcionka 1,1 ≈ 52 dp > 44 dp, więc druga linia wychodzi poza środek i dotyka ramki.
- **Naprawa:** wysokość linii równa rozmiarowi pisma (bez dodatkowego odstępu fontu) i automatyczne zmniejszanie przy dużej czcionce; obie linie mieszczą się w 44 dp także przy czcionce 1,3.

## B-049 · Tytuł ekranu łamie się w środku słowa („Pla / n / lek / cji”) przy powiększonym ekranie
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** znalezione przez Claude przy sprawdzaniu B-048 (10.12, S10+ ustawiony jak S24 Michała: `wm density 510`, czcionka 1,3). Zrzut: `docs/images/bledy/B-049.png`.
- **Zgłoszony:** 10.12.2026 (to samo na PROD 0.8.0)
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.184 (10.12.2026): `ScreenTitle` w 1 linii bez łamania słów; Plan lekcji — przełącznik Dzień / Tydzień w osobnym wierszu pod tytułem (plansza 4c, Michał 10.12). Sprawdzone na S10+ jak S24: `docs/images/bledy/B-049-po.png`.
- **Co się dzieje:** w Planie lekcji tytuł „Plan lekcji” stoi obok [?], przełącznika Dzień / Tydzień i trybika; zostaje mu tak mało miejsca, że łamie się co 3 litery na 4 linie.
- **Przyczyna:** `ScreenTitle` (features/account/CommunityModulesScreen.kt) — tytuł `headlineSmall` bez ograniczenia linii; gdy słowo nie mieści się w szerokości, Compose tnie je w środku. Dotyczy wszystkich 22 ekranów z `ScreenTitle` i przyciskami obok tytułu.
- **Naprawa:** jak B-036: tytuł w jednej linii, `TextAutoSize` (od rozmiaru nagłówka w dół do 14 sp), na końcu „…” gdy i to nie wystarczy.

## B-050 · Widget Lekcje (½ szerokości): „KONIEC DZIŚ” łamie się w środku słowa
- **Stan:** naprawiony 0.8.1
- **Zgłoszenie (oryginał):** znalezione przez Claude przy sprawdzaniu B-042 (10.12, S10+ jak S24: `wm density 510`, czcionka 1,3). Zrzut (góra ekranu): `docs/images/bledy/B-050.png`.
- **Zgłoszony:** 10.12.2026 (to samo na PROD 0.8.0)
- **Status:** naprawiony w 0.8.1 (PROD 10.12.2026) · wcześniej: w TEST 0.7.184 (10.12.2026): cały widget Lekcje przy pół szerokości i dużej czcionce: godziny, „+ N kolejne” i stopka zmniejszają się w 1 linii; „KONIEC DZIŚ” przechodzi do 2. linii całymi słowami; na wąskim widgecie (< 220 dp) skróty przedmiotów jak w siatce tygodnia (MAT, POL), zmiana lekcji kolorem przedmiotu zamiast napisu „zastępstwo”, bez „dodatkowe” (linia przerywana już to mówi). Przy okazji poprawione: „zastępst / wo”, „dodatko / we”, „+ 2 kolejn / e”. Sprawdzone na S10+ jak S24: `docs/images/bledy/B-050-po.png`.
- **Co się dzieje:** w stopce widgetu Lekcje na pół szerokości napis „KONIEC DZIŚ” obok godziny „13:25” łamie się na „KONIE / C DZIŚ”.
- **Przyczyna:** `LessonsWidget.kt` — `footerLabel` bez ograniczenia linii; przy dużym piśmie słowo nie mieści się obok godziny i Compose tnie je w środku (jak B-036, B-049).
- **Naprawa:** 1 linia, `TextAutoSize` 10,5 → 7 sp.

## B-051 · Start i zmiana ekranu: widać, jak elementy rysują się po kolei
- **Stan:** przyjęty
- **Zgłoszenie (oryginał):** Michał w czacie, 10.12.2026:
  > Dodatkowo zauważyłem, że czasami przy starcie bądź zmianie ekranu widać na tel jak po kolei rysują się poszczególne elemanty. Do następnego wydania dopisz pomysł efektu (efektów) przechodzenia przez ekrany żeby ukryć ten proces. (może zależne od morywu?)
- **Zgłoszony:** 10.12.2026 (PROD 0.8.1)
- **Status:** przyjęty · plan: wydanie po 0.8.2 (pomysł efektów przejścia, najpierw plansza)
- **Co się dzieje:** przy starcie aplikacji i przy przejściu na inny ekran przez chwilę widać, jak karty i elementy pojawiają się jeden po drugim.
- **Przyczyna (do sprawdzenia):** ekran pokazuje się od razu, a dane (kopia w telefonie, zdjęcia, widgety) dochodzą kolejno; nawigacja nie ma przejścia, które zakryłoby pierwsze klatki.
- **Proponowana naprawa:** efekty przejścia między ekranami zależne od motywu (np. Luxury — złote przenikanie, Neon — błysk, Kod — „przewinięcie” linii), ekran pokazuje się dopiero, gdy ma pierwsze dane; wybór na planszy przed kodem.

## B-052 · „Zgłoś błąd lub pomysł”: kilka stuknięć = kilka ekranów, [Cofnij] cofa przez wszystkie
- **Stan:** naprawiony w 0.8.2
- **Zgłoszenie (oryginał):** Michał w czacie, 11.12.2026:
  > dopisz, że po kliknięciu "zgłoś" w błą lunbb pomysł - dajemy albo ekran podsumowania i powrót do orygianalnego albo zamykamy okno. teraz można kliknąc kilka razy zgłoś i potem cofnij cofa przez kilka ekranów zanim wróci 1 ekran.
  > Tdo przejrzenia w calej aplikacji
- **Zgłoszony:** 11.12.2026 (TEST 0.7.188 / PROD 0.8.1)
- **Status:** naprawiony w 0.8.2 (PROD 16.12.2026) · wcześniej: w TEST 0.7.190 (11.12.2026)
- **Co się dzieje:** kilka szybkich stuknięć w przycisk otwierający „Zgłoś błąd lub pomysł” (z pomocy „?” albo z Ustawień) otwiera ten sam ekran kilka razy, jeden na drugim. Po wysłaniu wraca się tylko o jeden ekran — na kolejną kopię formularza — i [Cofnij] trzeba stukać kilka razy, zanim pokaże się ekran, z którego zgłaszano.
- **Przyczyna:** w `AppNavHost.kt` każde przejście to zwykłe `navController.navigate(...)` bez `launchSingleTop` i bez blokady drugiego stuknięcia, więc każde stuknięcie (także w trakcie animacji przejścia) dokłada ekran na stos. Po [Wyślij] `ReportBugScreen` woła `onBack()` = `popBackStack()`, czyli zdejmuje tylko jedną kopię. To samo dotyczy pozostałych ~20 przejść w aplikacji (Moje zgłoszenia, sekcje grupy, edytor motywu, szczegóły zgłoszeń…).
- **Proponowana naprawa:**
  - zgłoszenie: po [Wyślij] — do decyzji Michała: (A) dymek „Dzięki! Zgłoszenie trafiło do zespołu AMBiFy” i od razu powrót na ekran, z którego zgłaszano (zdjęcie ze stosu wszystkich kopii formularza), albo (B) krótki ekran podsumowania (co wysłano, numer B-…, [Wróć]) i powrót na ekran oryginalny;
  - cała aplikacja: jedno wspólne przejście „otwórz ekran” z `launchSingleTop` i blokadą ponownego stuknięcia na czas przejścia (ok. 0,5 s), użyte we wszystkich miejscach zamiast gołego `navigate`; przyciski wysyłające (Zapisz, Wyślij, Dołącz…) już blokują drugie stuknięcie — przejrzeć, czy wszystkie;
  - test na S10+: seria szybkich stuknięć w każde przejście → zawsze jeden ekran, jedno [Cofnij] wraca.
- **Decyzja (Michał, 11.12.2026):** wariant A; B-052 i B-053 wchodzą do 0.8.2.
- **Naprawa (TEST 0.7.189–0.7.190):** `core/navigation/NavOpen.kt` — `NavController.open(route)`: `launchSingleTop` i blokada ponownego stuknięcia przez 0,6 s, użyte we wszystkich przejściach po stuknięciu w `AppNavHost.kt` (przekierowania logowania/startu zostają przy `navigate`); po [Wyślij] `popBackStack(ReportBug, inclusive = true)` — zdejmuje formularz i wraca na ekran zgłaszania, dymek „Dzięki!” jak dotąd. Sprawdzone na S10+: 3 szybkie stuknięcia w „Zgłoś błąd lub pomysł” → jeden formularz; po [Wyślij] ekran Aplikacja, jedno [<] → Ustawienia.

## B-053 · Kalendarz → zajęcia z Planu lekcji: [Cofnij] wraca do Planu lekcji, nie do Kalendarza
- **Stan:** naprawiony w 0.8.2
- **Zgłoszenie (oryginał):** Michał w czacie, 11.12.2026:
  > kolejny bład - jesli wejde w wydarzenie z kalendarza, które jest brane z plkanu lekcji to po kliknieciu cofnij nie wracam do kalendarza a do planu lekcji
- **Zgłoszony:** 11.12.2026 (PROD 0.8.1 / TEST 0.7.188)
- **Status:** naprawiony w 0.8.2 (PROD 16.12.2026) · wcześniej: w TEST 0.7.190 (11.12.2026)
- **Co się dzieje:** w Kalendarzu stuknięcie w zajęcia dodatkowe (wydarzenie z Planu lekcji) otwiera ich formularz, ale [Cofnij] prowadzi na ekran główny Planu lekcji zamiast z powrotem do Kalendarza.
- **Przyczyna:** naprawa B-043 (0.8.1) w `AppNavHost.kt` (`onOpenActivity`) przełącza cały moduł na Plan lekcji (`navigateToBottomDestination(Timetable)`) i dopiero tam otwiera formularz przez `TimetableNavigation.open`. Formularz jest podekranem Planu lekcji, więc [Cofnij] zamyka go do ekranu Planu lekcji, a Kalendarza nie ma już na stosie (przełączenie modułu go zastąpiło). Pasek modułów pokazuje przy tym Plan lekcji jako bieżący.
- **Proponowana naprawa:** formularz zajęć dodatkowych jako osobny ekran (trasa z id zajęć) otwierany NAD Kalendarzem, bez przełączania modułu — [Cofnij] i [Zapisz]/[Anuluj] wracają do Kalendarza w tym samym miejscu (dzień/tydzień), pasek modułów zostaje na Kalendarzu. Z Planu lekcji ten sam ekran otwiera się jak dziś. Przejrzeć przy tym inne skoki między modułami (np. „Czeka na Ciebie” → Kalendarz/Listy) pod kątem tego, dokąd prowadzi [Cofnij] — zgodnie z B-052 i zasadą „pasek modułów nadrzędny”.
- **Uzupełnienie (Michał, 11.12.2026):**
  > do tego ostatniego musimy wziąc pod uwagę, że plan lekcji będzie przeniesiony do modułu szkoła ale mimo wszystko jeśli wchodzę w wydarzenie z planu lekcji z modułu kalendarz to klikając "<" chcę wrócić do kalendarza a nie do planu lekcji w którym nie byłem.
  - zasada: [<] zawsze wraca tam, gdzie osoba faktycznie była — nigdy do modułu, którego nie otwierała. Formularz otwarty z Kalendarza należy do Kalendarza (pasek modułów zostaje na Kalendarzu).
  - naprawa nie może zależeć od tego, gdzie mieszka Plan lekcji: ekran zajęć dodatkowych ma być samodzielny (własna trasa z id), otwierany z Kalendarza, z Planu lekcji, a po Etapie 7 z modułu Szkoła — bez przepinania na moduł-właściciel. Przy przenosinach Planu lekcji do Szkoły (0.9.0) sprawdzić ten skok ponownie.
- **Naprawa (TEST 0.7.189–0.7.190):** osobna trasa `calendar/extra/{id}` (`ExtraActivityRoute`) — formularz zajęć nad Kalendarzem, bez przełączania modułu (stary skok `TimetableNavigation` usunięty); pasek modułów podświetla moduł także dla jego podekranów (`calendar/…`, `settings/…`). Przy okazji: powrót [<] przestał zerować ekran — `LaunchedEffect(resetKey)` działał przy każdym ponownym wejściu na ekran, nie tylko po stuknięciu modułu na pasku; teraz `OnModuleReselected` (Kalendarz, Plan lekcji, Listy, panel Platform Admina) — Kalendarz zostaje na wybranym dniu i w tym samym miejscu listy. Sprawdzone na S10+: Kalendarz → 14.12 → „Basen” → formularz (pasek: Kalendarz) → [<] → Kalendarz, 14.12, ta sama pozycja.

# Lista zmian AMBiFy
<!-- Pełna lista zmian dla domowników (strona /zmiany). Najnowsza wersja na górze.
     Format: "## wersja · data", "### dział", "- punkt", "  - podpunkt". Okienko „Co nowego” = app/whatsnew.txt (3–4 krótkie punkty). -->

## 0.7.12 · 4 grudnia 2026

### Harmonogramy ciszy telefonu ucznia
- W Planie lekcji → ⚙ karta nazywa się teraz **„Wyciszanie telefonu”**: przy każdym uczniu z kontem jest **„W szkole”** (jak dotąd) i lista **harmonogramów**.
- **„+ Dodaj harmonogram”**: nazwa, godziny od–do (może przechodzić przez północ, np. 21:00–6:00) i dni tygodnia. Pierwszy harmonogram podpowiada „Noc 21:00–6:00 codziennie”.
- Każdy harmonogram ma własny przełącznik. Stuknięcie w nazwę otwiera zmianę godzin albo usunięcie.
- **„Wstrzymaj”** bez usuwania: tylko dziś, do wybranego dnia albo do odwołania. Wstrzymany wraca sam; na liście widać na pomarańczowo, do kiedy.
- Telefon liczy godziny sam, także bez internetu. Zmiany docierają w kilka sekund.
- Kilka naraz (szkoła, noc, „Wycisz”): telefon jest cichy, gdy działa którykolwiek. „Włącz dźwięk” kończy wszystkie, które trwają w tej chwili.
- Dziecko dostaje powiadomienie „Noc — cisza do 6:00” i może wyłączyć bieżący okres; zobaczysz to. Kolejny okres (np. następna noc) działa normalnie.
- W oknie „Telefon:” widać, dlaczego telefon jest wyciszony, np. „Noc do 6:00”.

### Poprawki
- Ekrany dochodzą do złotej linii paska modułów. Zniknęła pusta przerwa nad paskiem po obu stronach logo (B-028).

## 0.7.11 · 4 grudnia 2026

### Zdalny dźwięk telefonu ucznia
- Stuknij głośnik przy uczniu (widget Lekcje albo Plan lekcji), a potem **„Wycisz”** albo **„Włącz dźwięk”**. Mogą to robić Owner i Admin.
- Polecenie dociera w kilka sekund, także gdy telefon dziecka śpi. Głośnik zmienia kolor, gdy telefon potwierdzi.
- **Na jak długo:** 30 min, 1 godz., 2 godz., do wybranej godziny albo do odwołania. Dźwięk wraca sam o czasie, nawet bez internetu.
- Wyłączony telefon wykona polecenie, gdy wróci do sieci. Do tego czasu w oknie widać „Czeka na telefon”.
- Dziecko dostaje powiadomienie, kto wyciszył telefon albo włączył dźwięk. Może samo wyłączyć ciszę, a Ty to zobaczysz.
- „Włącz dźwięk” w czasie lekcji wyłącza ciszę w szkole do końca dnia.

### Prywatność
- Polecenia idą przez powiadomienia Google (Firebase), ale przesyłany jest tylko pusty sygnał „sprawdź”. Treść poleceń i dane zostają na serwerze AMBiFy.

## 0.7.10 · 3 grudnia 2026

### Cisza w szkole
- Owner lub Admin włącza ją w **Plan lekcji → ⚙ → Wyciszanie w szkole** przy uczniu, który ma konto AMBiFy.
- Telefon ucznia sam milknie całkowicie od pierwszej do ostatniej lekcji: połączenia, powiadomienia, budziki, gry i filmy. Godziny bierze z planu (z odwołanymi lekcjami i zastępstwami), działa też bez internetu.
- Za pierwszym razem telefon ucznia poprosi o zgodę na „Nie przeszkadzać”.
- Uczeń może sam wyłączyć ciszę („Wyłącz ciszę na dziś” w powiadomieniu). Rodzic widzi w ustawieniach planu, kiedy to zrobił.
- Przy uczniu na widgecie Lekcje i w Planie lekcji jest **głośnik**: zielony — telefon ma dźwięk, czerwony — wyciszony, szary — cisza nie działa (brak zgody albo telefon się nie odzywa).

### Zgłoszenia
- W każdej pomocy „?” jest przycisk **„Zgłoś”**: błąd albo pomysł.

### Plan lekcji
- Gdy dziennik nie odświeżył się o 4:00 albo 18:00, widget Lekcje i Plan lekcji ostrzegają: „Plan może być nieaktualny”. Owner lub Admin odświeży go przez „Sprawdź” → „Odśwież teraz”.
- Bez internetu: wyraźny komunikat „Bez połączenia” z godziną, z której jest plan.
- Plan lekcji i widgety zaczynają od ucznia przypisanego do Twojego konta (albo od ostatnio wybranego).
- Formularz zajęć dodatkowych: przyciski zawsze nad klawiaturą, brakujące pole na czerwono.

### Wygląd
- Jeden rodzaj przycisków w całej aplikacji: ta sama wielkość i pełne tło, czytelne na każdej tapecie.
- Pasek modułów jak szkło: rozmyta tapeta, razem z przyciskami Androida.
- Przy starcie aplikacji czarny ekran zamiast przebłysku tapety.
- Motywy Neon i Kod: nowe czcionki ze wszystkimi polskimi literami.

### Kręgi
- Okno kręgu uporządkowane w grupy Ludzie / Krąg / Tylko u mnie i da się je przewinąć. Nazwa i awatar kręgu są w jednym miejscu.
- Usunięcie awatara kręgu albo zdjęcia profilowego najpierw pyta.

### Poprawki
- Edytor motywu: bez nazwy pokazuje, co wpisać, i przewija do pola.
- Logowanie: „Zaloguj” nie chowa się pod klawiaturą.
- Lista zmian: pogrubienia zamiast gwiazdek.

## 0.7.9 · 27 listopada 2026

### Zgłaszanie błędów
- Coś nie działa? Stuknij „?” na tym ekranie, a potem **„Zgłoś błąd”** — zrzut ekranu dołączy się sam (możesz go usunąć).
- Zgłoszenie bez internetu poczeka w telefonie i wyśle się samo.
- **Ustawienia → Aplikacja → Moje zgłoszenia**: stan każdego zgłoszenia, historia zgłoszenia, dołączone dane (wersja, telefon) i odpowiedzi zespołu AMBiFy.
- Niebieskie kółko z **„!”** = coś naprawiliśmy albo odpowiedzieliśmy.
- Gdy aktualizacja naprawia Twój błąd, okienko „Co nowego” powie to wprost.

### Plan lekcji
- Dziennik sprawdzamy codziennie o **4:00** i 18:00 — rano są już zastępstwa z wieczora.
- Pulpit pobiera plan przy każdym otwarciu aplikacji, także gdy była w tle przez noc.
- Telefon odświeża swoją kopię planu w nocy, więc rano jest aktualny nawet bez internetu.

### Wygląd
- Logowanie, zakładanie konta, nowe hasło i ekran powitalny dla osoby bez kręgu — w tym samym złotym stylu co cała aplikacja.
- Długa nazwa kręgu na Pulpicie zmniejsza się, zamiast łamać się w środku słowa.

### Bezpieczeństwo
- Owner lub Admin kręgu ustawi nowe hasło tylko osobie, która nie należy do innych kręgów.

### Poprawki
- Mniej przypadkowych wylogowań: zgubiona odpowiedź serwera (np. przy przejściu z Wi-Fi na LTE) nie kończy już sesji.
- W formularzu zgłoszenia przyciski są zawsze nad klawiaturą.

## 0.7.8 · 26 listopada 2026

### Pomoc
- Na każdym ekranie jest „?” — stuknij, żeby zobaczyć instrukcję: tematy, a w nich kroki z obrazkami.
- Drobne podpowiedzi pod ekranami przeniesione do pomocy.

### Kręgi i Pulpit
- „Społeczność” to teraz **krąg**.
- Na Pulpicie duża nazwa kręgu z jego awatarem, pod nią „Witaj”.
- Owner może ustawić awatar kręgu: zdjęcie albo litery na kolorze (Kręgi → krąg → Awatar kręgu).
- Ustawienia ułożone od A do Z: Aplikacja (z Wyglądem), Konto, Kręgi.

### Pogoda
- Kolorowe ikony pogody, temperatury w kolorach (od lodowato do upału); przy mrozie i upale widget dostaje efekt.
- Średnia: godziny i jutro; Duża: także wilgotność, ciśnienie, wschód i zachód słońca i 3 kolejne dni.
- Stuknięcie widgetu otwiera **prognozę na 16 dni**.

### Poprawki
- Plan lekcji na pół szerokości: dzieci przełączasz strzałkami, imię nie wychodzi poza widget.
- Wygląd: zamiast kafelka „Jak w społeczności” — pole „Używaj motywu kręgu”.
- Edytor motywu: po „Anuluj” poprzedni motyw i tapeta wracają od razu.

## 0.7.7 · 25 listopada 2026

### Motywy
- Ustawienia → **Wygląd**: wybór motywu dla całej aplikacji. Dla każdego: **Luxury** (fale), **Perła** (jasny, iskry), **Neon** (laser).
- Premium: **Kod** (spadające znaki) i **Gaming** (trafienie „+10 XP”).
- Efekt dotknięcia przychodzi z motywem i wychodzi spod krawędzi kafelka.
- W społeczności możesz mieć inny motyw niż w reszcie aplikacji (Społeczności → Wygląd).
- Owner może ustawić motyw społeczności i go zablokować — wtedy wszyscy widzą ten sam.
- Premium: **edytor własnych motywów**:
  - do 3 kolorów;
  - tło jasne albo ciemne w dowolnym odcieniu;
  - styl obwódek;
  - efekt dotknięcia;
  - tapeta ze wzoru albo ze zdjęcia z galerii.
  
  W czasie edycji cała aplikacja od razu pokazuje zmiany.
- Każdy motyw ma swoje pismo w tytułach, nagłówkach i na przyciskach.

### Wygodniej
- W oknach przyciski Zapisz/Anuluj są zawsze widoczne, także przy otwartej klawiaturze; strzałka pokazuje, że niżej jest coś jeszcze.
- Klawiatura nie zasłania już pól na żadnym ekranie.
- Obrót telefonu nie zamyka otwartego okna.
- Pasek modułów na dole zawsze prowadzi na ekran główny modułu.

### Listy
- Ilość można wpisać dowolną, np. 0,5 albo 0,25 szt. (stuknij liczbę).

## 0.7.6 · 24 listopada 2026

### Zdjęcia profilowe
- Dodano opcję zdjęcia profilowego: Ustawienia → Konto → Zdjęcie profilowe. Stuknięcie awatara pokazuje je powiększone.
- Owner może wyłączyć zdjęcia w społeczności albo ukryć zdjęcie jednej osoby.

## 0.7.5 · 23 listopada 2026

### Pulpit
- Nowy widget **Pogoda** (dane: Open-Meteo):
  - do 5 miejsc z własnymi nazwami („Dom”, „Praca”, „Działka”), pod nazwą zostaje miejscowość;
  - miejsce dodajesz, wpisując miejscowość albo raz biorąc położenie z telefonu;
  - między miejscami przechodzisz strzałkami albo przesunięciem palca; widget pamięta ostatnie;
  - teraz: temperatura, odczuwalna, min/max, deszcz i wiatr; przy Średniej najbliższe godziny co 3 h i ostrzeżenia (burza, silny wiatr, mróz), przy Dużej także jutro;
  - prognoza zostaje w telefonie, więc bez internetu widać ostatnią.
- Nowe widgety Planu lekcji:
  - **Zajęcia dodatkowe** — dziś i najbliższe dni z zajęciami wybranych dzieci, z godziną i miejscem;
  - **Jutro w szkole** — start, koniec, liczba lekcji, zmiany w planie i zajęcia po szkole.
- W ustawieniach każdego widgetu jest podgląd; przy „Pół szerokości” ma prawdziwą szerokość połówki Pulpitu. Gdy na pół szerokości wysokość nic nie zmienia (Pogoda, Zajęcia), jej wybór jest wyłączony.
- Widgety na pół szerokości mają zwarty nagłówek: tytuł w jednej linii, moduł otwiera stuknięcie tytułu.
- „Witaj” i nazwa społeczności rosną z czcionką telefonu tylko do 115% i mają najwyżej 2 linie.
- Stuknięcie nazwy społeczności otwiera listę Twoich społeczności: przełączanie, „Opuść” przy każdej, szukanie przy ponad 10 i „Zarządzaj społecznościami”.
- Logo na dolnym pasku już nie znika.

### Społeczności
- Przekazanie roli Ownera: Owner wybiera następcę, a ten musi się zgodzić (prośba ważna 7 dni, można ją wycofać). Po zgodzie dotychczasowy Owner odchodzi albo zostaje z najwyższą inną rolą.
- Owner, który jest w społeczności sam, może ją usunąć po wpisaniu jej nazwy.

### Listy
- Grupy (dawniej „Podlisty”): zaznaczasz pozycje i przenosisz je „Do grupy” albo „Wyjmij z grupy”; grupy mają własne sortowanie.
- Widget listy pokazuje, co zostało (np. „5 do kupienia”), zamiast liczby odhaczonych.

### Wygląd
- Okna i komunikaty w starszych ekranach (Plan lekcji, Ustawienia, Konto, Dziennik) w tym samym złotym stylu co Listy.

## 0.7.4 · 22 listopada 2026

### Listy
- Przy dużej czcionce albo długiej nazwie ilość, osoba i znaczniki (zdjęcia, pliki, podlista) schodzą pod nazwę pozycji, zamiast ściskać ją do kilku liter. Przy zwykłej czcionce wszystko zostaje w jednym wierszu.
- Nagłówek listy: przyciski w jednym rzędzie, a pod nimi pełna nazwa listy i opis, bez ucinania.
- Pustą podlistę można zwinąć: przy otwartej podliście bez pozycji jest licznik „0/0 ⌃”.
- Znacznik zdjęć pokazuje pełną liczbę zamiast kropki.

### Wygląd
- Inicjały w ikonach osób nie są już ucinane przy powiększonej czcionce w telefonie.

## 0.7.3 · 22 listopada 2026

### Listy
- Zdjęcia przy pozycjach (premium „Linki, zdjęcia i pliki”):
  - w oknie pozycji „+ Zdjęcie” → zrób zdjęcie aparatem albo wybierz kilka z galerii;
  - wysyłamy je w dobrej jakości (do 3000 px, zwykle 1–2 MB), bez lokalizacji zapisanej przez aparat;
  - na liście nie ma miniatur, tylko znacznik z aparatem i liczbą zdjęć; stuknięcie pobiera zdjęcie i pokazuje je na pełnym ekranie;
  - przy kilku zdjęciach złote strzałki ‹ › (albo przesunięcie w bok) przełączają na poprzednie i następne; rozsuwasz palce (albo stukasz dwa razy), żeby powiększyć;
  - raz obejrzane zdjęcie otwiera się od razu, także bez sieci.
- Pliki przy pozycjach (premium): „+ Plik” dodaje PDF, dokument, arkusz albo tekst do 10 MB. Stuknięcie otwiera plik w aplikacji z telefonu; gdy telefon nie ma odpowiedniej, plik można zapisać w Pobranych.
- Na jednej pozycji mieści się do 5 zdjęć i 5 plików. Programów (.apk, .exe) i archiwów (.zip, .rar) nie przyjmujemy.
- Bez sieci zdjęcia i pliki czekają w telefonie („czeka na wysłanie”) i wysyłają się same, gdy wróci połączenie.
- Usunąć zdjęcie lub plik może ten, kto je dodał, i twórca listy. Usunięcie pozycji albo całej listy usuwa jej zdjęcia i pliki także z serwera.
- Podlista na osobnym ekranie: pod rozwiniętą podlistą „Otwórz na osobnym ekranie ›” — z nazwą listy na górze, polem dodawania i kolejnością jak na liście. Przydaje się przy długich podlistach.

## 0.7.2 · 22 listopada 2026

### Listy
- Podlisty (premium):
  - przy zadaniu lub pozycji ⋮ → „Dodaj podzadania” — podlista rozwija się w miejscu, z polem do wpisania;
  - licznik „1/3” przy zadaniu; stuknięcie zwija i rozwija podlistę (aplikacja to pamięta);
  - po odhaczeniu ostatniego podzadania pytamy, czy odhaczyć też zadanie; odhaczenie zadania z otwartymi podzadaniami pyta, czy odhaczyć wszystko;
  - usunięcie zadania usuwa jego podzadania, a „Wyczyść kupione” zabiera pozycję razem z podpozycjami;
  - działa też na pakowaniu i listach własnych.
- Inny dostęp do jednego zadania (premium): twórca listy może ustawić, że np. tylko Bartek widzi i odhacza „Wymień żarówkę” razem z podlistą.
- Linki przy pozycjach (premium): do 5 adresów, na liście widać domenę (np. „allegro.pl”), stuknięcie otwiera przeglądarkę. Link wklejony w notatkę można jednym stuknięciem zamienić na link.
- Odmiana własnych jednostek: przy „+ własna” aplikacja zgaduje formy (1 wiaderko, 3 wiaderka, 8 wiaderek), a Ty poprawiasz, co brzmi źle. Odmiana jest wspólna dla całej społeczności. Przytrzymanie własnej jednostki pozwala poprawić odmianę; starsze jednostki dostały formy zgadnięte automatycznie.
- Szybkie dopisywanie rozumie odmienione własne jednostki, np. „ogórki 2 wiaderka”.

### Pulpit
- Termin po czasie pokazuje w każdym widgecie, ile dni minęło, np. „−8 dni”.
- Widget wybranej listy pokazuje pozycje bez podpozycji.

## 0.7.1 · 22 listopada 2026

### Listy
- Lista zakupów „bez końca”: kupione zostają na liście w sekcji „Kupione”, którą można zwinąć i posortować.
- Dopisany produkt, który już był kupiony, wraca na listę z nową ilością zamiast się dublować. Stuknięcie kupionej pozycji też przywraca ją na listę.
- Pamięć produktów, wspólna dla całej społeczności:
  - „+” przy pustym polu pokazuje wszystko, co już dodawaliście — z wyszukiwaniem (także bez polskich liter), filtrami i sortowaniem;
  - można zaznaczyć kilka pozycji naraz, a w drugim kroku ustawić ilość, jednostkę i rodzaj;
  - przytrzymanie pozycji usuwa ją z pamięci.
- Pamięć działa też w zadaniach i terminach.
- Przycisk „Zamknij” na liście: wyczyść kupione, archiwizuj, zrób kopię, wyślij jako tekst, usuń listę.
- Historię listy zastąpiła pamięć produktów, a „Zakończ zakupy” to teraz „Wyczyść kupione”.
- Okno „Wszystko zrobione” ma opcję „Nie pytaj więcej o tę listę”.

### Pulpit
- Nowe widgety List:
  - wybrana lista z odhaczaniem prosto z pulpitu;
  - Moje zadania;
  - Najbliższe terminy;
  - Aktywne listy — zwinięte do typów, rosną przy rozwijaniu.
- Każdy widget może mieć całą albo pół szerokości — do wyboru przy dodawaniu i w ustawieniach widgetu.
- Wspólny nagłówek widgetów: nazwa modułu, a pod nią nazwa listy. Stuknięcie nazwy otwiera listę.
- Widgety są czytelne także na pół szerokości.
- Lekcje: krótkie nazwy dni („START PN 23.11”).

### Inne
- Pełna lista zmian (ta strona) — link w okienku aktualizacji i w Ustawieniach.

## 0.7.0 · 18 listopada 2026

### Listy
- Nowy moduł Listy: zakupy, zadania i terminy — działa też bez internetu.
- Listy rzeczy: gotowe wzory Zakupy i Pakowanie albo własna lista z własnymi nazwami sekcji.
- Historia listy: zakończone zakupy zostają pod listą — widać, kto i kiedy co odhaczył.
- Po odhaczeniu wszystkiego aplikacja pyta, co zrobić z listą.
- Rodzaj przy pozycji („Mleko 3,2%”) i podpowiedź, gdy coś już jest na liście.
- Pilne zadania i terminy — bez daty, na górze listy.
- Sortowanie list i pozycji, osobno na każdym ekranie.
- Twórca listy ustala, kto ją widzi i co może: role i osoby.

## 0.6.11 · 18 listopada 2026
- Plan lekcji bez internetu: telefon pokazuje zapisaną kopię planu.
- Przypomnienia o zajęciach dodatkowych zostają po ponownym uruchomieniu telefonu.

## 0.6.10 · 17 listopada 2026
- AMBiFy działa także poza domem: w sklepie, w szkole, na LTE i na każdym Wi-Fi.
- Połączenie z serwerem jest teraz szyfrowane (HTTPS).

## 0.6.9 · 16 listopada 2026
- Odświeżony wygląd: widgety, ustawienia i społeczności.
- Ustawienia pod ikoną koła zębatego, prostszy wybór widgetu.

## 0.6.8 · 15 listopada 2026

### Pulpit
- Pulpit z widgetami: przycisk „Dodaj widget”, wybór widgetu według modułu.
- Widget „Lekcje”: najbliższe lekcje, godzina końca lekcji albo startu w najbliższy dzień szkolny.
- Kilka osób w jednym widgecie: przełącznik osób.
- Ustawienia widgetu: osoby, wysokość (Mała, Średnia, Duża), przesuwanie, usuwanie.
- Przytrzymaj widget i przeciągnij, żeby go przenieść.
- „+ N kolejne” rozwija cały dzień szkoły.

### Inne
- Dane z telefonu docierają same, także bez otwierania aplikacji.

## 0.6.7 · 13 listopada 2026
- Aktualizacja w nocy instaluje się sama, bez stukania.

## 0.6.6 · 12 listopada 2026
- Powiadomienie „zainstalowana” nie znika, zanim otworzysz aplikację.

## 0.6.4 · 9 listopada 2026
Zbiorczo wersje 0.6.1–0.6.4.

### Aktualizacje
- AMBiFy aktualizuje się sama z serwera domowego: od razu albo w nocy.
- Nowa wersja pokazuje się w okienku; przycisk „Aktualizacja” na górze ekranu otwiera je ponownie.
- Po aktualizacji AMBiFy sama się uruchamia.
- Przerwana instalacja pokazuje „Spróbuj ponownie” zamiast wisieć na „Instalowanie”.

### Plan lekcji
- Osobne uprawnienia: podgląd własnego planu i planu wszystkich.

### Inne
- Czytelniejsze, jaśniejsze napisy.
- Ekrany przewijają się także w poziomie telefonu.
- Numer wersji na ekranie startowym.
- Poprawka: aplikacja już nie wylogowuje przy chwilowym braku połączenia z serwerem.

## 0.6.0 · 3 listopada 2026

### Plan lekcji
- Nowy moduł Plan lekcji: widok dnia i tygodnia, bieżąca lekcja, zastępstwa i odwołane lekcje.
- Plan pobierany prosto z eduVulcan: Owner albo Admin łączy konto rodzica w aplikacji (hasło nie trafia do AMBiFy). Odświeżanie codziennie o 18:00 i przyciskiem „Odśwież teraz”.
- Zajęcia dodatkowe z powtarzaniem i przypomnieniem (powiadomienie albo budzik).
- Kopia planu na sześć tygodni w telefonie.

### Społeczność
- Własne role w społeczności i tabela uprawnień: wolno / po zatwierdzeniu / nie wolno, z prośbami o zgodę.
- Dzieci mają zwykłe konta (rola User) zamiast profili „Nieletni”.

### Inne
- Jeden wygląd przycisku „dalej” (złote kółko); „Wstecz” cofa o jeden krok.

## 0.5.1 · 27 października 2026
- Ustawienia zamiast Konta: Konto (dane, zmiana e-maila, zalogowane urządzenia), Społeczności i Aplikacja.
- Owner może zmienić nazwę społeczności; Admin i User mogą z niej wyjść.
- Awatary z inicjałami na kolorze; osoby z takimi samymi inicjałami dostają różne kształty.
- Karty „pływają”: lekko uginają się pod palcem i puszczają złote kręgi (można wyłączyć w Ustawienia → Aplikacja).
- Stuknięcie bieżącego modułu na pasku wraca do jego głównego ekranu.

## 0.5.0 · 27 października 2026
- Jedno konto może należeć do kilku społeczności, z inną rolą w każdej.
- Rejestracja bez kodu: najpierw konto, potem założenie społeczności albo dołączenie z zaproszeniem.
- Moduły podstawowe (Kalendarz, Listy, Czat) i premium (Plan lekcji, Szkoła, Misje, Asystent AI); Owner i Admin włączają je dla społeczności.
- Nowy wygląd „Luxury”: grafitowe karty ze złotą ramką na wszystkich ekranach.

## 0.4.0 · 27 października 2026
- Rejestracja i logowanie e-mailem i hasłem; logowanie trwa do wylogowania.
- Pierwsza osoba zakłada społeczność i zostaje jej Ownerem; pozostali dołączają kodem zaproszenia (ważnym 7 dni).
- Role Owner, Admin i User.
- Lista zalogowanych urządzeń z możliwością zdalnego wylogowania.
- Kolejność modułów zapisana na koncie.

## 0.3.0 · 24 października 2026
- Serwer domowy AMBiFy: działa na serverku, codzienna kopia danych na NAS.
- W aplikacji widać stan połączenia z serwerem.

## 0.2.1 · 14 października 2026
- Pasek modułów jak karuzela: przesuwasz palcem, a moduły obracają się wokół logo.
- Kolejność modułów ustawisz, przytrzymując i przeciągając w rozwiniętym panelu.
- „Wstecz” na Pulpicie pyta przed zamknięciem aplikacji.

## 0.2.0 · 14 października 2026
- Pierwsza wersja aplikacji: logo, ekran startowy i pasek modułów z Pulpitem na środku.
- Panel z dodatkowymi modułami wysuwany z paska.

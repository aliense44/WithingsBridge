# Withings Bridge

**Lokalna synchronizacja zgodnych wag Withings przez BLE na Androidzie.**

Created by Mateusz “aliense44”<br>
Niezależny projekt open source do lokalnej synchronizacji zgodnych wag Withings z Androidem i Health Connect.

![Logo Withings Bridge](GRAFIKA/LOGO.png)

Withings Bridge odczytuje zapisane pomiary przez Bluetooth Low Energy, przechowuje historię lokalnie i może eksportować zatwierdzone przez użytkownika rekordy do Health Connect. Synchronizacja nie używa chmury Withings.

**Aktualna wersja:** 2.4.0 (versionCode 20).

<p align="center">
  <a href="https://aliense44.github.io/WithingsBridge/pl/">Strona projektu</a> ·
  <a href="https://github.com/aliense44/WithingsBridge/releases/latest">Pobierz najnowsze APK</a> ·
  <a href="README.md">English</a>
</p>

> To niezależny projekt, nieoficjalny produkt Withings; firma go nie sponsoruje, nie zatwierdza ani nie wspiera. Nazwa „Withings” służy wyłącznie do wskazania zgodnego sprzętu. Logo aplikacji należy do Withings Bridge.

## Czym jest i jaki problem rozwiązuje

Niektóre wagi Withings można odczytać przez Bluetooth Low Energy (BLE) bez chmury Withings, ale oficjalna aplikacja rozmawia tylko z chmurą. Withings Bridge to aplikacja Android, która łączy się bezpośrednio ze zgodną wagą, zapisuje wszystkie zapisane na wadze pomiary w lokalnej bazie na telefonie, pokazuje historię i trendy, a opcjonalnie kopiuje zatwierdzone rekordy do Health Connect. Do użytku lokalnego nie potrzebuje konta Withings, internetu ani telemetrii.

Docelowy sprzęt to Withings Body Smart (WBS13) i telefon klasy Samsung Galaxy S23 Ultra, ale aplikacja jest napisana dla dowolnego Androida 10+ z BLE.

## Status obsługi urządzeń

| Model | Status |
| --- | --- |
| Withings Body Smart (WBS13) | Jedyny obsługiwany model. Ręczne uwierzytelnienie BLE/WPP i pobieranie pomiarów zgłoszono jako działające na fizycznym Androidzie w wersji 1.0.4. Wersje 2.0.1, 2.1.0 i 2.2.0 nie były ponownie sprawdzane na fizycznej wadze. |
| Pozostałe wagi Withings | Brak potwierdzonej obsługi; nie zakładaj zgodności |
| Modele Bluetooth Classic | Niezaimplementowane |

Zgodność zależy od oprogramowania wagi, stosu Bluetooth Androida, stanu parowania i dostępności lokalnego sekretu powiązania (KL). Jeśli testujesz inną konfigurację, zgłoś issue ze zredagowaną diagnostyką. Nigdy nie dołączaj prawdziwego KL, danych logowania, bazy ani surowych zapisów pomiarów.

WBS13 mierzy wyłącznie całe ciało. Nie dostarcza danych segmentalnych dla rąk, nóg i tułowia, a aplikacja ich nie pokazuje ani nie sugeruje.

## Wersja 2.4.0

- Wskaźniki i kontekst zakresów składu ciała są przypisane do profilu; wymagane dane demograficzne i historyczny wzrost są wykorzystywane jawnie, a nieuzasadnione zakresy pozostają niedostępne.
- Hasłem chroniona kopia przenośna obejmuje konfigurację profili, lokalną historię pomiarów i znaczniki usunięć. KL można dołączyć wyłącznie po osobnym zaznaczeniu tej opcji.
- Rejestrowanie diagnostyki WPP jest opcjonalne i domyślnie wyłączone. Import i eksport pomiarów CSV/JSON pozostają dostępne.

## Wersja 2.3.3

Wersja 2.3.3 (versionCode 17) dodaje przenośny import i eksport pomiarów, kopię oraz przywracanie konfiguracji, jawne wyświetlanie i kopiowanie KL oraz dwuetapowe potwierdzanie czyszczenia lokalnej historii pomiarów. Synchronizacja z wagą i dane Health Connect pozostają oddzielone od plików przenośnych.

- Historię pomiarów można eksportować z Ustawień do CSV lub wersjonowanego JSON — dla jednego wybranego profilu albo wszystkich profili. Eksport przenośny zawiera wartości pomiarów i informacje potrzebne do identyfikacji profilu, ale pomija szczegóły protokołu i metadane synchronizacji.
- Pliki pomiarów CSV i JSON można importować z urządzenia. Zaimportowane pomiary są zapisywane jako rekordy wyłącznie lokalne; import nie odtwarza rekordów protokołu WPP, nie nadaje zgody na eksport i nie zapisuje automatycznie zaimportowanych wartości do Health Connect. Istniejące rekordy są sprawdzane pod kątem duplikatów.
- Ustawienia umożliwiają eksport osobnej kopii konfiguracji. Zawiera ona profile lokalne i ich ustawienia, mapowania WPP na profile, datowaną historię wzrostu, mapowania źródeł aktywności Health Connect oraz wybrane preferencje aplikacji, m.in. politykę automatycznego eksportu i język.
- Kopia konfiguracji używa wersjonowanego formatu JSON. Import oferuje dwa tryby: **Scalanie** zachowuje istniejące wpisy i dodaje lub aktualizuje wpisy z kopii; **Przywracanie** zastępuje objętą kopią konfigurację zawartością pliku. Żaden z tych trybów nie importuje historii pomiarów, sekretu KL ani rekordów Health Connect. Uprawnienia Androida i zależna od urządzenia rejestracja BLE nie są przenoszone.
- Sekcja KL w Ustawieniach pozwala teraz jawnie wyświetlić zapisany klucz i skopiować go do schowka. Klucz nadal jest szyfrowany w spoczynku za pomocą Android Keystore i nie trafia do kopii konfiguracji, diagnostyki ani logów. Wyświetlony klucz i schowek należy traktować jako dane poufne.
- Czyszczenie lokalnej historii pomiarów wymaga teraz drugiego potwierdzenia. Usuwa wyłącznie lokalne pomiary; profile, mapowania WPP, klucz KL i rekordy zapisane wcześniej w Health Connect pozostają zachowane.
- Te dodatki nie zmieniają protokołu pomiarowego WBS13 ani dotychczasowych zasad eksportu do Health Connect.

## Wersja 2.3.2

Wersja 2.3.2 (versionCode 16) przeprojektowuje zakładkę Ciało z użyciem dostarczonych holograficznych sylwetek, upraszcza prezentację kroków w zakładce Dziś i zastępuje ręczne wpisywanie daty urodzenia kalendarzem Androida. Identyfikator pakietu i konfiguracja podpisywania pozostają bez zmian. Schemat Room pozostaje w wersji 8; nie dodano migracji ani nie zmieniono zapisanych danych.

- Zakładka Ciało używa dostarczonych przezroczystych ilustracji mężczyzny i kobiety w kompozycji ciemnogranatowej z akcentami cyjanu i turkusu. Sylwetka jest wybierana wyłącznie na podstawie jawnie zapisanej płci biologicznej wybranego profilu: jawna wartość Mężczyzna pokazuje sylwetkę męską, jawna wartość Kobieta pokazuje sylwetkę kobiecą, a brak wartości, wartość nieznana, nieokreślona lub wybór Nieprzypisane nie pokazuje sylwetki ani nie rezerwuje pustego miejsca na ilustrację. Aplikacja nigdy nie wnioskuje płci z nazwy profilu, pomiarów, języka ani wyglądu konta, a zmiana wybranego profilu natychmiast aktualizuje ilustrację.
- Ekran Ciało pokazuje wyłącznie wartości całego ciała, które już istnieją dla wybranego profilu i wybranego ważenia. Nie dodaje regionalnych procentów dla rąk, tułowia ani nóg, nie wymyśla pomiarów segmentalnych ani nie tworzy wieku metabolicznego lub innych niedostępnych wartości. Sylwetki są ilustracjami, a nie czujnikami, a dotychczasowe ograniczenie WBS13 do całego ciała pozostaje wyraźnie opisane.
- Karta kroków w zakładce Dziś nadal korzysta z kontekstu kroków Health Connect i zachowuje każde zmapowane lub nieprzypisane źródło osobno; wartości nie są sumowane, gdy źródła mogą się nakładać. To wydanie usuwa nazwy aplikacji i urządzeń tylko z karty Dziś. Brak danych, błędy i potwierdzone zero kroków pozostają rozróżnialne, filtrowanie profilu jest bez zmian, a szczegóły źródeł pozostają dostępne w Ustawieniach.
- Historyczne wykresy aktywności w Trendach zachowują dotychczasowe zakresy 7/30/90 dni i 7-dniową średnią kroczącą. Istniejące `AggregateRequest`, `StepsRecord.COUNT_TOTAL`, `DataOrigin`, mapowania źródeł na profile, uprawnienia STEPS, obsługa lokalnego dnia i odczyty historyczne pozostają bez zmian. Kroki pochodzą z danych Health Connect bez własnej korekty ani wymyślonego algorytmu liczenia.
- Pole daty urodzenia w profilu jest teraz polem tylko do odczytu, które otwiera standardowy `DatePickerDialog` Androida; nie zachowuje się już jak zwykłe pole tekstowe. Przy edycji bieżąca wartość jest wstępnie wybrana, przyszłe daty są zablokowane, anulowanie pozostawia poprzednią wartość, a opcjonalną datę można wyczyścić. Data jest wyświetlana jako `dd.MM.yyyy` zarówno po polsku, jak i po angielsku. Rok, miesiąc i dzień zwrócone przez kalendarz są zamieniane bezpośrednio na datę lokalną, więc konwersja UTC/lokalny czas nie przesuwa wybranego dnia.
- Wewnętrzne daty pozostają zapisami ISO i wartościami Room, a istniejące formaty API nie zmieniają się. Kalendarz zmienia tylko prezentację i sposób wprowadzania; nie dodano migracji Room ani nie przepisano zapisanych dat.
- Dotychczasowe wizualizacje referencyjne i okna informacyjne w Trendach pozostają bez zmian: zakresy BMI, masy pochodzącej z BMI i równoważników BMI Gallagher zachowują opisane kolory, wyjaśnienia, pochodzenie danych i ograniczenia. Ostrzeżenia o charakterze badawczym oraz informacja, że zakresy nie są zwalidowane dla BIA WBS13, pozostają zachowane.
- Ogólny styl wizualny nadal korzysta ze wspólnych tokenów projektu i komponentów Compose. Zakładka Ciało wprowadza nową kompozycję; pozostałe zakładki używają wspólnych powierzchni, obramowań, typografii i stylu nawigacji bez pełnego przeprojektowania. Przypięty nagłówek, dolna nawigacja, insety, przewijanie i dostępne obszary dotyku pozostają zachowane.

## Wersja 2.3.1

Wersja 2.3.1 (versionCode 15) dodaje lokalne uzupełnianie danych demograficznych, referencje zależne od historycznego wieku, orientacyjne porównanie badawcze Gallagher, osobny przewidywany REE Mifflin, dwa wskaźniki w panelu wybranego ważenia, wektorowe ikony parametrów oraz opcjonalny, tylko do odczytu kontekst aktywności z Health Connect z jawnymi mapowaniami źródeł na profile. Identyfikator pakietu i podpisywanie pozostają bez zmian.

- Profil może przechowywać datę urodzenia i dokładnie dwie wartości płci biologicznej (Mężczyzna/Kobieta). Dane pozostają na telefonie, nie trafiają do eksportu Health Connect, logów, diagnostyki ani automatycznych kopii i nigdy nie są wnioskowane z imienia, pomiaru, ID WPP, języka ani kraju. Istniejące profile zachowują wszystkie dane i działają bez tych wartości.
- Data urodzenia i płeć biologiczna są wymagane tylko do referencji demograficznych; nie blokują aplikacji, odczytu BLE, lokalnego zapisu ani historii. Istniejące profile pokazują prośbę „Uzupełnij profil, aby włączyć personalizowane referencje”. Nowy profil nadal może synchronizować i zapisywać pomiary, ale referencje wymagające brakujących danych pozostają wstrzymane z jawnym statusem. Referencje zależne od wzrostu używają datowanej historii wzrostu. Aplikacja nie wymyśla danych.
- Wiek w pełnych latach jest liczony na lokalną datę każdego historycznego ważenia, z regułą dla 29 lutego. Historyczne BMI, interwał masy z BMI, tłuszcz/masa tłuszczowa Gallagher i przewidywane REE używają wieku z tego ważenia; wiek „na dziś” i obecny wzrost nie przeklasyfikowują starszych pomiarów, gdy istnieje datowana historia.
- Schemat Room pozostaje w wersji 8 z istniejącą migracją addytywną 7→8. Opcjonalne mapowania źródeł aktywności są w prywatnych preferencjach, więc nie dodano migracji 8→9. Nie ma migracji destrukcyjnej.
- Panel wybranego ważenia zachowuje osobne wskaźniki historii osobistej i referencji. Historia osobista używa tylko ściśle wcześniejszych ważeń, wymaga co najmniej trzech wartości i jest neutralna. BMI dorosłych pozostaje niezależną od płci kategorią przesiewową CDC; interwał masy z BMI używa historycznego wzrostu. Wskaźnik tłuszczu trzewnego Withings pozostaje zakresem producenta (0–5 norma, 5,1–20 wysoki).
- Tłuszcz i masa tłuszczowa używają progów Gallagher 2000 opartych na równoważnikach BMI z wbudowanego zestawu offline dla podgrupy białej, według historycznego przedziału wieku 20–39/40–59/60–79 i płci. Znaczniki pokazują odpowiedniki BMI 18,5, 25 i 30. Interfejs opisuje je jako orientacyjny kontekst badawczy, nie normę kliniczną i nie walidację BIA WBS13. Model nie jest używany poniżej 20 ani powyżej 79 lat, nie wnioskuje pochodzenia etnicznego i nie tworzy diagnozy. Znaczniki masy tłuszczowej wyrażają te same progi przy masie z tego samego ważenia; nie są niezależnym zakresem.
- BMR może pokazać osobne przewidywane REE Mifflin-St Jeor, gdy dostępne są płeć, historyczny wiek, wzrost i masa z tego ważenia. Jest oznaczone jako przewidywane REE, nie zmierzony BMR, i nie ma kategorii prawidłowe/nieprawidłowe. FMI/FFMI, normy masy mięśniowej, zakresy wody/kości, progi tętna spoczynkowego, progi wieku metabolicznego, referencje wieku naczyniowego oraz kategorie Body+/BodyProfile celowo nie są stosowane, bo semantyka pól WBS13 lub walidacja nie są ustalone.
- Kontekst aktywności Health Connect jest opcjonalny i tylko do odczytu. Używa osobnych uprawnień `READ_STEPS` i `READ_EXERCISE`, `aggregate()` do sum kroków bez podwójnego liczenia oraz podsumowań 7/30/90 dni: kroki, aktywne dni, sesje ćwiczeń i czas treningu. Brak uprawnienia do kroków nie blokuje wykrywania ani podsumowań ćwiczeń, a brak uprawnienia do ćwiczeń nie blokuje kroków. Odczyt 90 dni proponuje `READ_HEALTH_DATA_HISTORY` dopiero po wybraniu tego okna i tylko gdy bieżące API funkcji Health Connect zgłasza obsługę historii; konfiguracja i zwykłe odczyty 7/30 dni nigdy o nie nie proszą. Ta wersja klienta nie ma `ActivityIntensityRecord`, więc minuty umiarkowane/intensywne nie są deklarowane. Aktywność nigdy nie zmienia progów BMI, Gallagher, FMI/FFMI ani VFI i jest opisana jako obserwacyjna, nie przyczynowa.
- Health Connect to jeden wspólny magazyn urządzenia. Ustawienia pokazują wykryte źródła aktywności i pozwalają przypisać dokładne źródło oraz typ rekordu (kroki albo sesje ćwiczeń) do jednego aktywnego profilu lokalnego lub jako brak przypisania. Nowe źródła zaczynają bez przypisania. Profil ma najwyżej jedno źródło kroków; mapowania ćwiczeń można ustawić niezależnie. Metadane urządzenia są pokazywane, gdy Health Connect je zgłasza, ale mapowanie pozostaje na poziomie źródła aplikacji, jeśli filtrowalnego źródła nie da się bezpiecznie rozdzielić. Opcjonalne platformowe API źródeł urządzeń może wskazać osobne źródło tylko wtedy, gdy jego dokładny pakiet zaobserwowano w czytelnych rekordach na obsługiwanym Androidzie 14 z rozszerzeniem SDK 22; bieżący telefon nie jest przypisywany automatycznie, a historyczne rekordy `android` pozostają osobnym źródłem starszym. Nieobsługiwane wersje, brak metod, błędy uprawnień lub częściowe odpowiedzi zachowują ścieżkę źródeł danych, bez zaszytych SPN. Aplikacja nigdy nie zgaduje właściciela z masy, imienia, ID WPP, liczby kroków ani bliskości, a zmiana mapowań nie przepisuje pomiarów wagi, mapowań WPP, synchronizacji BLE ani eksportów. Stary wybór dla całego urządzenia nigdy nie jest stosowany globalnie i pozostaje oczekującą notatką, dopóki użytkownik nie wskaże konkretnego źródła.
- Gesty wykresów, Historia, KL, BLE/WPP, mapowania profili/WPP i eksport Health Connect pozostają bez zmian. Szczegóły: [zakresy referencyjne](docs/REFERENCE_RANGES.md) i [prywatność](docs/PRIVACY.md).

## Wersja 2.3.0

Wersja 2.3.0 (versionCode 14) dodaje czytelniejszą prezentację pomiarów, ustawienia wyświetlania profili, interaktywne trendy oraz ograniczony widok zakresów referencyjnych oparty na źródłach. Identyfikator pakietu i konfiguracja podpisywania pozostają bez zmian. Schemat Room pozostaje w wersji 7; migracja nie jest potrzebna, a żaden istniejący pomiar, profil, mapping WPP ani ustawienie nie są usuwane.

- Wszystkie pomiary fizyczne korzystają ze wspólnego formatera prezentacji z dwoma miejscami po przecinku: masa ciała, masa tłuszczu, masa beztłuszczowa, masa mięśniowa, masa wody, masa kostna, procent tłuszczu i BMI. Liczniki i wiek pozostają całkowite. Wartości zapisane i eksportowane nie są zaokrąglane przed obliczeniami ani eksportem.
- Profile mają zapisywany profil domyślny (konkretny profil albo ostatnio używany) oraz niezależne przypięcie pierwszego profilu na liście wyboru. Te ustawienia nie zmieniają mapowań WPP, historii, zgód eksportowych ani BLE. Usunięty lub zarchiwizowany profil jest bezpiecznie pomijany.
- Trendy obsługują zoom dwoma palcami, przesuwanie jednym palcem po powiększeniu, wybór punktu dotknięciem, reset, skalowanie osi do widocznych wartości i panel wybranego ważenia ze wszystkimi jego wartościami. Aplikacja nie interpoluje punktów.
- Karta zakresu referencyjnego BMI używa kategorii CDC dla dorosłych i pokazuje znacznik, kategorię oraz legendę. Dla pozostałych parametrów nie wymyślono zakresów. Wyniki BIA mają informację o ograniczeniach metody i wpływie nawodnienia.
- Nie dodano płci ani daty urodzenia: wdrożony zakres BMI ich nie wymaga, a zbieranie wrażliwych danych bez działającego, opartego na źródłach zakresu nie dawałoby korzyści.
- Przeanalizowano Google Health API pod kątem dwóch kont, ale nie zaimplementowano tej funkcji w tym wydaniu. Nie należy mylić jej z lokalnym Health Connect ani Google Fit. Patrz [docs/GOOGLE_HEALTH_AUDIT.md](docs/GOOGLE_HEALTH_AUDIT.md).
- Zaktualizowano zasoby polskie i angielskie, oba README oraz changelog. Logika BLE/WPP i istniejąca polityka eksportu do Health Connect nie zostały zmienione.


## Funkcje aplikacji

### Pięć zakładek

| Zakładka | Zastosowanie |
| --- | --- |
| Dziś | Ostatnia masa ciała ze zmianą względem poprzedniego pomiaru, ostatnia udana synchronizacja i krótki trend. Dotknięcie karty masy ciała otwiera zakładkę Ciało dla tego samego profilu i nie uruchamia synchronizacji. |
| Ciało | Wartości składu całego ciała dla wybranego profilu oraz dostarczona holograficzna sylwetka tylko wtedy, gdy profil ma jawnie zapisaną płeć biologiczną mężczyzny lub kobiety; ilustracja nie zawiera danych segmentalnych. |
| Historia | Wszystkie zapisane pomiary od najnowszych, z filtrami i ekranem szczegółów, na którym można usunąć pojedynczy odczyt po potwierdzeniu. |
| Trendy | Interaktywne wartości w czasie dla wybranego profilu i wskaźnika, z zoomem, przesuwaniem, wyborem punktu i pełnymi szczegółami ważenia. |
| Waga | Model i status, „Synchronizuj teraz” z postępem, automatyczna synchronizacja, skróty do Health Connect i profili, pomoc przy parowaniu i diagnostyka. |

Profile i Ustawienia (eksport, język, dane i diagnostyka) to ekrany dodatkowe otwierane z tych zakładek.

### Profile, identyfikatory WPP i przypisywanie

- Waga podaje przy każdym rekordzie numeryczny identyfikator użytkownika WPP. Sam tworzysz lokalne profile i ręcznie mapujesz jeden, jednoznaczny identyfikator WPP na profil; aplikacja nigdy nie zgaduje osoby na podstawie masy ciała.
- Rekordy bez użytecznego identyfikatora, z niejednoznacznym identyfikatorem i pomiary gości pozostają nieprzypisane, dopóki nie przypiszesz ich ręcznie na ekranie szczegółów.
- Mapowanie można zastosować do istniejących nieprzypisanych rekordów. Przeniesienie identyfikatora do innego profilu wymaga potwierdzenia.
- Profile można zmieniać nazwę, ustawiać im wzrost (z datowaną historią, dzięki czemu dawny BMI pozostaje poprawny), opcjonalną datę urodzenia i płeć biologiczną do lokalnych referencji demograficznych, zgodę na Health Connect oraz archiwizować. Brak danych demograficznych nie blokuje lokalnych pomiarów.
- Ustawienia profili pozwalają zapisać profil domyślny albo ostatnio używany profil dla uruchomienia oraz niezależnie przypiąć jeden profil na początek listy wyboru. Te preferencje dotyczą tylko prezentacji i nie zmieniają mapowań, historii, zgód eksportowych ani synchronizacji.

### Lokalna baza, historia i szczegóły

Pomiary trafiają do lokalnej bazy Room ze stabilną deduplikacją. Historia ma filtry i otwiera ekran szczegółów, który odróżnia wartości z wagi od obliczonych przez aplikację, pokazuje przypisanie do profilu (i jego źródło), status eksportu do Health Connect oraz źródło WPP. Historię można wyeksportować z Ustawień do CSV lub wersjonowanego JSON — dla jednego wybranego profilu albo wszystkich profili.

Wszystkie wartości fizyczne są pokazywane z dwoma miejscami po przecinku; zapisane wartości nie są zaokrąglane. Szczegóły pomiaru pokazują też kartę zakresu referencyjnego: BMI dla dorosłych używa niezależnych od płci kategorii CDC, tłuszcz i masa tłuszczowa mogą pokazać orientacyjne znaczniki badawcze Gallagher, BMR może pokazać osobne przewidywane REE, a tłuszcz trzewny używa skali producenta Withings. Parametry bez wiarygodnego, możliwego do obrony modelu wyraźnie informują o braku zakresu. Patrz [docs/REFERENCE_RANGES.md](docs/REFERENCE_RANGES.md).

Ekran szczegółów ma przycisk kosza do usunięcia tego odczytu. Potwierdzenie pokazuje datę, godzinę i wartość. Przy ważeniu złożonym z kilku rekordów źródłowych WPP okno ostrzega, że usunięte zostaną wszystkie rekordy tego ważenia, a pozostała historia pozostanie bez zmian. Usunięcia nie można cofnąć i dotyczy ono tylko lokalnej historii; wcześniej wyeksportowane rekordy Health Connect nie są zmieniane. Deterministyczne identyfikatory usuniętych odczytów są zapisywane jako tombstone, więc późniejsza synchronizacja z wagą nie odtworzy tych odczytów, również po ponownym uruchomieniu aplikacji. Osobna funkcja czyszczenia historii w Ustawieniach pozostaje bez zmian i nie usuwa danych Health Connect.

### Health Connect

- Health Connect jest opcjonalny. Historia i trendy działają bez niego.
- Uprawnienia Androida: aplikacja prosi o zapis masy ciała, tłuszczu, masy beztłuszczowej, masy kości, masy wody, tętna, podstawowej przemiany materii i wzrostu. Osobne, opcjonalne uprawnienie odczytu pozwala diagnostycznie sprawdzić ostatni zapis każdego typu.
- Opcjonalny kontekst aktywności używa osobnych uprawnień odczytu kroków, ćwiczeń i (dla okna 90 dni) historii Health Connect. Jest tylko do odczytu, nie używa uprawnień eksportu wagi i nigdy nie zasila progów składu ciała. Ta wersja klienta nie ma `ActivityIntensityRecord`, więc minuty umiarkowane/intensywne są niedostępne. Jawne mapowania źródła i typu rekordu dotyczą tylko tego widoku; źródła bez przypisania, nieaktualne lub nierozwiązane są pokazane osobno i nigdy nie są wliczane do profilu.
- Zgody są warstwowe: uprawnienia Health Connect w Androidzie, zgoda eksportu per profil i zatwierdzenie przypisania każdego rekordu. Bez wszystkich z nich nic nie jest zapisywane.
- Eksport ręczny: w Ustawieniach są przyciski eksportu oczekujących pomiarów, ponowienia błędnych i sprawdzenia ostatniego zapisu per typ.
- Eksport automatyczny jest domyślnie wyłączony i wymaga zgody profilu, zgody na przypisanie rekordu, jednoznacznego mapowania WPP i uprawnień Health Connect. Polityka określa obsługę kolejnych ważeń: każde ważenie albo tylko ostatnie w wybranym oknie czasu (starsze zostają lokalnie z oznaczeniem pominięcia automatycznego i można je wyeksportować ręcznie).
- Wartość podana bezpośrednio przez wagę zawsze ma pierwszeństwo. Gdy waga nie poda procentu tłuszczu lub masy beztłuszczowej, aplikacja może wyeksportować własne wyliczenie arytmetyczne (masa tłuszczu / masa ciała, masa ciała − masa tłuszczu); takie wartości są oznaczone jako obliczone, procent tłuszczu jest zaokrąglany do jednego miejsca, a rekord ma odrębny identyfikator w Health Connect. Dla jednego ważenia powstaje najwyżej jeden rekord danego parametru.
- Pomiary wyeksportowane starszą wersją mogą nie zawierać pochodnego tłuszczu ani wzrostu. W Ustawieniach jest osobny przycisk „Uzupełnij historyczny eksport”: ponownie kolejkuje tylko pomiary ze starszym mapowaniem i wymaga aktualnej zgody profilu. Stabilne identyfikatory powodują aktualizację istniejących rekordów, a nie duplikaty.
- Health Connect nie ma typu rekordu dla masy mięśniowej, tłuszczu wisceralnego, wieku metabolicznego, wieku naczyniowego ani BMI, więc te wartości pozostają lokalne. Samsung Health importuje tylko część typów Health Connect: masę ciała, tłuszcz, podstawową przemianę materii, wzrost i tętno; masa beztłuszczowa, masa kości i masa wody mogą być w Health Connect, ale nie pojawią się w Samsung Health. Patrz [docs/HEALTH_CONNECT_EXPORT.md](docs/HEALTH_CONNECT_EXPORT.md) i [docs/WPP_MEASUREMENT_MAP.md](docs/WPP_MEASUREMENT_MAP.md).

### Google Health API i dwa konta

Google Health API to osobna usługa Google oparta na OAuth i koncie, inna niż Health Connect i Google Fit. Wersja 2.3.0 nie implementuje eksportu do dwóch kont Google: nie ma klienta OAuth, sejfu tokenów, mapowania kont na profile ani kierowania eksportu, a eksportu na dwa konta nie testowano. Aplikacja nie pokazuje fikcyjnego wyboru konta. Health Connect pozostaje lokalnym celem urządzenia z dotychczasową zgodą profilu i polityką eksportu. Wynik audytu, ograniczenia, oficjalne wymagania i ręczna alternatywa eksportu CSV per profil są opisane w [audycie Google Health](docs/GOOGLE_HEALTH_AUDIT.md).

### Synchronizacja

- Ręczna: skanowanie, połączenie, uwierzytelnienie WPP, odczyt zapisanych pomiarów i ich zapis. Typowany stan (skanowanie, łączenie, uwierzytelnianie, odczyt, zapis, gotowe, błąd) jest pokazywany, a radia Bluetooth może naraz używać tylko jedna sesja.
- Automatyczna: opcjonalna detekcja BLE w tle z przekazaniem do WorkManagera i usługi pierwszoplanowej po wykryciu wagi. Dostarczanie w tle zależy od Androida i producenta telefonu i nie jest gwarantowane.

### Kreator pierwszego uruchomienia (dziewięć kroków)

1. Język (polski lub angielski; zapamiętywany, do zmiany w Ustawieniach lub w systemowych ustawieniach języka aplikacji w Androidzie 13+).
2. Powitanie i obsługiwany model.
3. Klucz KL: wklej klucz, pobierz go na komputerze narzędziem KL Fetcher albo przeczytaj, czym jest KL.
4. Waga: przygotowanie, instrukcja parowania i test połączenia na żywo.
5. Profile.
6. Health Connect.
7. Automatyczna synchronizacja.
8. Praca w tle i optymalizacja baterii.
9. Podsumowanie.

Kroki 3–8 są opcjonalne. Na opcjonalnym kroku, którego nie skonfigurowano, główny przycisk ma etykietę „Pomiń ten krok”. Gdy konfiguracja została wykonana (zweryfikowany KL, sprawdzone połączenie z wagą, profil lub mapowanie WPP, przyznane uprawnienie zapisu Health Connect, włączona automatyczna synchronizacja albo zdjęte ograniczenia baterii), ten sam przycisk ma etykietę „Dalej”. „Przejdź do podsumowania” przenosi z dowolnego środkowego kroku do podsumowania. Podsumowanie uznaje konfigurację za zweryfikowaną tylko wtedy, gdy KL jest zweryfikowany i test połączenia z wagą się udał; w przeciwnym razie wymienia braki i nadal wpuszcza do aplikacji. Stan kroku jest odczytywany ponownie po powrocie z ekranu systemowego.

### Praca w tle i optymalizacja baterii

Optymalizacja baterii Androida może opóźniać lub zatrzymywać detekcję w tle. Kreator i Ustawienia pokazują aktualny stan, otwierają systemowe ustawienia baterii i oferują ponowne sprawdzenie. Na Samsung One UI ścieżka to Ustawienia, Bateria, Limity użycia w tle, Nigdy nie usypiaj aplikacji (nazwy menu różnią się między wersjami One UI). Aplikacja nie prosi o uprawnienie wyłączenia optymalizacji i nie gwarantuje dostarczania. Zobacz [dokumentację Androida o Doze i App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby) oraz [docs/SETUP.md](docs/SETUP.md).

### Języki

Cały interfejs jest dostępny po angielsku (zasoby domyślne) i po polsku. Język wybierasz na pierwszym ekranie i możesz zmienić w Ustawieniach. Zapisane już komunikaty statusu zachowują język, który był aktywny w chwili ich powstania; po zmianie języka linia statusu jest resetowana.

## KL: czym jest i jak jest chroniony

KL to 32-znakowy sekret ASCII, który waga współdzieli z Twoim kontem Withings. WBS13 używa go w wymianie challenge/response WPP, więc bez niego aplikacja nie uwierzytelni się w wadze.

- Jak go zdobyć: Withings nie dokumentuje odczytu. Wklej KL, który już masz, albo użyj opcjonalnego [KL Fetcher](#kl-fetcher-dla-windows). Aplikacja Android nigdy nie prosi o hasło Withings.
- Przechowywanie: walidacja (dokładnie 32 znaki ASCII), szyfrowanie AES-GCM nieeksportowalnym kluczem Android Keystore i pamięć prywatna aplikacji. KL nie trafia do zapisanego stanu ekranu, logów, diagnostyki ani kopii zapasowych. Ustawienia udostępniają teraz jawne wyświetlenie i kopiowanie klucza — kopiowanie odbywa się wyłącznie na żądanie użytkownika. Wyświetloną wartość i schowek należy traktować jako poufne. Kopia zapasowa Androida jest wyłączona.
- Jeśli klucz Keystore stanie się niedostępny (przywracanie, zmiana zabezpieczeń), usuń KL i wpisz go ponownie.

Zobacz [Prywatność i bezpieczeństwo](docs/PRIVACY.md#association-key-kl).

## KL Fetcher dla Windows

[tools/kl-fetcher](tools/kl-fetcher/README.md) to opcjonalne, osobne narzędzie desktopowe (Python 3.10+ z tkinter, tylko biblioteka standardowa), które odczytuje KL Twojej wagi WBS13 z Twojego konta Withings, aby można go było wpisać lub wkleić do aplikacji.

- Użycie: wpisz e-mail i hasło Withings, zaloguj się, wybierz wagę z listy (zamaskowane adresy MAC, jawny wybór nawet przy jednej wadze), naciśnij „Show KL key”, potem „Copy KL to clipboard” i wklej do aplikacji.
- Uruchomienie ze źródeł: `cd tools\kl-fetcher`, potem `python main.py`.
- Budowanie EXE na Windows: `build_exe.bat` (tworzy środowisko wirtualne, instaluje PyInstaller, uruchamia testy i buduje `dist\Withings Bridge KL Fetcher.exe`). EXE nie jest podpisany, więc SmartScreen może ostrzegać. Status weryfikacji: autor tych zmian nie zbudował ani nie uruchomił EXE na Windows.
- Bezpieczeństwo: HTTPS wyłącznie do `scalews.withings.net` z weryfikacją TLS, przekierowania tylko w obrębie tego samego hosta, brak zapisu hasła, sesji i KL na dysku ani w logach, ogólne komunikaty błędów, wylogowanie przy zamknięciu okna (także zamkniętego w trakcie logowania), schowek czyszczony po 60 sekundach, jeśli narzędzie jest nadal otwarte, a schowek wciąż zawiera klucz. Python nie gwarantuje fizycznego nadpisania sekretów w pamięci; narzędzie tego nie deklaruje.
- Ograniczenia: korzysta z nieoficjalnych, nieudokumentowanych usług Withings, które mogą przestać działać w dowolnym momencie, i nie zaloguje się na konta wymagające kodu z e-maila lub weryfikacji dwuetapowej. Logowanie na żywo nie zostało zweryfikowane na prawdziwym koncie.

## Wymagania

- Android 10 (API 29) lub nowszy; Android 10–11 wymaga uprawnienia lokalizacji do skanowania BLE, a Android 12+ uprawnienia „Urządzenia w pobliżu”. Bluetooth musi być włączony.
- Do budowania: JDK 17, Android SDK 36 i dołączony Gradle wrapper (Gradle 9.3.1).
- Zgodna waga i jej KL.
- Health Connect jest opcjonalny.
- Dla KL Fetcher: Python 3.10+ (na Linuksie dodatkowo `python3-tk`).

Wydanie Open Source używa identyfikatora aplikacji `pl.local.withingsbridge.opensource`, więc można je zainstalować obok wcześniejszej instalacji Withings Bridge. Nie importuje danych ani KL z innej instalacji.

## Instalacja i konfiguracja krok po kroku

1. Zbuduj lub zdobądź debugowy APK (patrz niżej) i zainstaluj go. Zezwól na instalację z użytego źródła.
2. Otwórz aplikację i wybierz język.
3. W kroku KL wpisz 32-znakowy KL i potwierdź, że aplikacja zgłasza go jako zweryfikowany.
4. Przygotuj wagę: w [docs/WBS13_PAIRING.md](docs/WBS13_PAIRING.md) opisano (A) przełączenie wagi na lokalny Bluetooth w aplikacji Withings i (B) parowanie z Androida. Przyznaj „Urządzenia w pobliżu” po prośbie i potwierdź systemowe okno parowania, jeśli się pojawi.
5. Uruchom „wykrycie i test połączenia”.
6. Dodaj profile i zmapuj identyfikator WPP na każdy z nich, jeśli waga go podaje.
7. Opcjonalnie przyznaj uprawnienia Health Connect i zgodę eksportu per profil.
8. Opcjonalnie włącz automatyczną synchronizację i zdejmij ograniczenia baterii.
9. Sprawdź podsumowanie. Każdy krok możesz później powtórzyć lub zmienić w Ustawieniach.

## Budowanie i testy

Windows:

```powershell
.\gradlew.bat clean :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
python -m unittest discover -s tools/kl-fetcher/tests -v
```

Testy instrumentacyjne wymagają podłączonego urządzenia lub emulatora:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Debugowy APK powstaje w `app/build/outputs/apk/debug/app-debug.apk`. Buildy release są niepodpisane; podpisz je prywatnym kluczem przechowywanym poza repozytorium. `local.properties` jest specyficzny dla maszyny i nie jest commitowany.

### Status weryfikacji

| Sprawdzenie | Status |
| --- | --- |
| Testy jednostkowe Android | Uruchomione w środowisku budowania Linux (JDK 17, Android SDK 36); wyniki są w pull requeście. To nie jest test na telefonie. |
| Buildy debug i release | Zbudowane w tym środowisku; APK release jest niepodpisany. |
| Lint | 0 błędów; ostrzeżenia pozostają (patrz pull request). |
| Testy Python KL Fetcher | Przechodzą na atrapach odpowiedzi Withings; nie użyto prawdziwego konta. |
| Testy instrumentacyjne | Nieuruchomione: brak urządzenia lub emulatora. |
| Ręczna synchronizacja z fizyczną WBS13 | Zgłoszona jako działająca tylko w 1.0.4. Nie sprawdzona ponownie dla 2.x. |
| Okno parowania WBS13 i wpisywanie kodu | Niezweryfikowane na sprzęcie (patrz docs/WBS13_PAIRING.md). |
| Synchronizacja BLE w tle | Zgłoszona jako działająca tylko w 1.0.4. Nie sprawdzona ponownie. Polityki zasilania producentów się różnią. |
| Eksport do Health Connect | Zgłoszony jako działający tylko w 1.0.4. Nie sprawdzony ponownie. |
| Logowanie KL Fetcher na żywo i EXE dla Windows | Niezweryfikowane; EXE nie został zbudowany ani uruchomiony na Windows. |
| Inne modele wag | Brak potwierdzonej obsługi. |

Zrzuty ekranu zostaną dodane po wykonaniu z syntetycznymi, wyraźnie oznaczonymi pomiarami demonstracyjnymi. Repozytorium nie zawiera prawdziwych pomiarów użytkowników.

## Znane ograniczenia

- Obsługiwany jest wyłącznie Withings Body Smart WBS13; pomiar całego ciała, bez danych segmentalnych.
- Instrukcje parowania pochodzą ze społecznościowego projektu [withings-local](https://github.com/pierosavi/withings-local) i nie są zweryfikowane na sprzęcie przez tę aplikację.
- Pobieranie KL narzędziem dla Windows jest nieoficjalne i może przestać działać; konta z kodem z e-maila lub weryfikacją dwuetapową nie są obsługiwane.
- Wyliczony procent tłuszczu i masa beztłuszczowa są eksportowane tylko wtedy, gdy waga ich nie podała; Samsung Health nie pokazuje masy beztłuszczowej, mimo że trafia ona do Health Connect.
- Usunięcia odczytu nie można cofnąć. Jego tombstone blokuje odtworzenie przez późniejszą synchronizację z wagą; wcześniej wyeksportowane rekordy Health Connect nie są usuwane przez lokalne usunięcie.
- Zapisane komunikaty statusu zachowują język aktywny w chwili ich powstania.
- Tabela profili jest nadal kluczowana nazwą profilu; migrację do identyfikatora zastępczego odłożono, bo nie dało się jej zweryfikować bez urządzenia.
- Dostarczanie BLE w tle zależy od producenta telefonu i nie może być gwarantowane.
- Automatyczny eksport do dwóch kont Google Health nie jest zaimplementowany; Health Connect to jeden wspólny magazyn lokalny, a nie magazyn kont. Pokazywane są tylko modele opisane w [zakresach referencyjnych](docs/REFERENCE_RANGES.md); pozostałe parametry celowo nie pokazują zakresu.
- Gesty interaktywnego wykresu nadal wymagają testu manualnego na docelowym telefonie; testy jednostkowe nie zastępują sprawdzenia pinch, pan i tap na sprzęcie.

## Rozwiązywanie problemów

- Synchronizacja zostaje na skanowaniu: sprawdź Bluetooth i uprawnienie „Urządzenia w pobliżu”, stań na wadze, aby ją obudzić, trzymaj telefon blisko.
- Parowanie nie działa lub brak okna: wykonaj dwa etapy z [docs/WBS13_PAIRING.md](docs/WBS13_PAIRING.md); usuń stare powiązanie wagi w ustawieniach Bluetooth Androida i spróbuj ponownie.
- Uwierzytelnienie odrzucone: wpisz KL ponownie i sprawdź, że należy do tej wagi.
- KL nieczytelny po przywróceniu lub zmianie zabezpieczeń: usuń go i wpisz ponownie.
- Nic się nie eksportuje: sprawdź zgodę eksportu profilu, przypisanie rekordu i uprawnienia zapisu Health Connect.
- Synchronizacja w tle jest opóźniona: zdejmij ograniczenia baterii, jak opisano wyżej.
- Skopiuj diagnostykę z zakładki Waga, „Diagnostyka i ustawienia”. Adresy Bluetooth są skrócone, ale przejrzyj tekst przed udostępnieniem.

## Prywatność i dane

Pomiary, mapowania profili, wybory eksportu i diagnostyka pozostają w pamięci lokalnej aplikacji. Aplikacja nie ma analityki, telemetrii ani logowania do Withings, a kopia zapasowa Androida jest wyłączona. Opcjonalny KL Fetcher łączy się wyłącznie z Withings. Zobacz [Prywatność i bezpieczeństwo](docs/PRIVACY.md) oraz [SECURITY.md](SECURITY.md).

## Dokumentacja i licencja

[Przewodnik konfiguracji](docs/SETUP.md), [audyt parowania WBS13](docs/WBS13_PAIRING.md), [zakresy referencyjne](docs/REFERENCE_RANGES.md), [audyt Google Health](docs/GOOGLE_HEALTH_AUDIT.md), [architektura](docs/ARCHITECTURE.md), [zależności](docs/DEPENDENCIES.md), [CONTRIBUTING.md](CONTRIBUTING.md) i [CHANGELOG.md](CHANGELOG.md). Kod korzysta z publicznych opisów protokołu jako odniesień technicznych; nie zawiera implementacji z komponentu ESPHome na licencji PolyForm Noncommercial.

Oryginalny kod aplikacji Withings Bridge jest na [licencji MIT](LICENSE). Zależności i wspomniane projekty protokołowe mają własne licencje. Ta licencja nie daje praw do znaków towarowych, oprogramowania wagi ani usług kont Withings.

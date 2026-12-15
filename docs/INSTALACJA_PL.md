# Kompletny przewodnik pierwszej instalacji

Ten przewodnik opisuje pierwszą instalację Withings Bridge z wagą Withings Body Smart WBS13 i telefonem z Androidem. Jest napisany dla osoby, która wcześniej nie używała narzędzi Bluetooth, plików APK, Pythona ani Health Connect.

Withings Bridge to niezależna aplikacja do lokalnej synchronizacji. Odczytuje pomiary z wagi przez Bluetooth i przechowuje historię na telefonie. Do synchronizacji nie używa konta w chmurze Withings. Jedynym obsługiwanym modelem wagi w tym repozytorium jest **Withings Body Smart WBS13**. Obsługa innych modeli nie jest deklarowana.

Instalacja składa się z trzech osobnych elementów:

1. Oficjalna aplikacja Withings służy do skonfigurowania wagi i konta Withings.
2. KL Fetcher to osobne narzędzie komputerowe dla Windows, używane wyłącznie do pobrania klucza powiązania (KL) z własnego konta Withings.
3. Withings Bridge to aplikacja Android, która lokalnie odczytuje pomiary z wagi.

Nie należy mylić osoby skonfigurowanej w oficjalnej aplikacji Withings z profilem lokalnym w Withings Bridge. To osobne mechanizmy. Withings Bridge otrzymuje z wagi numeryczne identyfikatory WPP i trzeba ręcznie przypisać je do profili lokalnych.

## Zanim zaczniesz

Przeczytaj poniższe zasady przed zmianą konfiguracji:

- Używaj wyłącznie wagi Withings Body Smart WBS13. Aplikacja nie deklaruje obsługi innych wag Withings.
- Zachowaj obecną konfigurację wagi. Nie naciskaj **Reset** na wadze i nie resetuj wagi jako kroku rozwiązywania problemów.
- Nie odinstalowuj oficjalnej aplikacji Withings tylko po to, aby uruchomić Withings Bridge. Jeśli później znów będzie potrzebna, jej konto i konfiguracja wagi powinny pozostać na miejscu.
- Nie odinstalowuj Withings Bridge i nie czyść jej danych, aby naprawić problem. Może to usunąć lokalne pomiary, profile i ustawienia.
- Nie wyłączaj Google Play Protect, SmartScreen, antywirusa ani innych zabezpieczeń systemowych, aby zainstalować którekolwiek z narzędzi.
- Klucz KL jest sekretem. Traktuj go jak hasło. Nigdy nie wysyłaj go w czacie, e-mailu, zgłoszeniu GitHub ani na zrzucie ekranu.
- Aplikacja Android nigdy nie prosi o hasło do konta Withings. Nie wpisuj hasła Withings do Withings Bridge.
- Połączenie z internetem jest potrzebne do logowania w Withings i pobrania KL. Do lokalnej synchronizacji przez Bluetooth KL Fetcher nie musi być zainstalowany ani uruchomiony.

## Obecna dostępność KL Fetcher dla Windows

Obecnie w tym repozytorium **nie ma opublikowanego, gotowego do uruchomienia pliku EXE** KL Fetcher. Repozytorium zawiera kod źródłowy i skrypt budowania dla Windows, ale nie ma pliku EXE w repozytorium, nie ma pliku EXE w obecnych wydaniach GitHub Releases i nie ma artefaktu GitHub Actions z takim plikiem.

Nie pobieraj pliku EXE ze strony trzeciej, serwisu udostępniania plików ani nieznanej wiadomości. Kopia z innego miejsca może zawierać złośliwe oprogramowanie albo kraść hasło Withings.

Jeśli nie potrafisz samodzielnie zbudować narzędzia, zatrzymaj się na tym etapie i poproś osobę techniczną o zbudowanie go z tego repozytorium albo poproś projekt o opublikowanie zweryfikowanego pliku EXE w osobnym, kontrolowanym zadaniu. Nie używaj niezweryfikowanej kopii.

## Czego potrzebujesz

- Waga Withings Body Smart WBS13.
- Telefon z Androidem 10 lub nowszym i Bluetooth.
- Oficjalna aplikacja Withings z Google Play oraz konto Withings z dostępem do wagi.
- Połączenie z internetem podczas logowania w Withings i pobierania KL.
- Komputer z Windows, jeśli będziesz używać KL Fetcher. Do budowania ze źródeł potrzebny jest Python 3.10 lub nowszy, zgodnie z opisem poniżej.
- Zaufany sposób przeniesienia 32-znakowego KL z komputera Windows na telefon. Możesz na przykład ostrożnie wpisać klucz albo użyć zaufanej funkcji udostępniania schowka. Nie używaj publicznego czatu ani e-maila.

## Przygotuj wagę w oficjalnej aplikacji Withings

1. Zainstaluj oficjalną aplikację Withings z Google Play. Korzystaj z oficjalnej oferty sklepu, a nie z kopii z innej strony.
2. Otwórz aplikację i utwórz konto Withings albo zaloguj się do konta, które ma już dostęp do wagi.
3. Dodaj wagę Body Smart WBS13 i dokończ jej początkową konfigurację w oficjalnej aplikacji. Postępuj zgodnie z instrukcjami Withings. Oficjalna sekcja pomocy dla Body Smart znajduje się na stronie [Withings Support: Body Smart](https://support.withings.com/hc/en-us/sections/14077489085713-Body-Smart).
4. Dokończ aktualizację oprogramowania lub konfigurację Wi-Fi, jeśli poprosi o to oficjalna aplikacja. Withings Bridge nie konfiguruje Wi-Fi wagi.
5. Jeśli z wagi korzysta więcej niż jedna osoba, skonfiguruj użytkowników w oficjalnej aplikacji Withings. W chwili pisania tego przewodnika pomoc Withings opisuje otwarcie **Devices**, znalezienie wagi i użycie **Share Device**. Dla kolejnego konta dorosłego opisany jest przycisk **Invite a Relative**, a dla dziecka **Create a Child Profile**. Nazwy i dostępność mogą się różnić między wersjami aplikacji i regionami. Sprawdź aktualny oficjalny artykuł przed poleganiem na konkretnej nazwie: [Withings Support: setting up your scale for multiple users](https://support.withings.com/hc/en-us/articles/32171105397137-Scales-Setting-up-your-scale-for-multiple-users).
6. Zważ się raz po dodaniu lub zmianie użytkownika, aby waga mogła nauczyć się albo odświeżyć przypisanie tej osoby. Jeśli oficjalna aplikacja pyta, która osoba stoi na wadze, postępuj zgodnie z jej instrukcją wyboru użytkownika.
7. Sprawdź, czy oficjalna aplikacja pokazuje pomiar dla właściwej osoby. Jeśli zapisuje go jako **GUEST**, nieznanego użytkownika albo niewłaściwą osobę, popraw konfigurację użytkowników w oficjalnej aplikacji przed kontynuowaniem. Nie polegaj później w Withings Bridge na masie ciała ani innych wartościach pomiaru przy rozpoznawaniu osoby.

Konto Withings, nazwy widoczne w oficjalnej aplikacji i numeryczne identyfikatory WPP nie są automatycznie kopiowane do Withings Bridge. Profile lokalne utworzysz i przypiszesz do identyfikatorów samodzielnie.

## Przełącz WBS13 na lokalny Bluetooth

To przygotowanie po stronie wagi opisane w [notatkach o parowaniu WBS13](WBS13_PAIRING.md). Jest oparte na projekcie społecznościowym `withings-local` i jego testach z aplikacją Withings w wersji 26.40. Dokładne menu mogą się różnić.

Ta procedura zależy od sprzętu i nie została potwierdzona przez ten projekt na prawdziwej wadze WBS13. Nie traktuj jej jako gwarantowanej oficjalnej procedury Withings.

1. Otwórz stronę wagi w oficjalnej aplikacji Withings.
2. Wybierz **Wi-Fi configuration**.
3. Naciśnij i przytrzymaj przycisk pod wagą przez około 3 sekundy, aż na telefonie pojawi się ekran konfiguracji.
4. Wybierz **Other options**.
5. Wybierz **I don't have a Wi-Fi**.

Withings Bridge nie może zmieniać ustawień Wi-Fi wagi. Ten etap wykonuje się wyłącznie w oficjalnej aplikacji Withings.

Ważne: krótkie naciśnięcie przycisku otwiera menu na wadze. Unikaj pozycji **Reset**. Reset może usunąć konfigurację wagi.

## Uniknij konfliktu Bluetooth z oficjalną aplikacją

Po początkowej konfiguracji oficjalna aplikacja Withings może próbować komunikować się z wagą jednocześnie z Withings Bridge. Zamknięcie oficjalnej aplikacji jest rozsądnym środkiem ostrożności, ale nie jest udowodnionym wymaganiem technicznym dla każdego telefonu.

W telefonie Samsung z typowym układem Android i One UI możesz opcjonalnie wykonać następujące kroki:

1. Otwórz **Ustawienia** Androida.
2. Otwórz **Aplikacje**.
3. Wybierz **Withings**.
4. Dotknij **Wymuś zatrzymanie** (Force stop).
5. Otwórz **Uprawnienia** aplikacji Withings.
6. W Androidzie 12 lub nowszym możesz opcjonalnie odebrać uprawnienie **Urządzenia w pobliżu**. W Androidzie 10 lub 11 odpowiednie uprawnienie może nazywać się **Lokalizacja**.

Nie odinstalowuj oficjalnej aplikacji Withings. Nie usuwaj konta Withings. Nie resetuj wagi. Nie wyłączaj Bluetooth globalnie. Nie odbieraj uprawnień Bluetooth ani Urządzenia w pobliżu samej aplikacji Withings Bridge. Jeśli później chcesz znów użyć oficjalnej aplikacji Withings, przywróć jej uprawnienia w ustawieniach Androida.

Nazwy menu różnią się między wersjami Androida, One UI i językami. Powyższe etykiety są wskazówką, a nie gwarancją, że każdy telefon pokaże dokładnie te same słowa.

## Uzyskaj klucz KL za pomocą KL Fetcher

KL to 32-znakowy sekret ASCII używany do lokalnego uwierzytelniania WPP między wagą a telefonem. Withings nie udostępnia oficjalnego sposobu jego wyświetlenia. KL Fetcher jest osobną aplikacją komputerową dla Windows. Nie jest częścią aplikacji Android i nie jest aplikacją na Androida.

Narzędzie loguje się do Twojego własnego konta Withings, łączy się bezpośrednio z Withings przez HTTPS i wyświetla listę obsługiwanych wag. Jest nieoficjalne i korzysta z nieudokumentowanych usług Withings. Withings może zmienić lub zablokować te usługi, a wtedy narzędzie może przestać działać.

### Jeśli masz już zaufany KL

Jeśli masz już KL uzyskany metodą, której ufasz, możesz pominąć narzędzie Windows i wpisać klucz w aplikacji Android. Nie używaj KL opublikowanego publicznie ani przesłanego przez nieznaną osobę.

### Zbuduj plik EXE, gdy nie ma gotowego wydania

Obecnie nie ma opublikowanego pliku EXE, więc jest to jedyny opisany sposób uzyskania programu Windows z tego repozytorium. Ta droga wymaga więcej pracy technicznej niż zwykłe pobranie i uruchomienie programu. Nie została zbudowana ani uruchomiona na Windows przez autora tej dokumentacji, więc osoba budująca nadal musi sprawdzić wynik.

1. Otwórz oficjalne [repozytorium Withings Bridge na GitHubie](https://github.com/aliense44/WithingsBridge).
2. Użyj przycisku **Code** w repozytorium i wybierz **Download ZIP**. Nie używaj archiwum ZIP z innej strony.
3. Rozpakuj pobrane ZIP do zwykłego folderu, na przykład na Pulpit albo do Dokumentów.
4. Zainstaluj Python 3.10 lub nowszy z oficjalnej [strony pobierania Python dla Windows](https://www.python.org/downloads/windows/). Użyj oficjalnego instalatora Python, a nie pakietu od strony trzeciej.
5. Podczas instalacji Python, jeśli instalator pokaże **Add python.exe to PATH**, włącz tę opcję. Skrypt budowania wywołuje `python`, więc ta opcja pomaga znaleźć Python w typowej instalacji Windows.
6. Otwórz rozpakowany folder projektu.
7. Otwórz folder `tools`, a następnie `kl-fetcher`. Powinny być widoczne pliki `build_exe.bat`, `main.py`, `requirements-build.txt` oraz folder `kl_fetcher`.
8. Kliknij dwukrotnie `build_exe.bat`. Nie uruchamiaj go z nieznanej kopii repozytorium.
9. Otworzy się okno terminala. Skrypt utworzy lokalne środowisko budowania, zainstaluje zależność PyInstaller, uruchomi testy Python i zbuduje plik EXE. Proces może potrwać kilka minut i wymaga internetu do pobrania pakietów Python.
10. Jeśli skrypt zakończy się powodzeniem, dokładna ścieżka wyniku to:
    `tools\kl-fetcher\dist\Withings Bridge KL Fetcher.exe`
11. Otwórz ten plik EXE, aby uruchomić narzędzie. Plik EXE nie jest podpisany. Windows SmartScreen może ostrzec o niepodpisanym programie. Nie wyłączaj SmartScreen ani antywirusa. Jeśli nie zbudowałeś pliku samodzielnie z oficjalnego źródła, zatrzymaj się i nie uruchamiaj go.

Skrypt budowania nie wymaga uprawnień administratora i nie wysyła projektu ani danych uwierzytelniających do tego projektu. Jeśli budowanie się nie powiedzie, nie pobieraj losowego pliku EXE ze strony trzeciej. Poproś osobę techniczną o pomoc w budowaniu albo poczekaj na zweryfikowane wydanie projektu.

### Korzystanie z interfejsu KL Fetcher

Obecny interfejs Windows ma następujące elementy:

- **Withings e-mail**
- **Withings password**
- **Sign in and list scales**
- lista wyboru wagi
- **Show KL key**
- **Copy KL to clipboard**
- **Hide KL**

Kolejność działania:

1. W polu **Withings e-mail** wpisz adres e-mail konta Withings, które ma dostęp do wagi.
2. W polu **Withings password** wpisz hasło tego konta.
3. Kliknij **Sign in and list scales**.
4. Poczekaj, aż narzędzie się zaloguje i wyświetli obsługiwane wagi. Lista pokazuje nazwę wagi, identyfikator urządzenia i zamaskowany adres MAC. Zamaskowany MAC wygląda jak `**:**:**:**:EE:FF`; pełny adres nie jest pokazywany.
5. Rozpoznaj właściwą wagę po nazwie, identyfikatorze urządzenia i zamaskowanym adresie MAC. Nie wybieraj wagi tylko dlatego, że jest pierwsza na liście.
6. Ręcznie wybierz właściwą wagę na liście.
7. Kliknij **Show KL key**.
8. Kliknij **Copy KL to clipboard**.
9. Wróć do telefonu z Androidem i wklej klucz do Withings Bridge.

Narzędzie nigdy nie wybiera wagi automatycznie, nawet jeśli znajdzie tylko jedną. Na liście pojawiają się wyłącznie wagi Body Smart WBS13 z identyfikatorem modelu 16 i prawidłowym 32-znakowym KL. Inne modele nie są prezentowane jako obsługiwane.

### Ograniczenia logowania i bezpieczeństwo KL Fetcher

Przeczytaj te ograniczenia przed użyciem narzędzia:

- Konta wymagające kodu logowania z e-maila lub weryfikacji dwuetapowej nie są obsługiwane. Narzędzie nie omija weryfikacji dwuetapowej.
- Logowanie przez Apple, Google i inne alternatywne metody nie jest obsługiwane przez obecną implementację.
- Może być konieczne wcześniejsze ustawienie zwykłego hasła Withings dla konta, jeśli Withings na to pozwala.
- Jeśli konto nie pokazuje wagi, sprawdź, czy logujesz się do właściwego konta Withings i czy to konto ma dostęp do wagi. Współdzielone konto członka rodziny może nie mieć takiego samego dostępu jak konto właściciela wagi.
- Narzędzie korzysta z nieoficjalnych, nieudokumentowanych punktów końcowych Withings. Withings może je zmienić i narzędzie może przestać działać.
- Narzędzie nie jest oficjalnym produktem Withings.

Obecny kod źródłowy ma następujące zachowania bezpieczeństwa:

- Hasło jest wysyłane bezpośrednio do `scalews.withings.net` przez HTTPS z weryfikacją certyfikatu i nazwy hosta.
- Hasło, sesja Withings i KL nie są zapisywane w plikach, rejestrze Windows, logach ani ustawieniach aplikacji.
- Żaden serwer pośredniczący projektu ani usługa analityczna nie otrzymuje tych wartości.
- Narzędzie wylogowuje się przy zamknięciu aplikacji w miarę możliwości. Nieudane wylogowanie nie jest pokazywane jako gwarancja.
- KL jest sekretem i trzeba traktować go jak hasło.
- Po skopiowaniu narzędzie próbuje wyczyścić schowek Windows po 60 sekundach, ale tylko wtedy, gdy aplikacja pozostaje otwarta, a schowek nadal zawiera skopiowany klucz. Jeśli aplikacja zamknie się wcześniej, klucz może pozostać w schowku do czasu zastąpienia go albo ręcznego wyczyszczenia.
- Python nie gwarantuje fizycznego nadpisania bajtów sekretu w pamięci procesu. Narzędzie nie twierdzi, że daje taką gwarancję.

Nigdy nie wysyłaj KL ani hasła Withings w czacie, e-mailu, zgłoszeniu GitHub ani na zrzucie ekranu.

## Zainstaluj Withings Bridge na Androidzie

Korzystaj wyłącznie z oficjalnego projektu Withings Bridge na GitHubie. Nie ma potwierdzonej oferty tej aplikacji w Google Play, a ten przewodnik nie obiecuje automatycznych aktualizacji.

1. Otwórz oficjalną [stronę wydań Withings Bridge](https://github.com/aliense44/WithingsBridge/releases).
2. W chwili pisania tego przewodnika najnowsze opublikowane wydanie to **2.2.3**, a plik APK nazywa się `Withings.Bridge.2.2.3-debug.apk`. Jeśli oficjalna strona pokazuje nowsze wydanie, użyj najnowszego oficjalnego APK z tej strony. Nie używaj APK z lustra, forum ani serwisu udostępniania plików.
3. Pobierz APK na telefon z Androidem.
4. Otwórz powiadomienie **Pobrane** albo znajdź APK w menedżerze plików.
5. Dotknij APK. Android może poinformować, że instalacja z tego źródła jest niedozwolona. Otwórz pokazany przez Androida link do ustawień, zezwól na instalację z przeglądarki albo menedżera plików, którego używasz, a następnie wróć do ekranu instalacji. Nie wyłączaj Google Play Protect ani innych zabezpieczeń.
6. Potwierdź instalację i otwórz Withings Bridge.

Jeśli Withings Bridge jest już zainstalowany, zainstaluj oficjalną aktualizację na istniejącej aplikacji. Nie odinstalowuj aplikacji i nie czyść jej danych. Odinstalowanie albo wyczyszczenie danych może usunąć lokalne pomiary, profile i ustawienia. Jeśli Android proponuje tylko osobną instalację i nie wiesz dlaczego, zatrzymaj się i sprawdź, czy używasz właściwego oficjalnego pakietu.

## Kreator pierwszego uruchomienia w Withings Bridge

Kreator pierwszego uruchomienia ma dziewięć kroków. Do potwierdzonej konfiguracji potrzebne są tylko klucz KL i sprawdzone połączenie z wagą. Pozostałe kroki są opcjonalne i można je pominąć oraz zmienić później.

Nazwy kroków po polsku to **Język**, **Witamy**, **Klucz KL**, **Waga**, **Profile**, **Health Connect**, **Automatyczna synchronizacja**, **Praca w tle** i **Gotowe**. Nagłówek pokazuje linię postępu, na przykład `Krok 1 z 9 · Język`.

### Język

1. Pierwszy ekran to **Choose your language / Wybierz język**.
2. Wybierz **Polski** albo **English**.
3. Wybór jest zapamiętywany i można go później zmienić w Ustawieniach. W Androidzie 13 i nowszym może być też widoczny w systemowych ustawieniach języka aplikacji.

### Witamy

Krok **Witamy** wyjaśnia, że pomiary zostają na telefonie, Health Connect i synchronizacja w tle są opcjonalne, a obsługiwany jest tylko Withings Body Smart WBS13. Waga mierzy tylko całe ciało, bez danych segmentalnych rąk, nóg ani tułowia.

### Klucz KL

Krok **Klucz KL** ma trzy opcje:

- **Mam już klucz KL**
- **Pobierz KL na komputerze**
- **Czym jest KL i dlaczego go potrzebuję?**

Jeśli potrzebujesz narzędzia Windows, skorzystaj z instrukcji **Pobierz KL na komputerze** i procedury KL Fetcher opisanej wyżej. Aplikacja Android nigdy nie prosi o hasło Withings i sama nie pobiera KL.

Gdy masz klucz:

1. Wybierz **Mam już klucz KL**.
2. Wklej 32-znakowy klucz do pola **Dokładnie 32 znaki ASCII**.
3. Dotknij **Zapisz i zweryfikuj KL**.
4. Poczekaj na **KL zapisany i zweryfikowany**. Jeśli klucz zostanie odrzucony, sprawdź, czy należy do tej wagi i czy ma dokładnie 32 znaki ASCII.

Aplikacja przechowuje klucz zaszyfrowany przez Android Keystore. Po zapisaniu nie pokazuje sekretu ponownie. Nie wysyłaj klucza nikomu.

### Przygotowanie wagi i test połączenia

Krok **Waga** wyjaśnia dwa etapy: przełączenie wagi na lokalny Bluetooth w oficjalnej aplikacji Withings, a następnie połączenie z Androida. Najpierw wykonaj procedurę etapu A opisaną wyżej.

Następnie:

1. Włącz Bluetooth.
2. Gdy Android zapyta, przyznaj Withings Bridge uprawnienie **Urządzenia w pobliżu**. W Androidzie 10 lub 11 odpowiednie uprawnienie może nazywać się **Lokalizacja**.
3. Wejdź na wagę albo naciśnij jej przycisk, aby ją obudzić.
4. W Withings Bridge dotknij **Wykryj i sprawdź połączenie**.
5. Pozwól aplikacji skanować, połączyć się i odkryć usługi wagi.
6. Jeśli Android pokaże własne okno parowania, postępuj zgodnie z nim. Jeśli poprosi o kod, wpisz 6-cyfrowy kod widoczny na wyświetlaczu wagi, gdy ma to zastosowanie.
7. Po sparowaniu aplikacja połączy się ponownie i sama będzie kontynuować synchronizację.
8. Poczekaj, aż test połączenia zgłosi powodzenie.

Dokładne systemowe okno parowania, zachowanie przy wpisywaniu kodu i czas reakcji nie zostały potwierdzone przez ten projekt na prawdziwej wadze WBS13. Waga może później pokazać komunikat `Setup failed`; projekt społecznościowy opisuje go jako nieszkodliwy, ale wymaga to potwierdzenia na sprzęcie. Jeśli parowanie zostanie odrzucone albo wygaśnie, uruchom wykrywanie ponownie i sprawdź notatki o parowaniu.

Pominięcie tego kroku nie blokuje lokalnej historii ani późniejszego skanowania, ale podsumowanie konfiguracji nie uzna połączenia za sprawdzone.

### Profile lokalne i mapowanie WPP

Waga wysyła numeryczne identyfikatory WPP, a nie nazwy wyświetlane w oficjalnej aplikacji Withings. Withings Bridge nie rozpoznaje osoby na podstawie masy ciała ani innych wartości pomiarów.

Utwórz profile lokalne jawnie:

1. W sekcji profili znajdź **Profile lokalne**.
2. Wpisz nazwę w polu z podpowiedzią **Nowy profil, np. User 1 lub własna nazwa**.
3. Dotknij **Dodaj profil**.
4. Opcjonalnie wpisz **Wzrost do obliczenia BMI (cm, opcjonalnie)** i dotknij **Zapisz wzrost**. Pozostawienie pola pustego oznacza, że BMI nie będzie pokazywane dla tego profilu.
5. Powtórz dla każdej osoby korzystającej z wagi.

Następnie przypisz numeryczne identyfikatory:

1. Znajdź sekcję **Profile WPP** i polecenie **Wybierz profil docelowy dla ID WPP:**.
2. Wybierz właściwy profil lokalny.
3. Jeśli identyfikator jest pokazany jako niemapowany, dotknij przycisku, na przykład **Mapuj ID na [profil]**.
4. Jeśli chcesz zastosować mapowanie do dotychczasowych nieprzypisanych pomiarów, włącz **Zastosuj też do dotychczasowych nieprzypisanych pomiarów** przed zapisaniem.
5. Dotknij **Zapisz / zastosuj mapowanie**.

Nie rozpoznawaj osoby po masie ciała. Nie przypisuj automatycznie niejednoznacznego pomiaru. **GUEST** albo nieznani użytkownicy muszą pozostać nieprzypisani, dopóki nie zidentyfikujesz ich prawidłowo. Jeśli przenosisz ID z jednego profilu do innego, przeczytaj potwierdzenie: kolejne pomiary trafią do nowego profilu, a wcześniej zapisane pomiary i zgody pozostaną bez zmian. Mapowania są lokalne dla tego telefonu.

### Health Connect (opcjonalnie)

Health Connect jest opcjonalny. Możesz używać Withings Bridge do lokalnej historii, profili i trendów bez niego. Jeśli chcesz eksportować dane:

1. Otwórz krok **Health Connect (opcjonalnie)** w kreatorze.
2. Przeczytaj status pokazany przez aplikację.
3. Dotknij **Skonfiguruj Health Connect**.
4. Przyznaj uprawnienia Androida wymagane dla obsługiwanych typów rekordów.
5. Później sprawdź osobną zgodę eksportową profilu w aplikacji. Samo uprawnienie Androida nie zatwierdza automatycznie rekordów profilu.

Health Connect jest lokalnym magazynem na urządzeniu z Androidem. Dodanie innego konta Google do telefonu nie tworzy osobnego magazynu Health Connect dla każdej osoby. Jeśli kilka profili lokalnych eksportuje dane do tego samego telefonu, ich pomiary mogą współistnieć w tym samym lokalnym środowisku Health Connect. Nie włączaj eksportu dla innego członka gospodarstwa bez jego świadomej zgody.

Nie każdy typ pomiaru jest obsługiwany przez Health Connect. Niektóre wartości pozostają tylko lokalnie. Aplikacja i jej dokumentacja opisują obsługiwane typy i ograniczenia; nie zakładaj, że każda wartość z Withings Bridge pojawi się w Samsung Health.

### Automatyczna synchronizacja (opcjonalnie)

Krok **Automatyczna synchronizacja (opcjonalnie)** wyjaśnia, że Android może opóźniać wykrycia Bluetooth, a praca w tle nie jest gwarantowana. Przełącznik to **Włącz automatyczne wykrywanie**. Krok jest opcjonalny i można go zmienić później. Ręczna synchronizacja nadal działa bez niego.

### Praca w tle i ustawienia baterii (opcjonalnie)

Optymalizacja baterii Androida może opóźniać albo wstrzymywać wykrywanie w tle. Krok **Praca w tle (opcjonalnie)** pokazuje bieżący status, przycisk **Otwórz ustawienia baterii** i przycisk **Sprawdź ponownie**. Wyłączenie optymalizacji dla Withings Bridge może zwiększyć szansę na pracę w tle, ale nie gwarantuje synchronizacji.

W Samsung One UI aplikacja może pokazać następującą ścieżkę:

1. Otwórz **Ustawienia**.
2. Otwórz **Bateria**.
3. Otwórz **Limity użycia w tle**.
4. Otwórz **Nigdy nie usypiaj aplikacji** i dodaj Withings Bridge.

Nazwy menu różnią się między wersjami One UI i językami. Ten krok jest opcjonalny i nigdy nie blokuje ręcznej synchronizacji.

### Podsumowanie

Krok **Podsumowanie** pokazuje język, status klucza KL, status połączenia z wagą, status Health Connect, automatyczną synchronizację i stan baterii.

Konfiguracja jest pokazana jako potwierdzona tylko wtedy, gdy klucz KL jest zapisany i zweryfikowany, a połączenie z wagą zostało sprawdzone. Jeśli czegoś brakuje, aplikacja mówi, czego brakuje, i nadal pozwala otworzyć aplikację oraz dokończyć konfigurację później w Ustawieniach i na karcie Waga.

Dotknij **Otwórz aplikację**, gdy będziesz gotowy. Możesz użyć **Pomiń ten krok** dla nieukończonego kroku opcjonalnego albo **Przejdź do podsumowania**, aby przejść od razu do podsumowania.

## Odczytaj pierwszy pomiar

1. Upewnij się, że Bluetooth jest włączony, a Withings Bridge ma wymagane uprawnienie Urządzenia w pobliżu albo Lokalizacja.
2. Wejdź na wagę i pozostań nieruchomo do zakończenia pomiaru.
3. Otwórz Withings Bridge i na karcie Waga użyj przycisku **Synchronizuj teraz**.
4. Poczekaj na zakończenie synchronizacji. Aplikacja odczytuje zapisane pomiary przez Bluetooth i zapisuje je lokalnie.
5. Otwórz Today, Body, History albo Trends, aby zobaczyć wynik.

Jeśli aplikacja nie może odczytać wagi, sprawdź status KL, Bluetooth, uprawnienia i stan parowania, zanim cokolwiek zmienisz. Nie czyść danych aplikacji i nie resetuj wagi jako pierwszej reakcji.

## Health Connect i prywatność

Withings Bridge przechowuje historię pomiarów, nazwy profili, mapowania WPP, wybory eksportu i diagnostykę lokalnie na telefonie. Projekt nie dodaje analityki, zestawów reklamowych, serwera prowadzonego przez dewelopera ani synchronizacji z chmurą. Kopia zapasowa Androida jest wyłączona przez aplikację.

Eksport do Health Connect jest osobny i opcjonalny. Wymaga uprawnień Androida oraz odpowiedniej zgody profilu i zatwierdzenia rekordów. Wyeksportowane dane trafiają do lokalnego środowiska Health Connect na tym urządzeniu z Androidem. Nie jest to osobny magazyn dla każdego konta Google. Przeczytaj informacje o prywatności w aplikacji oraz [notatki o prywatności](PRIVACY.md).

KL Fetcher służy tylko do pobrania klucza KL podczas konfiguracji. Bieżąca lokalna synchronizacja przez Bluetooth nie wymaga, aby KL Fetcher był zainstalowany albo uruchomiony. Logowanie do konta Withings i pobranie KL wymagają internetu; nie zakładaj, że każda część początkowej konfiguracji działa bez internetu.

## Rozwiązywanie problemów i FAQ

### KL Fetcher nie uruchamia się

Sprawdź, czy zbudowałeś lub uzyskałeś właściwy plik EXE z oficjalnego źródła. Ponieważ nie ma obecnie gotowego wydania EXE, brak pliku zwykle oznacza, że budowanie się nie powiodło. Otwórz wynik terminala z `build_exe.bat` i znajdź pierwszy błąd. Nie pobieraj losowego pliku EXE ze strony trzeciej.

### Windows SmartScreen ostrzega o niepodpisanym pliku EXE

Lokalnie zbudowany plik EXE nie jest podpisany, więc ostrzeżenie jest możliwe. Nie wyłączaj SmartScreen ani antywirusa. Sprawdź, czy plik został zbudowany samodzielnie z oficjalnego repozytorium. Jeśli pobrałeś EXE z innego miejsca, usuń go i nie uruchamiaj.

### Nie można znaleźć Pythona albo skryptu budowania

Zainstaluj Python 3.10 lub nowszy z oficjalnej strony Python. Podczas instalacji włącz **Add python.exe to PATH**, jeśli instalator pokaże tę opcję. Po instalacji otwórz nowe okno terminala, wróć do `tools\kl-fetcher` i ponownie kliknij dwukrotnie `build_exe.bat`. Jeśli skrypt nadal nie znajduje Pythona, poproś osobę techniczną o sprawdzenie instalacji Python.

### KL Fetcher odrzuca logowanie

Sprawdź adres e-mail i hasło. Użyj konta Withings, które rzeczywiście ma dostęp do wagi. Jeśli konto używa wyłącznie kodu logowania z e-maila albo weryfikacji dwuetapowej, to narzędzie tego nie obsługuje; ustaw zwykłe hasło Withings, jeśli to możliwe, albo użyj innej zaufanej metody uzyskania KL.

### Konto wymaga kodu z e-maila albo weryfikacji dwuetapowej

Narzędzie nie omija weryfikacji dwuetapowej i nie może ukończyć tej metody logowania. Nie próbuj wyłączać zabezpieczeń konta tylko po to, aby użyć narzędzia. Użyj metody konta i hasła obsługiwanej przez narzędzie albo uzyskaj KL zaufaną metodą.

### W KL Fetcher nie pojawia się żadna waga

Sprawdź, czy logujesz się do właściwego konta Withings i czy to konto ma dostęp do Body Smart WBS13. Sprawdź, czy waga to model Body Smart o identyfikatorze 16 i czy Withings zwraca prawidłowy KL. Współdzielone konto członka rodziny może nie mieć takiego samego dostępu do wagi jak konto właściciela. Jeśli konto nie ma obsługiwanej wagi, narzędzie zgłasza, że jej nie znaleziono.

### Na liście pojawia się niewłaściwa waga

Nie wybieraj wagi według pozycji na liście. Porównaj nazwę, identyfikator urządzenia i zamaskowany adres MAC z wagą, którą rzeczywiście posiadasz. Wybierz tylko wagę, której zamierzasz używać.

### Nie wiem, który identyfikator urządzenia jest właściwy

Użyj jednocześnie nazwy wagi i zamaskowanego adresu MAC. Jeśli nadal nie potrafisz jej zidentyfikować, sprawdź informacje o wadze w oficjalnej aplikacji Withings albo zapytaj osobę, która konfigurowała wagę. Nie zgaduj między podobnymi wagami.

### Klucz KL jest nieprawidłowy albo nie przechodzi walidacji

Aplikacja Android wymaga dokładnie 32 znaków ASCII. Sprawdź, czy nie brakuje znaku, czy nie ma dodatkowej spacji albo znaku z innego alfabetu. Użyj ponownie **Show KL key** i **Copy KL to clipboard** w KL Fetcher, zamiast wpisywać klucz z pamięci. Jeśli klucz nadal jest odrzucany, sprawdź, czy należy do wybranej wagi.

### Nie mogę bezpiecznie uzyskać KL

Zatrzymaj konfigurację przed wpisaniem klucza. Nie używaj KL opublikowanego publicznie, klucza od nieznanej osoby ani obejścia, które wyłącza zabezpieczenia konta. Bez prawidłowego KL aplikacja nie może uwierzytelnić się w wadze i nie ma legalnego sposobu obejścia tego wymagania. Rozwiąż dostęp do konta z Withings, użyj innej zaufanej metody albo skontaktuj się z projektem bez sekretów i zapytaj, czy istnieje inna udokumentowana metoda. Nie kontynuuj z niezweryfikowanym kluczem.

### Aplikacja Android nie wykrywa wagi

Sprawdź, czy Bluetooth jest włączony, czy Withings Bridge ma uprawnienie **Urządzenia w pobliżu**, a w Androidzie 10 lub 11 odpowiednie uprawnienie Lokalizacja. Obudź wagę, wchodząc na nią albo naciskając jej przycisk, trzymaj telefon blisko i uruchom wykrywanie ponownie. Sprawdź, czy waga została przełączona na lokalny Bluetooth zgodnie z opisem powyżej. Nie resetuj wagi.

### Android nie pokazuje okna parowania

Okno zależy od zachowania wagi i Androida. Aplikacja prosi o parowanie tylko wtedy, gdy waga tego wymaga. Jeśli okno się nie pojawia, waga może akceptować połączenie bez niego albo może wymagać obudzenia i ponownego wykrycia. Dokładne zachowanie WBS13 wymaga potwierdzenia na sprzęcie; nie zakładaj, że okno musi się zawsze pojawić.

### Parowanie się nie udaje albo wygasa

Przybliż telefon do wagi, obudź wagę i uruchom wykrywanie ponownie. Jeśli Android ma stare powiązanie Bluetooth z wagą, usunięcie tego starego powiązania w ustawieniach Bluetooth i ponowna próba jest prawdopodobnym rozwiązaniem, ale wymaga potwierdzenia na sprzęcie. Nie resetuj wagi jako rutynowego kroku.

### Waga zapisuje pomiar jako GUEST

Najpierw popraw przypisanie użytkownika w oficjalnej aplikacji Withings. Sprawdź, czy właściwe konto Withings ma dostęp i czy osoba jest wybrana albo rozpoznana przez wagę. Gość albo niejednoznaczny pomiar pozostaje nieprzypisany w Withings Bridge, dopóki nie wskażesz go jawnie. Nie zgaduj na podstawie masy ciała.

### Pomiar jest przypisany do niewłaściwego profilu lokalnego

Otwórz szczegóły pomiaru i sprawdź przypisanie profilu oraz źródło WPP. Przenieś mapowanie dopiero po przeczytaniu potwierdzenia i zrozumieniu, że kolejne pomiary będą zgodne z nowym mapowaniem. Wcześniej zapisane pomiary i ich zgody nie są przepisywane przez przeniesienie mapowania. Jeśli identyfikator jest niejednoznaczny, pozostaw go nieprzypisany, dopóki nie zidentyfikujesz go bezpiecznie.

### Health Connect jest niedostępny albo nie pokazuje wartości

Health Connect może nie być zainstalowany albo dostępny na telefonie. Aplikacja może pokazać status niedostępności i skierować do Google Play. Eksport do Health Connect wymaga też uprawnień, zgody profilu i kwalifikowania się rekordów. Nie każdy typ pomiaru jest obsługiwany. Nie zakładaj, że brak wartości w Samsung Health oznacza brak lokalnej historii w Withings Bridge.

### Automatyczna synchronizacja w tle się opóźnia

Android i producent telefonu mogą opóźniać albo zatrzymywać pracę w tle. Sprawdź ograniczenia baterii i opcjonalne ustawienia pracy w tle opisane powyżej. Pamiętaj, że synchronizacja w tle nie jest gwarantowana. Ręczna synchronizacja pozostaje dostępna. Nie odinstalowuj aplikacji i nie czyść jej danych, aby rozwiązać problem.

### Potrzebuję pomocy

Możesz bezpiecznie podać wersję aplikacji, wersję Androida, model telefonu i odpowiednio zredagowaną diagnostykę. Nigdy nie wysyłaj KL, haseł Withings, pomiarów zdrowotnych, pełnych adresów Bluetooth, plików bazy danych ani zrzutów ekranu zawierających dane osobowe. Przed udostępnieniem przejrzyj diagnostykę i usuń wszystko, czego nie chcesz ujawniać.

## Status weryfikacji na sprzęcie

Okno parowania WBS13, wpisywanie 6-cyfrowego kodu, rzeczywiste logowanie w KL Fetcher i budowanie pliku EXE na Windows nie zostały potwierdzone na prawdziwym sprzęcie przez tę zmianę dokumentacji. Notatki o parowaniu oznaczają te elementy jako wymagające weryfikacji na sprzęcie. Jeśli krok wygląda inaczej na Twoim telefonie lub wadze, nie wymyślaj obejścia; sprawdź dokumentację repozytorium i zgłoś różnicę bez sekretów ani danych zdrowotnych.

# Withings Bridge

**Lokalna synchronizacja zgodnych wag Withings przez BLE na Androidzie.**

Created by Mateusz “aliense44”<br>
Niezależny projekt open source do lokalnej synchronizacji zgodnych wag Withings z Androidem i Health Connect.

![Logo Withings Bridge](GRAFIKA/LOGO.png)

Withings Bridge odczytuje zapisane pomiary przez Bluetooth Low Energy, przechowuje historię lokalnie i może eksportować zatwierdzone przez użytkownika rekordy do Health Connect. Synchronizacja nie używa chmury Withings.

> To niezależny projekt, nieoficjalny produkt Withings; firma go nie sponsoruje, nie zatwierdza ani nie wspiera. Nazwa „Withings” służy wyłącznie do wskazania zgodnego sprzętu. Logo aplikacji należy do Withings Bridge.

## Status obsługi urządzeń

| Model | Status |
| --- | --- |
| Withings Body Smart (WBS13) | Jedyny obsługiwany model. Ręczne uwierzytelnienie BLE/WPP i pobieranie pomiarów zgłoszono jako działające na fizycznym Androidzie w wersji 1.0.4. Wersje 2.0.1, 2.1.0 i 2.2.0 nie były ponownie sprawdzane na fizycznej wadze. |
| Pozostałe wagi Withings | Brak potwierdzonej obsługi; nie zakładaj zgodności |
| Modele Bluetooth Classic | Niezaimplementowane |

## Funkcje

- Lokalna detekcja BLE, uwierzytelnianie WPP i odczyt rekordów WBS13.
- Historia Room z deduplikacją i jawnym mapowaniem numerycznych profili WPP.
- Profile tworzone przez użytkownika; goście i niejednoznaczne pomiary nie są przypisywane na podstawie masy ciała.
- Ręczna synchronizacja i automatyczna detekcja BLE w tle z przekazaniem pracy do WorkManagera.
- Opcjonalny eksport Health Connect z osobną zgodą użytkownika.
- KL szyfrowany AES-GCM z nieeksportowalnym kluczem Android Keystore.
- Diagnostyka bez KL, poświadczeń, surowych reklam BLE i danych konta.
- Ciemny interfejs z pięcioma zakładkami: Dziś, Ciało, Historia, Trendy i Waga. Historia ma filtry i ekran szczegółów, który odróżnia wartości z wagi od obliczonych. Profile i ustawienia są ekranami dodatkowymi.
- Ekran Ciało pokazuje wyłącznie wartości całego ciała (tłuszcz, masa beztłuszczowa, woda, kości). WBS13 nie podaje danych segmentalnych, więc nie są one pokazywane ani sugerowane.
- Pełny interfejs po polsku i angielsku. Język wybierasz na pierwszym ekranie; jest zapamiętywany i można go zmienić w Ustawieniach lub w systemowych ustawieniach języka aplikacji (Android 13+).
- Dziewięciostopniowy kreator pierwszego uruchomienia: język, powitanie, klucz KL, przygotowanie i parowanie wagi, profile, Health Connect, automatyczna synchronizacja, praca w tle i podsumowanie.
- Typowany stan synchronizacji współdzielony przez synchronizację ręczną i w tle; naraz tylko jedna sesja może używać radia.

## Wymagania i konfiguracja

Android 10 (API 29) lub nowszy, JDK 17 i Android SDK 36 do budowania. Android 10–11 wymaga uprawnienia lokalizacji do skanowania BLE, a Android 12+ systemowego uprawnienia „Urządzenia w pobliżu”. Bluetooth musi być włączony. Health Connect jest opcjonalny; brak jego zgód nie blokuje lokalnego odczytu ani historii.

Edycja Open Source używa osobnego identyfikatora aplikacji (`pl.local.withingsbridge.opensource`), więc może być zainstalowana obok wcześniejszej Withings Bridge. Nie importuje danych ani KL z innej instalacji; skonfiguruj ją jako nową aplikację.

Po instalacji nadaj uprawnienie BLE, włącz Bluetooth, zapisz KL uzyskany dla własnej wagi i wykonaj ręczną synchronizację. Następnie utwórz profil oraz jawnie przypisz do niego jednoznaczne ID WPP. Automatyczny eksport do Health Connect wymaga osobnych uprawnień, zgody profilu i zgody na eksport.

Oficjalny przepływ OAuth Withings udostępnia chmurowe dane zdrowotne, ale nie dokumentuje pobierania lokalnego sekretu KL. Aplikacja nie prosi o hasło Withings i sama nigdy nie pobiera KL. Szczegóły: [prywatność i KL](docs/PRIVACY.md).

Opcjonalnie: [Withings Bridge KL Fetcher](tools/kl-fetcher/README.md) to małe narzędzie dla Windows/Pythona, które odczytuje KL Twojej wagi WBS13 z Twojego konta Withings. Korzysta z nieoficjalnych, nieudokumentowanych usług Withings, które mogą przestać działać w dowolnym momencie; nie zaloguje się na konta wymagające kodu z e-maila lub weryfikacji dwuetapowej; nie zapisuje na dysku hasła, sesji ani KL. Aplikacja Android nie ma logowania do Withings.

### Przygotowanie i parowanie wagi

Zobacz [docs/WBS13_PAIRING.md](docs/WBS13_PAIRING.md) (po angielsku): audyt kodu i dwa etapy. A: przełącz wagę na lokalny Bluetooth w aplikacji Withings (konfiguracja Wi-Fi, przytrzymanie przycisku ok. 3 sekundy, Inne opcje, Nie mam Wi-Fi). B: parowanie z Androidem; aplikacja rozpoczyna parowanie, gdy waga go wymaga, a Android pokazuje okno systemowe. Zachowanie okna i kodu nie zostało sprawdzone na prawdziwej wadze.

### Praca w tle

Optymalizacja baterii Androida może opóźniać lub wstrzymywać wykrywanie w tle. Kreator i Ustawienia pokazują stan i otwierają systemowe ustawienia baterii; w Samsung One UI: Ustawienia, Bateria, Limity użycia w tle, Nigdy nie usypiaj aplikacji. Aplikacja nie żąda zwolnienia specjalnym uprawnieniem i nie gwarantuje pracy w tle, która zależy od Androida i producenta telefonu. Zobacz [docs/SETUP.md](docs/SETUP.md).

## Budowanie

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
```

Testy instrumentacyjne wymagają urządzenia lub emulatora:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Release nie jest podpisany kluczem do dystrybucji. Podpisuj go prywatnym kluczem przechowywanym poza repozytorium.

### Status weryfikacji wersji 2.2.0

W środowisku, w którym przygotowano 2.2.0 (Linux, JDK 17, Android SDK 36, bez telefonu, emulatora i wagi), polecenia Gradle `clean :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug` zakończyły się powodzeniem (163 testy jednostkowe, 0 błędów, 0 błędów Lint). Testy jednostkowe KL Fetchera (Python, atrapy odpowiedzi) również przechodzą.

| Sprawdzenie | Status |
| --- | --- |
| Testy jednostkowe (Android) | Zaliczone w opisanym środowisku. |
| Build debug i release | Debug i niepodpisany release zbudowane w opisanym środowisku. |
| Testy instrumentacyjne | Nie uruchomiono: brak urządzenia lub emulatora. |
| Fizyczna waga WBS13 | Zgłoszone jako działające tylko w 1.0.4; nie sprawdzano ponownie. |
| Okno parowania i kod z wagi | Niesprawdzone na sprzęcie (docs/WBS13_PAIRING.md). |
| Synchronizacja w tle | Zgłoszona w 1.0.4; nie sprawdzano ponownie. |
| Eksport Health Connect | Zgłoszony w 1.0.4; nie sprawdzano ponownie. |
| KL Fetcher: logowanie na żywo i EXE | Niesprawdzone: logika jest testowana wyłącznie na atrapach; EXE nie zbudowano na Windows. |
| Inne modele wag | Brak potwierdzonej obsługi. |

## Znane ograniczenia

- Obsługiwany jest wyłącznie Withings Body Smart WBS13. Waga mierzy całe ciało; nie ma danych segmentalnych (ręce, nogi, tułów) i żadne nie są pokazywane.
- Instrukcja parowania pochodzi z projektu społeczności [withings-local](https://github.com/pierosavi/withings-local) i jest oznaczona jako niezweryfikowana na sprzęcie przez tę aplikację.
- Pobieranie KL narzędziem dla Windows jest nieoficjalne i może przestać działać; konta wymagające kodu z e-maila lub weryfikacji dwuetapowej nie są obsługiwane.
- Procent tłuszczu i masa beztłuszczowa wyliczone przez aplikację są widoczne jako obliczone, ale nie są eksportowane do Health Connect. Eksportowane są tylko wartości zgłoszone przez wagę.
- Komunikaty statusu są zapisywane w języku aktywnym w chwili ich powstania; po zmianie języka wiersz statusu jest resetowany.
- Tabela profili nadal używa nazwy jako klucza; migrację odłożono, bo nie da się jej zweryfikować bez urządzenia.
- Dostarczanie zdarzeń BLE w tle zależy od producenta telefonu.

### Zrzuty ekranu

Zrzuty zostaną dodane po przygotowaniu ich z fikcyjnymi, wyraźnie oznaczonymi pomiarami demonstracyjnymi. Repozytorium nie zawiera rzeczywistych pomiarów użytkownika.

## Prywatność i dokumentacja

Dane pomiarowe, profile, mapowania i zgody pozostają lokalnie. Backup Androida jest wyłączony. Aplikacja nie dodaje telemetrii. Zobacz [architekturę](docs/ARCHITECTURE.md), [audyt zależności](docs/DEPENDENCIES.md), [bezpieczeństwo](SECURITY.md) oraz [wkład w projekt](CONTRIBUTING.md).

## Licencja

Kod aplikacji Withings Bridge jest udostępniony na licencji [MIT](LICENSE). Biblioteki i projekty referencyjne zachowują własne licencje. Licencja nie przyznaje praw do znaków towarowych, firmware’u ani usług Withings.

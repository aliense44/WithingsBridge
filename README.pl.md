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
| Withings Body Smart (WBS13) | Ręczne uwierzytelnienie BLE/WPP i pobieranie pomiarów zgłoszono jako działające na fizycznym Androidzie w wersji 1.0.4. Wersja 2.0.1 nie była ponownie sprawdzana na fizycznej wadze podczas przygotowania tego wydania. |
| Pozostałe wagi Withings | Niezweryfikowane; nie należy zakładać zgodności |
| Modele Bluetooth Classic | Niezaimplementowane |

## Funkcje

- Lokalna detekcja BLE, uwierzytelnianie WPP i odczyt rekordów WBS13.
- Historia Room z deduplikacją i jawnym mapowaniem numerycznych profili WPP.
- Profile tworzone przez użytkownika; goście i niejednoznaczne pomiary nie są przypisywane na podstawie masy ciała.
- Ręczna synchronizacja i automatyczna detekcja BLE w tle z przekazaniem pracy do WorkManagera.
- Opcjonalny eksport Health Connect z osobną zgodą użytkownika.
- KL szyfrowany AES-GCM z nieeksportowalnym kluczem Android Keystore.
- Diagnostyka bez KL, poświadczeń, surowych reklam BLE i danych konta.
- Ciemny interfejs: Start, Pomiary, Analiza, Profile i Więcej.

## Wymagania i konfiguracja

Android 10 (API 29) lub nowszy, JDK 17 i Android SDK 36 do budowania. Android 10–11 wymaga uprawnienia lokalizacji do skanowania BLE, a Android 12+ systemowego uprawnienia „Urządzenia w pobliżu”. Bluetooth musi być włączony. Health Connect jest opcjonalny; brak jego zgód nie blokuje lokalnego odczytu ani historii.

Edycja Open Source używa osobnego identyfikatora aplikacji (`pl.local.withingsbridge.opensource`), więc może być zainstalowana obok wcześniejszej Withings Bridge. Nie importuje danych ani KL z innej instalacji; skonfiguruj ją jako nową aplikację.

Po instalacji nadaj uprawnienie BLE, włącz Bluetooth, zapisz KL uzyskany dla własnej wagi i wykonaj ręczną synchronizację. Następnie utwórz profil oraz jawnie przypisz do niego jednoznaczne ID WPP. Automatyczny eksport do Health Connect wymaga osobnych uprawnień, zgody profilu i zgody na eksport.

Oficjalny przepływ OAuth Withings udostępnia chmurowe dane zdrowotne, ale nie dokumentuje pobierania lokalnego sekretu KL. Aplikacja nie prosi o hasło Withings i nie deklaruje automatycznego pobrania KL. Szczegóły: [prywatność i KL](docs/PRIVACY.md).

## Budowanie

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Testy instrumentacyjne wymagają urządzenia lub emulatora:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Release nie jest podpisany kluczem do dystrybucji. Podpisuj go prywatnym kluczem przechowywanym poza repozytorium.

### Zapisany status weryfikacji wersji 2.0.1

Poniższe wyniki pochodzą z ostatniej odnotowanej walidacji kopii roboczej. Nie uruchamiano ich ponownie podczas przygotowania publicznej kopii.

| Sprawdzenie | Zapisany wynik i zakres |
| --- | --- |
| Testy jednostkowe | 83 zaliczone; nie obejmuje to testów instrumentacyjnych. |
| Build debug | `assembleDebug` zakończył się powodzeniem. |
| Build release | `assembleRelease` zakończył się powodzeniem i utworzył niepodpisany APK. |
| Testy instrumentacyjne | `compileDebugAndroidTestKotlin` zakończył się powodzeniem; nie uruchomiono testów na podłączonym urządzeniu. |
| Ręczna synchronizacja WBS13 BLE/WPP | Wcześniej zgłoszona jako działająca na Androidzie w wersji 1.0.4; niezweryfikowana ponownie w 2.0.1. |
| Synchronizacja BLE w tle | Wcześniej zgłoszona jako działająca w wersji 1.0.4; niezweryfikowana ponownie w 2.0.1. Dostarczanie zdarzeń w tle zależy od producenta telefonu i ustawień oszczędzania energii. |
| Eksport Health Connect | Wcześniej zgłoszony jako działający w wersji 1.0.4; niezweryfikowany ponownie w 2.0.1. |

### Zrzuty ekranu

Zrzuty zostaną dodane po przygotowaniu ich z fikcyjnymi, wyraźnie oznaczonymi pomiarami demonstracyjnymi. Repozytorium nie zawiera rzeczywistych pomiarów użytkownika.

## Prywatność i dokumentacja

Dane pomiarowe, profile, mapowania i zgody pozostają lokalnie. Backup Androida jest wyłączony. Aplikacja nie dodaje telemetrii. Zobacz [architekturę](docs/ARCHITECTURE.md), [audyt zależności](docs/DEPENDENCIES.md), [bezpieczeństwo](SECURITY.md) oraz [wkład w projekt](CONTRIBUTING.md).

## Licencja

Kod aplikacji Withings Bridge jest udostępniony na licencji [MIT](LICENSE). Biblioteki i projekty referencyjne zachowują własne licencje. Licencja nie przyznaje praw do znaków towarowych, firmware’u ani usług Withings.

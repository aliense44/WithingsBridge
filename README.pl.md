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
- Ciemny interfejs z czterema zakładkami: Dziś, Ciało, Trendy i Waga. Historia pomiarów, profile i ustawienia są ekranami dodatkowymi.
- Ekran Ciało pokazuje wyłącznie wartości całego ciała (tłuszcz, masa beztłuszczowa, woda, kości). WBS13 nie podaje danych segmentalnych, więc nie są one pokazywane ani sugerowane.
- Typowany stan synchronizacji współdzielony przez synchronizację ręczną i w tle; naraz tylko jedna sesja może używać radia.

## Wymagania i konfiguracja

Android 10 (API 29) lub nowszy, JDK 17 i Android SDK 36 do budowania. Android 10–11 wymaga uprawnienia lokalizacji do skanowania BLE, a Android 12+ systemowego uprawnienia „Urządzenia w pobliżu”. Bluetooth musi być włączony. Health Connect jest opcjonalny; brak jego zgód nie blokuje lokalnego odczytu ani historii.

Edycja Open Source używa osobnego identyfikatora aplikacji (`pl.local.withingsbridge.opensource`), więc może być zainstalowana obok wcześniejszej Withings Bridge. Nie importuje danych ani KL z innej instalacji; skonfiguruj ją jako nową aplikację.

Po instalacji nadaj uprawnienie BLE, włącz Bluetooth, zapisz KL uzyskany dla własnej wagi i wykonaj ręczną synchronizację. Następnie utwórz profil oraz jawnie przypisz do niego jednoznaczne ID WPP. Automatyczny eksport do Health Connect wymaga osobnych uprawnień, zgody profilu i zgody na eksport.

Oficjalny przepływ OAuth Withings udostępnia chmurowe dane zdrowotne, ale nie dokumentuje pobierania lokalnego sekretu KL. Aplikacja nie prosi o hasło Withings i nie deklaruje automatycznego pobrania KL. Szczegóły: [prywatność i KL](docs/PRIVACY.md).

## Budowanie

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
```

Testy instrumentacyjne wymagają urządzenia lub emulatora:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Release nie jest podpisany kluczem do dystrybucji. Podpisuj go prywatnym kluczem przechowywanym poza repozytorium.

### Status weryfikacji wersji 2.1.0

Wersja 2.1.0 powstała bez dostępu do kompilatora, emulatora ani wagi. **Nic w 2.1.0 nie zostało skompilowane, przetestowane jednostkowo ani instrumentacyjnie, ani uruchomione na sprzęcie.** Nie zakładaj, że projekt się buduje, dopóki nie uruchomisz powyższych poleceń. Szczegóły: [docs/AUDIT_2_1_MAPPING.md](docs/AUDIT_2_1_MAPPING.md).

| Sprawdzenie | Status |
| --- | --- |
| Testy jednostkowe | Nie uruchomiono dla 2.1.0; dodane testy istnieją jako kod. |
| Build debug i release | Nie uruchomiono dla 2.1.0. |
| Testy instrumentacyjne | Nie uruchomiono. Schematy Room powstaną przy pierwszym buildzie. |
| Fizyczna waga WBS13 | Zgłoszone jako działające tylko w 1.0.4; nie sprawdzano ponownie. |
| Synchronizacja w tle | Zgłoszona w 1.0.4; nie sprawdzano ponownie. |
| Eksport Health Connect | Zgłoszony w 1.0.4; nie sprawdzano ponownie. |
| Inne modele wag | Niezweryfikowane; brak deklaracji zgodności. |

## Znane ograniczenia

- Przeprojektowane ekrany mają zasoby tekstowe po polsku i angielsku; starsze ekrany (ustawienia, okna historii, mapowanie profili, część kreatora) nadal mają tekst tylko po polsku.
- Instrukcja parowania pochodzi z projektu społeczności [withings-local](https://github.com/pierosavi/withings-local) i jest oznaczona jako niezweryfikowana na sprzęcie przez tę aplikację.
- Procent tłuszczu i masa beztłuszczowa wyliczone przez aplikację (gdy waga ich nie przesyła) są widoczne w aplikacji jako obliczone, ale nie są eksportowane do Health Connect. Eksportowane są tylko wartości zgłoszone przez wagę.
- Tabela profili nadal używa nazwy jako klucza; migrację na identyfikator zastępczy odłożono, bo nie da się jej zweryfikować bez builda.
- Dostarczanie zdarzeń BLE w tle zależy od producenta telefonu.

### Zrzuty ekranu

Zrzuty zostaną dodane po przygotowaniu ich z fikcyjnymi, wyraźnie oznaczonymi pomiarami demonstracyjnymi. Repozytorium nie zawiera rzeczywistych pomiarów użytkownika.

## Prywatność i dokumentacja

Dane pomiarowe, profile, mapowania i zgody pozostają lokalnie. Backup Androida jest wyłączony. Aplikacja nie dodaje telemetrii. Zobacz [architekturę](docs/ARCHITECTURE.md), [audyt zależności](docs/DEPENDENCIES.md), [bezpieczeństwo](SECURITY.md) oraz [wkład w projekt](CONTRIBUTING.md).

## Licencja

Kod aplikacji Withings Bridge jest udostępniony na licencji [MIT](LICENSE). Biblioteki i projekty referencyjne zachowują własne licencje. Licencja nie przyznaje praw do znaków towarowych, firmware’u ani usług Withings.

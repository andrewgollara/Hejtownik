# Hejtownik

Natywny, nieoficjalny klient [hejto.pl](https://www.hejto.pl) na telefon.
Android w Jetpack Compose, iOS w SwiftUI, a pod spodem wspólny rdzeń w Kotlin Multiplatform.

Nie ma żadnego związku z serwisem hejto.pl. Jest tu z miłości do plusów i z nienawiści do wolnych stron.

## Pobierz

Gotowy plik APK na Androida jest w zakładce **Releases**:
https://github.com/andrewgollara/Hejtownik/releases/latest

Pobierz `Hejtownik-vX.Y.Z.apk` na telefon, otwórz i zezwól na instalację z tego źródła.
Plik jest budowany automatycznie przez GitHub Actions z kodu w tym repozytorium.
To wersja podpisana kluczem debug, więc nowszej wersji nie zainstalujesz na starą bez odinstalowania.

### iPhone

W tym samym release jest plik `Hejtownik-vX.Y.Z-ios-unsigned.ipa`. Jest **niepodpisany**, bo nie ma App Store ani TestFlight,
więc instalujesz go przepodpisując własnym Apple ID przez [AltStore](https://altstore.io) albo
[Sideloadly](https://sideloadly.io): otwórz plik w jednym z nich i wskaż iPhone'a.

- Wymagany jest iOS 26.0 lub nowszy.
- Z darmowym Apple ID aplikacja działa 7 dni i trzeba ją przepodpisać ponownie (AltStore robi to sam, gdy komputer jest w tej samej sieci).
- Wersja na iPhone'a jest dużo uboższa niż na Androida: ma feed, wpisy, komentarze, powiadomienia, profile i wyszukiwanie, ale nie ma jeszcze ustawień, społeczności, edytora z formatowaniem ani ankiet.
- Nie była uruchamiana na prawdziwym iPhonie, tylko zbudowana i przetestowana w CI. Jeśli coś nie działa, daj znać.

## Zrzuty ekranu

<p>
  <img src="docs/screenshots/login.jpg" width="200" alt="Logowanie">
  <img src="docs/screenshots/drawer.jpg" width="200" alt="Menu boczne">
  <img src="docs/screenshots/profile.jpg" width="200" alt="Profil">
  <img src="docs/screenshots/settings-dark.jpg" width="200" alt="Ustawienia, ciemny motyw">
</p>

Dane na zrzutach są testowe.

## Co jest w środku

- `core/` – wspólna logika: API, logowanie, modele, cache
- `android/` – aplikacja na Androida
- `ios/` – aplikacja na iOS (projekt generowany przez XcodeGen z `ios/project.yml`)
- `spec/` – specyfikacja OpenAPI, z której się uczyłem, jak to wszystko gada
- `docs/lore/` – księga wiedzy zaszyta w aplikacji, tylko dla ciekawskich

## Jak to zbudować

Potrzebujesz JDK 21 i Android SDK.

```
./gradlew :android:app:assembleDebug
```

iOS: zainstaluj XcodeGen, wejdź do `ios/`, wpisz `xcodegen`, otwórz wygenerowany projekt w Xcode.

Jeśli coś się nie buduje, to znaczy, że masz zły JDK. Zawsze masz zły JDK.

Na iOS też masz zły JDK. Poza tym iOS to jakieś podkarpackie wymysły: wszystko po swojemu, nic się nie zgadza, a i tak trzeba mieć do tego Maca.

## Licencja

Zobacz `LICENSE`. Skrót: wrzuć mnie na hejto ze zdjęciem kota i kod jest twój.

## FAQ

**Czy to działa?**
Na moim telefonie działało. Na twoim jest to teoria.

**Czy mogę to wrzucić do sklepu?**
Możesz. Wcześniej wymyśl własną nazwę, ikonę i kota.

**Dlaczego ikona to astronauta?**
Bo każdy klient hejto potrzebuje kasku na to, co czeka w komentarzach.

**Czy ktoś to sprawdził?**
Testy przechodzą. Co to oznacza, każdy testuje po swojemu.

**Czy to jest produkt oficjalny?**
Nie. Hejto o niczym nie wie i niech tak zostanie.

Terminator but with love

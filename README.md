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

Aplikacji nie ma w App Store ani w TestFlight, więc instalujesz ją przez [AltStore](https://altstore.io) albo [SideStore](https://sidestore.io), które podpisują ją Twoim darmowym Apple ID.
Źródło aplikacji (lista wersji budowana przy każdym wydaniu) ma stały adres:

```
https://github.com/andrewgollara/Hejtownik/releases/latest/download/altstore.json
```

1. Zainstaluj AltStore albo SideStore według ich instrukcji.
2. Na iPhonie dotknij tego linku, aby dodać źródło jednym dotknięciem: `altstore://source?url=https://github.com/andrewgollara/Hejtownik/releases/latest/download/altstore.json`. Albo w aplikacji wybierz Sources, plus i wklej adres podany wyżej.
3. Otwórz Hejtownik w tym źródle i dotknij przycisku instalacji.

Plik `Hejtownik-vX.Y.Z-ios-unsigned.ipa` z tego samego wydania możesz też przepodpisać ręcznie, na przykład przez [Sideloadly](https://sideloadly.io).

- Wymagany jest iOS 26.0 lub nowszy.
- Z darmowym Apple ID aplikacja działa 7 dni i trzeba ją odnowić (AltStore i SideStore robią to same, gdy telefon jest w tej samej sieci co komputer albo serwer odnawiania). Darmowe Apple ID pozwala na najwyżej trzy aplikacje naraz.
- Wersja na iPhone'a jest dużo uboższa niż na Androida: ma feed, wpisy, komentarze, powiadomienia, profile i wyszukiwanie, ale nie ma jeszcze ustawień, społeczności, edytora z formatowaniem ani ankiet.
- Nie była uruchamiana na prawdziwym iPhonie, tylko zbudowana i przetestowana w CI. Źródło AltStore też nie było próbowane na prawdziwym urządzeniu. Jeśli coś nie działa, daj znać.

## Zrzuty ekranu

Wszystkie ekrany pokazują wymyślone dane przykładowe, nie prawdziwe konta ani wpisy. Jasny i ciemny motyw.

<table>
  <tr>
    <td><img src="docs/screenshots/feed-light.png" alt="Lista wpisów, motyw jasny" width="190"></td>
    <td><img src="docs/screenshots/feed-dark.png" alt="Lista wpisów, motyw ciemny" width="190"></td>
    <td><img src="docs/screenshots/post-light.png" alt="Wpis, motyw jasny" width="190"></td>
    <td><img src="docs/screenshots/comments-dark.png" alt="Wątek komentarzy, motyw ciemny" width="190"></td>
    <td><img src="docs/screenshots/quests-light.png" alt="Wyzwania, aktywne wyzwanie" width="190"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/quests-dark.png" alt="Wyzwania, motyw ciemny" width="190"></td>
    <td><img src="docs/screenshots/tinder-light.png" alt="Hejto Tinder, motyw jasny" width="190"></td>
    <td><img src="docs/screenshots/tinder-dark.png" alt="Hejto Tinder, motyw ciemny" width="190"></td>
    <td><img src="docs/screenshots/appearance-light.png" alt="Ustawienia wyglądu, motyw jasny" width="190"></td>
    <td><img src="docs/screenshots/appearance-dark.png" alt="Ustawienia wyglądu, motyw ciemny" width="190"></td>
  </tr>
</table>

Do tego logowanie, menu boczne i profil:

<p>
  <img src="docs/screenshots/login.jpg" width="200" alt="Logowanie">
  <img src="docs/screenshots/drawer.jpg" width="200" alt="Menu boczne">
  <img src="docs/screenshots/profile.jpg" width="200" alt="Profil">
</p>

## Co jest w środku

- `core/` – wspólna logika: API, logowanie, modele, cache
- `android/` – aplikacja na Androida
- `ios/` – aplikacja na iOS (projekt generowany przez XcodeGen z `ios/project.yml`)
- `spec/` – specyfikacja OpenAPI, z której się uczyłem, jak to wszystko gada
- `docs/lore/` – księga wiedzy zaszyta w aplikacji, tylko dla ciekawskich

## Jak to zbudować

Potrzebujesz JDK 21 i Android SDK.

```
./gradlew :android:app:assembleGithubDebug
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

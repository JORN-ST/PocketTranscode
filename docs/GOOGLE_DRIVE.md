# Dysk Google w PocketTranscode 0.6

Po zakończeniu konwersji przewiń ekran pod podgląd filmu. Pozostawienie wyniku na telefonie nie wymaga logowania.

- **Otwórz w Dysku Google** przekazuje wynik do zainstalowanej aplikacji Dysk z prawem do odczytu tego filmu. Wybierz konto, folder i potwierdź zapis.
- **Zapisz kopię** otwiera systemowy selektor dokumentów. Wybierz Dysk, jeżeli jest dostępny, albo inne miejsce zapisu. Ukończenie kopiowania do dostawcy nie potwierdza jeszcze synchronizacji z chmurą.
- **Konto Google** oferuje logowanie w samej aplikacji tylko po skonfigurowaniu klienta OAuth. Bez tej konfiguracji użyj poprzednich dwóch opcji.

## Konfiguracja dla dewelopera

1. W projekcie Google Cloud włącz Google Drive API. Skonfiguruj Google Auth Platform, nazwę aplikacji, adres pomocy, grupę odbiorców i użytkowników testowych.
2. Utwórz klienta Android dla pakietu dev.jorn.pocket i odcisku SHA-1 certyfikatu podpisującego daną kompilację. Odczytaj go przez `apksigner verify --print-certs plik.apk`. Kompilacje CI i lokalne mogą mieć inne klucze.
3. W tym samym projekcie utwórz klienta typu Web. Ustaw publiczny identyfikator w zmiennej środowiskowej GOOGLE_WEB_CLIENT_ID lub jako właściwość Gradle googleWebClientId. Nie dodawaj sekretu klienta do aplikacji ani repozytorium.
4. Przebuduj APK. Wybierz Konto Google i zaloguj się. Zmiana konta wymaga ponownego wyboru tożsamości. PocketTranscode zapamiętuje wybrany e-mail lokalnie. To wybór konta na urządzeniu, bez sesji na własnym serwerze.
5. Przy pierwszym bezpośrednim eksporcie zaakceptuj zakres drive.file. Aplikacja tworzy nowy plik w katalogu głównym Mojego dysku. Wysyła fragmenty po 1 MiB i weryfikuje identyfikator oraz rozmiar z odpowiedzi Drive. Po przerwaniu ponów ręcznie. Aplikacja nie przechowuje sesji wysyłania po restarcie.
6. Wylogowanie usuwa lokalny wybór konta. Odłącz Dysk dodatkowo cofa zgodę. Żadna z tych operacji nie usuwa już przesłanych filmów.

## Weryfikacja

Testy JVM obejmują kopiowanie i kontrolę adresu docelowego. Bez projektu OAuth nie można zweryfikować logowania ani rzeczywistej zgody Google. W przypadku systemowego selektora konto i synchronizację obsługuje dostawca dokumentów.

[Android Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files) · [Autoryzacja](https://developer.android.com/identity/authorization) · [Drive API](https://developers.google.com/workspace/drive/api/guides/manage-uploads)

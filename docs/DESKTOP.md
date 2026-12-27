# Konwersja na komputerze

Telefon domyślnie przetwarza pliki lokalnie. Po wybraniu „Komputer” przesyła cały film przez SFTP. Komputer wykonuje jedno zadanie, po czym telefon pobiera wynik i zapisuje go w Movies/PocketTranscode. Nie ma podziału pojedynczych klatek pomiędzy procesory obu urządzeń.

1. Na docelowym komputerze z Linuksem użyj istniejącego SSH na porcie 22 i pakietu ffmpeg z dystrybucji. Wymagane są SFTP, logowanie hasłem, klucz hosta ECDSA P-256 i adres IPv4 Tailscale. Nie zmieniaj ustawień serwera, jeśli Twoja polityka zabrania logowania hasłem.
2. Przygotuj na komputerze plik z publicznym kluczem hosta. Przenieś go zaufaną drogą do telefonu. Nie wybieraj klucza prywatnego ani pliku od osoby trzeciej.

```sh
awk -v ip="$(tailscale ip -4)" '{print ip,$1,$2}' /etc/ssh/ssh_host_ecdsa_key.pub > desktop-ssh.txt
```

3. W aplikacji wybierz Komputer, wczytaj ten plik, podaj użytkownika i hasło do SSH. Sprawdź adres na przycisku „Wyślij”. Nazwa konta i publiczny klucz są zapamiętywane. Aplikacja nie zapisuje hasła w preferencjach.
4. Komputer potrzebuje miejsca na wejście i wynik. Używa katalogu pocket-UUID w katalogu domowym. Po odebraniu pliku klient porównuje liczbę bajtów i podejmuje próbę usunięcia obu plików. Po zerwaniu połączenia, zatrzymaniu procesu lub anulowaniu mogą zostać dane lub działający proces. Sprawdź je na komputerze.

Tryb zdalny używa CPU, nie uruchamia Vulkan. Auto oznacza libx264. HEVC wymaga libx265. Zdalny tryb obsługuje zwykłe filmy SDR, nie wszystkie warianty kontenerów i filtrów dają identyczny obraz jak na telefonie. Wskazania procentowe oznaczają etapy transferu. W testach uruchamiane są rzeczywiste polecenia z pakietu FFmpeg. Testy nie obejmują uwierzytelnionego połączenia z telefonu.

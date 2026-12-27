# PocketTranscode 0.5 na Androidzie

Wydanie testowe dla ARMv7 + NEON. Nie wymaga Termuksa. Zainstaluj APK z wydania projektu odpowiedniego dla urządzenia. Podpis debug służy do testów. Wersje kompilowane na innych maszynach mogą mieć inne podpisy.

1. Wybierz lokalny film SDR. Dotknij podglądu, aby otworzyć oryginał. Po zmianie filtra użyj suwaka albo przeciągnij pionowy podział na klatce. Podgląd nie jest pełnym odtwarzaniem przefiltrowanego filmu.
2. Pozostaw Telefon albo wybierz [Komputer](DESKTOP.md). Dopiero przycisk Wyślij rozpoczyna przesyłanie materiału.
3. Wybierz profil. Mały ustawia maksymalnie 854 px i 1 Mb/s, Balans 1280 px i 3 Mb/s, Jakość 1920 px i 8 Mb/s. Wymiary dotyczą dłuższego boku. Dla pionowego 9:16 przy 720p otrzymasz 720 × 1280. Etykieta 480p oznacza limit 854 px. Wynik może się różnić przy niestandardowych proporcjach. Oryginał zachowuje rozmiar, ale nadal koduje film ponownie.
4. Wybierz MP4, MOV lub MKV, kodek i efekt. Podgląd koloru jest przybliżony. Ustawienia zaawansowane pozwalają zmienić bitrate i włączyć Vulkan na telefonie. Tryb Auto sprawdza możliwości sprzętowe urządzenia. Vulkan jest domyślnie aktywny; wyłącz go, jeśli sterownik działa wolno.
5. Dotknij Eksportuj. Po zakończeniu wybierz Odtwórz wynik lub otwórz Movies/PocketTranscode. Szacunek rozmiaru zakłada stały bitrate i obecność dźwięku. Zapewnij miejsce na plik tymczasowy i docelowy.

## Zakres weryfikacji

Przetestowano silnik na fizycznym telefonie z Androidem 14, zbudowano APK i uruchomiono testy poleceń FFmpeg na Linuksie. Interfejs po instalacji, powiadomienia i przesyłanie plików przez uwierzytelnioną sesję aplikacji wymagają testu na urządzeniu. Wersja eksperymentalna. Szczegóły w raporcie MOTOROLA.md.

## 0.6.1 • Motyw systemowy

PocketTranscode stosuje ustawienie jasnego lub ciemnego motywu Androida, również po zmianie w trakcie pracy. Na telefonie otwórz Ustawienia → Wyświetlacz → Ciemny motyw. Nie trzeba zmieniać ustawień w aplikacji. Kolory motywu dotyczą interfejsu. Kolory eksportowanego filmu zależą od wybranego filtra.

## 0.7.1 • Dźwięk

AAC 128 kb/s i MP3 192 kb/s w MP4, MOV oraz MKV, PCM w MOV/MKV, FLAC w MKV. Można usunąć ścieżkę audio. Wszystkie kodeki używają 48 kHz stereo. FLAC zachowuje bezstratnie sygnał po tym przeliczeniu. Komputer używa tych samych ustawień.

## 0.7.3 • Wielowątkowość

W Zaawansowanych ustaw liczbę wątków CPU lub pozostaw Auto. Auto uwzględnia logiczne rdzenie dostępne dla FFmpeg, a na 32-bitowym Androidzie przy dużych klatkach ogranicza zużycie pamięci. Podczas konwersji wyświetlane są wartości D/F/E (dekoder, filtry, koder). Filtry obrazu używają trwałej puli pracowników. Sterownik i dźwięk mają własne wątki. Komputer sam dobiera wątki FFmpeg.

### Benchmark bez SIMD

Osobny workflow Scalar CPU benchmark porównuje normalne biblioteki i wersję skalarną na tym samym emulatorze Androida. Wyłącza wektoryzację kodu projektu i FFmpeg, Vulkan oraz MediaCodec. Wynik zawiera trzy powtórzenia z limitem jednego wątku i Auto, medianę FPS i stosunek wydajności. Systemowe biblioteki Androida mogą nadal używać własnych optymalizacji. Zwykła aplikacja korzysta z dostępnego sprzętu.

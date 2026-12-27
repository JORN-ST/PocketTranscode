# PocketTranscode 0.1

Konwerter wideo SDR dla Androida z Termuksem. Działa lokalnie. Brak interfejsu APK.
Zapisz ZIP w folderze Download, a w Termuksie wykonaj kolejno (przyznaj dostęp do pamięci).

```sh
pkg install python ffmpeg unzip
termux-setup-storage
cd ~
unzip ~/storage/downloads/PocketTranscode.zip
cd PocketTranscode
python pocket.py ~/storage/downloads/film.mkv ~/storage/downloads/wynik.mp4
```

Podstaw rzeczywistą nazwę filmu. Nazwy ze spacjami umieść w cudzysłowach.
Wynik domyślny to H.264, dłuższy bok do 1280 pikseli, pierwsza ścieżka audio jako AAC stereo 128 kb/s, jeśli występuje. Pomija napisy i dodatkowe strumienie. Nie powiększa zwykłych materiałów o kwadratowych pikselach. Ctrl+C przerywa konwersję.

```sh
python pocket.py wejscie.mov wyjscie.mp4 --size 1920 --codec hevc --kbps 3500
python pocket.py wejscie.mp4 kopia.mp4 --mode cpu
python pocket.py --help
```

## Akceleracja

Auto próbuje kolejno Vulkan + MediaCodec, CPU + MediaCodec, Vulkan + enkoder programowy, CPU + enkoder programowy. Pomija brakujące komponenty. Każda kolejna próba rusza od początku. Ostatni wypisany zestaw przed komunikatem o zapisie wskazuje używaną ścieżkę. Tryb vulkan wymaga skalowania Vulkan, media wymaga MediaCodec. MediaCodec może wybrać kodek programowy. Dekodowanie odbywa się na CPU. Kopiowanie klatek między CPU i GPU może obniżyć wydajność.

FFmpeg, libx264 i libx265 dobierają dostępne instrukcje SIMD (w tym NEON w odpowiednich kompilacjach ARM) oraz wielowątkowość. Program nie wymusza instrukcji nieobsługiwanych przez procesor. Bez --kbps enkoder programowy stosuje CRF 22/26, a MediaCodec bitrate zależny od rozdzielczości. Do porównań ustaw taki sam bitrate i porównuj również jakość. Dostępność funkcji zależy od kompilacji i sterownika.

```sh
ffmpeg -hide_banner -encoders | grep -E 'mediacodec|libx26'
ffmpeg -hide_banner -filters | grep scale_vulkan
python test.py
```

Test uruchamiaj z katalogu projektu. Wymaga FFmpeg z obsługą obu formatów. Sprawdza kolejność prób, obliczanie rozmiaru po obrocie, konwersję poziomą z dźwiękiem i pionową bez dźwięku, liczbę klatek, dekodowanie oraz odmowę nadpisania pliku. Test na Linuksie x86-64 przeszedł na CPU po błędzie inicjalizacji Vulkan. Brak pomiarów na Androidzie.

## Opcjonalne statyczne biblioteki FFmpeg

Eksperymentalna kompilacja natywna. Potrzebne są czyste źródła FFmpeg, Bash, kompilator C/C++, make, pkg-config, readelf, nagłówki i biblioteki x264 oraz x265. Na x86 potrzebny jest również NASM. W Termuksie pracuj w katalogu domowym. Uruchom z katalogu projektu.

```sh
bash build-static.sh ~/ffmpeg
python test.py
```

Dodatkowe opcje configure można podać po ścieżce źródeł, np. --enable-vulkan --enable-libshaderc przy dostępnych zależnościach. Domyślna konfiguracja skryptu wyłącza autodetekcję bibliotek zewnętrznych. Skrypt sprawdza zależności ELF i instaluje parę programów w bin/. Usuń lub przemianuj ten katalog, aby wrócić do systemowego FFmpeg. Biblioteki FFmpeg są linkowane do programów CLI. Python, biblioteki systemowe oraz zewnętrzne kodeki mogą nadal być wymagane. Wariant z x264 i x265 włącza GPL. Archiwum zawiera wyłącznie źródła projektu. Kompilacja Android niezweryfikowana.

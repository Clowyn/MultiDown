# MultiDown

**MultiDown** (`com.reevita.multidown`), Kotlin ve Jetpack Compose ile geliştirilmiş modern bir Android video ve ses indirme uygulamasıdır.

## Özellikler

- **Geniş platform desteği:** Instagram, TikTok, Snapchat, X (Twitter), Facebook, Reddit, Vimeo, Twitch ve doğrudan medya bağlantıları (`.mp4`, `.webm`, `.mp3`, vb.).
- **Kalite seçimi ve MP3 çıkarma:** Mevcut video çözünürlükleri arasından seçim yapma veya FFmpeg ile sadece ses (`MP3`) indirme.
- **Dahili Tarayıcı:** WebView üzerinden gezindiğiniz sayfalardaki gömülü `.mp4`, `.webm`, `.m3u8` ve `.mpd` akışlarını otomatik algılama.
- **Paylaşım menüsü entegrasyonu:** Desteklenen uygulamalardan **Paylaş → MultiDown** ile tek dokunuşla indirme.
- **İndirilenler kütüphanesi:** Videolar `Movies/MultiDown`, ses dosyaları `Music/MultiDown` klasörüne kaydedilir; uygulama içi önizleme, oynatma, paylaşma ve silme sunar.
- **Uygulama içi motor güncelleme:** `yt-dlp` motorunu doğrudan uygulama içinden `STABLE` kanalından güncelleme.

> **Google Play uyumu:** YouTube indirme desteği `FeatureFlags.ENABLE_YOUTUBE = false` ile varsayılan olarak kapalıdır.

## Teknoloji Yığını

- Kotlin, Jetpack Compose, Material 3
- Android Gradle Plugin `8.10.1`, Gradle `8.14.2` (`compileSdk 36`, `targetSdk 36`, `minSdk 26`)
- [OkHttp](https://square.github.io/okhttp/) & [Coil](https://coil-kt.github.io/coil/)
- [youtubedl-android](https://github.com/junkfood02/youtubedl-android) `0.18.1` (`library` + `ffmpeg`)

## Kurulum ve Derleme

### Gereksinimler
- **JDK 21** (Android Gradle Plugin / Kotlin 2.1 uyumu için önerilir)
- **Android SDK 36** ve **NDK 28.2.13676358**

### İmzalama (`keystore.properties`)
Release derlemesi için proje kök dizininde `keystore.properties` dosyası oluşturun *(bu dosya `.gitignore` ile korunur)*:

```properties
storeFile=keystore/multidown-upload.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=multidown
keyPassword=YOUR_KEY_PASSWORD
```

### Komutlar

```bash
# Birim testlerini çalıştır
./gradlew testDebugUnitTest

# Google Play için imzalı AAB üret
./gradlew bundleRelease

# Yerel kurulum için imzalı APK üret
./gradlew assembleRelease
```

## Gizlilik Politikası

- Türkçe & İngilizce HTML sayfa (GitHub Pages için hazır): [`docs/privacy-policy.html`](docs/privacy-policy.html)

## Açık Kaynak Bileşenler ve Lisans Notları

Bu uygulama aşağıdaki açık kaynak projeleri kullanır:
- `youtubedl-android` (`GPL-3.0`)
- `yt-dlp` (`Unlicense`)
- `FFmpeg`

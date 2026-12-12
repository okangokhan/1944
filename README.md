# Finans Kokpiti (Android tablet)

Tamamen çevrimdışı çalışan işletme finans kokpiti. Spesifikasyon: [`kokpit.md`](kokpit.md).

## Kurulum
[Releases](../../releases) sayfasından en son `FinansKokpit-v2.0.N.apk` dosyasını tablete indirip açın
(ilk seferde "Bilinmeyen kaynaklardan yüklemeye izin ver" gerekir).
Yeni sürümler aynı imza anahtarıyla imzalanır; üzerine kurulur, veriler korunur.

## Derleme
GitHub Actions her `main` push'unda birim testlerini çalıştırır, APK üretir, emülatörde açılış testi yapar ve Release oluşturur.

Yerelde: `gradle testDebugUnitTest assembleRelease` (JDK 17, Android SDK 35).

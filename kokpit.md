# İşletme Finans Kokpiti — Android APK Spesifikasyonu (Rev. 4)

> **Rev. 4 (sadeleştirme):** Alt menü 4 sekme (Kokpit · Ekle · Ödemeler · Daha fazla); Kokpit yalnızca 4 ana rakam + uyarılar + yaklaşan ödemeler; ayrıntılı analizler ayrı **Analiz** sayfasında; gelir/gider girişinde yalnızca temel alanlar, gerisi "Detaylar" altında; daha büyük yazı ve daha fazla boşluk.
>
> **Rev. 3:** Açık (light) modern renk paleti · Birincil cihaz Samsung Galaxy S26 Ultra (telefon, dikey); tablet düzeni korunur (uyarlanabilir yerleşim).
>
> **Rev. 2 değişiklik özeti:** Para tipi `Long` kuruşa çevrildi · Başabaş formülü düzeltildi · Komisyon artık ayrı gider kaydı değil, gelirden anlık hesaplanıyor · CSV ayracı `;`, birincil dışa aktarım `.xlsx` · Sabit gider kuralı ay sonu düzeltmesi ve kaçan ayları tamamlama · Veri yıllara bölündü + son 7 günün otomatik yedeği · Tedarikçi ayrı kayıt (kimlikli), Sütaş kategori/tedarikçi çakışması giderildi · Kasa/Banka bakiyesi ve beklenen tahsilatlar (POS + Online Pzt/Per ödeme döngüsü) · Gün gün nakit projeksiyonu · Kısmi ödeme · Çevrimdışı vade hatırlatma bildirimi · Geri Al, Çöp Kutusu ve değişiklik geçmişi · Android 13+ tek renkli (themed) ikon ve koyu açılış ekranı.

---

## 0. Değişmez Kurallar (Tüm Kod İçin Bağlayıcı)

Bu kurallar her katmanda geçerlidir. Kod incelemesinde ihlal = hata.

1. **Para asla `Double`/`Float` ile tutulmaz, toplanmaz, saklanmaz.** Tüm tutarlar **kuruş cinsinden `Long`**'dur (`12.450,00 ₺` → `1_245_000L`). Tip güvenliği için `@JvmInline value class Kurus(val value: Long)` kullanılır.
2. **Oranlar `Int` baz puandır (bps).** `%2,50` → `250`, `%30` → `3000`. Yüzde 100 = `10_000`.
3. **Miktarlar `Long` mili-birimdir.** `2,5 kg` → `2_500L`. En fazla 3 ondalık.
4. **Yuvarlama tek yerde ve tek kuralla yapılır:** `MoneyMath.mulDivHalfUp(a: Long, b: Long, divisor: Long): Long` — pozitif/negatif için simetrik **HALF_UP** (yarım kuruş sıfırdan uzağa). Çarpma `Math.multiplyExact` ile yapılır (taşma sessiz geçmez, istisna fırlatır).
5. **`Double` yalnızca ekranda yüzde/oran göstermek ve grafik çizmek için** anlık türetilebilir; asla saklanmaz, asla başka bir hesaba girdi olmaz.
6. **Türetilebilen veri saklanmaz.** Komisyon, ödeme durumu (Ödendi/Kısmi/Vadeli), kalan borç, hesap bakiyesi, beklenen tahsilat tarihleri hep kaynak kayıtlardan hesaplanır. Böylece senkron hatası yapısal olarak imkânsızdır.
7. **Tarih/saat:** Takvim tarihleri `LocalDate` (JSON'da `"YYYY-MM-DD"`), olay zaman damgaları UTC epoch milisaniye `Long`. "Bugün" her zaman enjekte edilen `Clock` + `ZoneId.of("Europe/Istanbul")` üzerinden alınır (testlerde sabitlenebilir). `LocalDate.now()` doğrudan çağrılmaz.
8. **Tüm yazma işlemleri tek bir `Mutex` ile sıralanır** ve `Dispatchers.IO` üzerinde yapılır. UI iş parçacığında dosya erişimi yoktur.
9. **Kullanıcı verisi hiçbir koşulda sessizce silinmez.** Bozuk dosyalar yeniden adlandırılıp saklanır; silme işlemleri önce Çöp Kutusu'na gider.

---

## 1. Proje Özeti ve Hedef Cihaz
**Birincil cihaz: Samsung Galaxy S26 Ultra** (6,9", 1440×3120, dikey kullanım, ~410 dp genişlik) için optimize edilmiş, tamamen çevrimdışı (offline-first) çalışan, modern arayüzlü bir **İşletme Finans ve Muhasebe Kokpiti** Android uygulaması. Arayüz **uyarlanabilirdir**: genişlik < 600 dp (telefon) olduğunda alt gezinme çubuğu ve tek sütunlu yerleşim, ≥ 600 dp (tablet, ör. Galaxy Tab S10 FE+ veya telefon yatay) olduğunda sol Navigation Rail ve çok sütunlu Bento düzeni kullanılır. Ekran yönü kilitli değildir.

* **Çıktı:** İmzalanabilir/kurulabilir Android **APK** (`assembleRelease` / `assembleDebug`).
* **SDK:** `minSdk 26`, `targetSdk 35`, `compileSdk 35`.
* **Veri Saklama:** Harici veritabanı veya bulut sunucusu **kullanılmaz**. Tüm veriler `Context.filesDir` altında **yerel JSON dosyalarında** (`kotlinx.serialization` + `AtomicFile`) yıllara bölünmüş olarak tutulur (bkz. Bölüm 4).
* **İnternet izni yoktur.** `AndroidManifest.xml` içinde `INTERNET` izni **bulunmaz**.
* **Dil:** Arayüz tamamen **Türkçe**. Para birimi **₺ (TRY)**, Türkçe sayı formatı (`12.450,00 ₺`), `Locale("tr", "TR")`.

---

## 2. Teknoloji Yığını ve Mimari

* **Dil:** Kotlin (JDK 17)
* **UI:** Jetpack Compose + Material 3 (Large Screen / Adaptive)
* **Mimari:** Clean Architecture + MVVM (Unidirectional Data Flow, `StateFlow`)
* **Yerel Depolama:** `kotlinx.serialization-json` + `AtomicFile` + `Preferences DataStore` (yalnızca UI tercihleri: son seçili ay, görünüm modu vb. — iş verisi DataStore'da tutulmaz).
* **Arka Plan / Bildirim:** `WorkManager` (vade hatırlatma, günlük yedek tetikleme), `androidx.core:core-splashscreen`.
* **Grafikler:** Vico Charts veya Compose Canvas.
* **Dışa Aktarım:**
  * **Birincil — Excel `.xlsx`:** Harici ağır kütüphane (Apache POI) **kullanılmaz**. `ZipOutputStream` ile minimal SpreadsheetML (OOXML) yazan kendi `XlsxWriter` sınıfımız. Tutarlar **sayısal hücre** olarak yazılır (metin değil), hücre biçimi `#,##0.00 "₺"`; tarih hücreleri gerçek Excel tarihi (seri numarası) + `dd.mm.yyyy` biçimi. Böylece Türkçe/İngilizce Excel'de sütun kayması ve ondalık karışıklığı olmaz, toplamlar Excel'de formülle alınabilir.
  * **İkincil — `.csv`:** UTF-8 **BOM**'lu, ayraç **noktalı virgül `;`**, satır sonu `CRLF`, ondalık ayırıcı **virgül** (`12450,00`), binlik ayırıcı **yok**. `;`, `"`, satır sonu içeren alanlar `"..."` içine alınır, içteki `"` → `""`. Formül enjeksiyonuna karşı `=`, `+`, `-`, `@` ile başlayan **metin** alanların başına `'` eklenir (sayısal alanlara dokunulmaz).
  * **Yedek dosyası:** Storage Access Framework (`CreateDocument` / `OpenDocument`) ile tek dosyalık `.json` paketi (Bölüm 4.4).
* **Ekran Yönü:** Landscape optimize (13.1" geniş düzen).
* **Bağımlılık enjeksiyonu:** Manuel (`AppContainer`) — repository ve depolama yöneticisi **uygulama ölçeğinde tekil** olmalı (UI ve WorkManager aynı örneği kullanır).

### Klasör Yapısı
```text
app/src/main/java/com/finanskokpit/
├── core/
│   ├── money/          # Kurus, MoneyMath (HALF_UP), MoneyParser, MoneyFormatter
│   ├── time/           # AppClock, DateRules (ay sonu kırpma, iş günü, tatil)
│   └── text/           # TurkishNormalizer (tedarikçi adı normalizasyonu)
├── data/
│   ├── local/          # JsonStorageManager, YearFileStore, BackupManager, IntegrityChecker
│   ├── model/          # Serializable modeller (Income, Expense, Payment, Supplier, Account...)
│   ├── history/        # ChangeLog, UndoManager, Trash (soft delete)
│   ├── migration/      # SchemaMigrator (v1 → vN)
│   └── repository/     # FinanceRepository (tek yazma kapısı, Mutex)
├── domain/
│   ├── calculator/     # Commission, Summary, BreakEven, UnitPrice, ChannelProfit, CostRatio
│   ├── cash/           # SettlementCalculator (POS/Online), BalanceCalculator, CashProjection
│   ├── recurring/      # RecurringGenerator (ay sonu + kaçan ay tamamlama)
│   └── export/         # XlsxWriter, CsvWriter
├── notification/       # DueReminderWorker, NotificationChannels, BootReceiver
├── ui/
│   ├── theme/          # Color.kt, Type.kt, Theme.kt (Açık Bento)
│   ├── components/     # BentoCard, KpiMetricCard, Charts, MoneyField, StatusBadge, UndoSnackbar
│   ├── navigation/     # NavigationRail + rotalar + bildirim deep link'leri
│   └── screens/
│       ├── cockpit/    # Kokpit (Özet, 1–31, Yıllık, Simülatör, Analizler, Nakit Projeksiyonu)
│       ├── daily/      # Günlük Gelir & Gider Girişi
│       ├── calendar/   # Ödeme Takvimi (Vadeli, Kısmi, Sabit Giderler)
│       ├── cash/       # Kasa & Banka (bakiyeler, beklenen tahsilatlar, virman, sayım)
│       ├── reports/    # Filtreleme, Tedarikçi Karnesi, Excel/CSV Export
│       └── settings/   # Oranlar, Kategoriler, Tedarikçiler, Kurallar, Hesaplar, Yedek, Geçmiş, Çöp Kutusu
└── MainActivity.kt
```

---

## 3. Tasarım Sistemi (Açık Modern Bento)

Yumuşak gri-mavi zemin üzerinde beyaz, ince kenarlıklı kartlar; canlı ama göz yormayan vurgu renkleri. Uygulama **açık temada** çalışır; durum ve gezinme çubuğu simgeleri koyu renktir (`windowLightStatusBar`, `windowLightNavigationBar`). Açılış ekranı da aynı açık zeminle başlar, böylece açılışta renk sıçraması olmaz.

### Renk Paleti
* **Ana Arka Plan (Canvas):** `#F4F6FB`
* **Kart (Surface):** `#FFFFFF`
* **Yükseltilmiş Yüzey / Input / Grafik izi:** `#EEF1F7`
* **Kart Kenarlığı:** `#E2E7F0` (`1.dp`)
* **Birincil Metin:** `#0F172A`
* **İkincil Metin:** `#64748B`
* **Anlamsal Renkler** (arka plan tonu: aynı renk %10 opaklık):
  * **Gelir / Kâr / Ödendi:** `#059669`
  * **Gider / Zarar / Vadesi Geçmiş:** `#E11D48`
  * **Vadeli / Bekleyen / Kısmi:** `#D97706`
  * **Birincil / POS & Online / Beklenen Tahsilat:** `#4F46E5`
  * **Komisyon / Vurgu:** `#7C3AED`

### Tipografi ve Yerleşim
* **Font:** Sistem fontu; rakamlarda **`tnum` (Tabular Figures)** zorunlu.
* **Köşeler:** Bento kart `20.dp`, buton/input `12.dp`, rozet `8.dp`.
* **Gezinme (sade):** 4 sekme — **Kokpit**, **Ekle**, **Ödemeler** (takvim), **Daha fazla** (Kasa & Banka, Analiz, Raporlar, Ayarlar). Alt sayfalarda üstte "‹ Daha fazla" geri bağlantısı ve sistem geri tuşu.
* **Kokpit (sade):** Ay seçici; yalnızca sorun varsa uyarı kartları (nakit sıkışıklığı, vadesi geçmiş ödeme); 4 ana rakam (Ciro, Gider, Net Kâr, Kasa + Banka); önümüzdeki 7 günün ödemeleri (en fazla 5); "Detaylı analiz" düğmesi. Başabaş, kanal kârlılığı, maliyet oranı, haftanın günleri, nakit projeksiyon grafiği ve simülatör **Analiz** sayfasındadır.
* **Ekle (sade):** Büyük Gelir / Gider seçimi. Gelir: 4 kanal tutarı (net tutar ve hesaba geçiş günü ipucu olarak). Gider: Kategori, Tutar, Ödeme (Ödendi / Vadeli / Kısmi) ve gerekiyorsa vade. Tedarikçi, alt kategori, miktar/birim, hesap ve not **"Detaylar"** altında. Altta o günün kayıtları.
* **Telefon (< 600 dp):** Alt **NavigationBar**, ekran kenar boşluğu `16.dp`, kart iç boşluğu `16.dp`, ana rakamlar 2×2 ızgara, kartlar alt alta, her ekran tek kaydırılabilir sütun; Ayarlar liste → ayrıntı; diyaloglar ekran genişliğinin %96'sı.
* **Yazı boyutları:** gövde 15 sp, başlık 17–22 sp, küçük yazı en az 12 sp.
* **Tablet (≥ 600 dp):** Solda `88.dp` **Navigation Rail**, kenar boşluğu `24.dp`, çok sütunlu Bento düzeni.
* **Erişilebilirlik:** Tüm metin/arka plan çiftleri WCAG AA (≥ 4.5:1). Durumlar renkle birlikte rozet metniyle de belirtilir.

### 3.1 Uygulama İkonu (Android 13+ Themed Icon)
* `res/mipmap-anydpi-v26/ic_launcher.xml` ve `ic_launcher_round.xml` **adaptive icon** olarak tanımlanır ve **üç katman** içerir:
  ```xml
  <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
      <background android:drawable="@color/ic_launcher_background"/> <!-- #FFFFFF -->
      <foreground android:drawable="@drawable/ic_launcher_foreground"/>
      <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>
  </adaptive-icon>
  ```
* `ic_launcher_monochrome`: Tek renkli (düz siyah dolgu, şeffaf arka plan) vektör; sistem Material You renginde boyar. Çizgiler ince detay içermemeli, **66×66 dp güvenli alan** içinde kalmalı.
* `foreground` da 108×108 dp tuval, logo 66 dp güvenli alanda; arka plan beyaz `#FFFFFF`.
* API 26 altı yok (minSdk 26), ancak Play/launcher uyumu için `mipmap-*dpi` PNG yedekleri de üretilir.

### 3.2 Açılış Ekranı (Renk Sıçraması Önleme)
* `androidx.core:core-splashscreen` kullanılır; `MainActivity.onCreate` içinde `super.onCreate`'ten **önce** `installSplashScreen()` çağrılır.
* `themes.xml` (hem `values` hem `values-night`, aynı değerler):
  ```xml
  <style name="Theme.FinansKokpit.Starting" parent="Theme.SplashScreen">
      <item name="windowSplashScreenBackground">#F4F6FB</item>
      <item name="windowSplashScreenAnimatedIcon">@drawable/ic_splash_logo</item>
      <item name="windowSplashScreenIconBackgroundColor">#F4F6FB</item>
      <item name="postSplashScreenTheme">@style/Theme.FinansKokpit</item>
  </style>
  <style name="Theme.FinansKokpit" parent="android:Theme.Material.Light.NoActionBar">
      <item name="android:windowBackground">#F4F6FB</item>
      <item name="android:statusBarColor">@android:color/transparent</item>
      <item name="android:navigationBarColor">@android:color/transparent</item>
      <item name="android:windowLightStatusBar">true</item>
      <item name="android:windowLightNavigationBar">true</item>
      <item name="android:forceDarkAllowed">false</item>
  </style>
  ```
* Manifest'te `<activity android:theme="@style/Theme.FinansKokpit.Starting">`.
* `enableEdgeToEdge(SystemBarStyle.light(TRANSPARENT, TRANSPARENT), SystemBarStyle.light(TRANSPARENT, TRANSPARENT))`.
* Açılış ekranı, veri yükleme tamamlanana kadar `setKeepOnScreenCondition { !viewModel.isReady }` ile tutulur (en fazla 2 sn; aşılırsa koyu yükleme göstergesine geçilir). Böylece **hiçbir aşamada beyaz kare görünmez**.

---

## 4. Veri Katmanı

### 4.1 Dosya Düzeni
```text
filesDir/
├── data/
│   ├── core.json          # Ayarlar, kategoriler, tedarikçiler, hesaplar, sabit gider kuralları, tatiller
│   ├── years/
│   │   ├── 2025.json      # O yılın gelirleri, giderleri (ödemeleriyle), virmanlar, sayımlar
│   │   └── 2026.json
│   ├── history.json       # Değişiklik geçmişi (son 90 gün / en fazla 5.000 kayıt)
│   └── manifest.json      # schemaVersion, dosya listesi, her dosyanın SHA-256'sı, son yazma zamanı
├── backups/
│   ├── 2026-12-12/        # Günlük otomatik yedek (data/ klasörünün tam kopyası + manifest)
│   ├── ...                # En yeni 7 farklı gün tutulur
│   ├── pre-restore/       # Geri yüklemeden hemen önceki durum (tek kopya)
│   └── pre-migration/     # Şema yükseltmeden hemen önceki durum (tek kopya)
└── corrupt/               # Okunamayan dosyalar buraya taşınır, asla silinmez
```

* **Yıl ataması:** Gelir, gider, virman ve sayım kaydı **kendi `date` alanının yılına** ait dosyaya yazılır. Bir giderin ödemeleri (kısmi ödemeler dahil) giderin kendi kaydı içinde tutulur; ödeme ertesi yıl yapılsa bile gider kendi yılının dosyasında kalır.
* **Bellek:** Açılışta **tüm yıl dosyaları** belleğe yüklenir (yıllık birkaç bin kayıt, tablet için önemsiz). Böylece eski yıllardan kalan açık vadeli borçlar, bakiye ve projeksiyon her zaman doğru hesaplanır. Bölmenin amacı **yazma boyutunu küçültmek ve bozulma etkisini tek yılla sınırlamaktır**.
* **Yazma:** Bir işlem yalnızca değişen dosyaları yazar. Birden fazla dosyaya dokunan işlemlerde sıra her zaman **önce `core.json`, sonra yıl dosyası** (örn. yeni tedarikçi + gider). Arada kesinti olursa geriye en fazla "kullanılmayan tedarikçi" kalır; bu zararsızdır.
* Her yazmadan sonra `manifest.json` güncellenir (SHA-256 değerleri).

### 4.2 Yükleme ve Bozulma Kurtarma
1. `manifest.json` okunur; `schemaVersion` mevcut sürümden küçükse önce `pre-migration/` yedeği alınır, sonra `SchemaMigrator` adım adım çalışır. Büyükse (daha yeni uygulamayla yazılmış) uygulama **salt okunur moda** geçer ve uyarı verir.
2. Her dosya `AtomicFile.openRead()` ile okunur (yarım kalmış yazmayı `AtomicFile` kendi yedeğiyle geri alır).
3. JSON çözümlenemezse veya SHA-256 tutmazsa:
   * Dosya `corrupt/<dosya>-<epochMs>.json` olarak **taşınır**.
   * Uygulama **salt okunur moda** geçer (bozuk veri üzerine yazılmasın diye).
   * Kullanıcıya diyalog: *"2026.json okunamadı. En son sağlam yedek: 11.12.2026. Bu dosyayı yedekten geri yükle?"* — en yeniden eskiye doğru, SHA-256'sı doğrulanan ilk yedek önerilir.
4. **Bütünlük kontrolü (`IntegrityChecker`):** Yükleme sonunda tüm referanslar doğrulanır (`categoryId`, `supplierId`, `accountId` mevcut mu; ödeme toplamı gider tutarını aşıyor mu; id tekrarı var mı). Bulunan sorunlar silinmez, Ayarlar > Veri Sağlığı ekranında listelenir.

### 4.3 Otomatik Yedekleme (Son 7 Gün)
* **Ne zaman:** Uygulama açılışında ve günün ilk başarılı yazmasından sonra, bugün için yedek yoksa `backups/<bugün>/` oluşturulur (önce `.tmp` klasörüne kopyalanır, SHA-256 doğrulanır, sonra yeniden adlandırılır — yarım yedek oluşmaz).
* **Saklama:** En yeni **7 farklı günün** yedeği tutulur; daha eskiler silinir. `pre-restore` ve `pre-migration` bu sayıma dahil değildir.
* **Yedek boşsa kopyalanmaz:** Hiç kayıt içermeyen bir veri seti, içinde kayıt olan bir yedeğin yerine geçemez (yanlışlıkla temizlenmiş verinin 7 gün içinde tüm yedekleri ezmesini önler).
* Ayarlar > Yedekleme'de yedekler tarih, kayıt sayısı ve boyutla listelenir; herhangi birine **tek tıkla geri dönülebilir** (öncesinde `pre-restore` alınır).

### 4.4 Harici Yedek Dosyası (Dışa/İçe Aktarma)
* Tek `.json` paket: `{ "format": "finanskokpit-backup", "schemaVersion": N, "createdAt": ..., "core": {...}, "years": { "2025": {...}, "2026": {...} }, "sha256": "..." }`.
* Varsayılan dosya adı: `FinansKokpit_Yedek_2026-12-12_2226.json`.
* **İçe aktarma:** Önce tamamen belleğe çözülür ve doğrulanır (format, sürüm, SHA-256, bütünlük). Geçersizse **hiçbir şeye dokunulmaz**. Geçerliyse önizleme gösterilir (*"812 gelir, 1.240 gider, 2025–2026"*), onaydan sonra `pre-restore` alınır ve dosyalar değiştirilir.

---

## 5. Veri Modelleri (Şema v1)

> Tüm tutarlar `Long` kuruş, oranlar `Int` bps, miktarlar `Long` mili-birim. Tüm kimlikler UUID v4 `String` (sabit gider örnekleri hariç, bkz. 5.8). Her kayıtta `createdAt: Long`, `updatedAt: Long`, `deletedAt: Long?` (soft delete) bulunur.

### 5.1 `IncomeEntry`
* `id: String`
* `date: LocalDate` (gelirin oluştuğu / kapandığı gün)
* `channel: IncomeChannel` (`NAKIT`, `VERGI_DISI_NAKIT`, `POS`, `ONLINE`)
* `grossAmount: Long` (kuruş, > 0)
* `appliedCommissionBps: Int` (kayıt anındaki oran; `NAKIT`/`VERGI_DISI_NAKIT` için `0`. Ayarlardaki oran sonradan değişse de geçmiş kayıt değişmez.)
* `accountId: String` (paranın gireceği hesap: nakit kanalları → varsayılan Kasa, POS/Online → varsayılan Banka)
* `note: String?`

**Komisyon saklanmaz**, her zaman hesaplanır:
`commission = MoneyMath.mulDivHalfUp(grossAmount, appliedCommissionBps, 10_000)`
`netAmount = grossAmount − commission`

Gelir düzenlenince veya silinince komisyon kendiliğinden doğru olur; güncellenecek bağlı kayıt yoktur. Kullanıcı istisnai durumda bir kaydın oranını elle değiştirebilir (form üzerinde "Oranı düzenle").

### 5.2 `ExpenseEntry`
* `id: String`
* `date: LocalDate` (işlem / tahakkuk tarihi)
* `categoryId: String`
* `subCategoryId: String?`
* `supplierId: String?` (→ `Supplier.id`; serbest metin **yok**)
* `amount: Long` (kuruş, > 0)
* `quantityMilli: Long?` (> 0, ör. `2_500` = 2,5)
* `unit: MeasureUnit?` (`KG`, `GR`, `LT`, `ML`, `ADET`, `KOLI`, `PAKET` — sabit liste; serbest metin birim, "kg"/"Kg"/"kilo" karmaşası yaratacağı için yok. `quantityMilli` doluysa `unit` zorunlu, ve tersi.)
* `dueDate: LocalDate?` (tamamı ödenmemişse zorunlu; `dueDate >= date` olmalı)
* `payments: List<Payment>` (bkz. 5.3)
* `recurringRuleId: String?` (sabit gider kuralından üretildiyse)
* `note: String?`

**Türetilen alanlar (saklanmaz):**
* `paidTotal = payments (silinmemiş) toplamı`
* `remaining = amount − paidTotal`
* `status = ODENDI (remaining == 0) | KISMI (0 < paidTotal < amount) | VADELI (paidTotal == 0)`
* `isOverdue = remaining > 0 && dueDate < bugün`
* `lastPaidDate = en son ödeme tarihi`

### 5.3 `Payment` (Kısmi Ödeme Desteği)
* `id: String`
* `date: LocalDate`
* `amount: Long` (> 0)
* `accountId: String` (paranın çıktığı hesap)
* `note: String?`

Kurallar:
* Yeni ödeme `amount <= remaining` olmalı; aşarsa form kaydetmez ve *"Kalan borç 3.250,00 ₺; daha fazla ödenemez"* der.
* "Ödendi" olarak girilen gider = tutarın tamamı kadar tek ödeme ile oluşturulan gider (`payments = [Payment(date = date, amount = amount)]`).
* Giderin `amount` alanı, `paidTotal`'ın altına düşürülemez.
* Ödeme tarihi gider `date`'inden önce olamaz.
* Ödemeler tek tek düzenlenip silinebilir (Geri Al destekli).

### 5.4 `Supplier`
* `id: String`
* `name: String` (görünen ad, ör. "Sütaş")
* `normalizedName: String` (karşılaştırma anahtarı, saklanır ve her kayıtta yeniden hesaplanır)
* `defaultCategoryId: String?` (seçilince gider formunda kategori otomatik dolar)
* `isArchived: Boolean`
* `note: String?`

**Normalizasyon (`TurkishNormalizer`):** `trim` → çoklu boşluk tek boşluk → `lowercase(Locale("tr"))` → `ç→c, ğ→g, ı→i, i̇→i, ö→o, ş→s, ü→u, â→a, î→i, û→u` → noktalama (`.`, `,`, `-`, `'`) kaldırılır. Örn. "Sütaş", "SÜTAŞ", "sutas", " Sütaş. " → hepsi `sutas`.

**Tekillik:** `normalizedName` aktif tedarikçiler arasında benzersizdir. Gider formunda tedarikçi alanı **seçici + otomatik tamamlama**dır; yazılan metin normalize edilerek eşleşme aranır. Eşleşme varsa yeni kayıt oluşturulamaz, mevcut önerilir. Eşleşme yoksa *"'Sutaş Gıda' adında yeni tedarikçi oluştur"* seçeneği çıkar.

**Birleştirme:** Ayarlar > Tedarikçiler'de iki tedarikçi birleştirilebilir (tüm giderler hedefe taşınır, kaynak arşivlenir; işlem geçmişe yazılır ve geri alınabilir).

### 5.5 `Category`
* `id`, `parentId: String?`, `name`, `colorHex`
* `isFixedCost: Boolean` (Başabaş hesabında **sabit** gider mi? `false` ise **değişken** sayılır)
* `costGroup: CostGroup` (`HAMMADDE`, `PERSONEL`, `SABIT`, `VERGI`, `DIGER`)
* `isSystem: Boolean`

Ad tekilliği: aynı ebeveyn altında normalize edilmiş ad benzersiz. Kullanımdaki kategori silinemez, yalnızca arşivlenebilir veya giderleri başka kategoriye taşınarak silinebilir.

> **Komisyon kategorisi kaldırıldı.** Komisyonlar gider kaydı olmadığı için raporlarda ve analizlerde **sanal "POS & Online Komisyonları" satırı** olarak, gelir kayıtlarından hesaplanarak gösterilir.

**Varsayılan kategoriler** (kategori = *ne alındığı*, tedarikçi = *kimden alındığı*):

| Kategori | Alt Kategoriler | costGroup | isFixedCost |
|---|---|---|---|
| Faturalar | Elektrik, Su, Doğalgaz, İnternet | SABIT | true |
| Kira | — | SABIT | true |
| Sigorta | — | SABIT | true |
| Personel | — | PERSONEL | true |
| Süt Ürünleri | — | HAMMADDE | false |
| Çikolata | — | HAMMADDE | false |
| Ambalaj | — | HAMMADDE | false |
| Sevkiyat | — | DIGER | false |
| Vergi | KDV, Stopaj, Geçici Vergi, Damga Vergisi | VERGI | false |

**Varsayılan tedarikçi:** `Sütaş` (`defaultCategoryId = Süt Ürünleri`). Böylece "Sütaş" artık kategori değil, yalnızca tedarikçidir; kategori/tedarikçi çakışması ortadan kalkar.

### 5.6 `Account` (Kasa & Banka)
* `id`, `name` (ör. "Kasa", "Ziraat POS Hesabı")
* `type: AccountType` (`KASA`, `BANKA`)
* `openingBalance: Long` (negatif olabilir)
* `openingDate: LocalDate` (bu tarihten önceki hareketler bakiyeye dahil edilmez)
* `isArchived: Boolean`

Varsayılan: "Kasa" (`KASA`) ve "Banka" (`BANKA`). İlk açılışta kullanıcıdan açılış bakiyeleri istenir (atlanabilir; 0 kabul edilir).

### 5.7 `Transfer` (Virman) ve `BalanceCount` (Sayım)
* `Transfer`: `id`, `date`, `fromAccountId`, `toAccountId` (farklı olmalı), `amount > 0`, `note` — ör. kasadaki nakdin bankaya yatırılması.
* `BalanceCount`: `id`, `date`, `accountId`, `countedAmount: Long`, `note`. Kullanıcı kasayı saydığında veya banka ekstresine baktığında gerçek tutarı girer. Sistem `fark = countedAmount − o güne kadarki hesaplanan bakiye` değerini hesaplar ve bu fark **"Bakiye Düzeltmesi"** olarak o günden itibaren bakiyeye yansır. (Fark gösterilir: *"Kasa sayımı: hesaplanan 8.420,00 ₺, sayılan 8.300,00 ₺ → −120,00 ₺ düzeltme"*.) Platform kesintileri, banka masrafları, tatil kaymaları gibi tahmin dışı farklar böyle kapanır.

### 5.8 `RecurringRule` (Sabit Gider Otomasyonu)
* `id`, `title`, `categoryId`, `subCategoryId?`, `supplierId?`
* `defaultAmount: Long`
* `dayOfMonth: Int` (1–31)
* `startMonth: YearMonth` (kural oluşturulduğu ay; daha öncesi için kayıt üretilmez)
* `endMonth: YearMonth?`
* `isActive: Boolean`
* `lastGeneratedMonth: YearMonth?`

Üretilen gider kayıtlarının kimliği **deterministiktir**: `rec-<ruleId>-<YYYY-MM>`. Aynı ay için ikinci kayıt yapısal olarak oluşamaz (bkz. 6.6).

### 5.9 `AppSettings` (`core.json` içinde)
* `posCommissionBps: Int` (varsayılan `250`)
* `onlineCommissionBps: Int` (varsayılan `3000`)
* `posSettlementDays: Int` (varsayılan `1`)
* `posBusinessDaysOnly: Boolean` (varsayılan `true`)
* `onlineSettlementLagDays: Int` (varsayılan `0` — platformun "vadesi dolma" için beklediği gün; 0 ise gelir günü vade günüdür)
* `holidays: List<LocalDate>` (resmî tatiller; POS ve online ödemeleri bir sonraki iş gününe kayar)
* `minCashBuffer: Long` (nakit projeksiyonunda kehribar uyarı eşiği, varsayılan `0`)
* `reminderEnabled: Boolean` (varsayılan `true`), `reminderHour: Int` (varsayılan `9`), `reminderDaysBefore: Int` (`0`, `1`, `3`, `7`; varsayılan `1`)
* `defaultIncomeAccount: Map<IncomeChannel, String>`, `defaultPaymentAccountId: String`

### 5.10 `ChangeLogEntry` (`history.json`)
* `id`, `timestamp: Long`, `action` (`CREATE`, `UPDATE`, `DELETE`, `RESTORE`, `MERGE`, `IMPORT`, `RECURRING_GENERATED`)
* `entityType` (`INCOME`, `EXPENSE`, `PAYMENT`, `SUPPLIER`, `CATEGORY`, `RULE`, `ACCOUNT`, `TRANSFER`, `COUNT`, `SETTINGS`)
* `entityId: String`
* `before: JsonElement?`, `after: JsonElement?` (kaydın tam anlık görüntüsü)
* `summary: String` (ör. *"Gider silindi: Sütaş — 4.250,00 ₺ (10.12.2026)"*)
* `groupId: String?` (tek kullanıcı eylemi birden çok kayda dokunduysa — ör. birleştirme — hepsi tek adımda geri alınır)

---

## 6. İş Mantığı ve Hesaplama Motoru

### 6.1 Para Girişi ve Biçimlendirme
* **`MoneyParser`** (`Double` kullanmaz, karakter karakter ayrıştırır). Kabul: `12450`, `12450,5`, `12450,50`, `12.450,50`, `12.450`. Ret: 2'den fazla ondalık, birden fazla virgül, hatalı binlik gruplama (`1.23,00`), harf, boş, `0`, negatif (negatif yalnızca sayım farkında sistem tarafından üretilir), üst sınır `999.999.999,99 ₺` aşımı.
* Tutar alanı `MoneyField` bileşenidir: yalnızca rakam ve virgül kabul eder, yazarken binlik nokta ekler, imleç konumunu korur.
* **`MoneyFormatter`**: `1_245_000L` → `12.450,00 ₺`; negatif → `−12.450,00 ₺`.

### 6.2 Komisyon
* `commission(income) = mulDivHalfUp(gross, appliedCommissionBps, 10_000)`.
* Kanal toplamı = **tek tek yuvarlanmış komisyonların toplamı** (toplam üzerinden tekrar yuvarlanmaz — ekrandaki satırların toplamı her zaman ekrandaki toplamla birebir tutar).
* Gelir formunda POS/Online tutarı yazılırken komisyon ve net tutar anlık önizlenir.

### 6.3 Özet Hesaplamaları (Seçili Ay, Tahakkuk Esaslı)
* **Brüt Gelir (Ciro):** Seçili aydaki tüm gelirlerin `grossAmount` toplamı.
* **Komisyon Toplamı:** Seçili aydaki gelirlerin hesaplanan komisyon toplamı.
* **Net Gelir:** `Brüt Gelir − Komisyon Toplamı`.
* **Toplam Gider:** Seçili ayda `date`'i olan giderlerin `amount` toplamı (ödenme durumundan bağımsız). Kırılım: Ödenen / Kalan (Vadeli + Kısmi kalanı).
* **Net Kâr:** `Net Gelir − Toplam Gider` (eşdeğeri `Brüt Gelir − Komisyon − Gider`).
* **Günlük Ortalama:** Mevcut ay için `/ bugüne kadar geçen gün sayısı` (bugün dahil), geçmiş ay için `/ ayın gün sayısı`, gelecek ay için gösterilmez. Bölme `mulDivHalfUp(toplam, 1, gün)`.
* **Dönem Kıyaslaması:** Seçili ayın 1–N. günü ile önceki ayın 1–N. günü. Önceki ay daha kısaysa N, önceki ayın son gününe kırpılır (ör. 31 Mart ↔ 1–28 Şubat). Önceki dönem 0 ise yüzde yerine *"Yeni"* gösterilir (sıfıra bölme yok).
* Tüm toplamlarda `deletedAt != null` kayıtlar hariçtir.

### 6.4 Başabaş Noktası (Düzeltilmiş)
* **Sabit Giderler (S):** Seçili aydaki, kategorisi `isFixedCost == true` olan giderlerin toplamı.
* **Değişken Giderler (D):** Seçili aydaki, kategorisi `isFixedCost == false` olan giderlerin toplamı (hammadde, sevkiyat, vergi vb.). Komisyon zaten Net Gelir'den düşüldüğü için D'ye tekrar eklenmez.
* **Katkı Payı (K):** `Net Gelir − D`
* **Başabaş Oranı:** `K / S` — ilerleme çubuğu olarak gösterilir.
  * `S == 0` → çubuk yerine *"Sabit gider tanımlı değil"*.
  * `K <= 0` → çubuk `%0`, kırmızı, *"Satışlar değişken giderleri bile karşılamıyor"*.
  * `K >= S` → *"Başabaş geçildi — Net kârdasınız"* rozeti (bu durum `Net Kâr >= 0` ile matematiksel olarak aynıdır; test ile doğrulanır).
* **Kalan Ciro İhtiyacı (bilgi satırı):** `S − K > 0` ise *"Başabaşa kalan katkı: 12.300,00 ₺"*.
* Örnek: Net Gelir 100.000 ₺, D 40.000 ₺, S 50.000 ₺ → K = 60.000 ₺ → oran %120 → başabaş geçildi.

### 6.5 Birim Fiyat ve Zam Takibi
* `unitPrice = mulDivHalfUp(amount, 1_000, quantityMilli)` (kuruş / 1 birim).
* Karşılaştırma anahtarı: **aynı `supplierId` + aynı kategori/alt kategori + aynı `unit`**. Tedarikçi boşsa yalnızca kategori + birim. Birimler farklıysa (`KG` vs `GR`) önce ortak birime çevrilir (`GR→KG ÷1000`, `ML→LT ÷1000`); `KOLI`, `PAKET`, `ADET` çevrilmez.
* Bir önceki alım = aynı anahtarla, `date` olarak öncesindeki en yakın kayıt (aynı gündeyse `createdAt` sırası).
* Değişim `(yeni − eski) / eski`; ≥ +%1 ise `↑ %14 Zam` (kehribar), ≤ −%1 ise `↓ %5` (yeşil), arası gösterilmez.

### 6.6 Sabit Gider Kuralları (Ay Sonu + Kaçan Aylar)
`RecurringGenerator.run(today)` uygulama her açıldığında, her ön plana geldiğinde ve gün değiştiğinde çalışır:

```
for rule in aktif kurallar:
    ilkAy = rule.lastGeneratedMonth?.plusMonths(1) ?: rule.startMonth
    sonAy = min(YearMonth.from(today), rule.endMonth ?: ∞)
    for ay in ilkAy..sonAy:
        gün = min(rule.dayOfMonth, ay.lengthOfMonth())   // 31 → Şubat 28/29, Nisan 30
        id  = "rec-${rule.id}-${ay}"
        if (id ile kayıt yoksa — Çöp Kutusundakiler dahil):
            gider oluştur(id, date = ay.atDay(gün), dueDate = aynı gün, amount = defaultAmount, payments = [])
    rule.lastGeneratedMonth = sonAy
```

* **Kaçan aylar:** Uygulama 2 ay açılmasa bile aradaki tüm aylar sırayla oluşturulur. Kullanıcıya bir kez bilgi verilir: *"3 sabit gider oluşturuldu (Ekim, Kasım, Aralık — Dükkan Kirası)"*.
* **Gelecek ay üretilmez** (projeksiyonda sanal olarak gösterilir, bkz. 6.9).
* **Kullanıcı üretilen kaydı silerse** tekrar üretilmez (deterministik id Çöp Kutusu'nda da aranır ve `lastGeneratedMonth` zaten ilerlemiştir).
* **Kural düzenlenirse** yalnızca henüz üretilmemiş aylar etkilenir; geçmiş kayıtlar korunur.
* **Kural ayın 29/30/31'ine ayarlıysa** formda bilgi notu: *"31 çekmeyen aylarda ayın son günü kullanılır."*
* Tüm üretim tek yazma işlemiyle yapılır; değişiklik geçmişine `RECURRING_GENERATED` olarak tek grup halinde yazılır.

### 6.7 Beklenen Tahsilatlar (Settlement)
Her gelir için **paranın hesaba geçeceği tarih** (`settlementDate`) hesaplanır; saklanmaz.

* **NAKIT / VERGI_DISI_NAKIT:** `settlementDate = date` (aynı gün kasaya).
* **POS:** `date + posSettlementDays` gün; `posBusinessDaysOnly` ise hafta sonu ve `holidays` atlanır (iş günü sayılır). Varsayılanla Cuma POS → Pazartesi; Cumartesi POS → Pazartesi.
* **ONLINE (Pazartesi / Perşembe ödeme döngüsü):**
  1. `vade = date + onlineSettlementLagDays`
  2. `vade` **Pazartesi, Salı veya Çarşamba** ise → ödeme **aynı haftanın Perşembesi** (`vade.with(nextOrSame(THURSDAY))`).
  3. `vade` **Perşembe, Cuma, Cumartesi veya Pazar** ise → ödeme **bir sonraki Pazartesi** (`vade.with(next(MONDAY))`).
  4. Ödeme günü `holidays` içindeyse bir sonraki iş gününe kayar.
* Hesaba geçen tutar **net tutardır** (`gross − komisyon`).
* Örnekler (Aralık 2026): 07.12 Pzt → 10.12 Per · 09.12 Çar → 10.12 Per · 10.12 Per → 14.12 Pzt · 12.12 Cmt → 14.12 Pzt · 13.12 Paz → 14.12 Pzt · 14.12 Pzt → 17.12 Per.
* **Beklenen Tahsilatlar listesi** (Kasa & Banka ekranı): `settlementDate > bugün` olan gelirler, ödeme gününe göre gruplanmış (*"Perşembe 17.12 — Online: 18.420,00 ₺ (6 gün)"*).

### 6.8 Hesap Bakiyesi
Bir hesabın `T` günü sonundaki bakiyesi:
```
openingBalance
+ Σ net gelir      (accountId = hesap, openingDate <= settlementDate <= T)
− Σ ödeme          (accountId = hesap, openingDate <= payment.date <= T)
+ Σ gelen virman − Σ giden virman (tarih <= T)
+ Σ sayım düzeltmeleri (tarih <= T)
```
* Sayım düzeltmesi zincirlemedir: her sayım, kendinden önceki tüm hareketler ve önceki sayımlar uygulanmış bakiyeye göre farkı hesaplar.
* **"Güncel bakiye"** = bugün sonu bakiyesi; beklenen tahsilatlar dahil değildir (henüz gelmemiş para bakiyede görünmez).

### 6.9 Gün Gün Nakit Projeksiyonu
"Ortalama × 15" yaklaşımı **kaldırıldı**. Projeksiyon **gerçek güncel bakiyeden** başlar ve gün gün ilerler.

* **Ufuk:** 7 / 15 / 30 gün (seçici; varsayılan 15).
* **Başlangıç:** Tüm aktif hesapların bugünkü bakiye toplamı (hesap bazında kırılım da gösterilir).
* **Her gün `d` için:**
  * `+` O gün hesaba geçecek beklenen tahsilatlar (6.7; zaten girilmiş gelirler).
  * `−` `dueDate == d` olan giderlerin **kalan** tutarı. **Vadesi geçmiş** kalanlar **bugüne** yazılır.
  * `−` Henüz üretilmemiş aylara ait sabit gider kurallarının **sanal örnekleri** (gün kırpma kuralıyla).
  * `+` *(isteğe bağlı, "Tahmini satışları dahil et" anahtarı, varsayılan kapalı)* Gelecek günler için kanal bazında son 8 haftanın aynı haftagünü ortalama brüt satışı; komisyonu düşülüp kanalın tahsilat kuralıyla ilgili güne yerleştirilir.
* **Çıktı:** Günlük kapanış bakiyesi çizgi grafiği (kesin çizgi + kesik "tahminli" çizgi), en düşük bakiye günü ve tutarı, ilk negatif gün.
* **Uyarı:** En düşük bakiye `< 0` → kırmızı *"Nakit sıkışıklığı: 18.12 Cuma −4.300,00 ₺"*; `< minCashBuffer` → kehribar uyarı. Kokpit üst barındaki rozet bu sonuca bağlıdır.

### 6.10 Diğer Analizler
1. **Kanal Kârlılık Kıyaslaması:** Her kanalın brüt ciro payı (%) ile net gelir payı (%) yan yana bar grafik.
2. **Haftanın Günleri Performansı:** Pzt–Paz ortalama ciro ve net kâr (ortalama, o haftagününün seçili dönemde *geçen* gün sayısına bölünür; satış olmayan günler 0 olarak sayılır).
3. **Maliyet Oranı (Gider / Ciro %):** `HAMMADDE` grubu, `PERSONEL` grubu ve hesaplanan komisyonların brüt ciroya oranı. Ciro 0 ise *"—"*.
4. **Yıllık Kuşbakışı:** `Aylık 1–31 ↔ Yıllık 12 Ay` anahtarı; 12 ayın ciro, gider, komisyon, net kâr trendi.
5. **"Ne Olursa?" Simülatörü:** *Günlük Ciro Değişimi* (−5.000 ₺ … +10.000 ₺, 100 ₺ adım) ve *Online Komisyon Oranı* (%15 … %35, 0,5 adım). Ay sonu tahmini Net Kâr canlı hesaplanır; tüm ara değerler `Long`/`bps`. Gerçek veriyi değiştirmez.

---

## 7. Geri Al, Çöp Kutusu ve Değişiklik Geçmişi

### 7.1 Geri Al (Undo)
* Her silme, düzenleme, ödeme ekleme/silme, "Ödendi işaretle", birleştirme ve geri yüklemeden sonra **8 saniyelik "Geri Al" snackbar**'ı çıkar (*"Gider silindi — GERİ AL"*).
* Geri alma, `ChangeLogEntry.before` anlık görüntüsünü geri yazar; işlem de geçmişe `RESTORE` olarak kaydedilir.
* Snackbar kapandıktan sonra da aynı işlem **Ayarlar > Değişiklik Geçmişi**'nden geri alınabilir.
* Birden çok kaydı etkileyen tek eylem (`groupId`) tek adımda geri alınır.

### 7.2 Soft Delete ve Çöp Kutusu
* Silme = `deletedAt` doldurulur; kayıt tüm hesaplardan ve listelerden düşer.
* **Ayarlar > Çöp Kutusu:** Son 30 günde silinenler; tek tek veya toplu **Geri Yükle**. 30 günden eski kayıtlar açılışta kalıcı olarak temizlenir (bu temizlik geçmişe yazılır).
* Kalıcı silme yalnızca Çöp Kutusu'ndan, onay diyalogu ile (*"Bu işlem geri alınamaz"*).
* Bir kategori/tedarikçi/hesap silinemez, yalnızca arşivlenir (kayıtlara referans verdiği için).

### 7.3 Değişiklik Geçmişi Ekranı
* Zaman sıralı liste: tarih-saat, eylem, özet; filtre: kayıt türü, tarih aralığı.
* Bir satıra dokununca önce/sonra karşılaştırması (değişen alanlar vurgulu).
* **"Bu sürüme döndür"**: Kayıt o andan sonra tekrar değiştiyse uyarı: *"Bu kayıt sonrasında 2 kez daha düzenlendi. Yine de döndürülsün mü?"*.
* Saklama: son 90 gün **veya** en fazla 5.000 kayıt (hangisi önce dolarsa en eskiler düşer).

---

## 8. Vade Hatırlatma Bildirimi (Çevrimdışı)

* İnternet gerektirmez; tamamen cihaz üzerinde `WorkManager` ile çalışır.
* **İzin:** Android 13+ için `POST_NOTIFICATIONS` çalışma zamanı izni. İzin ilk vadeli gider kaydedildiğinde veya Ayarlar'da hatırlatma açıldığında, kısa bir açıklamayla istenir. Reddedilirse uygulama içi rozetler çalışmaya devam eder, Ayarlar'da *"Bildirim izni kapalı — Aç"* bağlantısı gösterilir.
* **Zamanlama:** `PeriodicWorkRequest` (24 saat), ilk gecikme bir sonraki `reminderHour:00`'a göre hesaplanır; `ExistingPeriodicWorkPolicy.UPDATE` ile benzersiz ad `due_reminder`. Saat ayarı değişince yeniden planlanır. `SCHEDULE_EXACT_ALARM` izni **kullanılmaz** (birkaç dakikalık sapma kabul edilir). WorkManager cihaz yeniden başlatıldığında kendini geri yükler.
* **İçerik** (tek, özet bildirim; `InboxStyle`):
  * *"Bugün vadesi dolan: 2 ödeme — 7.450,00 ₺"*
  * *"Vadesi geçmiş: 1 ödeme — 3.200,00 ₺"*
  * *"Yarın (`reminderDaysBefore` gün içinde): 1 ödeme — 12.000,00 ₺"*
  * Yalnızca kalanı > 0 olan kayıtlar sayılır (kısmi ödemelerde kalan tutar).
  * Hiçbiri yoksa bildirim **gösterilmez**.
* **Tekrar önleme:** Aynı gün içinde ikinci kez gösterilmez (son gösterim tarihi DataStore'da). Bildirim kimliği sabittir; yeni bildirim eskisinin üzerine yazar.
* **Dokunma:** Deep link ile **Ödeme Takvimi**'ni bugünün tarihi seçili açar.
* **Kanal:** `vade_hatirlatma`, ad "Vade Hatırlatmaları", önem `DEFAULT`.
* Worker yalnızca **okur**, veri yazmaz (UI ile yazma çakışması olmaz). Uygulama ölçeğindeki tekil repository'yi kullanır; veri henüz yüklenmemişse kendisi yükler.

---

## 9. Ekran Bazlı Arayüz (13.1" Yatay)

### 9.1 Kokpit (Ana Ekran)
* **Üst Bar:** Ay/Yıl seçici (`Aralık 2026: 1–31`), `Aylık / Yıllık` anahtarı, uyarı rozetleri (Nakit Sıkışıklığı, Vadesi Geçmiş Ödeme, Veri Sağlığı).
* **Üst Bento Satırı (4 KPI):** Brüt Gelir, Net Gelir, Toplam Gider (Ödenen/Kalan kırılımlı), Net Kâr — geçen ay aynı dönem kıyas yüzdeleriyle.
* **Orta Satır:**
  * *Sol (%60):* Günlük Ortalama + Başabaş (Katkı Payı / Sabit Gider) kartı · Kanal Kârlılık grafiği.
  * *Sağ (%40):* **Nakit Projeksiyonu kartı** (güncel bakiye, 15 günlük mini grafik, en düşük gün) · Maliyet Oranı kartı.
* **Alt Satır:** Haftanın Günleri grafiği · "Ne Olursa?" Simülatörü.

### 9.2 Günlük Akış (Gelir & Gider Girişi)
* **Sol %45 Hızlı Giriş**, **Sağ %55 Seçili Günün Hareketleri** (her satırda düzenle/sil, sil → Geri Al snackbar).
* **Gelir Sekmesi:** 4 kanal alt alta; POS/Online'da komisyon, net tutar ve **tahmini hesaba geçiş günü** önizlemesi (*"Net 12.900,00 ₺ · Perşembe 17.12'de hesapta"*). Hedef hesap seçici (varsayılan ayardan).
* **Gider Sekmesi:** Tedarikçi seçici (otomatik tamamlama + "yeni oluştur"; seçilince varsayılan kategori dolar), Kategori/Alt Kategori, Tutar, opsiyonel Miktar + Birim (birim fiyat ve zam önizlemesi), **Ödendi / Vadeli / Kısmi Ödendi** seçimi:
  * *Ödendi:* ödeme hesabı seçilir.
  * *Vadeli:* vade tarihi zorunlu.
  * *Kısmi Ödendi:* peşin ödenen tutar + hesap + kalan için vade tarihi zorunlu.
* Form doğrulama hataları alanın altında Türkçe ve somut gösterilir; geçersiz form kaydet butonunu pasifleştirir.

### 9.3 Ödeme Takvimi
* **Sol (%65):** Aylık takvim; vadeli günlerin altında **kalan** toplam ve durum rengi (Bekleyen: kehribar, Kısmi: kehribar + yarım dolu ikon, Vadesi Geçmiş: kırmızı, Ödenmiş: yeşil).
* **Sağ (%35):**
  * Üstte **Vadesi Geçmiş Ödemeler** kırmızı kartı (kalan toplamıyla).
  * Seçili günün ödemeleri; her kalemde tutar, ödenen, kalan, ilerleme çubuğu ve iki buton: **"Tamamını Öde"** ve **"Kısmi Öde"** (tutar + tarih + hesap girilen alt panel). Ödeme geçmişi açılır listede görünür.
* Sabit gider kuralları açılışta `RecurringGenerator` ile işlenir (6.6).

### 9.4 Kasa & Banka (Yeni)
* **Üst Satır:** Her hesabın güncel bakiyesi + toplam.
* **Sol:** Gün gün nakit projeksiyonu grafiği (7/15/30 gün, "tahmini satışları dahil et" anahtarı) ve altında gün gün tablo (açılış, giriş, çıkış, kapanış).
* **Sağ:** Beklenen Tahsilatlar (ödeme gününe göre gruplu) · Hesap hareketleri listesi.
* **Butonlar:** *Virman Yap*, *Bakiye Sayımı Gir* (hesaplanan ↔ sayılan farkı önizlemeli).

### 9.5 Raporlar & Tedarikçi Karnesi
* **Filtre Çubuğu:** Tarih aralığı, Gelir/Gider, Kategori/Alt Kategori, Tedarikçi, Ödeme Durumu (`Tümü / Ödendi / Kısmi / Vadeli / Vadesi Geçmiş`), Hesap.
* **Sekme 1 — Hareket Tablosu:** Özet toplamlar + tablo + **Excel (`.xlsx`)** ve **CSV (`;`)** dışa aktarma. Excel dosyasında sayfalar: *Gelirler*, *Giderler*, *Ödemeler*, *Özet*. Komisyon gelirler sayfasında ayrı sütun olarak (hesaplanmış) yer alır.
* **Sekme 2 — Tedarikçi Karnesi:** Tedarikçi kimliğine göre gruplu; dönemdeki toplam alım, ödenen, kalan borç, vadesi geçmiş tutar, birim fiyat geçmişi grafiği.

### 9.6 Ayarlar
* Komisyon oranları; POS tahsilat günü / iş günü; Online gecikme günü; Tatil günleri listesi.
* Hesaplar (ekle, açılış bakiyesi, arşivle).
* Kategoriler & Alt Kategoriler (ekle/düzenle/sabit-değişken işaretle/arşivle).
* Tedarikçiler (ekle/düzenle/varsayılan kategori/birleştir/arşivle).
* Sabit Gider Kuralları.
* Bildirimler (aç/kapat, saat, kaç gün önce, izin durumu).
* **Yedekleme:** Otomatik yedek listesi (son 7 gün, geri dön), Dışa Aktar (JSON), Geri Yükle (JSON).
* **Değişiklik Geçmişi**, **Çöp Kutusu**, **Veri Sağlığı**.
* **Örnek Demo Verisi Yükle / Temizle** (demo kayıtları `demo-` önekli kimlik taşır; "Temizle" yalnızca bunları siler, kullanıcı verisine dokunmaz. Demo yüklemeden önce otomatik yedek alınır).

---

## 10. Doğrulama Kuralları (Özet Tablo)

| Alan | Kural | Hata mesajı |
|---|---|---|
| Tutar | 0,01 ₺ – 999.999.999,99 ₺, en fazla 2 ondalık | "Geçerli bir tutar girin" |
| Komisyon oranı | 0 – 10.000 bps (%0–%100) | "Oran %0 ile %100 arasında olmalı" |
| Miktar | > 0, en fazla 3 ondalık, birim zorunlu | "Miktar için birim seçin" |
| Vade tarihi | Tamamı ödenmemişse zorunlu, `>= işlem tarihi` | "Vade tarihi işlem tarihinden önce olamaz" |
| Ödeme | `<= kalan`, tarih `>= işlem tarihi` | "Kalan borç X ₺" |
| Gider tutarı düzenleme | `>= ödenen toplam` | "Bu giderin X ₺'si ödendi; tutar bunun altına inemez" |
| Tedarikçi adı | Boş değil, normalize adı benzersiz | "'Sütaş' zaten kayıtlı" |
| Kategori adı | Aynı ebeveyn altında benzersiz | "Bu adla kategori var" |
| Virman | Kaynak ≠ hedef, tutar > 0 | "Aynı hesaba virman yapılamaz" |
| Kural günü | 1–31 | — |
| Tarih | 2000-01-01 – bugün + 5 yıl | "Tarih aralık dışında" |

---

## 11. Geliştirme, Test ve Derleme Kuralları

### 11.1 Zorunlu Unit Testler (`domain/`, `core/`, `data/`)
Her biri somut girdi/çıktı ile yazılır; testler sabit `Clock` kullanır.

* **MoneyMath / Parser / Formatter**
  * `mulDivHalfUp(123_457, 250, 10_000) == 3_086` (1.234,57 ₺ × %2,5 = 30,86 ₺)
  * `mulDivHalfUp(2, 2_500, 10_000) == 1` (0,005 → 0,01 yukarı), negatif simetri
  * Taşmada `ArithmeticException`
  * Parser: `"12.450,50" → 1_245_050`, `"12450" → 1_245_000`, `"1,234" → hata`, `"1.23,00" → hata`
  * 10.000 rastgele kayıtta satır toplamı == gösterilen toplam (property test)
* **Komisyon:** Gelir düzenleme/silme sonrası komisyon toplamı; oran ayarı değişince eski kayıtların komisyonu **değişmez**.
* **Başabaş:** `S=0`, `K<0`, `K=S`, `K>S` durumları; `K >= S ⇔ NetKâr >= 0` eşdeğerliği.
* **Dönem kıyaslaması:** 31 Mart ↔ Şubat (28/29), önceki dönem 0.
* **Sabit gider kuralı:** gün 31 → 2026-02-28, 2028-02-29, 2026-04-30; 2 ay kapalı kalma → 3 ay sırayla oluşur; tekrar çalıştırma → yeni kayıt yok; üretilen kaydı silip tekrar çalıştırma → yeniden oluşmaz; `startMonth` öncesi üretilmez; yıl geçişi (Aralık → Ocak).
* **Online tahsilat:** Bölüm 6.7'deki 6 örneğin tamamı; tatil kayması; `onlineSettlementLagDays > 0`.
* **POS tahsilat:** Cuma → Pazartesi, Cumartesi → Pazartesi, tatil öncesi gün.
* **Kısmi ödeme:** durum geçişleri VADELI → KISMI → ODENDI; fazla ödeme reddi; ödeme silince durum geri döner; tutarı ödenenin altına indirme reddi.
* **Bakiye:** açılış tarihi öncesi hareketler hariç; virman toplam bakiyeyi değiştirmez; zincirleme sayım düzeltmeleri.
* **Nakit projeksiyonu:** vadesi geçmiş kalan bugüne düşer; sanal sabit gider ayın son gününe kırpılır; ilk negatif gün doğru.
* **Tedarikçi normalizasyonu:** "Sütaş", "SÜTAŞ", "sutas", " Sütaş. " → `sutas`; "İnci" / "inci" / "INCI" → `inci`.
* **Depolama:** yazma ortasında kesinti simülasyonu (AtomicFile), bozuk JSON → `corrupt/`'a taşındı + salt okunur mod; 7 günlük yedek rotasyonu; boş veri seti dolu yedeği ezmez; dışa aktar → içe aktar gidiş-dönüşte veri birebir aynı.
* **Geri Al / Geçmiş:** silme → geri al → kayıt birebir aynı; grup işlemi tek adımda geri alınır; Çöp Kutusu 30 gün temizliği.
* **Dışa aktarım:** CSV'de `;` ayraç, BOM, alan içinde `;` ve `"` kaçışı, formül enjeksiyonu koruması; XLSX'in geçerli ZIP/XML olduğu ve tutar hücrelerinin sayısal tipte olduğu (dosya yeniden okunarak doğrulanır).

### 11.2 UI / Enstrümantasyon Testleri
* Açılış ekranı ile ilk karenin aynı arka plan renginde olması (`#F4F6FB`); telefon (1440×3120) ve tablet emülatöründe tüm ekranların açılması.
* Gelir girişi → Kokpit KPI'larının güncellenmesi; silme → Geri Al.
* Bildirim izni reddedildiğinde uygulamanın çökmemesi.
* Ekran döndürme / süreç öldürülüp geri gelme sonrası form durumunun korunması (`SavedStateHandle`).

### 11.3 Derleme
1. `./gradlew assembleDebug` ve `./gradlew assembleRelease` hatasız APK üretmeli; `./gradlew test lint` temiz geçmeli (lint uyarıları hata sayılır: `warningsAsErrors = true`).
2. Release: R8 küçültme açık; `kotlinx.serialization` için gerekli keep kuralları eklenmeli (serileştirilebilir sınıfların adları/alanları korunmalı) ve release APK üzerinde **yedek dışa aktar → içe aktar** testi yapılmalı.
3. İmzalama bilgileri `keystore.properties` dosyasından okunur; dosya sürüm kontrolüne eklenmez.
4. `INTERNET` izni manifest'te bulunmamalı (`tools:node="remove"` ile kütüphanelerden gelenler de kaldırılır).

### 11.4 Kabul Kontrol Listesi
- [ ] Kod tabanında para için tek bir `Double`/`Float` alanı veya hesabı yok (`grep` ile doğrulanır; yalnızca UI yüzde/grafik gösterimi istisna).
- [ ] Komisyon için saklanan bir gider kaydı yok; gelir düzenleme/silme sonrası tüm toplamlar doğru.
- [ ] Başabaş `(Net Gelir − Değişken) / Sabit` ile hesaplanıyor.
- [ ] CSV `;` ayraçlı ve Türkçe Excel'de sütunlar doğru açılıyor; XLSX'te tutarlar sayı olarak toplanabiliyor.
- [ ] 31'ine ayarlı kural Şubat'ta 28/29'una düşüyor; 2 ay açılmayan uygulamada kaçan aylar oluşuyor, mükerrer oluşmuyor.
- [ ] Veri yıllara bölünmüş; son 7 günün yedeği var; bozuk dosyada veri kaybı yok.
- [ ] "Sütaş" ve "sutas" aynı tedarikçi; Sütaş artık kategori değil.
- [ ] Bakiye gerçek açılış bakiyesinden hesaplanıyor; Online Pzt–Çar → Perşembe, Per–Paz → Pazartesi tahsilatı doğru.
- [ ] Nakit projeksiyonu güncel bakiyeden başlayıp gün gün ilerliyor.
- [ ] Kısmi ödeme yapılabiliyor; kalan borç her yerde doğru görünüyor.
- [ ] Vade hatırlatması internetsiz çalışıyor; izin reddinde çökme yok.
- [ ] Her silme/düzenleme geri alınabiliyor; Çöp Kutusu ve Değişiklik Geçmişi çalışıyor.
- [ ] Android 13+'ta tek renkli tema ikonu görünüyor; açılış ekranı ile uygulama aynı açık zeminde.
- [ ] Galaxy S26 Ultra'da (dikey) alt gezinme ve tek sütun düzeni; tablette rail ve çok sütun düzeni.

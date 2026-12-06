# HARECAD — Android için 2D CAD (Kotlin + Jetpack Compose)

Samsung DeX'te klavye ve fare ile çalışacak şekilde tasarlandı.

## Derleme

1. Android Studio'da **Open** ile bu klasörü aç (Gradle wrapper'ı otomatik oluşturulur).
2. Gradle sync bitince telefonu/tableti bağla (veya emülatör) ve **Run**.
3. DeX'te açmak için uygulamayı DeX moduna geçince başlat; pencere yeniden boyutlanabilir.

### GitHub Actions ile derleme (Android Studio olmadan)

1. Projeyi yeni bir GitHub deposuna yükle.
2. Repo'da **Actions → Build APK** çalışır (veya **Run workflow**).
3. Bitince çalışmanın altındaki **Artifacts** bölümünden `MiniCAD-debug-apk` dosyasını indir, APK'yı cihaza kur.

Derleme hata verirse log'u (Actions sayfasındaki kırmızı adım) kopyalayıp bana gönder.

Sürümler (AGP 8.5.2, Kotlin 2.0.20, Compose BOM 2024.09.00) Android Studio'nun önerdiği güncel sürümlerle değiştirilebilir.

## Arayüz

Netcad tarzı koyu tema: üstte sekmeli ribbon (Dosya, Giriş, Düzenle, Görünüm), solda Katman Yöneticisi, ortada siyah çizim alanı, altta durum çubuğu.

## Nokta yakalama çubuğu

Ribbon'un altında: **Nesne (F3)** ana anahtarı ve türler: Uç, Orta, Merkez, Çeyrek, Nokta, Kesişim, Yakın; ayrıca Izgara (F9) ve Ortho (F8). Aktif olanlar mavi zeminle vurgulanır; imleçte türüne göre işaret çıkar (kare = uç, üçgen = orta, daire = merkez, eşkenar dörtgen = çeyrek, X = kesişim).

## Dosya açma

**Dosya → Aç (DXF)** ya da Ctrl+O. ASCII DXF okunur: LINE, CIRCLE, POINT, ARC, LWPOLYLINE, POLYLINE, TEXT, MTEXT. Katman adları ve renkleri korunur. Desteklenmeyenler (INSERT, HATCH, SPLINE, ölçüler vb.) atlanır ve açılışta listelenir. Yaylı polyline kenarları düz çizgi olur. İkili (binary) DXF desteklenmez. Büyük (UTM gibi) koordinatlarda hassasiyet için yerel orijin kullanılır; durum çubuğu ve DXF kaydı gerçek koordinatları verir.

## Kısayollar

| Tuş | İşlev |
| --- | --- |
| V / L / P / A / N / R / C / T | Seç / Çizgi / Çoklu doğru / Alan / Nokta / Dörtgen / Daire / Yazı |
| M / I / X / K / W | Kaydır / Obje özellikleri / XYZ sor / Cetvel / Pencere büyüt |
| Sol tık | Nokta koy / seç |
| Sağ tık, Enter | Çoklu doğru ve alanı bitir |
| Esc | İptal, ikinci basışta Seç aracına dön |
| Delete | Seçili nesneyi sil |
| Tekerlek | Fare konumuna zoom |
| Orta tuş + sürükle | Kaydır (pan) |
| Home | Limit bul (hepsini sığdır) |
| F3 / F8 / F9 | Nesne yakalama / Ortho / Izgara |
| Ctrl+Z, Ctrl+Y | Geri al / Yinele |
| Ctrl+O / Ctrl+S | DXF aç / DXF kaydet |

## Yazı

**Giriş → Yazı** (T): yerini tıkla, metni, yüksekliği (çizim birimi) ve açıyı gir. Yazılar katman rengiyle çizilir, seçilir, taşınır, silinir, Obje Özellikleri'nde görünür ve "Ekleme" yakalamasıyla yerleştirme noktasına yakalanır. DXF'te TEXT ve MTEXT (çok satırlı, hizalama ve açı dahil) okunur; MTEXT biçim kodları (yazı tipi, renk, \\P satır sonu, \\U+XXXX Unicode) ve %%c %%d %%p sembolleri düz metne çevrilir. DXF'e TEXT/MTEXT olarak yazılır, Türkçe karakterler \\U+XXXX ile korunur. Yazı tipi tek (sistem) fonttur.

## Katmanlar

Sol panelde: satıra tıkla = geçerli katman, renk noktası = sıradaki renk, göz = göster/gizle, kilit = seçilemez. + ile yeni katman, − ile geçerli katmanı sil (0 ve dolu katmanlar silinmez). DXF'e katman adlarıyla kaydedilir.

## Dosya yapısı

- `Model.kt`: şekiller, katmanlar, hit-test, geri al/yinele
- `CadState.kt`: zoom/pan, snap, araç mantığı
- `CadScreen.kt`: Canvas çizimi, fare/klavye girişi, durum çubuğu
- `Ribbon.kt`: ribbon sekmeleri, ikonlar, hızlı erişim çubuğu
- `LayerPanel.kt`: Katman Yöneticisi
- `SnapBar.kt`: nokta yakalama çubuğu ve imleç işaretleri
- `Theme.kt`: koyu tema renkleri
- `Dxf.kt`: DXF dışa aktarma
- `DxfImport.kt`: DXF içe aktarma
- `MainActivity.kt`: dosyaya kaydetme

## Sıradaki adımlar (öneri)

Koordinat girişi (komut satırı: `100,50`), katmanlar ve renkler, yay/elips, ölçü (dimension), taşıma/kopyalama/döndürme/ayna, proje dosyası (JSON) kaydet/aç, DXF içe aktarma.

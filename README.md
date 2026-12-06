# MiniCAD — Android için 2D CAD (Kotlin + Jetpack Compose)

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

## Kısayollar

| Tuş | İşlev |
| --- | --- |
| V / L / R / C / P | Seç / Çizgi / Dikdörtgen / Daire / Polyline |
| Sol tık | Nokta koy / seç |
| Sağ tık, Enter | Polyline'ı bitir / çizgi zincirini bitir |
| Esc | İptal |
| Delete | Seçili nesneyi sil |
| Tekerlek | Fare konumuna zoom |
| Orta tuş + sürükle | Kaydır (pan) |
| Home | Tümünü sığdır |
| F3 / F8 / F9 | Nesne yakalama / Ortho / Izgara yakalama |
| Ctrl+Z, Ctrl+Y | Geri al / Yinele |

## Dosya yapısı

- `Model.kt` — şekiller, hit-test, geri al/yinele geçmişi
- `CadState.kt` — zoom/pan, snap (ızgara + uç/orta/merkez), araç mantığı
- `CadScreen.kt` — Canvas çizimi, fare/klavye girişi, araç çubuğu, durum çubuğu
- `Dxf.kt` — DXF (LINE, CIRCLE) dışa aktarma
- `MainActivity.kt` — Storage Access Framework ile dosyaya kaydetme

## Sıradaki adımlar (öneri)

Koordinat girişi (komut satırı: `100,50`), katmanlar ve renkler, yay/elips, ölçü (dimension), taşıma/kopyalama/döndürme/ayna, proje dosyası (JSON) kaydet/aç, DXF içe aktarma.

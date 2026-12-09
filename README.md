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

Netcad tarzı koyu tema: üstte sekmeli ribbon (Dosya, Giriş, Düzenle, Harita, Çıktı, Görünüm), solda Katman Yöneticisi, ortada siyah çizim alanı, altta komut satırı ve durum çubuğu.

## Nokta yakalama çubuğu

**Nesne (F3)** ana anahtarı ve türler: Uç, Orta, Merkez, Çeyrek, Nokta, Kesişim, Yakın, Ekleme, **Dik**; ayrıca Izgara (F9) ve Ortho (F8). Aktif olanlar mavi zeminle vurgulanır. Dik yakalama, bir önceki noktadan nesneye inen dikmenin ayağını bulur (varsayılan kapalıdır, çubuktan açın).

## Düzenleme araçları

Kaydır (M), Kopyala (O), Döndür (D), Ölçekle (S), Paralel Al (B), Kes (E), Uzat (U), Parçala, Yay (Y, 3 nokta).

- **Seçim:** tıkla; **pencere**: soldan sağa sürükle = tamamen içindekiler, sağdan sola = dokunanlar; Shift ile ekle/çıkar; Ctrl+A hepsi.
- Kaydır/Kopyala/Döndür/Ölçekle: nesneleri seç → Enter ya da sağ tık ile onayla (önceden seçiliyse doğrudan başlar) → taban noktası → hedef.
- Döndür: merkez → başlangıç yönü → yeni yön (ya da açıyı yazıp Enter). Ölçekle: merkez → referans → yeni uzaklık (ya da çarpanı yazıp Enter).
- Paralel Al: nesneyi tıkla → tarafı tıkla (mesafe = tıklanan noktaya uzaklık) ya da mesafeyi yazıp Enter (taraf: fare konumu). Çizgi, daire, yay, dörtgen, çoklu doğru desteklenir.
- Kes / Uzat: yalnız çizgilerde; diğer nesneleri kesen çizgiler, daire ve yaylar sınır olur. Dörtgen ve çoklu doğruyu önce **Parçala** ile çizgilere ayırın.

## Komut satırı

Sayı ya da koordinat yazmaya başlayın, Enter ile uygulanır. Yatay eksen **Y**, düşey eksen **X** (Harita → Sistem'den X,Y düzenine çevrilebilir). Ondalık için nokta kullanın.

| Yazı | Anlamı |
| --- | --- |
| `y,x` | Mutlak koordinat (gerçek koordinat; boş çizimde büyük değerler yerel orijini kurar) |
| `@dy,dx` | Son noktaya göre |
| `mesafe<açı` | Son noktaya göre kutupsal (açı derece, doğudan saat yönünün tersi) |
| `sayı` | Daire yarıçapı, paralel mesafe, döndürme açısı, ölçek çarpanı; çizgi/kaydır gibi araçlarda fare yönünde mesafe |

## Nokta dosyası ve kot

**Dosya / Harita → Nokta Dosyası Aç**: TXT, CSV, NCN. Ayraç boşluk, sekme, virgül ya da noktalı virgül. Sütun düzeni seçilir (No Y X Z, No X Y Z, Y X Z, ...) ve ilk noktalar önizlenir. Noktalar "NOKTA" katmanına, numara ve kotuyla eklenir; Harita sekmesinden **Nokta No** ve **Kot** yazıları açılıp kapanır. DXF'te POINT'in Z değeri okunur/yazılır. **Nokta Listesi Kaydet** "No Y X Z" metni üretir.

## Koordinat sistemleri

**Harita → Sistem**: ITRF96 ya da ED50, TM 3° (DOM 27–45) ya da UTM 6° (DOM 27, 33, 39, 45). Tanımlıysa durum çubuğunda enlem/boylam görünür, XYZ Sor enlem/boylam da verir. **Dönüştür**: tek nokta hesaplayıcı ve tüm çizimi hedef sisteme dönüştürme (geri alınamaz). ED50 ↔ ITRF96 için Türkiye'ye ait tek bir 7 parametreli dönüşüm (EPSG:1784) kullanılır; doğruluk yaklaşık 2 m'dir. Tapu/kadastro işleri için resmi dönüşüm yazılımı kullanın.

## Pafta çıktısı

**Çıktı** sekmesi: Pafta Ayarları (A4–A0, yatay/dikey, ölçek 1/250 … 1/10000, proje/pafta adı, çizen), Pafta Yerleştir (merkezi tıkla), Otomatik Sığdır, Çerçeve. **Pafta PDF**: ölçekli çizim, çerçeve, koordinat ağı ve değerleri, köşe koordinatları, kuzey oku ve antet. Çizim biriminin metre olduğu varsayılır. **Alan Listesi PDF**: kapalı alanların alan/çevre tablosu ve köşe koordinatları.

## Çoklu proje

Aynı anda birden fazla proje açılabilir. **Dosya → Yeni Proje** (Ctrl+N) yeni proje açar; **Aç (DXF)** dosyayı yeni projede açar (aktif proje boş ve adsızsa onu kullanır). İki ya da daha fazla proje açıkken yakalama çubuğunun altında bir **Projeler** çubuğu çıkar: ada tıklayınca projeye geçilir (Ctrl+Tab sıradakine geçer), × projeyi kapatır, adın yanındaki • kaydedilmemiş değişiklik demektir. Her projenin kendi çizimi, katmanları, görünümü, seçimi ve geri al geçmişi vardır.

**Dosya → Projeyi Kapat** (Ctrl+W): kaydedilmemiş değişiklik varsa "Kaydet / Kaydetme / İptal" sorulur; Kaydet'te dosya konumu seçilir, kayıt tamamlanınca proje kapanır. Son proje kapatılınca boş yeni bir proje açılır.

**Projeye Taşı / Projeye Kopyala** (Dosya ve Düzenle sekmeleri): önce nesneleri seçin, sonra hedef projeyi seçin (ya da "Yeni proje"). Katmanlar adlarıyla eşlenir (hedefte yoksa oluşturulur), gerçek koordinatlar korunur; iki projenin koordinat sistemi de tanımlı ve farklıysa nesneler dönüştürülür.

## Dosya açma

**Dosya → Aç (DXF)** ya da Ctrl+O. ASCII DXF okunur: LINE, CIRCLE, POINT, ARC, LWPOLYLINE, POLYLINE, TEXT, MTEXT. Katman adları ve renkleri korunur. Desteklenmeyenler (INSERT, HATCH, SPLINE, ölçüler vb.) atlanır. Yaylı polyline kenarları düz çizgi olur. İkili (binary) DXF desteklenmez. Büyük (UTM gibi) koordinatlarda hassasiyet için yerel orijin kullanılır; durum çubuğu ve DXF kaydı gerçek koordinatları verir.

## Kısayollar

| Tuş | İşlev |
| --- | --- |
| V / L / P / A / N / R / C / Y / T | Seç / Çizgi / Çoklu doğru / Alan / Nokta / Dörtgen / Daire / Yay / Yazı |
| M / O / D / S / B / E / U | Kaydır / Kopyala / Döndür / Ölçekle / Paralel / Kes / Uzat |
| I / X / K / W | Obje özellikleri / XYZ sor / Cetvel / Pencere büyüt |
| Sol tık / sürükle | Nokta koy, seç / pencere seçimi |
| Sağ tık, Enter | Seçimi onayla, çoklu doğru ve alanı bitir |
| Esc | İptal, ikinci basışta Seç aracına dön |
| Delete | Seçili nesneleri sil |
| Tekerlek / orta tuş + sürükle | Zoom / kaydır |
| Home | Limit bul |
| F3 / F8 / F9 | Nesne yakalama / Ortho / Izgara |
| Ctrl+Z, Ctrl+Y, Ctrl+A | Geri al / Yinele / Hepsini seç |
| Ctrl+O / Ctrl+S | DXF aç / DXF kaydet |
| Ctrl+N / Ctrl+W / Ctrl+Tab | Yeni proje / projeyi kapat / sıradaki proje |

## Yazı ve katmanlar

Yazı (T): yerini tıkla, metni, yüksekliği ve açıyı gir; TEXT/MTEXT okunur ve yazılır. Katman Yöneticisi: satıra tıkla = geçerli katman, renk noktası = sıradaki renk, göz = göster/gizle, kilit = seçilemez.

## Dosya yapısı

- `Model.kt`: şekiller, dönüşümler, hit-test, belge ve geri al/yinele
- `Edit.kt`: paralel, kes, uzat, dik ayak, kesişim yardımcıları
- `CadState.kt`: zoom/pan, snap, araçlar, komut satırı, seçim
- `CadScreen.kt`: Canvas, fare/klavye, komut satırı, durum çubuğu
- `Ribbon.kt`, `SnapBar.kt`, `LayerPanel.kt`, `Dialogs.kt`, `Theme.kt`: arayüz
- `Geo.kt`: TM projeksiyonu, ED50 ↔ ITRF96
- `PointFile.kt`: nokta dosyası okuma/yazma
- `Pafta.kt`: pafta PDF ve alan listesi
- `Dxf.kt`, `DxfImport.kt`: DXF yazma/okuma
- `Projects.kt`: çoklu proje, proje çubuğu, kapatma ve aktarma pencereleri
- `FileIo.kt`, `MainActivity.kt`: dosya açma/kaydetme

## Henüz yok

DWG, NCZ yazma, DGN, LAS/LAZ, WMS/WFS altlıkları, parsel/imar sorguları, kes/uzat için çoklu doğru desteği.


## NCZ içe aktarma (salt okunur)
`Dosya > Aç (DXF/NCZ)` ile Netcad `.ncz` dosyası yeni projede açılır. Biçim resmi belge olmadan, örnek NCZ ile DXF karşılığı kıyaslanarak çözüldü.
- Okunanlar: doğru, çoklu doğru (ilk=son nokta ise kapalı), yazı (konum, yükseklik, açı), nokta (etiketiyle), katman adları.
- Atlananlar: tanınmayan nesne türleri (ör. tür 4, 6, 13: yay/sembol benzeri) – sayıları açılışta raporlanır. Tarama (hatch) okunmaz.
- Katman renkleri tahminidir; yazı konumu Netcad'dekiyle aynıdır.
- NCZ'ye yazma DENEYSELDİR (`Dosya > NCZ Kaydet (deneysel)`): önce bir NCZ açılmış olmalı; onun başlığı şablon olur ve her zaman YENİ bir `*_yeni.ncz` yazılır. Netcad ile sınanmadı; uzamsal dizin düğümleri yazılmaz, Netcad dosyayı açmazsa DXF kaydını kullanın. Değişmemiş nesneler özgün baytlarıyla, yeni/değişen doğru-yazı-nokta şablondan, değişen çoklu doğru/daire/yay doğru parçaları olarak yazılır; sonradan eklenen katmanlar NC_DEFAULT'a düşer.


## Dokunmatik ekran
- İki parmağı birlikte hareket ettirmek ekranı kaydırır (pan).
- İki parmağı açıp kapatmak yakınlaştırır / uzaklaştırır; yakınlaştırma iki parmağın ortasına göre yapılır.
- Tek parmak: Seç aracında basılı sürükleyerek kutu seçimi; çizim araçlarında parmak kalkınca tıklama (imleç parmakla birlikte hareket eder, hassas yerleştirme için).
- İkinci parmak değince başlamış tek parmak işlemi iptal edilir, yanlışlıkla nokta konmaz.


## Etiket göstergeleri (Görünüm sekmesi > Etiketler)
- Nokta Adları, Nokta Kotları, Alan Değerleri (kapalı nesnelerin m² değeri): tek tek açılıp kapanır. Projedeki yazı nesneleri bu düğmelerden etkilenmez. Nokta kotları varsayılan olarak kapalıdır. Pafta PDF'i aynı ayarları kullanır.

## NCZ açılış düzeltmeleri
- Katman adları katman tablosundan okunur (önceki sürümde tablo atlanıyor, bütün katmanlar "KATMAN n" ve beyaz geliyordu).
- Yazı yüksekliği doğrudan kayıttan okunur (örnek dosyada DXF ile 1092/1095 uyumlu).
- Katman renkleri Netcad'in 16'lı renk indeksine göre TAHMİNİ eşlenir; yanlışsa katman panelinden değiştirin.


## Katman rengi (RGB)
- Katman panelinde renk noktasına tıklayınca renk penceresi açılır: renk alanı + ton çubuğu (sürükleyerek), sağda Renk Paleti / HSB / RGB(+A) / CMYK bölümleri, altta yeni ve eski renk, #RRGGBB kodu, Tamam. Hepsi birbiriyle eşitlenir.
- Renkler RGB olarak saklanır; DXF'e hem en yakın AutoCAD rengi (62) hem gerçek RGB (420) yazılır, DXF açılışında 420 varsa o kullanılır.

## Katman grupları
- `@tabaka` ana tabaka, `@tabaka_alttabaka` alt tabakadır. Katman panelinde ana tabaka başlığı altında girintili görünür; ▾/▸ ile daraltılır.
- Ana tabakanın göz ve kilit simgesi tüm alt tabakaları aynı duruma getirir. Ana tabaka olarak ayrı katman yoksa `@tabaka` adıyla otomatik grup başlığı oluşur.

## NCZ doğru düzeltmesi
- Doğruların başlangıç ve bitiş noktaları kaydın 3. ve 81. baytlarından okunur (45-76 arası yalnızca sınır kutusudur); önceki sürümde eğimli doğrular köşegen olarak yanlış açı ve uzunlukla geliyordu.


## Alan adı
- Kapalı çoklu doğru (alan) nesnelerinin bir alan adı olur (ör. parsel `4792/1`, yapı `YAPI2`). NCZ açılırken alan adları dosyadan okunur (örnek dosyada 3306 ad).
- `Düzenle > Alan Adı` ile seçili kapalı alanlara ad verilir; Obje Özellikleri'nde görünür.
- `Görünüm > Etiketler > Alan Adları` adı, `Alan Değerleri` m² değerini alanın ortasına yazar. İkisi bağımsız açılıp kapanır; ikisi açıksa üst üste yazılır.
- DXF kaydında çoklu doğrular artık POLYLINE olarak yazılır (önceden tek tek doğru parçalarıydı); alan adı HARECAD genişletilmiş verisinde (1001/1000) saklanır ve HARECAD'de açılınca geri gelir.


## Çizgi tipi ve katman paneli
- Her katmanın satırında küçük bir çizgi tipi kutusu vardır; tıklayınca liste açılır: Sürekli, Kesikli, Noktalı, Kesik-Nokta, Eksen, Gizli, Hayalet. Katmandaki tüm doğru, çoklu doğru, dörtgen, daire ve yaylar bu tiple çizilir (desen ekran pikseli cinsindendir, yakınlaşınca değişmez).
- DXF'e LTYPE tablosu ve katmanın çizgi tipi yazılır; DXF açılışında katman çizgi tipi okunur. NCZ açılışında çizgi tipi okunmaz (Sürekli gelir). Pafta PDF'i şimdilik sürekli çizgi kullanır.
- Katman paneli çizim alanının ÜSTÜNDE durur: panelin sağ üstündeki ◀/▶ tutamağı ya da `Görünüm > Katmanlar` ile gizlenip gösterilir. Gizlenince çizim yerinden oynamaz, panelin altında kalan kısım görünür olur. "Limit Bul" gibi sığdırma işlemleri paneli hesaba katar.

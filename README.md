# EMS Çalışan Yönetim Sistemi

CEN317 Engineering Design · Java 21 · Spring Boot · PostgreSQL · ECharts

## Başlangıç

Docker Desktop açıkken `baslat.command` dosyasına çift tıklayın. Giriş adresi:
http://localhost:8080/login.html. Girişten sonra ortak çalışma alanı açılır.
Kapatmak için başlatma penceresinde Ctrl+C veya `durdur.command` kullanın.

## FastAPI API'si

FastAPI servisi aynı PostgreSQL şemasını kullanır; Flyway migration'ları
`src/main/resources/db/migration` altında tek kaynak olarak kalır. Veritabanını ve
migration'ları hazırladıktan sonra FastAPI'yi `http://localhost:8000` üzerinde başlatabilirsiniz.
FastAPI API'si mevcut Spring tabanlı web arayüzünün yerine geçmez; arayüz 8080'de çalışır.

Windows PowerShell'den:

```powershell
Copy-Item .env.example .env
# .env içindeki EMS_SECRET_KEY değerini rastgele bir değerle değiştirin.
docker compose up -d db
docker compose --profile migrate run --rm migrate
bash scripts/database.sh configure
docker compose --profile api up --build -d backend
```

`.env` içindeki `EMS_APP_DB_PASSWORD` değeri `scripts/database.sh configure` tarafından
kullanılan yerel geliştirme parolasıyla aynı olmalıdır. Yeni veritabanına örnek kullanıcı
eklemek için mevcut geliştirme seeder'ını bir kez çalıştırın:

```powershell
$env:DB_USERNAME = "ems_app"
$env:DB_PASSWORD = "ems_app_dev_password"
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Seeder tamamlandıktan sonra Spring sürecini durdurabilir ve FastAPI'yi 8000 portunda
kullanabilirsiniz. API dokümantasyonu `http://localhost:8000/docs` adresindedir.

| Görev | E-posta | Geliştirme parolası |
| --- | --- | --- |
| Sistem admin | admin@ems.local | Dev12345! |
| İnsan kaynakları | hr@ems.local | Dev12345! |
| İkinci İK | hr2@ems.local | Dev12345! |
| BT yöneticisi | manager.it@ems.local | Dev12345! |
| BT çalışanı | employee.it@ems.local | Dev12345! |
| İK departmanı çalışanı | employee.hrd@ems.local | Dev12345! |

Hesap değiştirmek için Çıkış yap düğmesini kullanın. Bunlar yalnızca örnek veri hesaplarıdır.
Uygulama 127.0.0.1 adresinde, yerel bilgisayardan erişilecek şekilde yapılandırılmıştır.

## Modüller

1. **Ana sayfa:** kişisel izin bakiyesi, bekleyen işler ve role göre ekip/hesap göstergeleri.
2. **Çalışanlar:** İK için ekleme/düzenleme/işten ayrılış; yöneticinin kendi ekibini görmesi.
   Arama, departman/durum filtresi, sayfalama, görev geçmişi ve izin hakkı tanımı.
3. **Departmanlar:** İK için departman bilgileri ve yönetici atama. Diğer kullanıcılar referans
   adlarını görür; yöneticiler yalnızca kendi departmanının ayrıntılarını alır.
4. **Ücretler:** kendi ücretini görme; İK'nın başkaları için gerekçeli ve geçerlilik tarihli
   değişiklik yapması. Gelecek tarihli ücret bugün geçerli ücreti değiştirmez.
5. **Performans:** İK'nın değerlendirme dönemi açması; İK/yöneticinin yetkili olduğu çalışan
   için taslak hazırlaması, beş yetkinliği 1–5 puanlaması, hedef ve geri bildirim eklemesi.
   Taslak çalışana ve grafiklere görünmez; yayımlanan değerlendirme kilitlenir.
6. **İzinler:** taslak, gönderme, yönetici ve İK kararı, gerekçeli ret, iptal ve bakiye iadesi.
   Karar penceresinde aynı tarihlerde izinli farklı ekip çalışanlarının sayısı gösterilir.
7. **Ekip takvimi:** yetki kapsamındaki bekleyen ve onaylı izinler; İK'nın tanımladığı tam gün
   şirket tatilleri. Özel talep gerekçeleri/yorumları takvimde paylaşılmaz.
8. **Bildirimler ve işlem geçmişi:** uygulama içi bildirimler, okundu işareti, yetkiye göre
   işlem kaydı. Parola ve ücret tutarları işlem açıklamalarına yazılmaz.
9. **Hesap yönetimi:** adminin rol ataması, askıya alma/etkinleştirme ve parola yenilemesi.
   Yeni çalışan hesabını İK, çalışan kaydıyla oluşturur; ek yetkileri admin atar.
10. **Raporlar:** dönem karşılaştırması, grafik ekranı, CSV ve gerçek XLSX çıktıları;
    tarayıcının yazdır/PDF seçeneği. Ücret raporu yalnızca İK'ya açıktır.
11. **Profilim:** kişisel telefon/açıklama düzenleme, parola değişikliği, görev ve izin hakkı geçmişi.

## İş kuralları

- Kendi iznini onaylama, kendi performansını değerlendirme ve kendi maaşını değiştirme yoktur.
- Yönetici rolü tek başına departman erişimi sağlamaz; ayrıca departmana atanmış olmalıdır.
- Admin kendi rolünü/durumunu değiştiremez. Son aktif adminin devre dışı bırakılması korunur.
- Atanmış yöneticinin rolü kaldırılmadan/hesabı askıya alınmadan önce departman ataması kaldırılır.
- Bekleyen izin varken departman değiştirilemez. İşten ayrılış için bekleyen ve gelecek onaylı
  izinler sonuçlandırılmalıdır. Kayıtlar silinmez.
- Yıllık izin gönderimde rezerve edilir; ret/iptalde iade edilir. Onayda ikinci kez düşülmez.
- Ek yıllık hak, çalışan/yıl başına bir defa ve yalnızca içinde bulunulan yıl için tanımlanır.
  Mevcut bakiye korunur; otomatik yıllık hak hesabı/devir veya mevzuat hesabı yapılmaz.
- Hafta sonları ve şirket takvimine girilmiş tam gün tatiller iş günü hesabından çıkarılır.
  Tatiller otomatik olarak dışarıdan alınmaz. İzni kapsayan tarihe sonradan tatil eklenemez;
  böylece eski gün sayısı ve bakiye sessizce değişmez.
- Değerlendirmeler yalnızca açık ve son tarihi geçmemiş dönemde yazılabilir.
  Taslaklar bitmeden dönem kapatılamaz; yayımlanmış kayıt düzenlenemez.
- Güncellemelerde sürüm kontrolü ve işlemsel kilitler kullanılır; eski ekranla güncelleme 409 alır.

## Geçmiş veriler

V4 migrasyonu mevcut kayıtları silmeden yeni tabloları ve alanları ekler. Önceki maaş ve
unvan değişiklikleri bilinmediğinden yalnızca etiketli açılış kayıtları oluşturulur.
Eski izin/performans kayıtlarının departmanı migrasyon sırasındaki departman olarak alınır;
geçmişte yapılmış fakat kaydedilmemiş transferler geriye dönük tahmin edilmez.
Yeni performans kayıtları oluşturulduğu departmanı saklar. İzin kaydının departmanı gönderimde
sabitlenir. Bu sayede sonradan transfer geçmiş raporları yeni departmana taşımaz.

## Güvenlik

Form girişi, oturum, CSRF, HttpOnly/SameSite=Lax çerez ve 30 dakika hareketsizlik süresi kullanılır.
Her istekte hesap durumu, roller ve yönetilen departman yeniden yüklenir. Parola/durum değişikliği
eski oturumları kapatır; rol değişikliği sonraki istekte uygulanır. Giriş/çıkış da kayda alınır.
Ücret, parola özeti ve hesap rolleri genel çalışan yanıtlarında bulunmaz.

İstek gövdeleri doğrulanır, SQL değerleri parametrelerle bağlanır, ekran verileri textContent ile
çizilir. CSV formül başlangıçları etkisizleştirilir; XLSX metinleri formül yerine metin hücresidir.

Bu sürüm yerel ders projesidir. İnternete yayınlamadan önce HTTPS, güvenli çerez, dağıtım/backup
politikasının işletilmesi, erişim sınırlandırma ve dış güvenlik incelemesi ayrıca gerekir.

## Çalıştırma ve test

```sh
docker compose up -d --wait
bash scripts/database.sh configure
mvn spring-boot:run -Dspring-boot.run.profiles=dev
mvn clean test
cd src/test/js
npm ci
npm test
```

Çalıştırılabilir JAR üretmek için `mvn package`; Java 21 ile `java -jar target/ems-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=dev`.
Farklı veritabanı için DB_URL, DB_USERNAME, DB_PASSWORD; farklı port için --server.port kullanılabilir.

Veri şemasını Flyway yönetir. Uygulanmış migrasyonlar düzenlenmez; yeni değişiklikler yeni V dosyasına eklenir.
Geliştirme verisi yalnızca boş veritabanında üretilir. Mevcut verilerin üzerine örnek veri yazılmaz.

## Kodun organizasyonu

- domain ve workflow: temel modeller, izin durum makinesi, sürüm alanları.
- service/LeaveRequestService: izin iş kuralları ve bakiye işlemleri.
- service/ManagementService: çalışan, departman, ücret, hesap, değerlendirme ve çalışma alanı işlemleri.
- service/ActivityService ve LeaveActivityService: işlem kaydı ve bildirimler; iş işlemiyle aynı transaction.
- service/ExportService: yetkiye göre rapor sorgusu, güvenli CSV/XLSX.
- security: tek rol/izin matrisi, kaynak politikaları ve oturum yenileme filtresi.
- web: doğrulanan girdiler, adlandırılmış yetki politikaları ve yanıtlar; entity/parola özeti dışarı verilmez.
- resources/static: ortak shell, çalışma alanı, izin ekranı ve grafikler; ek frontend kurulumu gerekmez.
- backend/app: mevcut PostgreSQL çalışan/departman/rol şemasına bağlanan FastAPI API'si.

Temel domain işlemlerinde JPA; sayfalı yönetim sorguları, tarihçeler ve raporlarda parametreli JDBC
kullanılır. İkisi aynı veri kaynağı ve Spring transaction yönetimi altında çalışır.

Veritabanı kurulumu, yedekleme, geri yükleme ve bütünlük testleri için [veritabanı kılavuzunu](docs/veritabani.md) kullanın.

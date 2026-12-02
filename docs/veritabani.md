# EMS veritabanı

FastAPI uygulaması PostgreSQL 16 kullanır. Docker Compose veritabanını bilgisayara `127.0.0.1:55432` üzerinden açar; konteyner içi port 5432'dir. Yerel portu değiştirmek için `EMS_DB_PORT` ortam değişkenini ayarlayın.

## Veriler ve ilişkiler

[Tablo ilişkileri](er-diagram.mermaid) çalışan, departman, izin ve değerlendirme tablolarının bağlantılarını gösterir. Flyway `database/migrations` altındaki migration'ları sırayla uygular.

- Her çalışanın temel çalışan rolü vardır. Departmana atanan yöneticinin hesabı aktif ve rolü uygun olmalıdır. Çalışan bulunan sistemde en az bir aktif sistem yöneticisi kalır.
- Yıllık izin gönderimindeki kesinti, ret veya iptaldeki iade ve ek izin hakkı çalışanın bakiyesiyle aynı işlemde kaydedilir. Hareketler işlem türünü, gün farkını, yeni bakiyeyi ve uygulama işlemlerinde sorumlu kişiyi gösterir.
- Eski çalışanların ilk hareketi, geçiş anındaki izin bakiyesidir. Önceki hareketlerin ayrıntısı bilinmiyor. Eski performans kayıtları için eksik dönemler kapalı olarak eklenir. Bu dönemlerin son tarihi, ilgili kayıtlardaki son güncellemeden alınır.
- Maaş, görev, izin hakkı ve işlem geçmişi sonradan düzenlemeye veya silmeye kapalıdır. Yayınlanmış değerlendirmeler kilitlenir. Taslak değerlendirme içeren dönem kapanamaz.
- `v_leave_balance_reconciliation` hareketlerin toplamını kullanılabilir bakiye ile karşılaştırır. `v_current_salaries`, İstanbul saatine göre geçerli son maaş kaydını gösterir. Geçerli kayıt yoksa `employees.salary` başlangıç tutarı olarak kullanılır.

FastAPI bağlantısı sınırlı yetkili `ems_app` hesabını kullanır. Şema kurulumunu Flyway, ayrı `ems` hesabıyla yürütür. Bağlantı ve gizli anahtar ayarları proje kökündeki `.env.example` dosyasında açıklanmıştır.

## Yedekleme ve geri yükleme

Komutları proje klasöründe çalıştırın.

```sh
# Veri bütünlüğü ve erişim denetimi
bash scripts/database.sh check

# Tarihli bir yedek ve SHA-256 doğrulama dosyası üretir
bash scripts/database.sh backup

# Dosya adını backup çıktısından alın, hedef için kullanılmamış bir ad seçin
bash scripts/database.sh restore backups/DOSYA.dump ems_restore_kurtarma
POSTGRES_DB=ems_restore_kurtarma bash scripts/database.sh check
```

Geri yükleme yeni bir veritabanı oluşturur ve uygulama yetkilerini kurar. Kontrol edilen kopyayı FastAPI ile kullanmak için `DATABASE_URL=postgresql+psycopg2://ems_app:PAROLA@127.0.0.1:55432/ems_restore_kurtarma` değerini ayarlayın. Arşiv çalışan kayıtları ve parola özetleri içerir. Ekipte şemayı paylaşmak için yalnızca tanımları içeren çıktıyı alın.

```sh
bash scripts/database.sh schema sema.sql
```

Tam regresyon denemesi için `bash scripts/database.sh test` asıl veritabanından yedek alır, ayrı bir kopyaya geri yükler ve kuralları orada sınar. Çıktıda inceleme için oluşturulan kopyanın adı yer alır.

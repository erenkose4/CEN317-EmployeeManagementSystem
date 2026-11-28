# EMS Çalışan Yönetim Sistemi

CEN317 Engineering Design · Python · FastAPI · PostgreSQL

## Proje yapısı

- `backend/app`: FastAPI uygulaması, API uçları, SQLAlchemy modelleri ve şemalar.
- `database/migrations`: Flyway tarafından sırayla uygulanan PostgreSQL migration'ları.
- `database/tests`: Veritabanı bütünlük/regresyon testi.

Uygulama backend'i Python/FastAPI'dir. Migration'lar Flyway tarafından uygulanır; Java/Spring uygulaması bu çalışma akışının parçası değildir.
Frontend React/Vite uygulaması `frontend` altındadır. Giriş, çalışan, izin, bildirim, performans, rapor ve audit ekranları FastAPI backend'ine bağlanır; Vite geliştirme proxy'si API çağrılarını backend'e yönlendirir.

Boş yerel `ems` veritabanına geliştirme hesapları eklemek için proje kökünde `python scripts/seed_demo_users.py` çalıştırın. Komut yalnızca `ems` adlı ve henüz çalışan kaydı olmayan veritabanında çalışır; oluşturduğu rastgele parolaları bir kez terminale yazar.

## Çalıştırma

Docker Desktop açıkken proje kökünde PowerShell:

```powershell
Copy-Item .env.example .env
# .env içindeki EMS_SECRET_KEY değerini rastgele, gizli bir değerle değiştirin.
docker compose up -d --wait db
docker compose --profile migrate run --rm migrate
bash scripts/database.sh configure
docker compose --profile api up --build -d backend
```

`bash scripts/database.sh configure` komutu Git Bash veya WSL gerektirir. `EMS_APP_DB_PASSWORD` değerini `.env` içinde `ems_app_dev_password` ile aynı tutun; isterseniz ikisini de değiştirin. Veritabanını ve servisi durdurmak için:

```powershell
docker compose --profile api stop backend
docker compose stop db
```

FastAPI `http://localhost:8000` üzerinde, OpenAPI arayüzü `http://localhost:8000/docs` adresinde çalışır. API'yi Docker kullanmadan başlatmak için veritabanı/migration adımlarını tamamlayın ve PowerShell'de:

```powershell
$env:DATABASE_URL = "postgresql+psycopg2://ems_app:ems_app_dev_password@127.0.0.1:55432/ems"
$env:SECRET_KEY = "yerel-gelistirme-icin-rastgele-gizli-deger"
Set-Location backend
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --reload
```

## Mevcut API kapsamı

- JWT ile giriş/çıkış ve oturum açmış kullanıcı bilgisi (`/auth`).
- Çalışan ve departman uçları (`/employees`, `/departments`).
- İzin taslağı, gönderme, iptal ve yönetici/İK karar akışı (`/api/me/leave-requests`, `/api/leave-requests`).
- Rol bazlı özet (`GET /dashboard/summary`): çalışan kendi bekleyen izinlerini ve bakiyesini, yönetici yönettiği departmandaki bekleyen onayları, İK/Admin şirket özetini görür. Performans ortalaması yalnızca yayımlanmış değerlendirmelerden hesaplanır; beş adet 1–5 puanın ortalaması yüzdeye çevrilir ve kayıt yoksa `null` döner.
- İK/Admin için departman izin sayıları (`GET /dashboard/dept-leave-stats`) ve başvuru ayına göre yıllık/aylık trend (`GET /dashboard/monthly-trend`). Taslak ve iptal edilmiş izinler istatistiklere dahil edilmez.
- Performans API'leri: dönemleri `GET/POST /performance/cycles` ile listele/oluştur, `POST /performance/cycles/{id}/close` ile kapat; `POST /performance` ile taslak oluştur, `PATCH /performance/records/{id}` ile güncelle, `POST /performance/records/{id}/publish` ile yayımla. Geçmiş `GET /performance/employees/{id}`, tek kayıt `GET /performance/records/{id}` üzerinden alınır. Dönem yönetimi İK/Admin'e, değerlendirme ise yöneticiye kendi departmanında ve İK/Admin'e tüm çalışanlar için açıktır. Çalışan yalnızca yayımlanmış kendi geçmişini görür. Puanlar 1–5 arasındadır; dönem ve yayımlanmış kayıt kuralları veritabanında da korunur.

- Performans API'leri: dönemleri `GET/POST /performance/cycles` ile listele/oluştur, `POST /performance/cycles/{id}/close` ile kapat; `POST /performance` ile taslak oluştur, `PATCH /performance/records/{id}` ile güncelle, `POST /performance/records/{id}/publish` ile yayımla. Geçmiş `GET /performance/employees/{id}`, tek kayıt `GET /performance/records/{id}` üzerinden alınır. Dönem yönetimi İK/Admin'e, değerlendirme ise yöneticiye kendi departmanında ve İK/Admin'e tüm çalışanlar için açıktır. Çalışan yalnızca yayımlanmış kendi geçmişini görür. Puanlar 1–5 arasındadır; dönem ve yayımlanmış kayıt kuralları veritabanında da korunur.

- **Maaş geçmişi** `GET /history/salary/{employee_id}`: Sadece HR ve SYSTEM_ADMIN yetkili çalışanlar görüntüleyebilir.

- **Kariyer geçmişi** `GET /history/career/{employee_id}`: Çalışan kendi geçmişini, DEPARTMENT_MANAGER kendi departmanındaki çalışanları, HR ve SYSTEM_ADMIN tüm çalışanları görebilir.

- **Bildirim API'leri** `GET /notifications/me`: Giriş yapan kullanıcının bildirimlerini (okunmamışlar önce, yeni en çok) listeler.
  `PATCH /notifications/{id}/read`: Kullanıcının kendi bildirimini okunmuş olarak işaretler; başka kullanıcının bildirimi için 404 döner.
- **Tatil API'leri** `GET /holidays/me`: Giriş yapmış kullanıcı tarih aralığına göre şirket tatilerini listeler.
  `POST /holidays/`: Sadece HR ve SYSTEM_ADMIN yetkili çalışanlar yeni tatil ekleyebilir. Tarih ve ad doğrulaması yapılır; yinelenen tarihte 409 hata kodu döner. Tatil gün sayısı hesaplamalarına dahil edilir.
- **Yıllık izin hakkı API'leri** `GET /leave-grants/my`: Giriş yapmış çalışanın kendi izin tanım geçmişini listeler.
  `POST /leave-grants/`: Sadece HR ve SYSTEM_ADMIN yetkili çalışanlar aktif çalışanı yıl başına bir kez izin günü tanımlayabilir. Tanım gün sayısı çalışanın annual_leave_balance'e eklenir. Tekrar eden employee-year için 409 hata kodu döner. Rollback mekanizması ile hatalı işlemler geri alınır.

## Veritabanı yönetimi

Flyway migration'ları `database/migrations` altındadır. Uygulanmış migration'ları değiştirmeyin; şema değişikliklerini yeni migration dosyasıyla ekleyin.

```sh
bash scripts/database.sh check
bash scripts/database.sh backup
bash scripts/database.sh restore backups/DOSYA.dump ems_restore_kurtarma
bash scripts/database.sh schema schema.sql
bash scripts/database.sh test
```

`test` komutu yedek alıp `ems_test_` önekli ayrı bir veritabanında SQL bütünlük kontrolleri çalıştırır. Uygulama ve migration veritabanı bağlantıları `.env.example` ile belgelenen ortam değişkenleriyle yapılandırılır.

## Testler

Web arayüzünü backend'e bağlayarak geliştirme için, proje kökünde API'yi Docker'da başlatın. 8000 portu kullanımdaysa 8001'i seçin:

```powershell
$env:EMS_API_PORT = "8001"
docker compose --profile api up --build -d backend
```

Ardından ayrı PowerShell penceresinde:

```powershell
Set-Location frontend
$env:VITE_API_TARGET = "http://localhost:8001"
npm.cmd run dev
```

Tarayıcıda Vite'ın gösterdiği adresi açın. Backend başka porttaysa `VITE_API_TARGET` değerini o porta göre değiştirin. Arayüz demo hesap kullanmaz; veritabanında oluşturulmuş bir çalışan hesabıyla giriş yapılır.

```powershell
Set-Location backend
python -m pytest
```

PostgreSQL entegrasyon testleri için migration'ları uygulanmış ve runtime yetkileri kurulmuş, yalnızca testlere ayrılmış bir `ems_test_` veritabanı kullanın. `POSTGRES_INTEGRATION_DATABASE_URL` değişkenini bu veritabanındaki `ems_app` kullanıcısına ait bağlantı adresiyle ayarlayın; değişken ayarlı değilse entegrasyon testleri atlanır.

```powershell
$env:POSTGRES_INTEGRATION_DATABASE_URL = "postgresql+psycopg2://ems_app:<parola>@127.0.0.1:55432/ems_test_<ad>"
python -m pytest -q
```

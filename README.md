# EMS — Çalışan Yönetim Sistemi

CEN317 Engineering Design projesi. React/Vite frontend, FastAPI backend ve PostgreSQL veritabanı birlikte çalışır. Vite, frontend'in `/backend/` ile başlayan API isteklerini bu öneki kaldırarak FastAPI'ye iletir. Frontend başka bir sunucuda barındırılıyorsa aynı yönlendirmeyi o sunucuda tanımlayın.

## Teknolojiler

- Frontend: React, Vite, Tailwind CSS
- Backend: Python, FastAPI, SQLAlchemy
- Veritabanı: PostgreSQL; şema migration'ları Flyway ile yönetilir

## Projeyi çalıştırma

Docker Desktop açık olmalı. Aşağıdaki komutları proje kök dizininde PowerShell ile çalıştırın.

1. Ortam dosyasını oluşturun:

   ```powershell
   Copy-Item .env.example .env
   ```

   `.env` içindeki `EMS_SECRET_KEY` değerini gizli, rastgele bir değerle değiştirin. Örnek dosyadaki `EMS_API_PORT=8001` değeri Vite proxy'sinin varsayılan backend adresiyle eşleşir.

2. Veritabanını başlatıp şemayı hazırlayın:

   ```powershell
   docker compose up -d --wait db
   docker compose --profile migrate run --rm migrate
   bash scripts/database.sh configure
   ```

   Son komut Git Bash veya WSL gerektirir. Compose ve kurulum betiği, ortamda `EMS_APP_DB_PASSWORD` tanımlanmamışsa `.env` içindeki değeri kullanır. Önceden kurulmuş bir veritabanında bu değer mevcut uygulama hesabının parolasıyla eşleşmelidir.

3. Backend'i başlatın:

   ```powershell
   docker compose --profile api up --build -d backend
   ```

4. Başka bir PowerShell penceresinde frontend'i başlatın:

   ```powershell
   Set-Location frontend
   npm install
   $env:VITE_API_TARGET = "http://localhost:8001"
   npm run dev
   ```

   Vite'ın terminalde gösterdiği adresi tarayıcıda açın. Backend API: `http://localhost:8001`; API dokümantasyonu: `http://localhost:8001/docs`.

Frontend ve backend aynı projeye bağlıdır; geliştirme sırasında Vite frontend'i, Docker ise PostgreSQL ve FastAPI backend'i çalıştırır. 8001 portu da kullanımdaysa `.env` içindeki `EMS_API_PORT` ile `VITE_API_TARGET` değerlerini aynı boş porta ayarlayın.

## Canlı ortam

- Vercel (frontend) + Render (backend ve PostgreSQL): [docs/canli-ortam-vercel-render.md](docs/canli-ortam-vercel-render.md)

## Demo hesapları

Migration'lar ve backend başlatıldıktan sonra proje kökünde, backend Python bağımlılıkları kurulu bir ortamda çalıştırın:

```powershell
python -m pip install -r backend/requirements.txt
python scripts/seed_demo_users.py
```

Komut yalnızca adı `ems` olan veritabanında çalışır. Boş veritabanına dört demo hesabı ekler; dört demo hesabı zaten varsa parolalarını `Demo123!` olarak ayarlar. Kısmi demo hesabı veya demo dışı çalışan kaydı varsa işlem yapmadan hata verir. Demo hesaplarının ortak parolası `Demo123!`'tir; bu parolayı üretim ortamında kullanmayın. Kullanıcılar: `admin@demo.example`, `hr@demo.example`, `manager@demo.example`, `employee@demo.example`.

## Uygulama özellikleri

- Rol bazlı giriş ve çalışan profilleri
- İzin talepleri, yönetici/İK onayları ve bildirimler
- Performans dönemleri ve değerlendirmeler
- İK/Admin raporları ve CSV/XLSX dışa aktarımı
- Yetkilendirilmiş audit geçmişi ve hassas alanları gizleyen yanıtlar
- Maaş ve kariyer geçmişi API'leri

## Testler

Backend testlerini çalıştırmak için:

```powershell
Set-Location backend
python -m pytest -q
```

PostgreSQL entegrasyon testleri için migration'ları ve veritabanı rollerini hazırlayın; testlere ayrılmış `ems_test_` veritabanının `ems_app` kullanıcısına ait bağlantısını ayarlayın:

```powershell
$env:POSTGRES_INTEGRATION_DATABASE_URL = "postgresql+psycopg2://ems_app:<parola>@127.0.0.1:55432/ems_test_<ad>"
python -m pytest -q
```

Frontend lint ve production build:

```powershell
Set-Location frontend
npm run lint
npm run build
```

## Veritabanı yönetimi

Flyway migration'ları `database/migrations` altındadır. Uygulanmış migration'ları değiştirmeyin; şema değişikliklerini yeni migration dosyasıyla ekleyin. Veritabanı yardımcı komutları Git Bash veya WSL içinden çalıştırılır:

```bash
bash scripts/database.sh check
bash scripts/database.sh backup
bash scripts/database.sh restore backups/DOSYA.dump ems_restore_kurtarma
bash scripts/database.sh schema schema.sql
bash scripts/database.sh test
```

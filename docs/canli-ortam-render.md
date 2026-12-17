# Canlı ortam: Render

| Parça | Nerede | Dosya |
|---|---|---|
| Frontend (React) | Render Static Site (`cen317-ems`) | `render.yaml` |
| Backend (FastAPI) | Render Web Service, Docker (`cen317-ems-backend`) | `render.yaml`, `backend/Dockerfile` |
| PostgreSQL | Render Postgres | `scripts/render_database.sh` |

Kullanıcı yalnızca frontend adresini açar. Statik site, `/backend/...` isteklerini backend'e iletir (`render.yaml` içindeki `routes`); bu yüzden CORS ayarı gerekmez.

## Ücretsiz paketlerin sınırları

- **Render Postgres (ücretsiz):** Oluşturulduktan **30 gün sonra** erişilemez olur, 14 gün içinde ücretli pakete geçilmezse **verilerle birlikte silinir**. En fazla 1 GB, Render tarafında yedek yok. Süre dolmadan yedek alıp yeni bir ücretsiz veritabanına taşıyabilirsiniz (aşağıda: *30 gün dolmadan*).
- **Render Web Service (ücretsiz):** Backend 15 dakika istek gelmezse uyur. Sonraki ilk istek yaklaşık 1 dakika sürer; o sırada giriş ekranı bekler. Statik site (frontend) uyumaz.
- Koşullar değişebilir: [render.com/docs/free](https://render.com/docs/free)

## Gerekenler

- GitHub ve Render hesapları (Render'a GitHub hesabını bağlayın)
- Kendi bilgisayarınızda Docker Desktop (açık) ve Git Bash
- Repo'nun GitHub'daki son hali bu dosyaları içermeli

Önce bir **uygulama parolası** üretin ve bir yere not edin (Git Bash):

```bash
openssl rand -hex 24
```

Bu değer aşağıda `UYGULAMA_PAROLASI` olarak geçiyor.

## 1. Render: veritabanı

Render paneli → **New → Postgres**:

| Alan | Değer |
|---|---|
| Name | `ems-db` |
| Database | `ems` (Render sona ek koyabilir, ör. `ems_4qj0`; sorun değil) |
| User | `ems` |
| Region | Herhangi biri; backend `render.yaml` içindeki `region` ile **aynı** olmalı (şu an `ohio`) |
| PostgreSQL Version | 16 |
| Plan | Free |

Oluşunca veritabanı sayfasında **Connect** düğmesinden iki adres göreceksiniz:
- **External Database URL**: kendi bilgisayarınızdan bağlanmak için
- **Internal Database URL**: backend'in bağlanması için

## 2. Veritabanını kurma (kendi bilgisayarınızdan)

Proje klasöründe Git Bash açın (Docker Desktop açık olmalı):

```bash
export RENDER_DATABASE_URL='EXTERNAL_DATABASE_URL_BURAYA'
export EMS_APP_DB_PASSWORD='UYGULAMA_PAROLASI'
bash scripts/render_database.sh setup
```

Bu komut tabloları oluşturur (Flyway) ve backend'in kullanacağı sınırlı yetkili `ems_app` hesabını açar. Sonunda `Sınırlı uygulama hesabı hazır: ems_app` yazmalı. Kontrol için:

```bash
bash scripts/render_database.sh check    # "DATABASE CHECK PASSED" görmelisiniz
```

İsteğe bağlı demo hesapları (parola `Demo123!`, README'de herkese açık; **siteye giren herkes admin olarak girebilir**, gerçek veri girmeyin):

```bash
bash scripts/render_database.sh seed
```

## 3. Render: backend ve frontend

Render paneli → **New → Blueprint** → GitHub reposunu seçin (Blueprint Path boş kalır). Render `render.yaml` dosyasını okuyup iki servisi gösterir: `cen317-ems-backend` (backend) ve `cen317-ems` (frontend). Yalnızca backend için `DATABASE_URL` değerini sorar.

Blueprint daha önce oluşturulduysa ve `render.yaml` değiştiyse Blueprint sayfasında **Manual sync** ile yeni servisleri oluşturun.

`DATABASE_URL` değerini **Internal Database URL**'den şöyle oluşturun:

```
Render'ın verdiği:  postgresql://ems:RENDER_PAROLASI@dpg-xxxxx-a/ems
Girilecek değer:    postgresql+psycopg2://ems_app:UYGULAMA_PAROLASI@dpg-xxxxx-a/ems
```

Üç şey değişiyor: başa `+psycopg2` eklenir, kullanıcı `ems_app` olur, parola sizin uygulama parolanız olur. Host kısmı (`dpg-xxxxx-a`) aynı kalır.

`SECRET_KEY` Render tarafından otomatik üretilir. **Apply** deyin; ilk derleme birkaç dakika sürer.

Bitince her servisin sayfasının üstünde adresi görünür:
- Backend, ör. `https://cen317-ems-backend.onrender.com`: açınca `{"message":"Employee Management API aktif!"...}` görmelisiniz.
- Frontend, ör. `https://cen317-ems.onrender.com`: kullanıcıların açacağı site budur.

> Backend adresi `cen317-ems-backend.onrender.com` değilse (isim alınmışsa Render sonuna ek koyar), `render.yaml` içindeki `routes` altında yer alan adresi Render'ın verdiğiyle değiştirip GitHub'a gönderin.

## Güncelleme

GitHub'da `main` dalına gönderilen her değişiklikte Render frontend'i ve backend'i kendiliğinden yeniden yayınlar. Yeni bir **migration** eklendiyse veritabanına ayrıca uygulayın:

```bash
export RENDER_DATABASE_URL='EXTERNAL_DATABASE_URL_BURAYA'
export EMS_APP_DB_PASSWORD='UYGULAMA_PAROLASI'
bash scripts/render_database.sh migrate
bash scripts/render_database.sh configure   # yeni tabloların yetkilerini verir
```

## Yedek ve 30 gün dolmadan taşıma

Yedek almak (dosya `backups/` klasörüne yazılır, Git'e eklenmez):

```bash
bash scripts/render_database.sh backup
```

Süre dolmadan yeni bir ücretsiz veritabanına taşımak için:
1. `backup` ile yedek alın.
2. Render'da eski veritabanını silin (aynı anda tek ücretsiz veritabanı olabilir) ve 1. adımdaki ayarlarla yenisini oluşturun.
3. Yeni veritabanının External URL'iyle:
   ```bash
   export RENDER_DATABASE_URL='YENI_EXTERNAL_DATABASE_URL'
   bash scripts/render_database.sh restore backups/DOSYA.dump
   ```
4. Render'da backend servisi → **Environment** → `DATABASE_URL` değerini yeni Internal URL'e göre güncelleyin (3. adımdaki gibi).

Taşıma sırasında site birkaç dakika çalışmaz.

## Sorun giderme

- **Backend loglarında `No module named 'psycopg'`:** `DATABASE_URL` `postgresql+psycopg2://` ile başlamalı.
- **Backend loglarında `password authentication failed for user "ems_app"`:** `DATABASE_URL` içindeki parola, `setup` çalıştırılırken kullanılan `EMS_APP_DB_PASSWORD` ile aynı olmalı.
- **`setup` sırasında rol oluşturma hatası (`permission denied to create role`):** Render hesabınız rol oluşturmaya izin vermiyor demektir. Bu durumda geçici çözüm olarak `DATABASE_URL` için Internal Database URL'i (`ems` kullanıcısıyla, başına `+psycopg2` ekleyerek) kullanın; backend çalışır ama veritabanında tam yetkiyle bağlanır.
- **Site açılıyor ama giriş "yükleniyor"da kalıyor:** Backend uykudan uyanıyordur; 1 dakika bekleyip tekrar deneyin. Sürerse Render'da servisin **Logs** sekmesine bakın.
- **Sayfa yenileyince 404 veya giriş yaparken 404:** Render'da frontend servisi → **Redirects/Rewrites** sekmesinde `render.yaml` içindeki iki kural (`/backend/*` ve `/*`) görünmeli; görünmüyorsa Blueprint sayfasında **Manual sync** yapın.

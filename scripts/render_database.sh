#!/bin/bash
# Render PostgreSQL yönetimi; kendi bilgisayarınızdan Docker ile çalışır (host'ta psql/Flyway gerekmez).
# Gerekli ortam değişkenleri:
#   RENDER_DATABASE_URL  Render panelindeki "External Database URL" (sahip hesabı: ems)
#   EMS_APP_DB_PASSWORD  backend'in kullanacağı ems_app hesabının parolası (yalnızca harf/rakam)
# Ayrıntılar: docs/canli-ortam-vercel-render.md
set -euo pipefail
umask 077
export MSYS_NO_PATHCONV=1 # Git Bash'in /flyway/sql gibi konteyner yollarını değiştirmesini engeller
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
PG_IMAGE=postgres:16-alpine

host_path(){ if command -v cygpath >/dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi; }
die(){ echo "$*" >&2; exit 1; }

: "${RENDER_DATABASE_URL:?RENDER_DATABASE_URL tanımlı değil (Render > veritabanı > Connect > External Database URL).}"
[[ "$RENDER_DATABASE_URL" =~ ^postgres(ql)?://([^:@/]+):([^@/]+)@([^:/?]+)(:([0-9]+))?/([^?]+) ]] ||
 die "RENDER_DATABASE_URL biçimi tanınmadı: postgresql://KULLANICI:PAROLA@HOST/VERITABANI olmalı."
DB_USER="${BASH_REMATCH[2]}"; DB_PASSWORD="${BASH_REMATCH[3]}"; DB_HOST="${BASH_REMATCH[4]}"
DB_PORT="${BASH_REMATCH[6]:-5432}"; DB_NAME="${BASH_REMATCH[7]}"
[[ "$DB_NAME" == ems ]] || die "Veritabanı adı 'ems' olmalı (bulunan: $DB_NAME). Render'da Database adını ems verin."
[[ "$DB_HOST" == *.* ]] || die "Bu bir iç (Internal) adres gibi görünüyor; bilgisayarınızdan External Database URL ile bağlanın."

owner_conn="host=$DB_HOST port=$DB_PORT dbname=$DB_NAME user=$DB_USER sslmode=require"
owner_psql(){ docker run --rm -i -e PGPASSWORD="$DB_PASSWORD" -e EMS_APP_DB_PASSWORD="${EMS_APP_DB_PASSWORD:-}" \
 "$PG_IMAGE" psql -X -q -v ON_ERROR_STOP=1 "$@" "$owner_conn"; }

require_app_password(){
 : "${EMS_APP_DB_PASSWORD:?EMS_APP_DB_PASSWORD tanımlı değil. Üretmek için: openssl rand -hex 24}"
 [[ "$EMS_APP_DB_PASSWORD" =~ ^[A-Za-z0-9]{16,}$ ]] || die "EMS_APP_DB_PASSWORD en az 16 karakter ve yalnızca harf/rakam olmalı."
}

migrate(){
 docker run --rm --mount "type=bind,source=$(host_path "$ROOT_DIR/database/migrations"),target=/flyway/sql,readonly" \
  -e FLYWAY_URL="jdbc:postgresql://$DB_HOST:$DB_PORT/$DB_NAME?sslmode=require" \
  -e FLYWAY_USER="$DB_USER" -e FLYWAY_PASSWORD="$DB_PASSWORD" -e FLYWAY_LOCATIONS=filesystem:/flyway/sql \
  flyway/flyway:11 migrate
}

configure(){
 require_app_password
 owner_psql < "$ROOT_DIR/scripts/sql/configure-roles.sql" ||
  die "Roller oluşturulamadı. Render hesabının rol oluşturma yetkisi yoksa docs/canli-ortam-vercel-render.md içindeki 'Sorun giderme' bölümüne bakın."
 owner_psql < "$ROOT_DIR/scripts/sql/runtime-grants.sql" >/dev/null
 docker run --rm -e PGPASSWORD="$EMS_APP_DB_PASSWORD" "$PG_IMAGE" \
  psql -X -w -Atc 'select current_user' "host=$DB_HOST port=$DB_PORT dbname=$DB_NAME user=ems_app sslmode=require" >/dev/null ||
  die "ems_app ile giriş yapılamadı. ems_app daha önce başka bir parolayla oluşturulduysa aynı parolayı kullanın."
 echo "Sınırlı uygulama hesabı hazır: ems_app"
}

check(){ owner_psql < "$ROOT_DIR/scripts/sql/verify.sql"; }

backup(){
 local directory="$ROOT_DIR/backups" archive
 mkdir -p "$directory"
 archive="$directory/render-ems-$(date +%Y%m%d-%H%M%S).dump"
 docker run --rm -e PGPASSWORD="$DB_PASSWORD" "$PG_IMAGE" \
  pg_dump -Fc --no-owner --no-privileges "$owner_conn" > "$archive"
 docker run --rm -i "$PG_IMAGE" pg_restore --list < "$archive" >/dev/null
 echo "Yedek alındı: $archive"
}

restore(){
 local archive="$1"
 [[ -f "$archive" ]] || die "Yedek bulunamadı: $archive"
 [[ "$(owner_psql -Atc "select to_regclass('public.flyway_schema_history') is null")" == t ]] ||
  die "Hedef veritabanı boş değil; geri yükleme yalnızca yeni (boş) bir Render veritabanına yapılır."
 docker run --rm -i -e PGPASSWORD="$DB_PASSWORD" "$PG_IMAGE" \
  pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -d "$owner_conn" < "$archive"
 configure
 echo "Yedek geri yüklendi."
}

seed(){
 require_app_password
 docker build -q -t ems-backend-local "$(host_path "$ROOT_DIR/backend")" >/dev/null
 docker run --rm \
  --mount "type=bind,source=$(host_path "$ROOT_DIR/scripts"),target=/repo/scripts,readonly" \
  --mount "type=bind,source=$(host_path "$ROOT_DIR/backend"),target=/repo/backend,readonly" \
  -e DATABASE_URL="postgresql+psycopg2://ems_app:$EMS_APP_DB_PASSWORD@$DB_HOST:$DB_PORT/$DB_NAME?sslmode=require" \
  -e SECRET_KEY=seed-only-not-used-for-tokens \
  ems-backend-local python /repo/scripts/seed_demo_users.py
}

case "${1:-help}" in
 setup) require_app_password; migrate; configure ;;
 migrate) migrate ;;
 configure) configure ;;
 check) check ;;
 backup) backup ;;
 restore) [[ $# == 2 ]] || die "Kullanım: render_database.sh restore backups/DOSYA.dump"; restore "$2" ;;
 seed) seed ;;
 *) echo "Kullanım: render_database.sh setup | migrate | configure | check | backup | restore DOSYA.dump | seed" ;;
esac

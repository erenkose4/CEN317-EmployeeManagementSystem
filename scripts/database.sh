#!/bin/bash
# PostgreSQL administration using the existing Docker container; no host psql/Python required.
set -euo pipefail
umask 077
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
CONTAINER="${EMS_DB_CONTAINER:-ems-postgres}"
OWNER="${POSTGRES_USER:-ems}"
DATABASE="${POSTGRES_DB:-ems}"
valid_name(){ [[ "$1" =~ ^[a-z][a-z0-9_]{0,62}$ ]] || { echo "Geçersiz veritabanı adı." >&2; exit 2; }; }
valid_name "$DATABASE"
owner_psql(){ docker exec -i "$CONTAINER" psql -X -v ON_ERROR_STOP=1 -U "$OWNER" -d "$1" "${@:2}"; }
ready(){ docker exec "$CONTAINER" pg_isready -U "$OWNER" -d "$DATABASE" >/dev/null || { echo "Docker/veritabanı hazır değil." >&2; exit 1; }; }
configure(){
 local target="$1"
 local app_password="${EMS_APP_DB_PASSWORD:-}"
 if [[ -z "$app_password" && -f "$ROOT_DIR/.env" ]]; then
  # Read Compose's environment without interpolating the backend service settings.
  app_password="$(docker compose --project-directory "$ROOT_DIR" -f - config --environment <<<'services: {}' |
   sed -n 's/^EMS_APP_DB_PASSWORD=//p')"
 fi
 export EMS_APP_DB_PASSWORD="${app_password:-${DB_PASSWORD:-ems_app_dev_password}}"
 docker exec -i -e EMS_APP_DB_PASSWORD "$CONTAINER" psql -X -q -v ON_ERROR_STOP=1 -U "$OWNER" -d "$target" <<'SQL'
\getenv app_password EMS_APP_DB_PASSWORD
SELECT 'CREATE ROLE ems_runtime NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS'
 WHERE NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='ems_runtime') \gexec
SELECT format('CREATE ROLE ems_app LOGIN INHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD %L', :'app_password')
 WHERE NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='ems_app') \gexec
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname IN('ems_app','ems_runtime') AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) THEN
  RAISE EXCEPTION 'Existing runtime role is privileged; manual review is required';
 END IF;
END $$;
GRANT ems_runtime TO ems_app;
SELECT format('GRANT CONNECT ON DATABASE %I TO ems_runtime',current_database()) \gexec
GRANT USAGE ON SCHEMA public TO ems_runtime;
SQL
 if [[ "$(owner_psql "$target" -Atc "select to_regclass('public.database_guard') is not null")" == "t" ]]; then
  owner_psql "$target" < "$ROOT_DIR/scripts/sql/runtime-grants.sql" >/dev/null
 fi
 if ! PGPASSWORD="$EMS_APP_DB_PASSWORD" docker exec -i -e PGPASSWORD "$CONTAINER" psql -X -w -h 127.0.0.1 -U ems_app -d "$target" -Atc 'select current_user' >/dev/null; then
  echo "Uygulama parolası mevcut ems_app hesabıyla eşleşmiyor. EMS_APP_DB_PASSWORD değerini mevcut parolaya ayarlayın; mevcut parola değiştirilmedi." >&2
  exit 1
 fi
 echo "Sınırlı uygulama hesabı hazır: ems_app (şema sahibi ayrı)."
}
backup(){
 local directory="${1:-$ROOT_DIR/backups}" archive
 mkdir -p "$directory"
 archive="$directory/${DATABASE}-$(date +%Y%m%d-%H%M%S)-$$.dump"
 docker exec "$CONTAINER" pg_dump -Fc --no-owner --no-privileges -U "$OWNER" -d "$DATABASE" > "$archive"
 docker exec -i "$CONTAINER" pg_restore --list < "$archive" >/dev/null
 (cd "$directory"; if command -v shasum >/dev/null; then shasum -a 256 "$(basename "$archive")"; else sha256sum "$(basename "$archive")"; fi) > "$archive.sha256"
 echo "$archive"
}
restore(){
 local archive="$1" target="$2"
 valid_name "$target"
 [[ "$target" == ems_restore_* || "$target" == ems_test_* ]] || { echo "Geri yükleme yalnızca YENİ ems_restore_ / ems_test_ adlı veritabanına yapılır." >&2; exit 2; }
 [[ -f "$archive" ]] || { echo "Yedek bulunamadı." >&2; exit 2; }
 if [[ -f "$archive.sha256" ]]; then
  local expected actual
  read -r expected _ < "$archive.sha256"
  if command -v shasum >/dev/null; then actual="$(shasum -a 256 "$archive")"; else actual="$(sha256sum "$archive")"; fi
  actual="${actual%% *}"
  [[ "$expected" =~ ^[a-fA-F0-9]{64}$ && "$expected" == "$actual" ]] || { echo "Yedek doğrulama kodu eşleşmiyor; geri yükleme başlatılmadı." >&2; exit 2; }
 fi
 [[ "$(owner_psql postgres -At -v target="$target" -c "select count(*) from pg_database where datname='$target'")" == 0 ]] || { echo "Hedef zaten var; üzerine yazılmadı." >&2; exit 2; }
 docker exec -i "$CONTAINER" pg_restore --list < "$archive" >/dev/null
 docker exec "$CONTAINER" createdb -U "$OWNER" --owner="$OWNER" "$target"
 docker exec -i "$CONTAINER" pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -U "$OWNER" -d "$target" < "$archive"
 configure "$target"
 echo "Yeni veritabanına geri yüklendi: $target. Asıl veritabanı değiştirilmedi."
}
ready
case "${1:-help}" in
 configure) configure "$DATABASE" ;;
 backup) backup "${2:-$ROOT_DIR/backups}" ;;
 restore) [[ $# == 3 ]] || { echo "Kullanım: database.sh restore YEDEK.dump ems_restore_YENI_AD"; exit 2; }; restore "$2" "$3" ;;
 check) owner_psql "$DATABASE" < "$ROOT_DIR/scripts/sql/verify.sql" ;;
 schema) [[ $# == 2 ]] || { echo "Kullanım: database.sh schema DOSYA.sql"; exit 2; }; docker exec "$CONTAINER" pg_dump --schema-only --no-owner --no-privileges -U "$OWNER" -d "$DATABASE" > "$2"; echo "Şema yazıldı: $2" ;;
 test)
  archive="$(backup "$ROOT_DIR/backups")"; target="ems_test_$(date +%Y%m%d_%H%M%S)_$$"
  restore "$archive" "$target"
  owner_psql "$target" < "$ROOT_DIR/database/tests/integrity.sql"
  POSTGRES_DB="$target" "$0" check
  echo "Test veritabanı inceleme için korundu: $target"
  ;;
 *) echo "Kullanım: database.sh configure | backup [KLASOR] | restore YEDEK ems_restore_YENI_AD | check | schema DOSYA.sql | test" ;;
esac

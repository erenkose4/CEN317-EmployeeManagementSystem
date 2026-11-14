#!/bin/bash
# EMS: tek tıkla başlatıcı (macOS). Finder'da çift tıkla.
# Docker'ı açar, veritabanını başlatır, uygulamayı çalıştırır, hazır olunca tarayıcıyı açar.
# Durdurmak için bu pencerede Ctrl+C tuşlarına bas (veritabanı da otomatik durdurulur).

cd "$(dirname "$0")" || exit 1

URL="http://localhost:8080/login.html"
POLL="${EMS_POLL_INTERVAL:-2}"

# Finder'dan açılan Terminal, Homebrew yolunu bilmeyebilir.
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"

fail() {
  echo ""
  echo "HATA: $1"
  echo ""
  read -r -p "Kapatmak için Enter'a bas... " _
  exit 1
}

echo "=== EMS başlatılıyor ==="

# 1) Java 21
JAVA21="$(/usr/libexec/java_home -v 21 2>/dev/null)"
[ -n "$JAVA21" ] || fail "Java 21 bulunamadı. Kurulum için: brew install --cask temurin@21"
export JAVA_HOME="$JAVA21"

# 2) Gerekli programlar
command -v mvn >/dev/null 2>&1 || fail "Maven bulunamadı. Kurulum için: brew install maven"
command -v docker >/dev/null 2>&1 || fail "Docker bulunamadı. Kurulum için: brew install --cask docker-desktop"

# 3) Uygulama zaten çalışıyorsa sadece tarayıcıyı aç
if lsof -ti tcp:8080 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Uygulama zaten çalışıyor. Tarayıcı açılıyor..."
  open "$URL"
  exit 0
fi

# 4) Docker kapalıysa aç ve hazır olmasını bekle
if ! docker info >/dev/null 2>&1; then
  echo "Docker açılıyor (1-2 dakika sürebilir)..."
  open -a Docker
  tries=0
  until docker info >/dev/null 2>&1; do
    tries=$((tries + 1))
    [ "$tries" -gt 90 ] && fail "Docker açılmadı. Docker uygulamasını elle açıp tekrar dene."
    sleep "$POLL"
  done
fi

# 5) Veritabanını başlat ve hazır olmasını bekle
echo "Veritabanı başlatılıyor..."
docker compose up -d || fail "Veritabanı başlatılamadı."
tries=0
until [ "$(docker inspect --format '{{.State.Health.Status}}' ems-postgres 2>/dev/null)" = "healthy" ]; do
  tries=$((tries + 1))
  [ "$tries" -gt 60 ] && fail "Veritabanı hazır olmadı."
  sleep "$POLL"
done
echo "Veritabanı hazır."
bash scripts/database.sh configure || fail "Uygulama veritabanı hesabı hazırlanamadı."
export DB_USERNAME="${DB_USERNAME:-ems_app}"
export DB_PASSWORD="${DB_PASSWORD:-${EMS_APP_DB_PASSWORD:-ems_app_dev_password}}"

# 6) Uygulama hazır olunca tarayıcıyı kendiliğinden aç (arka planda bekler)
(
  n=0
  until [ "$(curl -s -o /dev/null -w '%{http_code}' "$URL" 2>/dev/null)" != "000" ]; do
    n=$((n + 1))
    [ "$n" -gt 300 ] && exit 0
    sleep "$POLL"
  done
  open "$URL"
) &
OPENER_PID=$!

# 7) Uygulamayı çalıştır. Ctrl+C ile durdurunca script devam eder ve temizlik yapar.
trap ':' INT
echo ""
echo "Uygulama başlatılıyor. İlk açılış birkaç dakika sürebilir."
echo "Hazır olunca tarayıcı kendiliğinden açılır. Durdurmak için: Ctrl+C"
echo ""
mvn spring-boot:run -Dspring-boot.run.profiles=dev
STATUS=$?

kill "$OPENER_PID" 2>/dev/null
echo ""
echo "Uygulama durdu (çıkış kodu: $STATUS). Veritabanı durduruluyor (veriler korunur)..."
docker compose stop >/dev/null 2>&1
echo "Tamam."
read -r -p "Kapatmak için Enter'a bas... " _
exit "$STATUS"

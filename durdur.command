#!/bin/bash
# EMS: uygulamayı ve veritabanını durdurur. Veriler korunur.
cd "$(dirname "$0")" || exit 1
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"

PIDS="$(lsof -ti tcp:8080 -sTCP:LISTEN 2>/dev/null)"
if [ -n "$PIDS" ]; then
  echo "Uygulama durduruluyor..."
  kill $PIDS
else
  echo "Uygulama zaten çalışmıyor."
fi

if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
  echo "Veritabanı durduruluyor..."
  docker compose stop
else
  echo "Docker çalışmıyor, veritabanı zaten durmuş."
fi
echo "Tamam."
read -r -p "Kapatmak için Enter'a bas... " _
exit 0

FROM python:3.11-slim

WORKDIR /app

# PostgreSQL için gerekli sistem paketleri
RUN apt-get update && apt-get install -y --no-install-recommends \
    gcc \
    libpq-dev \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY . .

# Render gibi platformlar portu PORT değişkeniyle verir; yerelde 8000 kullanılır.
CMD ["sh", "-c", "exec uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8000}"]

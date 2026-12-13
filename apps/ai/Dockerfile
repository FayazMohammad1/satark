FROM debian:bookworm-slim AS media
RUN apt-get update && apt-get install -y --no-install-recommends espeak-ng python3-pil fonts-dejavu-core && rm -rf /var/lib/apt/lists/*
COPY eval/media /fixtures
RUN /fixtures/build.sh
FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-tam && rm -rf /var/lib/apt/lists/*
WORKDIR /srv
COPY apps/ai/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY apps/ai .
COPY eval/demo-cache.json /data/
COPY --from=media /fixtures/manifest.json /data/media/manifest.json
ENV SATARK_DATA=/data
RUN python -c "from shield.service import app"
HEALTHCHECK --interval=5s --timeout=4s --start-period=20s CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/internal/health')"
CMD ["sh","-c","alembic upgrade head && exec uvicorn shield.service:app --host 0.0.0.0 --port 8000 --log-config logging.json --no-access-log"]

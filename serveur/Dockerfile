# Image unique : sert l'API (par défaut) ou génère l'édition (job : python -m suzette.generate --date today).
# Construire depuis le dossier serveur/ : docker build -t suzette .
FROM python:3.11-slim

ENV PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1
WORKDIR /app

# Dépendances d'exécution seulement (les lignes après "# Tests" sont ignorées)
COPY requirements.txt .
RUN sed '/^# Tests/,$d' requirements.txt > runtime.txt \
    && pip install -r runtime.txt \
    && rm runtime.txt

COPY suzette ./suzette
COPY config ./config
COPY scripts ./scripts

# Voix piper et modèle fastembed téléchargés une fois, à la construction (pas à chaque démarrage)
RUN python scripts/fetch_models.py

RUN useradd --create-home suzette && chown -R suzette /app
USER suzette

# SUZETTE_STOCKAGE=gs://... et SUZETTE_API_TOKEN sont fournis par Cloud Run (jamais dans l'image)
ENV PORT=8080
CMD exec uvicorn suzette.api:app --host 0.0.0.0 --port ${PORT}

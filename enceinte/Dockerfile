FROM debian:trixie-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends python3-minimal python3 mpv pulseaudio-utils ca-certificates \
 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY lecteur ./lecteur
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 HOME=/tmp
USER 1000:1000
CMD ["python3", "-m", "lecteur"]

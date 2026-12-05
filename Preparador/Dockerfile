FROM python:3.12-slim-bookworm
# Excepción DL3008 (DAS, sección 6.2): tesseract y sus idiomas solo se instalan con apt en esta imagen;
# fijar versiones de Debian rompe el build cuando el mirror retira la versión.
# hadolint ignore=DL3008
RUN apt-get update && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-spa tesseract-ocr-eng fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --uid 10001 preparador
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY . .
# uid numérico (Hadolint DL3066): el usuario preparador se crea con uid 10001.
USER 10001
EXPOSE 8090
CMD ["python", "server.py"]

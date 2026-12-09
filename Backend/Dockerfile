# syntax=docker/dockerfile:1
# Contexto de construcción: raíz del proyecto, para incluir el extractor local.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY Backend/pom.xml ./
RUN --mount=type=cache,target=/root/.m2 mvn -B dependency:go-offline
COPY Backend/src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package

FROM eclipse-temurin:17-jre-jammy AS java-runtime

FROM python:3.12-slim-bookworm
# Excepción DL3008 (DAS, sección 6.2): tesseract y sus idiomas solo se instalan con apt en esta imagen;
# fijar versiones de Debian rompe el build cuando el mirror retira la versión.
# apt-get upgrade toma los parches de seguridad de Debian del día del build (job imagen, Trivy).
# hadolint ignore=DL3008
RUN apt-get update && apt-get upgrade -y --no-install-recommends && apt-get install -y --no-install-recommends \
        ca-certificates curl fontconfig fonts-dejavu-core libstdc++6 zlib1g \
        tesseract-ocr tesseract-ocr-spa tesseract-ocr-eng \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 mundus \
    && useradd --system --create-home --uid 10001 --gid mundus mundus

ENV JAVA_HOME=/opt/java/openjdk
ENV PATH="${JAVA_HOME}/bin:${PATH}"
COPY --from=java-runtime /opt/java/openjdk /opt/java/openjdk

WORKDIR /app
COPY Preparador/requirements.txt /app/preparador/requirements.txt
RUN pip install --no-cache-dir -r /app/preparador/requirements.txt
COPY Preparador/extractor.py Preparador/secciones_ddp.py Preparador/paquete_datos.py /app/preparador/
COPY --from=build --chown=mundus:mundus /workspace/target/backend.jar app.jar
RUN install -d -o 10001 -g 10001 /app/output/ddp
COPY --chown=mundus:mundus eval/precios.yaml /app/eval/precios.yaml

# uid numérico (Hadolint DL3066): el usuario mundus tiene uid y gid 10001.
USER 10001
# Java y el OCR comparten recursos del contenedor. Se reserva memoria para Python.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -Djava.awt.headless=true"
ENV PREPARADOR_PYTHON=python
ENV PREPARADOR_SCRIPT=/app/preparador/extractor.py
ENV PYTHONDONTWRITEBYTECODE=1
ENV PYTHONIOENCODING=utf-8
ENV OMP_THREAD_LIMIT=1
ENV MUNDUS_PRECIOS_RUTA=/app/eval/precios.yaml
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

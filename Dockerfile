# The whole application in one image: the backend also serves the built frontend.

# The long-term support release that package.json asks for.
FROM node:24-alpine AS frontend
WORKDIR /build
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:25-jdk AS backend
WORKDIR /build
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN ./mvnw -B -ntp -q dependency:go-offline
COPY backend/src src
# CI runs the tests; they need Docker themselves.
RUN ./mvnw -B -ntp -q package -DskipTests -Dspotless.check.skip \
    && java -Djarmode=tools -jar target/cymbal-vault.jar extract --layers --destination layers

# Same system and packages as backend/imaging, which development and tests use.
# The step below is the same in both files, so that Docker keeps it only once. FFmpeg brings a compiler
# for graphics cards (200 MB) that sound never needs. The check shows whether it still runs without.
FROM ubuntu:26.04
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates libvips-tools libheif-plugin-libde265 ffmpeg \
    && dpkg --purge --force-depends mesa-libgallium libllvm22 libz3-4 \
    && ffmpeg -version > /dev/null && ffprobe -version > /dev/null && vips --version > /dev/null \
    && rm -rf /var/lib/apt/lists/*
RUN useradd --system --no-create-home vault
COPY --from=eclipse-temurin:25-jre /opt/java/openjdk /opt/java
WORKDIR /app
COPY --from=backend /build/layers/dependencies/ ./
COPY --from=backend /build/layers/spring-boot-loader/ ./
COPY --from=backend /build/layers/snapshot-dependencies/ ./
COPY --from=backend /build/layers/application/ ./
COPY --from=frontend /build/dist/cymbal-vault-web/browser web/
ENV CYMBAL_VAULT_WEB_APP_DIRECTORY=/app/web \
    VIPS_BLOCK_UNTRUSTED=1
USER vault
EXPOSE 8080
# Plenty for one collection, and fixed, because some hosts offer far more memory and charge for its use.
# libvips runs beside Java and needs some too. After running out, a restart is the best cure.
CMD ["/opt/java/bin/java", "-Xmx512m", "-XX:+ExitOnOutOfMemoryError", "-jar", "cymbal-vault.jar"]

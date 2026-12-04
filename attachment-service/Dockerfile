# syntax=docker/dockerfile:1

# ---- Compilación ----
# Imagen oficial de Maven (no ./mvnw: en Windows el script puede llegar con CRLF y fallar en Linux).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
# La caché de BuildKit conserva ~/.m2 entre builds y la comparten los 4 servicios (mismo id): las
# dependencias se descargan una sola vez. Sin ella, cada build descargaba todo y tardaba más de 10 minutos.
# Los tests no se compilan ni se ejecutan aquí: necesitan Docker (Testcontainers) y se corren con ./mvnw verify.
RUN --mount=type=cache,id=maven-repo,target=/root/.m2 \
    mvn -B -q package -Dmaven.test.skip=true -Djacoco.skip=true

# ---- Ejecución ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
# Carpeta de los archivos subidos. Se crea aquí, con el usuario app como dueño, para que un volumen
# nuevo montado encima herede esos permisos.
RUN mkdir /app/uploads && chown app:app /app/uploads
COPY --from=build /workspace/target/attachment-service-*.jar app.jar
USER app

ENV STORAGE_PATH=/app/uploads \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8104
VOLUME /app/uploads
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -qO- http://localhost:8104/actuator/health/liveness || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

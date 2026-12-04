# ---- Compilación ----
# Imagen oficial de Maven (no ./mvnw: en Windows el script puede llegar con CRLF y fallar en Linux).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
# Primero solo el pom: las dependencias quedan en una capa cacheada mientras no cambie.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
# Los tests se ejecutan en el pipeline (necesitan Docker para Testcontainers), no dentro de la imagen.
RUN mvn -B -q package -DskipTests -Djacoco.skip=true

# ---- Ejecución ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /workspace/target/driver-service-*.jar app.jar
USER app

# Perfil por defecto de la imagen: prod. docker compose (local) lo cambia a dev.
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8102
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -qO- http://localhost:8102/actuator/health/liveness || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

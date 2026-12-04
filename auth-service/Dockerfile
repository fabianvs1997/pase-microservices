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
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app \
    && chown -R app:app /app
COPY --from=build /workspace/target/auth-service-*.jar app.jar
USER app
EXPOSE 8101
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]

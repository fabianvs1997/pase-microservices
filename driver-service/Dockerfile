# Imagen de ejecución a partir del jar ya compilado. Antes de construirla:
#   ./mvnw package        (o ./mvnw verify, que además pasa los tests)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY target/driver-service-*.jar app.jar
USER app

# Perfil por defecto de la imagen: prod. docker compose (local) lo cambia a dev.
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8102
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -qO- http://localhost:8102/actuator/health/liveness || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

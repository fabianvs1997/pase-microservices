# Imagen de ejecución a partir del jar ya compilado. Antes de construirla:
#   ./mvnw package        (o ./mvnw verify, que además pasa los tests)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
# Carpeta de los archivos subidos. Se crea aquí, con el usuario app como dueño, para que un volumen
# nuevo montado encima herede esos permisos.
RUN mkdir /app/uploads && chown app:app /app/uploads
COPY target/attachment-service-*.jar app.jar
USER app

ENV STORAGE_PATH=/app/uploads \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8104
VOLUME /app/uploads
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -qO- http://localhost:8104/actuator/health/liveness || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

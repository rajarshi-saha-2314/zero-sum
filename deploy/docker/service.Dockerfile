# Runtime image for one Spring Boot service. The jar is built first on the host or in CI
# (./mvnw package -DskipTests), which keeps image builds fast and reuses the local Maven cache.
#   docker build -f deploy/docker/service.Dockerfile --build-arg SERVICE=account-service .
FROM eclipse-temurin:21-jre-alpine

ARG SERVICE
RUN addgroup -S zerosum && adduser -S zerosum -G zerosum
WORKDIR /app
COPY ${SERVICE}/target/${SERVICE}-0.1.0-SNAPSHOT.jar app.jar
USER zerosum

# Size the heap from the container's memory limit; the demo override pins -Xmx instead.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

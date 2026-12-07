# syntax=docker/dockerfile:1
# Multi-stage image for one Spring Boot service:
#   docker build -f deploy/docker/service.Dockerfile --build-arg SERVICE=account-service .
# The build stage is identical for every service, so when compose builds all five, BuildKit runs it once.

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
COPY . .
# Maven's download cache survives between builds; tests run in CI, not in the image build.
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -q package -DskipTests

FROM eclipse-temurin:21-jre-alpine
ARG SERVICE
RUN addgroup -S zerosum && adduser -S zerosum -G zerosum
WORKDIR /app
COPY --from=build /src/${SERVICE}/target/${SERVICE}-0.1.0-SNAPSHOT.jar app.jar
USER zerosum

# Size the heap from the container's memory limit; the demo override pins -Xmx instead.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

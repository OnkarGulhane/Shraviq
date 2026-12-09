# Portable multi-stage Dockerfile for Spring Boot API and Background Worker
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

# Install maven for reproducible container builds
RUN apk add --no-cache maven

COPY services/api/pom.xml services/api/pom.xml
RUN mvn -f services/api/pom.xml -B dependency:go-offline

COPY services/api/src services/api/src
RUN mvn -f services/api/pom.xml -B clean package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser

COPY --from=build /workspace/services/api/target/*.jar /app/app.jar

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health/liveness || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]

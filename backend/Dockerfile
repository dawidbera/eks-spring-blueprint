# Stage 1: Build executable Spring Boot JAR with cached Maven dependencies
FROM maven:3.9.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# Stage 2: Minimal non-root JRE runtime image
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# Include curl for in-pod connectivity diagnostics and Kubernetes troubleshooting
RUN apk add --no-cache curl \
    && addgroup -S appgroup \
    && adduser -S appuser -G appgroup

COPY --from=builder /build/target/*.jar /app/app.jar
RUN chown -R appuser:appgroup /app

USER appuser
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
